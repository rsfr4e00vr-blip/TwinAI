package com.twinai.app.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.PowerManager
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineToneCtcModelConfig
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Vosk performs low-cost grammar-constrained wake spotting.
 * Sherpa-ONNX T-one performs full Russian command transcription.
 * ERes2Net checks the enrolled owner before any recognized command is executed.
 */
class LocalRussianVoiceRuntime(
    context: Context,
    private val onCommand: (String) -> String,
    private val onSpeak: (String) -> Unit,
    private val onState: (String) -> Unit,
) {
    private val app = context.applicationContext
    private val installer = SherpaModelInstaller(app)
    private val wakeInstaller = VoskModelInstaller(app)
    private val identity = VoiceIdentityStore(app)
    private val worker = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    @Volatile private var enrollmentRequested = false
    @Volatile private var recorder: AudioRecord? = null
    private var extractor: com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor? = null
    private var voskModel: Model? = null
    private var voskRecognizer: Recognizer? = null
    private var voskCommandRecognizer: Recognizer? = null
    private var commandRecognizer: OnlineRecognizer? = null
    private var commandStream: OnlineStream? = null
    private var awaitingCommand = false
    @Volatile private var conversationUntilMs = 0L
    private val conversationWindowMs = 120_000L

    fun start() {
        if (running.compareAndSet(false, true)) worker.execute { runLoop() }
    }

    fun stop() {
        running.set(false)
        conversationUntilMs = 0L
        runCatching { recorder?.stop() }
        onState("Локальное голосовое управление остановлено")
    }

    /** Stop capture and wait until AudioRecord has actually been released before another
     * microphone client (the screen recorder) starts. */
    fun stopAndWait(timeoutMs: Long = 2_500L): Boolean {
        stop()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (recorder != null && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(20L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return recorder == null
    }

    /** Permanently release the worker when the owning Android service is destroyed. */
    fun destroy() {
        stop()
        worker.shutdownNow()
    }

    fun isRunning(): Boolean = running.get()

    fun requestOwnerEnrollment() {
        enrollmentRequested = true
        if (!running.get()) start()
        onState("Подготовка записи голоса владельца…")
    }

    /**
     * Keep the listener alive after recoverable microphone/model failures.
     * Android can invalidate AudioRecord without killing the foreground service.
     */
    private fun runLoop() {
        var failures = 0
        while (running.get()) {
            runLoopSession()
            if (!running.get()) break
            failures = (failures + 1).coerceAtMost(6)
            val waitMs = (1_000L shl (failures - 1)).coerceAtMost(30_000L)
            onState("Голосовой движок временно остановился. Повторный запуск через ${waitMs / 1000} с…")
            try {
                Thread.sleep(waitMs)
            } catch (_: InterruptedException) {
                if (!running.get()) break
            }
        }
    }

    private fun runLoopSession() {
        var activeRecorder: AudioRecord? = null
        var wakeLock: PowerManager.WakeLock? = null
        try {
            // Acquire the CPU lock before model installation/loading as well as while listening.
            // On OEM Android builds, a long first model setup can otherwise be suspended when
            // the screen turns off, making the voice assistant appear to stop by itself.
            val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TwinAI:VoiceListener").apply {
                setReferenceCounted(false)
                acquire()
            }
            onState("Устанавливаю локальные голосовые модели…")
            runBlocking {
                installer.ensureAll(onProgress = onState)
                wakeInstaller.ensure(onProgress = onState)
            }
            if (!running.get()) return

            // Speaker verification is optional. Do not make the microphone listener depend on
            // a separate 26 MB model that is downloaded only when the owner opts into voice lock.
            if (identity.hasOwner() || enrollmentRequested) {
                runBlocking { installer.ensureSpeakerModel(onProgress = onState) }
                val speaker = installer.speakerFile
                require(speaker.isFile) { "Модель проверки голоса владельца не установлена" }
                extractor = com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor(
                    config = com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig(
                        model = speaker.absolutePath,
                        numThreads = 2,
                        debug = false,
                        provider = "cpu"
                    )
                )
            } else {
                extractor = null
            }

            commandRecognizer = if (installer.isCommandAsrReady()) {
                runCatching {
                    val asrModel = File(installer.asrDir, "model.onnx")
                    val asrTokens = File(installer.asrDir, "tokens.txt")
                    OnlineRecognizer(
                        config = OnlineRecognizerConfig(
                            featConfig = FeatureConfig(sampleRate = ASR_SAMPLE_RATE, featureDim = 80),
                            modelConfig = OnlineModelConfig(
                                toneCtc = OnlineToneCtcModelConfig(model = asrModel.absolutePath),
                                tokens = asrTokens.absolutePath,
                                numThreads = 2,
                                debug = false,
                                provider = "cpu"
                            ),
                            endpointConfig = EndpointConfig(
                                rule1 = EndpointRule(false, 2.4f, 0.0f),
                                rule2 = EndpointRule(true, 1.2f, 0.0f),
                                rule3 = EndpointRule(false, 0.0f, 20.0f)
                            ),
                            enableEndpoint = true,
                            decodingMethod = "greedy_search"
                        )
                    )
                }.onFailure { onState("T-one не загрузилась; включаю резервное распознавание Vosk: ${it.message}") }
                    .getOrNull()
            } else {
                onState("T-one не установлена; использую резервное распознавание Vosk")
                null
            }

            val loadedVoskModel = Model(wakeInstaller.modelDir.absolutePath)
            voskModel = loadedVoskModel
            voskRecognizer = Recognizer(loadedVoskModel, SAMPLE_RATE.toFloat(), WAKE_GRAMMAR)
            // Keep a second, unrestricted Vosk recognizer as a real offline fallback when
            // the larger Sherpa T-one model cannot be installed or initialized.
            voskCommandRecognizer = if (commandRecognizer == null) {
                Recognizer(loadedVoskModel, SAMPLE_RATE.toFloat())
            } else null

            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            require(minBuffer > 0) { "Микрофон не поддерживает PCM 16 kHz" }
            activeRecorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, SAMPLE_RATE * 2)
            )
            require(activeRecorder.state == AudioRecord.STATE_INITIALIZED) { "Не удалось открыть микрофон" }
            recorder = activeRecorder
            activeRecorder.startRecording()
            onState(
                if (identity.hasOwner()) {
                    if (commandRecognizer != null) "Vosk + Sherpa T-one готовы. Скажи «Твин»."
                    else "Vosk готов распознавать команды в резервном режиме. Скажи «Твин»."
                } else {
                    if (commandRecognizer != null) "Голосовое управление готово без голосовой блокировки. Скажи «Твин»."
                    else "Голосовое управление готово в резервном режиме Vosk без голосовой блокировки. Скажи «Твин»."
                }
            )

            val pcm = ShortArray(CHUNK_SAMPLES)
            val utterance = ArrayList<Float>(SAMPLE_RATE * 8)
            while (running.get()) {
                if (conversationUntilMs > 0L && System.currentTimeMillis() >= conversationUntilMs) {
                    conversationUntilMs = 0L
                    armWakeWord()
                    onState("Режим разговора завершён по таймауту. Для нового разговора скажи «Твин».")
                }
                if (enrollmentRequested) {
                    enrollmentRequested = false
                    releaseCommandStream()
                    if (extractor == null) {
                        runBlocking { installer.ensureSpeakerModel(onProgress = onState) }
                        val speaker = installer.speakerFile
                        require(speaker.isFile) { "Дополнительная модель проверки голоса не установлена" }
                        extractor = com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor(
                            config = com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig(
                                model = speaker.absolutePath,
                                numThreads = 2,
                                debug = false,
                                provider = "cpu"
                            )
                        )
                    }
                    performEnrollment(activeRecorder)
                    utterance.clear()
                    armWakeWord()
                    onState("Голос владельца зарегистрирован. Скажи «Твин».")
                    continue
                }

                val count = activeRecorder.read(pcm, 0, pcm.size, AudioRecord.READ_BLOCKING)
                if (count <= 0) {
                    if (count == AudioRecord.ERROR_DEAD_OBJECT) error("Служба микрофона была остановлена Android")
                    continue
                }
                for (i in 0 until count) utterance.add(pcm[i] / 32768.0f)
                if (utterance.size > SAMPLE_RATE * 12) {
                    utterance.subList(0, utterance.size - SAMPLE_RATE * 8).clear()
                }

                if (awaitingCommand) {
                    feedCommandRecognizer(pcm, count, utterance, activeRecorder)
                } else {
                    feedWakeRecognizer(pcm, count, utterance, activeRecorder)
                }
            }
        } catch (error: Throwable) {
            if (running.get()) onState("Ошибка локального голоса: ${error.message ?: error.javaClass.simpleName}")
        } finally {
            runCatching { activeRecorder?.stop() }
            activeRecorder?.release()
            runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
            wakeLock = null
            recorder = null
            awaitingCommand = false
            releaseCommandStream()
            runCatching { commandRecognizer?.release() }; commandRecognizer = null
            runCatching { voskRecognizer?.close() }; voskRecognizer = null
            runCatching { voskCommandRecognizer?.close() }; voskCommandRecognizer = null
            runCatching { voskModel?.close() }; voskModel = null
            extractor?.release(); extractor = null
        }
    }

    private fun feedWakeRecognizer(
        pcm: ShortArray,
        count: Int,
        utterance: ArrayList<Float>,
        audioRecord: AudioRecord
    ) {
        val wake = voskRecognizer ?: return
        if (wake.acceptWaveForm(pcm, count)) {
            val text = runCatching { JSONObject(wake.result).optString("text") }.getOrDefault("")
            val captured = utterance.toFloatArray()
            utterance.clear()
            wake.reset()
            if (WAKE_REGEX.containsMatchIn(normalize(text))) beginCommandRecognition(captured, audioRecord)
        } else {
            val partial = runCatching { JSONObject(wake.partialResult).optString("partial") }.getOrDefault("")
            if (WAKE_REGEX.containsMatchIn(normalize(partial))) {
                // Switch immediately and replay the buffered prefix to T-one so a single phrase works.
                beginCommandRecognition(utterance.toFloatArray(), audioRecord)
            }
        }
    }

    private fun beginCommandRecognition(prefix: FloatArray, audioRecord: AudioRecord) {
        // Owner voice enrollment is an optional additional speaker check, not a prerequisite
        // for wake-word recognition or ordinary voice commands.
        val recognizer = commandRecognizer
        releaseCommandStream()
        awaitingCommand = true
        if (recognizer == null) {
            val fallback = voskCommandRecognizer
            if (fallback == null) {
                armWakeWord()
                onState("Нет доступной модели распознавания команд. Проверь установку Vosk.")
                speakWithMicPaused(audioRecord, "Не установлена модель распознавания команд.")
                return
            }
            fallback.reset()
            if (prefix.isNotEmpty()) {
                val prefixPcm = prefix.map { (it * 32768f).toInt().coerceIn(-32768, 32767).toShort() }.toShortArray()
                if (fallback.acceptWaveForm(prefixPcm, prefixPcm.size)) {
                    val prefixText = runCatching { JSONObject(fallback.result).optString("text") }.getOrDefault("")
                    if (prefixText.isNotBlank()) {
                        handleCommandText(prefixText, prefix, audioRecord)
                        return
                    }
                }
            }
            onState("«Твин» распознано. Распознаю команду резервной моделью Vosk.")
            return
        }
        val stream = createCommandStream() ?: run {
            armWakeWord()
            onState("Не удалось создать поток распознавания T-one.")
            return
        }
        commandStream = stream
        if (prefix.isNotEmpty()) {
            stream.acceptWaveform(downsampleTo8k(prefix), ASR_SAMPLE_RATE)
            while (recognizer.isReady(stream)) recognizer.decode(stream)
        }
        voskRecognizer?.reset()
        onState("«Твин» распознано. Распознаю команду моделью T-one.")
    }

    private fun feedCommandRecognizer(
        pcm: ShortArray,
        count: Int,
        utterance: ArrayList<Float>,
        audioRecord: AudioRecord
    ) {
        val recognizer = commandRecognizer
        if (recognizer == null) {
            val fallback = voskCommandRecognizer ?: run {
                armWakeWord()
                onState("Резервная модель Vosk недоступна. Команда не выполнена.")
                return
            }
            val finished = fallback.acceptWaveForm(pcm, count)
            if (finished) {
                val text = runCatching { JSONObject(fallback.result).optString("text") }.getOrDefault("")
                val captured = utterance.toFloatArray()
                utterance.clear()
                fallback.reset()
                if (text.isNotBlank() && rms(captured) >= 0.0035f) handleCommandText(text, captured, audioRecord)
                else continueListeningForCommand(audioRecord, "Не расслышала. Повтори команду.")
            }
            return
        }
        val stream = commandStream ?: createCommandStream()?.also { commandStream = it } ?: run {
            armWakeWord()
            onState("Не удалось создать поток распознавания T-one.")
            return
        }
        stream.acceptWaveform(downsamplePcmTo8k(pcm, count), ASR_SAMPLE_RATE)
        while (recognizer.isReady(stream)) recognizer.decode(stream)
        if (recognizer.isEndpoint(stream)) {
            val text = runCatching { recognizer.getResult(stream).text }.getOrDefault("")
            val captured = utterance.toFloatArray()
            utterance.clear()
            releaseCommandStream()
            if (text.isNotBlank() && rms(captured) >= 0.0035f) {
                handleCommandText(text, captured, audioRecord)
            } else {
                continueListeningForCommand(audioRecord, "Не расслышала. Повтори команду.")
            }
        }
    }

    private fun handleCommandText(text: String, samples: FloatArray, audioRecord: AudioRecord) {
        val normalized = normalize(text)
        val commandText = WAKE_REGEX.replace(normalized, " ").trim()
        if (commandText.isBlank() || commandText == "unk" || commandText.contains(" unk ")) {
            continueListeningForCommand(audioRecord, "Да, слушаю. Скажи команду.")
            return
        }
        // Only compute a speaker embedding when the owner explicitly enrolled a profile.
        // Without a profile, ordinary voice control remains usable; Android permissions and
        // the agent's action-approval gate still protect sensitive operations.
        if (identity.hasOwner()) {
            val embedding = runCatching { createEmbedding(samples) }.getOrNull()
            if (embedding == null) {
                continueListeningForCommand(audioRecord, "Скажи команду чуть длиннее, чтобы я могла проверить голос.")
                return
            }
            val enrolled = identity.load()
            if (enrolled == null) {
                conversationUntilMs = 0L
                armWakeWord()
                onState("Профиль голоса повреждён или недоступен. Повтори регистрацию владельца; команда не выполнена.")
                return
            }
            if (cosine(enrolled, embedding) < OWNER_THRESHOLD) {
                conversationUntilMs = 0L
                armWakeWord()
                onState("Голос не совпал с зарегистрированным владельцем. Команда не выполнена.")
                return
            }
        }
        val conversationalText = normalize(commandText)
        val endConversation = conversationalText in setOf(
            "заверши разговор", "закончи разговор", "хватит разговаривать",
            "закончим разговор", "пока твин", "спасибо пока"
        )
        if (endConversation) {
            conversationUntilMs = 0L
            armWakeWord()
            onState("Разговор завершён. Скажи «Твин», когда понадоблюсь.")
            speakWithMicPaused(audioRecord, "Хорошо. Я снова жду обращение «Твин».")
            return
        }
        val startsConversation = com.twinai.app.hub.VoiceCommandParser.shouldStartConversation(conversationalText)
        conversationUntilMs = if (startsConversation || conversationUntilMs > System.currentTimeMillis()) {
            System.currentTimeMillis() + conversationWindowMs
        } else 0L
        onState(
            if (conversationUntilMs > 0L) "Разговор активен. Можешь говорить без повторного обращения «Твин»."
            else if (identity.hasOwner()) "Голос владельца подтверждён. Выполняю команду."
            else "Команда распознана. Выполняю."
        )
        if (conversationUntilMs == 0L) armWakeWord()
        executeCommandWithMicPaused(audioRecord, commandText)
    }

    private fun continueListeningForCommand(audioRecord: AudioRecord, prompt: String) {
        if (commandRecognizer == null && voskCommandRecognizer == null) {
            armWakeWord()
            onState("Модель распознавания команд недоступна.")
            return
        }
        awaitingCommand = true
        if (conversationUntilMs > System.currentTimeMillis()) {
            if (commandRecognizer != null) {
                commandStream = createCommandStream()
                if (commandStream == null) {
                    conversationUntilMs = 0L
                    armWakeWord()
                    onState("Не удалось продолжить разговор: поток распознавания недоступен.")
                    return
                }
            } else voskCommandRecognizer?.reset()
            onState("Разговор активен. Слушаю продолжение.")
            return
        }
        if (commandRecognizer != null) {
            commandStream = createCommandStream()
            if (commandStream == null) {
                armWakeWord()
                onState("Не удалось создать поток распознавания T-one.")
                return
            }
        } else {
            voskCommandRecognizer?.reset()
        }
        onState("Жду повтор команды владельца.")
        speakWithMicPaused(audioRecord, prompt)
    }

    private fun armWakeWord() {
        awaitingCommand = false
        releaseCommandStream()
        voskRecognizer?.let { recognizer ->
            recognizer.setGrammar(WAKE_GRAMMAR)
            recognizer.reset()
        }
    }

    private fun createCommandStream(): OnlineStream? {
        val recognizer = commandRecognizer ?: return null
        return recognizer.createStream().apply {
            // T-one's streaming model expects 8 kHz and benefits from 300 ms left padding.
            acceptWaveform(FloatArray(ASR_LEFT_PADDING), ASR_SAMPLE_RATE)
        }
    }

    private fun releaseCommandStream() {
        runCatching { commandStream?.release() }
        commandStream = null
    }

    private fun executeCommandWithMicPaused(audioRecord: AudioRecord, command: String) {
        runCatching { audioRecord.stop() }
        try {
            val response = runCatching { onCommand(command) }
                .getOrElse { "Не удалось выполнить команду: ${it.message ?: "ошибка"}" }
            onSpeak(response)
        } finally {
            if (running.get()) runCatching { audioRecord.startRecording() }
        }
        if (conversationUntilMs > 0L) conversationUntilMs = System.currentTimeMillis() + conversationWindowMs
        if (running.get() && conversationUntilMs > System.currentTimeMillis()) {
            awaitingCommand = true
            if (commandRecognizer != null) {
                commandStream = createCommandStream()
                if (commandStream == null) {
                    conversationUntilMs = 0L
                    armWakeWord()
                    onState("Разговор приостановлен: не удалось открыть распознавание.")
                } else onState("Слушаю продолжение разговора. Для завершения скажи «заверши разговор».")
            } else {
                voskCommandRecognizer?.reset()
                onState("Слушаю продолжение разговора. Для завершения скажи «заверши разговор».")
            }
        } else {
            conversationUntilMs = 0L
            armWakeWord()
        }
    }

    private fun speakWithMicPaused(audioRecord: AudioRecord, text: String) {
        runCatching { audioRecord.stop() }
        try { onSpeak(text) }
        finally { if (running.get()) runCatching { audioRecord.startRecording() } }
    }

    private fun performEnrollment(audioRecord: AudioRecord) {
        val model = extractor ?: error("Модель распознавания голоса владельца не готова")
        val samples = ArrayList<FloatArray>(3)
        repeat(3) { index ->
            onState("Запись образца ${index + 1}/3. Говори непрерывно около 4 секунд.")
            val capture = captureSeconds(audioRecord, 4)
            require(rms(capture) > 0.008f) { "В записи ${index + 1} почти нет голоса. Повтори регистрацию." }
            samples += embedding(model, capture)
        }
        val dimension = samples.first().size
        require(samples.all { it.size == dimension }) { "Размер голосовых признаков не совпадает" }
        val mean = FloatArray(dimension) { i -> samples.sumOf { it[i].toDouble() }.toFloat() / samples.size }
        identity.save(normalizeEmbedding(mean))
    }

    private fun createEmbedding(samples: FloatArray): FloatArray? {
        if (samples.size < SAMPLE_RATE * MIN_VERIFY_SECONDS || rms(samples) < 0.006f) return null
        return embedding(extractor ?: return null, samples)
    }

    private fun embedding(engine: com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor, samples: FloatArray): FloatArray {
        val input = engine.createStream()
        return try {
            input.acceptWaveform(samples, SAMPLE_RATE)
            input.inputFinished()
            require(engine.isReady(input)) { "Недостаточно чистой речи для голосовой проверки" }
            normalizeEmbedding(engine.compute(input))
        } finally { input.release() }
    }

    private fun captureSeconds(audioRecord: AudioRecord, seconds: Int): FloatArray {
        val total = SAMPLE_RATE * seconds
        val result = FloatArray(total)
        val buffer = ShortArray(2048)
        var offset = 0
        while (offset < total && running.get()) {
            val count = audioRecord.read(buffer, 0, minOf(buffer.size, total - offset), AudioRecord.READ_BLOCKING)
            if (count > 0) {
                for (i in 0 until count) result[offset + i] = buffer[i] / 32768.0f
                offset += count
            } else if (count == AudioRecord.ERROR_DEAD_OBJECT) error("Микрофон отключён во время регистрации")
        }
        require(offset == total) { "Регистрация голоса была прервана" }
        return result
    }

    private fun downsamplePcmTo8k(pcm: ShortArray, count: Int): FloatArray =
        FloatArray((count + 1) / 2) { index ->
            val i = index * 2
            if (i + 1 < count) (pcm[i] + pcm[i + 1]) / 65536.0f else pcm[i] / 32768.0f
        }

    private fun downsampleTo8k(samples: FloatArray): FloatArray =
        FloatArray((samples.size + 1) / 2) { index ->
            val i = index * 2
            if (i + 1 < samples.size) (samples[i] + samples[i + 1]) * 0.5f else samples[i]
        }

    private fun normalize(text: String): String = text.lowercase()
        .replace('ё', 'е')
        .replace(Regex("[^а-яa-z0-9\\s]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun rms(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        samples.forEach { sum += it * it }
        return sqrt(sum / samples.size).toFloat()
    }

    private fun normalizeEmbedding(values: FloatArray): FloatArray {
        val norm = sqrt(values.sumOf { it.toDouble() * it }.toFloat()).coerceAtLeast(1e-9f)
        return FloatArray(values.size) { values[it] / norm }
    }

    private fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return -1f
        return a.indices.sumOf { a[it].toDouble() * b[it] }.toFloat()
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val ASR_SAMPLE_RATE = 8_000
        private const val ASR_LEFT_PADDING = 2_400
        private const val CHUNK_SAMPLES = 1_600
        private const val MIN_VERIFY_SECONDS = 1.35f
        private const val OWNER_THRESHOLD = 0.62f
        private const val WAKE_GRAMMAR = """["твин", "твинь", "twin", "[unk]"]"""
        private val WAKE_REGEX = Regex("""(?<![а-яa-z0-9])(?:твин(?:и|ь)?|twin)(?![а-яa-z0-9])""")
    }
}
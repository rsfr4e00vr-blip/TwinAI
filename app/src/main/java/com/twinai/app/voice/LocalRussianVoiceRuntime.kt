package com.twinai.app.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.PowerManager
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/** Offline Russian grammar-based wake-word detection, command ASR and enrolled-speaker verification. */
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
    private var awaitingCommand = false

    fun start() {
        if (running.compareAndSet(false, true)) worker.execute { runLoop() }
    }

    fun stop() {
        running.set(false)
        runCatching { recorder?.stop() }
        onState("Локальное голосовое управление остановлено")
    }

    fun requestOwnerEnrollment() {
        enrollmentRequested = true
        if (!running.get()) start()
        onState("Подготовка записи голоса владельца…")
    }

    private fun runLoop() {
        var activeRecorder: AudioRecord? = null
        var wakeLock: PowerManager.WakeLock? = null
        try {
            onState("Устанавливаю локальные голосовые модели…")
            runBlocking {
                installer.ensureAll(onProgress = onState)
                wakeInstaller.ensure(onProgress = onState)
            }
            if (!running.get()) return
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
            val loadedVoskModel = Model(wakeInstaller.modelDir.absolutePath)
            voskModel = loadedVoskModel
            voskRecognizer = Recognizer(loadedVoskModel, SAMPLE_RATE.toFloat(), WAKE_GRAMMAR)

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
            val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TwinAI:VoiceListener").apply {
                setReferenceCounted(false)
                acquire()
            }
            onState(if (identity.hasOwner()) "Локальный детектор «Твин» активен. Скажи «Твин»." else "Локальные модели готовы. Сначала зарегистрируй свой голос.")
            val pcm = ShortArray(CHUNK_SAMPLES)
            val utterance = ArrayList<Float>(SAMPLE_RATE * 8)
            while (running.get()) {
                if (enrollmentRequested) {
                    enrollmentRequested = false
                    performEnrollment(activeRecorder)
                    utterance.clear()
                    awaitingCommand = false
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
                if (utterance.size > SAMPLE_RATE * 12) utterance.subList(0, utterance.size - SAMPLE_RATE * 8).clear()

                val current = voskRecognizer ?: continue
                if (current.acceptWaveForm(pcm, count)) {
                    val text = runCatching { JSONObject(current.result).optString("text") }.getOrDefault("")
                    val captured = utterance.toFloatArray()
                    utterance.clear()
                    current.reset()
                    if (text.isNotBlank() && rms(captured) >= 0.0035f) handleUtterance(text, captured, activeRecorder)
                } else if (!awaitingCommand) {
                    // Switch to full speech as soon as the constrained recognizer hears the wake word.
                    // Replay the buffered prefix so "Твин, открой..." can be spoken as one sentence.
                    val partial = runCatching { JSONObject(current.partialResult).optString("partial") }.getOrDefault("")
                    if (WAKE_REGEX.containsMatchIn(normalize(partial))) {
                        awaitingCommand = true
                        current.setGrammar(FREE_SPEECH_GRAMMAR)
                        current.reset()
                        val prefix = utterance.toFloatArray()
                        val replay = ShortArray(prefix.size) { i ->
                            (prefix[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                        }
                        val replayEnded = replay.isNotEmpty() && current.acceptWaveForm(replay, replay.size)
                        onState("«Твин» распознано. Слушаю команду.")
                        if (replayEnded) {
                            val replayText = runCatching { JSONObject(current.result).optString("text") }.getOrDefault("")
                            val captured = utterance.toFloatArray()
                            utterance.clear()
                            current.reset()
                            if (replayText.isNotBlank()) handleUtterance(replayText, captured, activeRecorder)
                        }
                    }
                }
            }
        } catch (error: Throwable) {
            if (running.get()) onState("Ошибка локального голоса: ${error.message ?: error.javaClass.simpleName}")
        } finally {
            running.set(false)
            runCatching { activeRecorder?.stop() }
            activeRecorder?.release()
            runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
            wakeLock = null
            recorder = null
            runCatching { voskRecognizer?.close() }; voskRecognizer = null
            runCatching { voskModel?.close() }; voskModel = null
            extractor?.release(); extractor = null
        }
    }

    private fun handleUtterance(text: String, samples: FloatArray, audioRecord: AudioRecord) {
        val normalized = normalize(text)
        if (!awaitingCommand) {
            if (!WAKE_REGEX.containsMatchIn(normalized)) return
            if (!identity.hasOwner()) {
                onState("Сначала зарегистрируй голос владельца кнопкой «Записать мой голос».")
                armWakeWord()
                return
            }
            awaitingCommand = true
            listenForCommand()
            onState("Слово «Твин» распознано локально. Жду команду владельца.")
            speakWithMicPaused(audioRecord, "Да, слушаю. Скажи команду.")
            return
        }

        val commandText = WAKE_REGEX.replace(normalized, " ").trim()
        if (commandText.isBlank()) {
            onState("Слово «Твин» распознано. Жду команду.")
            speakWithMicPaused(audioRecord, "Да, слушаю. Скажи команду.")
            return
        }
        if (commandText == "unk" || commandText.contains(" unk ")) {
            onState("Не расслышала команду. Повтори её.")
            speakWithMicPaused(audioRecord, "Не расслышала. Повтори команду.")
            return
        }
        val embedding = runCatching { createEmbedding(samples) }.getOrNull()
        if (embedding == null) {
            onState("Фраза слишком короткая для проверки голоса. Повтори команду целиком.")
            speakWithMicPaused(audioRecord, "Скажи команду чуть длиннее, чтобы я могла проверить голос.")
            return
        }
        val enrolled = identity.load()
        if (enrolled == null || cosine(enrolled, embedding) < OWNER_THRESHOLD) {
            armWakeWord()
            onState("Голос не совпал с зарегистрированным владельцем. Команда не выполнена.")
            return
        }
        armWakeWord()
        onState("Владелец подтверждён. Выполняю команду.")
        executeCommandWithMicPaused(audioRecord, commandText)
    }

    private fun armWakeWord() {
        awaitingCommand = false
        voskRecognizer?.let { recognizer ->
            recognizer.setGrammar(WAKE_GRAMMAR)
            recognizer.reset()
        }
    }

    private fun listenForCommand() {
        voskRecognizer?.let { recognizer ->
            recognizer.setGrammar(FREE_SPEECH_GRAMMAR)
            recognizer.reset()
        }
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
        private const val CHUNK_SAMPLES = 1_600
        private const val MIN_VERIFY_SECONDS = 1.35f
        private const val OWNER_THRESHOLD = 0.62f
        private const val WAKE_GRAMMAR = """["твин", "твинь", "[unk]"]"""
        private const val FREE_SPEECH_GRAMMAR = "[]"
        private val WAKE_REGEX = Regex("""\bтвин(?:и|ь)?\b""")
    }
}
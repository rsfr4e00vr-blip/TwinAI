package com.twinai.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

/** Offline Piper/VITS speech synthesis using the Russian Irina voice. */
class PiperVoiceEngine(context: Context) {
    private val models = SherpaModelInstaller(context.applicationContext)
    @Volatile private var engine: OfflineTts? = null

    @Synchronized
    private fun engine(): OfflineTts {
        val existing = engine
        if (existing != null) return existing
        val dir = models.piperDir
        val model = File(dir, "ru_RU-irina-medium.onnx")
        val tokens = File(dir, "tokens.txt")
        val espeak = File(dir, "espeak-ng-data")
        require(model.isFile && tokens.isFile && File(espeak, "phontab").isFile) {
            "Голос Irina ещё не установлен. Сначала подготовь офлайн-модели."
        }
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = model.absolutePath,
                    tokens = tokens.absolutePath,
                    dataDir = espeak.absolutePath,
                    noiseScale = 0.667f,
                    noiseScaleW = 0.8f,
                    lengthScale = 1.0f
                ),
                numThreads = 2,
                debug = false,
                provider = "cpu"
            )
        )
        return OfflineTts(config = config).also { engine = it }
    }

    @Synchronized
    fun speak(text: String) {
        val clean = text.trim().take(2500)
        if (clean.isEmpty()) return
        val audio = engine().generate(clean, sid = 0, speed = 1.0f)
        if (audio.samples.isEmpty() || audio.sampleRate <= 0) return
        val pcm = ShortArray(audio.samples.size) { index ->
            (audio.samples[index].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        val minBuffer = AudioTrack.getMinBufferSize(
            audio.sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(audio.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuffer)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            track.play()
            var offset = 0
            while (offset < pcm.size) {
                val count = track.write(pcm, offset, minOf(4096, pcm.size - offset), AudioTrack.WRITE_BLOCKING)
                if (count < 0) error("AudioTrack write failed: $count")
                if (count == 0) Thread.sleep(10) else offset += count
            }
            val deadline = System.currentTimeMillis() + (pcm.size * 1000L / audio.sampleRate) + 2500L
            while (track.playbackHeadPosition < pcm.size && System.currentTimeMillis() < deadline) Thread.sleep(20)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    @Synchronized
    fun close() {
        engine?.release()
        engine = null
    }
}
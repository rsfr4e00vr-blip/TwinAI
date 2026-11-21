package com.twinai.app.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Installs pinned offline voice models into app-private storage. */
class SherpaModelInstaller(context: Context) {
    private val root = File(context.applicationContext.filesDir, "voice-models")
    val piperDir get() = File(root, PIPER_DIR)
    val speakerFile get() = File(root, SPEAKER_FILE)
    val asrDir get() = File(root, ASR_DIR)

    suspend fun ensureAll(onProgress: (String) -> Unit = {}) = withContext(Dispatchers.IO) {
        root.mkdirs()
        ensureArchive(PIPER_URL, PIPER_ARCHIVE, piperDir, "ru_RU-irina-medium.onnx", 1_000_000L, PIPER_MD5, onProgress)
        ensureArchive(ESPEAK_URL, ESPEAK_ARCHIVE, File(piperDir, "espeak-ng-data"), "phontab", 1L, null, onProgress)
        runCatching {
            if (!isCommandAsrReady()) asrDir.deleteRecursively()
            ensureArchive(ASR_URL, ASR_ARCHIVE, asrDir, "model.onnx", 130_000_000L, null, onProgress)
            require(File(asrDir, "tokens.txt").isFile) { "В архиве T-one отсутствует tokens.txt" }
        }.onFailure {
            onProgress("T-one недоступна; использую резервное распознавание Vosk: ${it.message}")
        }
        if (!speakerFile.isFile || speakerFile.length() != SPEAKER_SIZE || sha256(speakerFile) != SPEAKER_SHA256) {
            onProgress("Загружаю модель распознавания владельца…")
            speakerFile.delete()
            download(SPEAKER_URL, speakerFile)
            require(speakerFile.length() == SPEAKER_SIZE && sha256(speakerFile) == SPEAKER_SHA256) {
                "Контрольная сумма модели распознавания владельца не совпала"
            }
        }
        require(File(piperDir, "tokens.txt").isFile) { "В архиве Irina отсутствует tokens.txt" }
        require(File(piperDir, "espeak-ng-data/phontab").isFile) { "Не установлены данные фонемизации eSpeak-NG" }
        require(md5(File(piperDir, "ru_RU-irina-medium.onnx")) == PIPER_MD5) { "Контрольная сумма голоса Irina не совпала" }
        onProgress("Офлайн-голосовые модели готовы")
    }

    fun isReady(): Boolean =
        File(piperDir, "ru_RU-irina-medium.onnx").isFile &&
        File(piperDir, "tokens.txt").isFile &&
        File(piperDir, "espeak-ng-data/phontab").isFile &&
        speakerFile.isFile

    fun isCommandAsrReady(): Boolean =
        File(asrDir, "model.onnx").isFile && File(asrDir, "model.onnx").length() >= 130_000_000L &&
            File(asrDir, "tokens.txt").isFile

    private fun ensureArchive(
        url: String,
        archiveName: String,
        destination: File,
        requiredName: String,
        minimumBytes: Long,
        expectedMd5: String?,
        onProgress: (String) -> Unit
    ) {
        val installed = File(destination, requiredName)
        if (installed.isFile && installed.length() >= minimumBytes &&
            (expectedMd5 == null || md5(installed) == expectedMd5)) return
        onProgress("Загружаю ${destination.name} (первичная установка)…")
        val archive = File(root, "$archiveName.part")
        download(url, archive)
        val staging = File(root, "${destination.name}.staging")
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            extractTarBz2(archive, staging)
            val extractedRoot = File(staging, destination.name)
            val extractedRequired = File(extractedRoot, requiredName)
            require(extractedRoot.isDirectory && extractedRequired.isFile && extractedRequired.length() >= minimumBytes) {
                "Архив ${destination.name} не содержит ожидаемый файл или он слишком мал"
            }
            require(expectedMd5 == null || md5(extractedRequired) == expectedMd5) {
                "Контрольная сумма ${destination.name} не совпала"
            }
            destination.deleteRecursively()
            if (!extractedRoot.renameTo(destination)) copyDirectory(extractedRoot, destination)
        } finally {
            archive.delete()
            staging.deleteRecursively()
        }
    }

    private fun download(url: String, destination: File) {
        destination.parentFile?.mkdirs()
        val temporary = if (destination.name.endsWith(".part")) destination else File(destination.parentFile, destination.name + ".part")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 180_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "TwinAI-Android/0.7")
        }
        try {
            connection.connect()
            require(connection.responseCode in 200..299) { "HTTP ${connection.responseCode} при загрузке модели" }
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(temporary).use { output -> input.copyTo(output, 128 * 1024) }
            }
            if (temporary != destination && !temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun extractTarBz2(archive: File, outputDir: File) {
        FileInputStream(archive).use { fileInput ->
            BZip2CompressorInputStream(BufferedInputStream(fileInput), true).use { bz ->
                TarArchiveInputStream(bz).use { tar ->
                    while (true) {
                        val entry = tar.nextTarEntry ?: break
                        val output = File(outputDir, entry.name).canonicalFile
                        require(output.path.startsWith(outputDir.canonicalPath + File.separator) || output == outputDir) {
                            "Недопустимый путь в архиве модели"
                        }
                        if (entry.isDirectory) output.mkdirs()
                        else if (entry.isFile) {
                            output.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(output)).use { tar.copyTo(it, 64 * 1024) }
                        }
                    }
                }
            }
        }
    }

    private fun md5(file: File) = digest(file, "MD5")
    private fun sha256(file: File) = digest(file, "SHA-256")
    private fun digest(file: File, algorithm: String): String {
        val digest = java.security.MessageDigest.getInstance(algorithm)
        file.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyDirectory(source: File, destination: File) {
        source.walkTopDown().forEach { file ->
            val target = File(destination, file.relativeTo(source).path)
            if (file.isDirectory) target.mkdirs() else {
                target.parentFile?.mkdirs()
                file.copyTo(target, overwrite = true)
            }
        }
    }

    companion object {
        const val PIPER_DIR = "vits-piper-ru_RU-irina-medium"
        const val SPEAKER_FILE = "3dspeaker_speech_eres2net_sv_en_voxceleb_16k.onnx"
        const val ASR_DIR = "sherpa-onnx-streaming-t-one-russian-2025-09-08"
        private const val PIPER_ARCHIVE = "irina-piper.tar.bz2"
        private const val ESPEAK_ARCHIVE = "espeak-ng-data.tar.bz2"
        private const val PIPER_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-ru_RU-irina-medium.tar.bz2"
        private const val ESPEAK_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/espeak-ng-data.tar.bz2"
        private const val ASR_ARCHIVE = "russian-t-one-asr.tar.bz2"
        private const val ASR_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-t-one-russian-2025-09-08.tar.bz2"
        private const val SPEAKER_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speaker-recongition-models/3dspeaker_speech_eres2net_sv_en_voxceleb_16k.onnx"
        private const val SPEAKER_SIZE = 26_485_263L
        private const val SPEAKER_SHA256 = "c59158379255ad66e161679cca6af8d52d51e389e3224ab7d7a7baae295c2db5"
        private const val PIPER_MD5 = "21fbe77fdc68bdc35d7adb6bf4f52199"
    }
}
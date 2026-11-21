package com.twinai.app.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Installs the official small Russian Vosk model for grammar-constrained offline wake detection. */
class VoskModelInstaller(context: Context) {
    private val root = File(context.applicationContext.filesDir, "voice-models")
    val modelDir = File(root, MODEL_DIR)

    suspend fun ensure(onProgress: (String) -> Unit = {}) = withContext(Dispatchers.IO) {
        if (isReady()) return@withContext
        root.mkdirs()
        onProgress("Загружаю русскую локальную модель детектора «Твин» (около 45 МБ)…")
        val archive = File(root, "vosk-ru-small.zip.part")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 180_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "TwinAI-Android/0.7")
        }
        try {
            connection.connect()
            require(connection.responseCode in 200..299) { "HTTP ${connection.responseCode} при загрузке русской модели Vosk" }
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(archive).use { output -> input.copyTo(output, 128 * 1024) }
            }
        } finally {
            connection.disconnect()
        }
        try {
            require(archive.length() in 30_000_000L..80_000_000L) { "Размер архива русской модели Vosk некорректен" }
            require(sha256(archive) == MODEL_SHA256) { "Контрольная сумма русской модели Vosk не совпала" }
            val staging = File(root, "$MODEL_DIR.staging")
            staging.deleteRecursively()
            staging.mkdirs()
            try {
                ZipInputStream(BufferedInputStream(archive.inputStream())).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val output = File(staging, entry.name).canonicalFile
                        require(output.path.startsWith(staging.canonicalPath + File.separator) || output == staging) {
                            "Недопустимый путь в архиве модели Vosk"
                        }
                        if (entry.isDirectory) output.mkdirs()
                        else {
                            output.parentFile?.mkdirs()
                            BufferedOutputStream(FileOutputStream(output)).use { zip.copyTo(it, 64 * 1024) }
                        }
                        zip.closeEntry()
                    }
                }
                val extracted = File(staging, MODEL_DIR)
                require(validModel(extracted)) { "Архив Vosk не содержит все файлы русской модели" }
                modelDir.deleteRecursively()
                if (!extracted.renameTo(modelDir)) copyDirectory(extracted, modelDir)
            } finally {
                staging.deleteRecursively()
            }
        } finally {
            archive.delete()
        }
        require(isReady()) { "Русская модель Vosk не прошла проверку после установки" }
        onProgress("Локальный детектор «Твин» готов")
    }

    fun isReady(): Boolean = validModel(modelDir)

    private fun validModel(dir: File): Boolean =
        File(dir, "am/final.mdl").isFile &&
        File(dir, "conf/model.conf").isFile &&
        // Russian small-0.22 is a dynamic-grammar model: it ships HCLr.fst + Gr.fst, not HCLG.fst.
        File(dir, "graph/HCLr.fst").isFile &&
        File(dir, "graph/Gr.fst").isFile &&
        File(dir, "graph/phones/word_boundary.int").isFile &&
        File(dir, "ivector/final.ie").isFile

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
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
        const val MODEL_DIR = "vosk-model-small-ru-0.22"
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip"
        private const val MODEL_SHA256 = "961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4"
    }
}
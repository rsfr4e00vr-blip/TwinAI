package com.twinai.app.core.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object ModelDownloader {
    const val FILE_NAME = "qwen2.5-0.5b-instruct-q4_k_m.gguf"
    const val MODEL_URL = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"
    data class DownloadCheck(val complete: Boolean, val message: String)
    private fun directory(context: Context): File {
        val root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        return File(root, "TwinAI/models").apply { mkdirs() }
    }
    fun modelFile(context: Context, id: String): File =
        File(directory(context), requireNotNull(ModelCatalog.find(id)) { "Неизвестная модель: $id" }.fileName)
    fun modelFile(context: Context): File = modelFile(context, ModelCatalog.DEFAULT_ID)
    fun isDownloaded(context: Context, id: String): Boolean =
        validGguf(modelFile(context, id), requireNotNull(ModelCatalog.find(id)).minimumDownloadBytes)
    fun isDownloaded(context: Context): Boolean = isDownloaded(context, ModelCatalog.DEFAULT_ID)

    fun enqueue(context: Context, id: String): Long {
        val spec = requireNotNull(ModelCatalog.find(id)) { "Неизвестная модель: $id" }
        val dir = directory(context)
        val required = (spec.approximateBytes * 1.15).toLong() + 200_000_000L
        require(StatFs(dir.absolutePath).availableBytes >= required) {
            "Недостаточно свободного места. Требуется около ${required / 1_000_000_000.0} ГБ."
        }
        val stagingName = spec.fileName + ".download"
        File(dir, stagingName).delete()
        val request = DownloadManager.Request(Uri.parse(spec.downloadUrl))
            .setTitle("TwinAI · ${spec.displayName}")
            .setDescription("Загрузка GGUF-модели. Дождитесь уведомления Android.")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(false).setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "TwinAI/models/$stagingName")
        val downloadId = (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
        context.getSharedPreferences("twinai_model_downloads", Context.MODE_PRIVATE)
            .edit().putLong("pending_$id", downloadId).apply()
        return downloadId
    }
    fun enqueue(context: Context): Long = enqueue(context, ModelCatalog.DEFAULT_ID)

    fun refreshDownload(context: Context, id: String): DownloadCheck {
        val prefs = context.getSharedPreferences("twinai_model_downloads", Context.MODE_PRIVATE)
        val downloadId = prefs.getLong("pending_$id", 0L)
        if (downloadId == 0L) return if (isDownloaded(context, id))
            DownloadCheck(true, "Модель уже установлена.") else DownloadCheck(false, "Загрузка не найдена.")
        val cursor = (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager)
            .query(DownloadManager.Query().setFilterById(downloadId))
        var status = -1; var reason = 0
        cursor?.use { if (it.moveToFirst()) {
            status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
        } }
        val spec = requireNotNull(ModelCatalog.find(id))
        val staging = File(directory(context), spec.fileName + ".download")
        when (status) {
            DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED ->
                return DownloadCheck(false, "Загрузка ещё идёт. Дождись уведомления Android.")
            DownloadManager.STATUS_FAILED -> {
                staging.delete(); prefs.edit().remove("pending_$id").apply()
                return DownloadCheck(false, "Android не смог скачать файл (код $reason).")
            }
            DownloadManager.STATUS_SUCCESSFUL -> {
                if (!validGguf(staging, spec.minimumDownloadBytes)) {
                    staging.delete(); prefs.edit().remove("pending_$id").apply()
                    return DownloadCheck(false, "Файл не прошёл проверку размера и сигнатуры GGUF.")
                }
                if (!replaceSafely(staging, modelFile(context, id)))
                    return DownloadCheck(false, "Не удалось безопасно заменить файл; предыдущая модель сохранена.")
                prefs.edit().remove("pending_$id").apply()
                return DownloadCheck(true, "Модель скачана и прошла первичную проверку GGUF.")
            }
        }
        return DownloadCheck(false, "Статус загрузки пока недоступен.")
    }

    fun importModel(context: Context, id: String, uri: Uri): File {
        val spec = requireNotNull(ModelCatalog.find(id)) { "Неизвестная модель: $id" }
        val target = modelFile(context, id)
        val staging = File(target.parentFile, target.name + ".importing")
        staging.delete()
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                BufferedInputStream(input).use { src ->
                    BufferedOutputStream(FileOutputStream(staging)).use { dst -> src.copyTo(dst, 128 * 1024) }
                }
            }
            require(validGguf(staging, spec.minimumDownloadBytes)) {
                "Файл не прошёл проверку GGUF или меньше минимального размера выбранной модели."
            }
            check(replaceSafely(staging, target)) { "Не удалось безопасно заменить модель." }
            return target
        } catch (e: Exception) { staging.delete(); throw e }
    }

    private fun replaceSafely(staging: File, target: File): Boolean {
        val backup = File(target.parentFile, target.name + ".previous")
        if (backup.exists() && !backup.delete()) return false
        if (target.exists() && !target.renameTo(backup)) return false
        if (!staging.renameTo(target)) {
            if (backup.exists()) backup.renameTo(target)
            return false
        }
        backup.delete()
        return true
    }
    private fun validGguf(file: File, minBytes: Long): Boolean {
        if (!file.isFile || file.length() < minBytes) return false
        return runCatching { FileInputStream(file).use { input ->
            val b = ByteArray(4)
            input.read(b) == 4 && b[0] == 0x47.toByte() && b[1] == 0x47.toByte() &&
                b[2] == 0x55.toByte() && b[3] == 0x46.toByte()
        } }.getOrDefault(false)
    }
}

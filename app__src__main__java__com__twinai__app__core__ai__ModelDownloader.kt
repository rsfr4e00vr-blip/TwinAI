package com.twinai.app.core.ai

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import java.io.File

/** Official Qwen GGUF download to app-private external storage on the Warehouse phone. */
object ModelDownloader {
    const val FILE_NAME = "qwen2.5-0.5b-instruct-q4_k_m.gguf"
    const val MODEL_URL = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"

    fun modelFile(context: Context): File = File(
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "TwinAI/models"), FILE_NAME
    )

    fun isDownloaded(context: Context): Boolean = modelFile(context).let { it.isFile && it.length() > 50_000_000L }

    fun enqueue(context: Context): Long {
        val destination = modelFile(context)
        destination.parentFile?.mkdirs()
        if (destination.exists() && destination.length() < 50_000_000L) destination.delete()
        val request = DownloadManager.Request(Uri.parse(MODEL_URL))
            .setTitle("TwinAI · Qwen 0.5B")
            .setDescription("Загрузка локальной модели (~491 МБ)")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "TwinAI/models/$FILE_NAME")
        return (context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
    }
}

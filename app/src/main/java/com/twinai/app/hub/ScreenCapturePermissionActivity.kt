package com.twinai.app.hub

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Must be opened by an explicit owner tap on the TwinAI notification.
 * Android displays its own MediaProjection consent UI for every recording session.
 */
class ScreenCapturePermissionActivity : ComponentActivity() {
    private val audioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) requestScreenCapture()
        else {
            Toast.makeText(this, "Для записи звука разреши TwinAI доступ к микрофону.", Toast.LENGTH_LONG).show()
            cancelPendingRecording()
            finish()
        }
    }

    private val captureRequest = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            val startRecording = Intent(this, HubVoiceService::class.java)
                .setAction(HubVoiceService.ACTION_SCREEN_RECORDING_START)
                .putExtra(ScreenRecordingService.EXTRA_RESULT_CODE, result.resultCode)
                .putExtra(ScreenRecordingService.EXTRA_RESULT_DATA, data)
            startService(startRecording)
            Toast.makeText(this, "TwinAI подготавливает запись экрана…", Toast.LENGTH_SHORT).show()
            // Keep this Activity visible while the foreground voice service releases AudioRecord
            // and starts the MediaProjection foreground service. This avoids a background-start race.
            window.decorView.postDelayed({
                if (!isFinishing) finish()
            }, 4_000L)
        } else {
            Toast.makeText(this, "TwinAI: разрешение на запись экрана не предоставлено.", Toast.LENGTH_LONG).show()
            cancelPendingRecording()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            requestScreenCapture()
        }
    }

    private fun cancelPendingRecording() {
        startService(
            Intent(this, HubVoiceService::class.java)
                .setAction(HubVoiceService.ACTION_SCREEN_RECORDING_CANCEL)
        )
    }

    private fun requestScreenCapture() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        captureRequest.launch(manager.createScreenCaptureIntent())
    }
}

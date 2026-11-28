package com.twinai.app.hub

import android.content.Intent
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
        } else {
            Toast.makeText(this, "TwinAI: разрешение на запись экрана не предоставлено.", Toast.LENGTH_LONG).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Сначала разреши TwinAI доступ к микрофону.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        captureRequest.launch(manager.createScreenCaptureIntent())
    }
}

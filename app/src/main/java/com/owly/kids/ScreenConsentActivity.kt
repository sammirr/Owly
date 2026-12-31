package com.owly.kids

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Asks the child (once) for screen-capture consent, then hands the token to
 * ScreenCaptureService. This consent dialog is mandated by Android and cannot
 * be bypassed.
 */
class ScreenConsentActivity : ComponentActivity() {

    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == RESULT_OK && data != null) {
            ScreenCaptureService.start(this, res.resultCode, data)
            Toast.makeText(this, "Canlı ekran aktivdir", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Ekran icazəsi verilmədi", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Mark the consent as on-screen so BlockerService's fallback loop doesn't
        // relaunch this dialog on top of the one the user is interacting with.
        getSharedPreferences("owly", Context.MODE_PRIVATE)
            .edit().putLong("consent_shown_at", System.currentTimeMillis()).apply()
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            launcher.launch(mpm.createScreenCaptureIntent())
        } catch (e: Exception) {
            Toast.makeText(this, "Bu cihazda ekran çəkilişi dəstəklənmir", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onDestroy() {
        getSharedPreferences("owly", Context.MODE_PRIVATE)
            .edit().putLong("consent_shown_at", 0L).apply()
        super.onDestroy()
    }
}

package com.owly.kids

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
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
        val prefs = getSharedPreferences("owly", Context.MODE_PRIVATE)
        if (res.resultCode == RESULT_OK && data != null) {
            // Set mp_active immediately (optimistically) so OwlySyncService's loop can't
            // relaunch a new consent dialog during the brief window between this activity
            // finishing and ScreenCaptureService actually starting the projection — that
            // race made the dialog keep reappearing after the user pressed Start. If the
            // projection then fails, ScreenCaptureService.onDestroy clears mp_active so the
            // loop re-prompts correctly.
            prefs.edit().putBoolean("consent_denied", false).putBoolean("mp_active", true).apply()
            ScreenCaptureService.start(this, res.resultCode, data)
            Toast.makeText(this, s("Canlı ekran aktivdir", "Live screen is active"), Toast.LENGTH_SHORT).show()
        } else {
            // Child cancelled — flag it and clear the "dialog on screen" marker at
            // once so the re-pop loop brings the consent straight back (~0.2s). The
            // child can't use the phone until they press "İndi başlayın".
            prefs.edit().putBoolean("consent_denied", true).putLong("consent_shown_at", 0L).apply()
        }
        finish()
    }

    // No enter/exit animation: the activity is invisible and must not flash any
    // window transition (it runs in its own :owlyConsent task so it never pulls the
    // main Owly UI forward). @Suppress because overridePendingTransition is the only
    // API that covers pre-34 devices, which are the OEMs that show the jump.
    @Suppress("DEPRECATION")
    private fun noAnim() { overridePendingTransition(0, 0) }

    override fun finish() {
        super.finish()
        noAnim()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noAnim()
        // Mark the consent as on-screen so BlockerService's fallback loop doesn't
        // relaunch this dialog on top of the one the user is interacting with.
        getSharedPreferences("owly", Context.MODE_PRIVATE)
            .edit().putLong("consent_shown_at", System.currentTimeMillis()).apply()
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            // On Android 14+ force "entire screen" only — hides the "single app"
            // chooser so the dialog goes straight to full-screen consent.
            val intent = if (Build.VERSION.SDK_INT >= 34)
                mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else mpm.createScreenCaptureIntent()
            launcher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(this, s("Bu cihazda ekran çəkilişi dəstəklənmir", "Screen capture isn't supported on this device"), Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onDestroy() {
        getSharedPreferences("owly", Context.MODE_PRIVATE)
            .edit().putLong("consent_shown_at", 0L).apply()
        super.onDestroy()
    }
}

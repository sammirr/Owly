package com.owly.kids

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restarts the sync service after the phone reboots, so monitoring keeps
 * running without the parent having to reopen the app.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            // LOCKED_BOOT_COMPLETED is intentionally not handled: the receiver/service
            // are not directBootAware, so it would never fire before user unlock.
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON" ->
                OwlySyncService.start(context, fromBackground = true)
        }
    }
}

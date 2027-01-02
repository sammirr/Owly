package com.owly.parent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restart the call-alert service after the phone reboots. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val a = intent?.action ?: return
        if (a == Intent.ACTION_BOOT_COMPLETED || a == "android.intent.action.QUICKBOOT_POWERON") {
            AlertService.start(context)
        }
    }
}

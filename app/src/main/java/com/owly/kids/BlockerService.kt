package com.owly.kids

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Enforces app blocking: when a blocked app comes to the foreground, Owly C
 * sends the device to the home screen. The blocked package list is written to
 * SharedPreferences by SyncWorker (fetched from the server).
 */
class BlockerService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (blockedSet().contains(pkg)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            Toast.makeText(this, "Bu tətbiq valideyn tərəfindən bloklanıb", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onInterrupt() {}

    private fun blockedSet(): Set<String> {
        val prefs = getSharedPreferences("owly", Context.MODE_PRIVATE)
        return prefs.getStringSet("blocked", emptySet()) ?: emptySet()
    }
}

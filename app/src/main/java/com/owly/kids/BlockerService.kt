package com.owly.kids

import android.accessibilityservice.AccessibilityService
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Enforces app blocking: when a blocked app comes to the foreground, Owly C
 * sends the device to the home screen.
 *
 * The blocked list is kept fresh two ways so blocking keeps working even if the
 * foreground service is killed by the OEM:
 *  - the foreground service / WorkManager write it to SharedPreferences, and
 *  - this service runs its own lightweight refresh loop (every ~15s) while the
 *    accessibility service is connected.
 */
class BlockerService : AccessibilityService() {

    @Volatile private var running = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (running) return   // onServiceConnected can fire more than once; don't leak threads
        running = true
        thread(name = "owly-block-refresh") {
            while (running) {
                try {
                    val set = ChildApi.fetchBlocked(this)
                    // Only persist on a successful fetch (non-null); keep the
                    // previous list on error so blocking never clears on a blip.
                    if (set != null) {
                        getSharedPreferences("owly", Context.MODE_PRIVATE)
                            .edit().putStringSet("blocked", set).apply()
                    }
                } catch (e: Exception) { /* keep previous list */ }
                try { Thread.sleep(15000) } catch (e: InterruptedException) { break }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        // --- Uninstall / device-admin protection ---
        // While Owly is an active device admin, block any screen that is trying to
        // uninstall it or deactivate its admin, so the child can't remove it.
        if (adminActive() && pkg in GUARD_PKGS) {
            if (guardAgainstRemoval(pkg)) return
        }

        // --- App blocking ---
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // Ignore the launcher and system UI so we don't fight with Home itself.
        if (pkg.contains("launcher") || pkg == "com.android.systemui") return
        if (blockedSet().contains(pkg)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            Toast.makeText(this, "Bu tətbiq valideyn tərəfindən bloklanıb", Toast.LENGTH_SHORT).show()
        }
    }

    private fun adminActive(): Boolean = try {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        dpm.isAdminActive(OwlyAdminReceiver.component(this))
    } catch (e: Exception) { false }

    /**
     * If the current window is the package-installer uninstall dialog for Owly,
     * or a Settings screen deactivating Owly's device admin, bounce out of it.
     * Returns true if it intervened. The App-info page itself is NOT blocked
     * (the parent needs it to grant permissions) — only the uninstall confirm
     * dialog and the admin-deactivation screen are.
     */
    private fun guardAgainstRemoval(pkg: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val text = collectText(root).lowercase()
        if (!text.contains("owly")) return false

        // IMPORTANT: a self-UPDATE also runs in the package installer and shows
        // "Owly C", so never bounce when the screen is about installing/updating.
        if (INSTALL_WORDS.any { text.contains(it) } && UNINSTALL_WORDS.none { text.contains(it) }) return false

        val installerRemoval = pkg.contains("packageinstaller") && UNINSTALL_WORDS.any { text.contains(it) }
        val adminRemoval = DEACTIVATE_WORDS.any { text.contains(it) }
        if (installerRemoval || adminRemoval) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            performGlobalAction(GLOBAL_ACTION_HOME)
            Toast.makeText(this, "Owly C valideyn qoruması altındadır — silinə bilməz", Toast.LENGTH_SHORT).show()
            return true
        }
        return false
    }

    /** Collects visible text + content descriptions from a node tree (bounded). */
    private fun collectText(node: AccessibilityNodeInfo?, depth: Int = 0, budget: IntArray = intArrayOf(400)): String {
        if (node == null || depth > 25 || budget[0] <= 0) return ""
        budget[0]--
        val sb = StringBuilder()
        node.text?.let { sb.append(it).append(' ') }
        node.contentDescription?.let { sb.append(it).append(' ') }
        for (i in 0 until node.childCount) {
            sb.append(collectText(node.getChild(i), depth + 1, budget))
        }
        return sb.toString()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    private fun blockedSet(): Set<String> {
        val prefs = getSharedPreferences("owly", Context.MODE_PRIVATE)
        return prefs.getStringSet("blocked", emptySet()) ?: emptySet()
    }

    companion object {
        // Screens that can remove the app or its admin rights.
        private val GUARD_PKGS = setOf(
            "com.android.settings",
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.miui.securitycenter",
            "com.lbe.security.miui"
        )
        // Words that mark an UNINSTALL action (not an install/update).
        private val UNINSTALL_WORDS = listOf("uninstall", "sil", "qaldır", "remove", "delete")
        // Words that mark an admin-DEACTIVATION action (not the App-info page).
        private val DEACTIVATE_WORDS = listOf("deactivate", "deaktiv", "deaktivləşdir", "ləğv et")
        // Words that mark an install/update screen — never bounce these.
        private val INSTALL_WORDS = listOf("install", "update", "yenilə", "güncəl", "quraşdır", "replace")
    }
}

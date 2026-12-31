package com.owly.kids

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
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
    private val handler = Handler(Looper.getMainLooper())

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
                try { ChildApi.fetchConfig(this) } catch (e: Exception) { /* keep previous PIN */ }
                try { Thread.sleep(15000) } catch (e: InterruptedException) { break }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        // --- PIN protection ---
        // When the parent has set a PIN, any attempt to uninstall Owly, stop it,
        // deactivate its admin, or toggle its accessibility/notifications is
        // intercepted and a parent PIN is required.
        if (protectOn() && pkg in GUARD_PKGS) {
            if (guardProtected(pkg)) return
            // Settings pages load their list asynchronously; the first scan can
            // miss "owly". Re-scan shortly so the notifications / app-info list
            // is caught even if it appears a moment later.
            if (!inGrace()) {
                handler.postDelayed({ if (protectOn() && !inGrace()) guardProtected(pkg) }, 450)
                handler.postDelayed({ if (protectOn() && !inGrace()) guardProtected(pkg) }, 1000)
            }
        }

        // Long-pressing the Owly notification opens a system popup to turn it
        // off — guard that too.
        if (protectOn() && !inGrace() && pkg == "com.android.systemui") {
            val root = rootInActiveWindow
            if (root != null) {
                val t = collectText(root).lowercase()
                if (t.contains("owly") && NOTIF_OFF_WORDS.any { t.contains(it) }) {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    requestPin()
                    return
                }
            }
        }

        // --- App blocking ---
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // Ignore the launcher and system UI so we don't fight with Home itself.
        if (pkg.contains("launcher") || pkg == "com.android.systemui") return
        if (blockedSet().contains(pkg)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            Toast.makeText(this, "Bu tətbiq Owly tərəfindən bloklanıb", Toast.LENGTH_SHORT).show()
        }
    }

    private fun prefs() = getSharedPreferences("owly", Context.MODE_PRIVATE)

    private fun protectOn(): Boolean {
        val p = prefs()
        return p.getBoolean("protect_on", false) && !p.getString("protect_pin", "").isNullOrEmpty()
    }

    private fun inGrace(): Boolean = prefs().getLong("protect_grace_until", 0L) > System.currentTimeMillis()

    /**
     * If the current window tries to remove or disable Owly (uninstall, force-stop,
     * deactivate admin, or turn off its accessibility), bounce out and ask for the
     * parent PIN. The App-info page's permission toggles are also gated once a PIN
     * is set (the parent enters the PIN to make changes; the child can't).
     * Install/update screens are never bounced.
     */
    private fun guardProtected(pkg: String): Boolean {
        if (inGrace()) return false
        val root = rootInActiveWindow ?: return false
        val text = collectText(root).lowercase()
        if (!text.contains("owly")) return false

        // A self-UPDATE also runs in the package installer and shows "Owly C";
        // never bounce an install/update screen.
        if (INSTALL_WORDS.any { text.contains(it) } && UNINSTALL_WORDS.none { text.contains(it) }) return false

        // Any other Settings/installer screen that mentions Owly is a tampering
        // gateway — app info, notifications, uninstall, force-stop, device admin,
        // accessibility, or the apps list. Bounce it and demand the parent PIN.
        performGlobalAction(GLOBAL_ACTION_BACK)
        performGlobalAction(GLOBAL_ACTION_HOME)
        requestPin()
        return true
    }

    /** Launches the PIN lock (debounced so it isn't opened repeatedly). */
    private fun requestPin() {
        val now = System.currentTimeMillis()
        val last = prefs().getLong("pin_prompt_at", 0L)
        if (now - last < 1500) return
        prefs().edit().putLong("pin_prompt_at", now).apply()
        try {
            startActivity(Intent(this, PinLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (e: Exception) {}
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
        // Words that mark an admin-DEACTIVATION action.
        private val DEACTIVATE_WORDS = listOf("deactivate", "deaktiv", "deaktivləşdir", "ləğv et")
        // Force-stop a running app.
        private val FORCESTOP_WORDS = listOf("force stop", "force-stop", "məcburi dayandır", "dayandır", "stop")
        // Accessibility toggle screen (so the child can't turn the guard off).
        private val ACCESS_WORDS = listOf("accessibility", "əlçatım", "əlçatan")
        // Words that mark an install/update screen — never bounce these.
        private val INSTALL_WORDS = listOf("install", "update", "yenilə", "güncəl", "quraşdır", "replace")
        // Notification long-press popup controls (systemui) that disable Owly.
        private val NOTIF_OFF_WORDS = listOf("turn off", "söndür", "block", "blokla", "deliver silently", "sakitcə", "notification", "bildiriş")
    }
}

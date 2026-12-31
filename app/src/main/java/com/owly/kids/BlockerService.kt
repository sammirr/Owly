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
    @Volatile private var lastGuardPkg = ""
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
        // The child may use the Settings app freely. Only screens that show
        // anything belonging to Owly (its notifications toggle, app-info,
        // uninstall, accessibility entry, device admin, or its row in any list)
        // are bounced and ask for the parent PIN. Self-install/update is exempt.
        if (protectOn() && !inGrace() && pkg in GUARD_PKGS) {
            lastGuardPkg = pkg
            // Fastest path: the child TAPS an Owly row/toggle. Catch the click
            // itself and bounce in the same instant, before Owly's page opens.
            if (type == AccessibilityEvent.TYPE_VIEW_CLICKED && clickHitsOwly(event.source)) {
                bounceToPin(); return
            }
            if (scanAndGuard(pkg)) return
            // Settings lists load asynchronously and the child may scroll Owly
            // into view later, so re-scan for a few seconds after the page opens
            // (and content-changed events below re-scan while scrolling).
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) armRescans(pkg)
        } else if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg !in GUARD_PKGS) {
            lastGuardPkg = ""   // left the Settings/installer app — stop re-scanning
        }

        // NOTE: the notification shade (com.android.systemui) is intentionally NOT
        // guarded — the user must be able to pull it down and read messages. The
        // real tampering routes (uninstall, app-info, notification SETTINGS) all go
        // through the Settings app, which is guarded above.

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
     * While protected (and outside the grace window), bounce the Settings app and
     * security center entirely so the child can't reach app info, notifications,
     * uninstall, accessibility or device admin. The package installer is a special
     * case: a self-update must still be allowed, so only an uninstall of Owly is
     * blocked there.
     */
    private fun scanAndGuard(pkg: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val text = collectText(root).lowercase()
        val owly = countOf(text, "owly")
        if (owly == 0) return false

        // Package installer: bounce an uninstall of Owly, allow self-update.
        if (pkg.contains("packageinstaller")) {
            if (INSTALL_WORDS.any { text.contains(it) } && UNINSTALL_WORDS.none { text.contains(it) }) return false
            bounceToPin(); return true
        }

        // In Settings, a list that merely shows "Owly C" as one row (Apps list,
        // recent apps, the notifications list) must NOT bounce — the child can
        // browse freely. Only Owly's OWN detail screen is bounced: the app-info /
        // notification / accessibility / device-admin page, recognised by a
        // tamper action (uninstall, force-stop, deactivate, accessibility toggle)
        // or by the app name repeating (title + buttons/toggles) on that page.
        val tamper = (UNINSTALL_WORDS + FORCESTOP_WORDS + DEACTIVATE_WORDS + ACCESS_WORDS)
            .any { text.contains(it) }
        if (tamper || owly >= 2) { bounceToPin(); return true }
        return false
    }

    private fun countOf(haystack: String, needle: String): Int {
        var i = 0; var n = 0
        while (true) {
            val j = haystack.indexOf(needle, i)
            if (j < 0) break
            n++; i = j + needle.length
        }
        return n
    }

    /**
     * True if a just-clicked node belongs to Owly: check the node's own subtree
     * and walk up to 4 ancestors (so tapping the Owly row, its label, or its
     * on/off toggle all count). Bounded so it stays cheap.
     */
    private fun clickHitsOwly(source: AccessibilityNodeInfo?): Boolean {
        var n = source
        var up = 0
        while (n != null && up < 4) {
            if (collectText(n, budget = intArrayOf(120)).lowercase().contains("owly")) return true
            n = n.parent
            up++
        }
        return false
    }

    /** Re-scan the just-opened guard page a few times (async lists / late load). */
    private fun armRescans(pkg: String) {
        for (d in longArrayOf(150L, 350L, 600L, 900L, 1300L, 1800L, 2400L)) {
            handler.postDelayed({
                if (protectOn() && !inGrace() && lastGuardPkg == pkg) scanAndGuard(pkg)
            }, d)
        }
    }

    private fun bounceToPin() {
        performGlobalAction(GLOBAL_ACTION_BACK)
        performGlobalAction(GLOBAL_ACTION_HOME)
        requestPin()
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
    private fun collectText(node: AccessibilityNodeInfo?, depth: Int = 0, budget: IntArray = intArrayOf(1500)): String {
        if (node == null || depth > 60 || budget[0] <= 0) return ""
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
    }
}

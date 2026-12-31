package com.owly.kids

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.accessibilityservice.AccessibilityService.TakeScreenshotCallback
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.annotation.RequiresApi
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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
                try { ChildApi.fetchConfig(this) } catch (e: Exception) { /* keep previous PIN */ }
                try { Thread.sleep(15000) } catch (e: InterruptedException) { break }
            }
        }
        // Live-screen capture loop: when the parent requests it, grab a frame
        // every ~2s via the accessibility screenshot API (no extra permission).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            thread(name = "owly-screen") {
                while (running) {
                    try {
                        if (ChildApi.screenRequested(this)) {
                            captureScreenB64()?.let { ChildApi.sendScreen(this, it) }
                        }
                    } catch (e: Exception) {}
                    try { Thread.sleep(2000) } catch (e: InterruptedException) { break }
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun captureScreenB64(): String? {
        val latch = CountDownLatch(1)
        var result: String? = null
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(res: ScreenshotResult) {
                    try {
                        val hw = res.hardwareBuffer
                        val bmp = Bitmap.wrapHardwareBuffer(hw, res.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                        hw.close()
                        if (bmp != null) {
                            val scaled = scaleDown(bmp, 480)
                            val bos = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 40, bos)
                            result = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
                        }
                    } catch (e: Exception) {}
                    latch.countDown()
                }
                override fun onFailure(errorCode: Int) { latch.countDown() }
            })
            latch.await(4, TimeUnit.SECONDS)
        } catch (e: Exception) {}
        return result
    }

    private fun scaleDown(b: Bitmap, maxW: Int): Bitmap {
        if (b.width <= maxW) return b
        val h = b.height * maxW / b.width
        return Bitmap.createScaledBitmap(b, maxW, h, true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        // --- PIN protection ---
        // When the parent has set a PIN, any attempt to uninstall Owly, stop it,
        // deactivate its admin, or toggle its accessibility is intercepted and a
        // parent PIN is required. The child can't get past it without the PIN.
        if (protectOn() && pkg in GUARD_PKGS) {
            if (guardProtected(pkg)) return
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

        val danger = UNINSTALL_WORDS.any { text.contains(it) } ||
            DEACTIVATE_WORDS.any { text.contains(it) } ||
            FORCESTOP_WORDS.any { text.contains(it) } ||
            ACCESS_WORDS.any { text.contains(it) }
        if (!danger) return false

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
    }
}

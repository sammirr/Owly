package com.owly.kids

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.concurrent.Executors
import androidx.core.app.NotificationCompat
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

    // Periodic safety net for auto-accepting the screen-cast consent: some OEMs
    // (Samsung) don't always fire a window event that lands on the dialog, so while
    // the parent is viewing and capture hasn't started, re-check ~every second and
    // press "Start" ourselves. maybeAutoAcceptCast is a no-op unless the dialog is up.
    private val castPoll = object : Runnable {
        override fun run() {
            try {
                val p = prefs()
                if (p.getBoolean("screen_on", false) && !p.getBoolean("mp_active", false)) maybeAutoAcceptCast()
                // Parent changed the PIN: end any open unlock window and re-lock now
                // with the new PIN. ChildApi set this flag when it saw the new PIN.
                if (p.getBoolean("pin_relock", false)) {
                    p.edit().putBoolean("pin_relock", false).putLong("protect_grace_until", 0L).apply()
                    if (protectOn()) requestPin()
                }
                // Periodic re-check so an app that is already open gets closed the
                // moment its time window ends (or daily limit is hit), even when the
                // app fires no UI events (idle game/video). Throttled to ~8s.
                val fg = fgPkg
                if (fg.isNotEmpty() && !fg.contains("launcher") && fg != "com.android.systemui") {
                    // Blocked-list check is cheap (just a prefs read), so run it every
                    // tick: an app blocked by the parent while the child is already
                    // inside it (e.g. sitting in a game that fires no window events)
                    // then closes within ~1s, instead of only when the child next
                    // switches screens. Window/limit checks query usage stats, so they
                    // stay throttled to ~8s as before.
                    if (blockedSet().contains(fg)) {
                        fgPkg = ""; performGlobalAction(GLOBAL_ACTION_HOME); notifyBlocked()
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastLimitCheck > 8000) {
                            lastLimitCheck = now
                            if (outsideWindow(fg)) { fgPkg = ""; performGlobalAction(GLOBAL_ACTION_HOME); notifyWindow() }
                            else if (overAppLimit(fg)) { fgPkg = ""; performGlobalAction(GLOBAL_ACTION_HOME); notifyLimit() }
                        }
                    }
                }
            } catch (e: Exception) {}
            handler.postDelayed(this, 1000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (running) return   // onServiceConnected can fire more than once; don't leak threads
        running = true
        // A reboot kills MediaProjection but may leave mp_active stale-true; clear
        // it so the accessibility-screenshot loop isn't suppressed forever.
        getSharedPreferences("owly", Context.MODE_PRIVATE).edit().putBoolean("mp_active", false).apply()
        handler.removeCallbacks(castPoll); handler.postDelayed(castPoll, 1500)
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
                // 6s poll keeps remote lock / ring / limit changes responsive.
                try { Thread.sleep(6000) } catch (e: InterruptedException) { break }
            }
        }
        // Screen sharing / lock / ring now run in OwlySyncService (the foreground
        // service) so they survive accessibility being disabled after an update.
        // startScreenLoop()  // moved out of the accessibility service
    }

    // --- Live screen via the accessibility screenshot API (Android 11+) ---
    // Unlike MediaProjection, this needs NO per-session user consent, so it keeps
    // working automatically after the child reboots the phone (the accessibility
    // service reconnects on boot on its own). MediaProjection stays as a fallback
    // for OEMs (MIUI/vivo) that block the accessibility screenshot: while its
    // service is running ("mp_active") this loop stands down to avoid double
    // frames; after a reboot that service is gone, so this takes over.
    private val screenExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var shotInFlight = false
    @Volatile private var shotStartedAt = 0L
    @Volatile private var a11yFails = 0

    /** After a couple of accessibility-screenshot failures of ANY kind, give up on
     *  it and switch to the MediaProjection fallback (so the consent dialog shows
     *  even when the OEM reports the block with an unexpected error code). */
    private fun noteA11yFail() {
        a11yFails++
        if (a11yFails >= 2) prefs().edit().putBoolean("a11y_blocked", true).apply()
    }

    private fun startScreenLoop() {
        thread(name = "owly-screen") {
            while (running) {
                var denied = false
                try {
                    // Watchdog: if a screenshot callback never came back (some OEMs
                    // never fire it), don't let shotInFlight stall capture forever.
                    if (shotInFlight && System.currentTimeMillis() - shotStartedAt > 6000) {
                        shotInFlight = false
                    }
                    val p = prefs()

                    // Remote lock: cover the screen until the parent unlocks.
                    if (p.getBoolean("locked", false)) showLockOverlay() else hideLockOverlay()

                    // Find device: ring once per new request from the parent.
                    val ringAt = p.getLong("ring_at", 0L)
                    if (ringAt > 0 && ringAt > p.getLong("ring_handled", 0L)) {
                        p.edit().putLong("ring_handled", ringAt).apply()
                        try {
                            startActivity(Intent(this@BlockerService, RingActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        } catch (e: Exception) {}
                    }

                    val wantScreen = p.getBoolean("screen_on", false)
                    val mpActive = p.getBoolean("mp_active", false)
                    val a11yBlocked = p.getBoolean("a11y_blocked", false)
                    if (wantScreen && !mpActive) {
                        if (!a11yBlocked && Build.VERSION.SDK_INT >= 30) {
                            // Stock Android / Samsung / Pixel: silent, survives reboot.
                            if (!shotInFlight) captureViaAccessibility()
                        } else {
                            // Xiaomi/MIUI (accessibility screenshot blocked) or old
                            // Android: MediaProjection. Pop the consent dialog; if the
                            // child cancelled it, re-pop every ~0.5s until they press
                            // Start. Once Start is pressed, mp_active is set and this
                            // branch is skipped (dialog stops). After a reboot the
                            // full-screen-intent launch brings the dialog back.
                            denied = p.getBoolean("consent_denied", false)
                            ensureProjection()
                        }
                    }
                } catch (e: Exception) { /* ignore and retry next tick */ }
                try { Thread.sleep(if (denied) 500 else 1500) } catch (e: InterruptedException) { break }
            }
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun captureViaAccessibility() {
        shotInFlight = true
        shotStartedAt = System.currentTimeMillis()
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, screenExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    try {
                        val hb = result.hardwareBuffer
                        val hw = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                        val soft = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        hb.close()
                        hw?.recycle()
                        if (soft != null) {
                            val scaled = scaleDown(soft, 420)
                            val bos = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, 40, bos)
                            val b64 = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
                            if (scaled !== soft) scaled.recycle()
                            soft.recycle()
                            a11yFails = 0
                            thread { try { ChildApi.sendScreen(this@BlockerService, b64) } catch (e: Exception) {} }
                        }
                        else noteA11yFail()
                    } catch (e: Exception) { noteA11yFail() }
                    finally { shotInFlight = false }
                }
                override fun onFailure(errorCode: Int) {
                    // Any failure here means the accessibility screenshot isn't
                    // usable on this device — fall back to MediaProjection.
                    noteA11yFail()
                    shotInFlight = false
                }
            })
        } catch (e: Exception) {
            // Xiaomi/MIUI throws SecurityException (or another) for third-party
            // apps — remember so we use MediaProjection from now on.
            prefs().edit().putBoolean("a11y_blocked", true).apply()
            shotInFlight = false
        }
    }

    /**
     * MediaProjection fallback (Xiaomi / old Android). Launches the consent
     * activity to (re)acquire a projection token. Needs the overlay permission so
     * it can start from the background — e.g. right after a reboot. On MIUI the
     * "show pop-up while in background" permission is also required; once the user
     * has granted projection with "don't ask again", MIUI re-confirms silently.
     */
    @Volatile private var lastProjLaunch = 0L
    @Volatile private var screenNagActive = false
    private fun ensureProjection() {
        val now = System.currentTimeMillis()
        val denied = prefs().getBoolean("consent_denied", false)
        // Cancelled → re-pop fast (~0.5s). First prompt / dismissed → every few sec.
        val throttle = if (denied) 500L else 3000L
        if (now - lastProjLaunch < throttle) return
        lastProjLaunch = now
        launchConsent()
    }

    /**
     * Opens the screen-cast consent. After a reboot a plain startActivity from the
     * background is blocked by the OS, so we ALSO fire a full-screen-intent
     * notification — the sanctioned way to show UI from the background (used by
     * alarm/call apps). The accessibility service then auto-clicks Start.
     */
    private fun launchConsent() {
        val ci = Intent(this, ScreenConsentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        try { startActivity(ci) } catch (e: Exception) {}
        try {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel("owly_cast", "Owly ekran",
                    NotificationManager.IMPORTANCE_HIGH).apply { setShowBadge(false) })
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            val pi = PendingIntent.getActivity(this, 73, ci, flags)
            val n = androidx.core.app.NotificationCompat.Builder(this, "owly_cast")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle(s("Owly: ekran paylaşımı", "Owly: screen sharing"))
                .setContentText(s("Ekran paylaşımı başladılır…", "Starting screen sharing…"))
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                .setCategory(androidx.core.app.NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(pi, true)
                .setAutoCancel(true)
                .build()
            nm.notify(7312, n)
        } catch (e: Exception) {}
    }

    private fun showScreenNag() {
        try {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = NotificationChannel("owly_screen", "Owly ekran", NotificationManager.IMPORTANCE_HIGH)
                ch.setShowBadge(true)
                nm.createNotificationChannel(ch)
            }
            val n = androidx.core.app.NotificationCompat.Builder(this, "owly_screen")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle(s("Owly: ekran paylaşımı tələb olunur", "Owly: screen sharing required"))
                .setContentText(s("Davam etmək üçün ekran paylaşımına icazə ver (Start).", "Allow screen sharing to continue (Start)."))
                .setOngoing(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(7311, n)
            screenNagActive = true
        } catch (e: Exception) {}
    }

    private fun cancelScreenNag() {
        if (!screenNagActive) return
        try { getSystemService(NotificationManager::class.java)?.cancel(7311) } catch (e: Exception) {}
        screenNagActive = false
    }

    // --- Full-screen "allow screen sharing" overlay (Xiaomi, after the child
    // cancels). Drawn from the background via the overlay permission, so it
    // appears reliably where a repeated background activity launch is blocked.
    // The child cannot use the phone until they tap "İcazə ver" and accept. ---
    @Volatile private var overlayView: android.view.View? = null
    private fun showConsentOverlay() {
        if (overlayView != null) return
        if (!android.provider.Settings.canDrawOverlays(this)) return
        handler.post {
            if (overlayView != null) return@post
            try {
                val wm = getSystemService(WINDOW_SERVICE) as android.view.WindowManager
                val root = android.widget.LinearLayout(this).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    setBackgroundColor(android.graphics.Color.rgb(10, 16, 14))
                    setPadding(64, 64, 64, 64)
                    isClickable = true   // swallow touches to the apps behind
                }
                val title = android.widget.TextView(this).apply {
                    text = s("Ekran paylaşımı tələb olunur", "Screen sharing required")
                    setTextColor(android.graphics.Color.WHITE); textSize = 22f
                    gravity = android.view.Gravity.CENTER
                }
                val sub = android.widget.TextView(this).apply {
                    text = s("Davam etmək üçün ekran paylaşımına icazə ver.", "Allow screen sharing to continue.")
                    setTextColor(android.graphics.Color.rgb(180, 200, 190)); textSize = 15f
                    gravity = android.view.Gravity.CENTER
                    setPadding(0, 24, 0, 48)
                }
                val btn = android.widget.Button(this).apply {
                    text = "İcazə ver"
                    setOnClickListener {
                        // Hide the overlay first so the consent dialog is fully
                        // visible and tappable; if the child cancels, the loop
                        // brings the blocking overlay back.
                        hideConsentOverlay()
                        try {
                            startActivity(Intent(this@BlockerService, ScreenConsentActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        } catch (e: Exception) {}
                    }
                }
                root.addView(title); root.addView(sub); root.addView(btn)
                val type = if (Build.VERSION.SDK_INT >= 26)
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else @Suppress("DEPRECATION") android.view.WindowManager.LayoutParams.TYPE_PHONE
                val lp = android.view.WindowManager.LayoutParams(
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    type,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    android.graphics.PixelFormat.OPAQUE
                )
                wm.addView(root, lp)
                overlayView = root
            } catch (e: Exception) {}
        }
    }

    private fun hideConsentOverlay() {
        val v = overlayView ?: return
        overlayView = null
        handler.post {
            try { (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).removeView(v) } catch (e: Exception) {}
        }
    }

    // --- Remote lock overlay: parent-controlled, no child unlock button ---
    @Volatile private var lockView: android.view.View? = null
    private fun showLockOverlay() {
        if (lockView != null) return
        if (!android.provider.Settings.canDrawOverlays(this)) return
        handler.post {
            if (lockView != null) return@post
            try {
                val wm = getSystemService(WINDOW_SERVICE) as android.view.WindowManager
                val root = android.widget.LinearLayout(this).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    setBackgroundColor(android.graphics.Color.rgb(6, 12, 10))
                    setPadding(56, 56, 56, 56)
                    isClickable = true
                }
                try {
                    val owl = android.widget.ImageView(this).apply {
                        setImageResource(R.drawable.owl)
                        layoutParams = android.widget.LinearLayout.LayoutParams(360, 360)
                    }
                    root.addView(owl)
                } catch (e: Exception) {}
                root.addView(android.widget.TextView(this).apply {
                    text = s("Telefon kilidlənib", "Phone is locked")
                    setTextColor(android.graphics.Color.WHITE); textSize = 24f
                    gravity = android.view.Gravity.CENTER
                    setPadding(0, 32, 0, 10)
                })
                root.addView(android.widget.TextView(this).apply {
                    text = s("Owly telefonu uzaqdan kilidləyib.\nKiliddən çıxarana qədər gözlə.", "Owly locked the phone remotely.\nWait until it is unlocked.")
                    setTextColor(android.graphics.Color.rgb(170, 190, 180)); textSize = 15f
                    gravity = android.view.Gravity.CENTER
                })
                val type = if (Build.VERSION.SDK_INT >= 26)
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else @Suppress("DEPRECATION") android.view.WindowManager.LayoutParams.TYPE_PHONE
                val lp = android.view.WindowManager.LayoutParams(
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    type,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    android.graphics.PixelFormat.OPAQUE
                )
                wm.addView(root, lp)
                lockView = root
            } catch (e: Exception) {}
        }
    }
    private fun hideLockOverlay() {
        val v = lockView ?: return
        lockView = null
        handler.post {
            try { (getSystemService(WINDOW_SERVICE) as android.view.WindowManager).removeView(v) } catch (e: Exception) {}
        }
    }

    /**
     * FlashGet-style silent consent: when the system MediaProjection dialog
     * ("Start recording or casting with Owly C?") is on screen, the accessibility
     * service clicks its Start button itself — so screen sharing resumes with no
     * human tap, even after a reboot, on OEMs (Xiaomi) that block the silent
     * accessibility screenshot API. Only fires while we actually want the screen.
     */
    @Volatile private var lastCastAccept = 0L
    @Volatile private var lastAutoGrant = 0L
    private fun maybeAutoAcceptCast() {
        val now = System.currentTimeMillis()
        if (now - lastCastAccept < 700) return
        val p = prefs()
        if (!p.getBoolean("screen_on", false) || p.getBoolean("mp_active", false)) return
        // The consent dialog often opens ON TOP of Owly's own PIN-lock window, so
        // rootInActiveWindow can return the Owly window (behind it) instead of the
        // dialog. Scan ALL windows (needs flagRetrieveInteractiveWindows) and find the
        // one that is actually the cast dialog, then press Start in THAT window.
        val roots = ArrayList<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { roots.add(it) }
        try { for (w in windows) { w.root?.let { roots.add(it) } } } catch (e: Exception) {}
        for (root in roots) {
            val text = collectText(root).lowercase()
            val looksCast = (text.contains("cast") || text.contains("record") || text.contains("yayım") ||
                 text.contains("ekranı") || text.contains("çəkil") || text.contains("screen")) &&
                (text.contains("start") || text.contains("başlat") || text.contains("paylaş") ||
                 text.contains("allow") || text.contains("icazə") || text.contains("cancel") || text.contains("ləğv"))
            // A cast dialog that does NOT mention Owly belongs to another app the user
            // started themselves (Discord/WhatsApp/Meet). Owly must not touch it and
            // backs off its own request so they don't fight over the single projection.
            if (looksCast && !text.contains("owly")) {
                prefs().edit().putLong("other_cast_until", now + 60_000L).apply()
                continue
            }
            if (!(text.contains("owly") && looksCast)) continue
            // Samsung ignores a synthetic ACTION_CLICK on the projection consent
            // dialog, so dispatch a REAL finger tap on the Start button (needs
            // canPerformGestures); fall back to ACTION_CLICK for other OEMs.
            val did = tapStartByGesture(root) || clickFirstWithText(root, START_WORDS)
            if (did) {
                lastCastAccept = now
                prefs().edit().putBoolean("consent_denied", false).apply()
                hideConsentOverlay()
                return
            }
        }
    }

    /** Find the Start button node and dispatch a real finger tap at its centre. */
    private fun tapStartByGesture(root: AccessibilityNodeInfo): Boolean {
        val node = findStartNode(root, 0) ?: return false
        val r = Rect()
        node.getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return false
        val path = Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }
        return try {
            dispatchGesture(
                GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0, 60)).build(),
                null, null
            )
        } catch (e: Exception) { false }
    }

    /** The Start/confirm button node on the cast dialog: never Cancel, never the
     *  Android-14 "scope" selector. Because that spinner sits ABOVE the real button
     *  and its label also matches "paylaş", a plain first-match taps the dropdown
     *  open instead of confirming. So collect every confirm-word match (minus cancel
     *  and scope), then pick a real Button, lowest on screen — the confirm button is
     *  at the dialog's bottom, below the scope selector. */
    private fun findStartNode(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        val cands = ArrayList<AccessibilityNodeInfo>()
        collectStartCandidates(node, 0, cands)
        return cands.maxByOrNull {
            val r = Rect(); it.getBoundsInScreen(r)
            (if (it.className?.toString() == "android.widget.Button") 1_000_000 else 0) + r.centerY()
        }
    }

    private fun collectStartCandidates(node: AccessibilityNodeInfo?, depth: Int, out: ArrayList<AccessibilityNodeInfo>) {
        if (node == null || depth > 40) return
        val t = ((node.text?.toString() ?: "") + " " + (node.contentDescription?.toString() ?: "")).lowercase().trim()
        val isCancel = CANCEL_WORDS.any { t.contains(it) }
        val isScope = SCOPE_WORDS.any { t.contains(it) }
        if (t.isNotEmpty() && t.length <= 24 && !isCancel && !isScope &&
            START_WORDS.any { t == it || t.startsWith(it) || t.contains(it) }) out.add(node)
        for (i in 0 until node.childCount) collectStartCandidates(node.getChild(i), depth + 1, out)
    }

    /**
     * Wizard auto-grant: while the setup wizard is auto-running a permission step it
     * sets "autograntUntil" in prefs, then opens Owly's own single-switch permission
     * page (overlay / notification access) or a system "Allow?" confirm (battery). Here
     * we turn it on: tap the "Allow" confirm if present, else flip Owly's OFF switch.
     * Gated on the page mentioning "owly" and the short time window, so it can never
     * touch an unrelated Settings switch.
     */
    @Volatile private var switchTapScheduled = false
    private fun tryWizardAutoGrant() {
        val now = System.currentTimeMillis()
        if (now - lastAutoGrant < 600) return
        val until = prefs().getLong("autograntUntil", 0L)
        if (until < now) return
        // If the watched permission is already granted, close the window at once so
        // auto-grant can never linger and tap something later.
        val watchKey = prefs().getString("autograntKey", "") ?: ""
        if (isWatchedGranted(watchKey)) { prefs().edit().putLong("autograntUntil", 0L).apply(); return }
        val root = rootInActiveWindow ?: return
        val text = collectText(root).lowercase()
        if (!text.contains("owly")) return                 // only Owly's own page/dialog
        // 1) A confirm dialog with an Allow button (battery, notif-access confirm).
        //    clickFirstWithText checks isCancel BEFORE allow-matching, so Deny is
        //    never clicked; its short-text gate keeps this to a compact button.
        if (clickFirstWithText(root, ALLOW_WORDS)) { lastAutoGrant = now; onAutoGrantSuccess(); return }
        // 2) Owly's OWN single enabled OFF switch (overlay / notification detail
        //    page). SAFETY: a page's switch state isn't trustworthy on the very
        //    first event, so settle first — schedule the check after a short delay
        //    and re-read fresh state (clearing the node cache on API 34+).
        if (switchTapScheduled) return
        switchTapScheduled = true
        handler.postDelayed({
            switchTapScheduled = false
            try {
                val t2 = System.currentTimeMillis()
                if (prefs().getLong("autograntUntil", 0L) < t2) return@postDelayed
                if (Build.VERSION.SDK_INT >= 34) { try { clearCache() } catch (e: Exception) {} }
                val r = rootInActiveWindow ?: return@postDelayed
                if (!collectText(r).lowercase().contains("owly")) return@postDelayed
                val switches = ArrayList<AccessibilityNodeInfo>()
                collectSwitches(r, 0, switches)
                // ONLY act on Owly's own single-toggle detail page: exactly ONE
                // switch, reading OFF and ENABLED. On a list (0 or >1 switches) do
                // nothing, so we never toggle the wrong app; never flip an ON switch
                // off; and skip a disabled/greyed switch (Samsung "restricted
                // settings"), leaving it for the manual/guided path.
                if (switches.size == 1) {
                    val sw = switches[0]
                    if (!sw.isChecked && sw.isEnabled && tapClickable(sw)) {
                        lastAutoGrant = System.currentTimeMillis(); onAutoGrantSuccess()
                    }
                }
            } catch (e: Exception) {}
        }, 500)
    }

    /** Close the auto-grant window immediately after a successful tap. */
    private fun onAutoGrantSuccess() {
        prefs().edit().putLong("autograntUntil", 0L).apply()
    }

    /** Whether the wizard's watched permission now reads granted. */
    private fun isWatchedGranted(key: String): Boolean = when (key) {
        "overlay" -> OemGuide.canOverlay(this)
        "notif" -> OemGuide.notifAccessOn(this)
        "battery" -> OemGuide.batteryUnrestricted(this)
        else -> false
    }

    /** Collect every checkable/switch-like node in the tree (no tapping). */
    private fun collectSwitches(node: AccessibilityNodeInfo?, depth: Int, out: ArrayList<AccessibilityNodeInfo>) {
        if (node == null || depth > 40) return
        val cls = node.className?.toString() ?: ""
        if (node.isCheckable || cls.contains("Switch") || cls.contains("Toggle") || cls.contains("CheckBox")) {
            out.add(node)
        }
        for (i in 0 until node.childCount) collectSwitches(node.getChild(i), depth + 1, out)
    }

    /** Tap a node's nearest enabled clickable ancestor (itself included). */
    private fun tapClickable(node: AccessibilityNodeInfo?): Boolean {
        var c: AccessibilityNodeInfo? = node
        var up = 0
        while (c != null && up < 4) {
            if (c.isClickable && c.isEnabled) return c.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            c = c.parent; up++
        }
        return false
    }

    /** Find a node whose text/desc matches one of [words] and click it (or its
     *  nearest clickable ancestor). Skips cancel/deny buttons by matching words. */
    private fun clickFirstWithText(node: AccessibilityNodeInfo?, words: List<String>, depth: Int = 0): Boolean {
        if (node == null || depth > 40) return false
        val t = ((node.text?.toString() ?: "") + " " + (node.contentDescription?.toString() ?: "")).lowercase().trim()
        // Short text only (so we hit the "Start" BUTTON, not the long dialog title),
        // never the Cancel button, and match by CONTAINS so localized labels like
        // Samsung's "İndi başlayın" (Start now) — which does NOT start with "başla" —
        // are still recognized.
        val isCancel = CANCEL_WORDS.any { t.contains(it) }
        // Skip the Android-14 cast "scope" selector ("Bütün ekranı paylaşın" etc.);
        // harmless elsewhere since these phrases never appear on other dialogs.
        val isScope = SCOPE_WORDS.any { t.contains(it) }
        if (t.isNotEmpty() && t.length <= 22 && !isCancel && !isScope &&
            words.any { t == it || t.startsWith(it) || t.contains(it) }) {
            var c: AccessibilityNodeInfo? = node
            var up = 0
            while (c != null && up < 4) {
                if (c.isClickable) { return c.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                c = c.parent; up++
            }
        }
        for (i in 0 until node.childCount) {
            if (clickFirstWithText(node.getChild(i), words, depth + 1)) return true
        }
        return false
    }

    /**
     * DIAGNOSTIC: renders a small image with a message and uploads it as a screen
     * frame, so a capture failure shows up as readable text in the parent's live
     * view. Throttled so it doesn't flood. Remove once live screen is confirmed.
     */
    @Volatile private var lastDiagAt = 0L
    private fun uploadDiag(msg: String) {
        val now = System.currentTimeMillis()
        if (now - lastDiagAt < 3000) return
        lastDiagAt = now
        try {
            val bmp = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            c.drawColor(android.graphics.Color.rgb(18, 24, 32))
            val p = android.graphics.Paint().apply {
                color = android.graphics.Color.rgb(255, 210, 60); textSize = 22f; isAntiAlias = true
            }
            c.drawText("OWLY SCREEN DIAG", 16f, 48f, p)
            var y = 92f
            for (line in msg.chunked(24)) { c.drawText(line, 16f, y, p); y += 30f }
            val bos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 60, bos)
            bmp.recycle()
            val b64 = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
            thread { try { ChildApi.sendScreen(this, b64) } catch (e: Exception) {} }
        } catch (e: Exception) {}
    }

    private fun scaleDown(b: Bitmap, maxW: Int): Bitmap {
        if (b.width <= maxW) return b
        val r = maxW.toFloat() / b.width
        return Bitmap.createScaledBitmap(b, maxW, (b.height * r).toInt().coerceAtLeast(1), true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        val pkg = event.packageName?.toString() ?: return

        // Parent changed the PIN: re-lock with the NEW PIN the instant anything on
        // screen changes (backstop to the 1s poll), so it feels immediate. Runs
        // before the own-package early-return so it fires whatever is in front.
        if (prefs().getBoolean("pin_relock", false)) {
            prefs().edit().putBoolean("pin_relock", false).putLong("protect_grace_until", 0L).apply()
            if (protectOn()) requestPin()
        }

        if (pkg == packageName) return

        // Auto-accept the screen-cast consent dialog the instant it appears, so
        // live screen starts with no human tap (the child won't press Start).
        // Needs accessibility ON; the dialog itself is launched by OwlySyncService.
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            maybeAutoAcceptCast()
            // Wizard auto-grant: while the setup wizard is auto-running a step, turn on
            // Owly's own permission toggle / tap the "Allow" confirm. Gated on an Owly
            // page + a short time window set by the wizard, so it never fires otherwise.
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) tryWizardAutoGrant()
        }

        // --- PIN protection ---
        // The child may use the Settings app and launcher freely. Owly is locked:
        // the parent PIN is demanded the instant the child touches anything that
        // is Owly's own (its icon's App-info popup, its row/toggle, its app-info /
        // notification / accessibility / admin page, or its uninstall).
        if (protectOn() && !inGrace()) {

            // 1) FASTEST path — inside Settings/installer, the child CLICKS the
            // Owly row/toggle. Match only the clicked element's own label (not
            // neighbours in a list), so tapping another app does NOT bounce.
            // NOTE: this is restricted to Settings/installer on purpose. Tapping
            // the Owly ICON on the home screen must OPEN the app (which shows its
            // own PIN lock), not be bounced — so the launcher is excluded here.
            if (type == AccessibilityEvent.TYPE_VIEW_CLICKED && isGuardPkg(pkg) && clickIsOwly(event)) {
                bounceToPin(); return
            }

            // 2) The launcher long-press popup for Owly (App info / Uninstall /
            // Widgets). Caught the instant the popup window appears — before the
            // Settings app-info page even opens.
            if (pkg.contains("launcher") && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val root = rootInActiveWindow
                if (root != null) {
                    val t = collectText(root).lowercase()
                    if (t.contains("owly") && POPUP_WORDS.any { t.contains(it) }) {
                        bounceToPin(); return
                    }
                }
            }

            // 3) Owly's own page inside Settings / installer (backup if a click
            // slips through, and for pages reached without a tracked click).
            if (isGuardPkg(pkg)) {
                lastGuardPkg = pkg
                if (scanAndGuard(pkg)) return
                if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                    type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) armRescans(pkg)
            }
        }
        if ((type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
             type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) && !isGuardPkg(pkg)) {
            lastGuardPkg = ""   // left the Settings/installer app — stop re-scanning
        }

        // NOTE: the notification shade (com.android.systemui) is intentionally NOT
        // guarded — the user must be able to pull it down and read messages.

        // --- App blocking ---
        // Track the foreground app for real-time per-app limit enforcement.
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            !pkg.contains("launcher") && pkg != "com.android.systemui" && pkg != packageName) {
            fgPkg = pkg; fgSince = System.currentTimeMillis()
        }
        // While the child keeps using an app, re-check its daily limit (usage
        // counters lag, so recheck on content changes too, throttled).
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && fgPkg.isNotEmpty() && fgPkg == pkg) {
            val now = System.currentTimeMillis()
            if (now - lastLimitCheck > 7000) {
                lastLimitCheck = now
                if (outsideWindow(fgPkg)) { fgPkg = ""; performGlobalAction(GLOBAL_ACTION_HOME); notifyWindow() }
                else if (overAppLimit(fgPkg)) { fgPkg = ""; performGlobalAction(GLOBAL_ACTION_HOME); notifyLimit() }
            }
        }
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // Ignore the launcher and system UI so we don't fight with Home itself.
        if (pkg.contains("launcher") || pkg == "com.android.systemui") return
        if (blockedSet().contains(pkg)) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            notifyBlocked()
            return
        }
        // Outside its allowed days/hours? Block before the daily-minute check so the
        // child sees the right reason.
        if (outsideWindow(pkg)) {
            fgPkg = ""
            performGlobalAction(GLOBAL_ACTION_HOME)
            notifyWindow()
            return
        }
        if (overAppLimit(pkg)) {
            fgPkg = ""
            performGlobalAction(GLOBAL_ACTION_HOME)
            notifyLimit()
        }
    }

    // --- Per-app daily limits ---
    @Volatile private var fgPkg = ""
    @Volatile private var fgSince = 0L
    @Volatile private var lastLimitCheck = 0L
    private val limitUsageCache = HashMap<String, Pair<Long, Long>>() // pkg -> (checkedAt, baseMs)

    /** Raw limit value for a package: a JSONObject (schedule), an Int (legacy
     *  daily minutes), or null if none. */
    private fun limitVal(pkg: String): Any? = try {
        org.json.JSONObject(prefs().getString("app_limits", "{}") ?: "{}").opt(pkg)
    } catch (e: Exception) { null }

    /** Daily-minute cap for a package (0 = none). Reads both the legacy integer
     *  form and the "min" field of the schedule object. */
    private fun limitMinutes(pkg: String): Int = when (val v = limitVal(pkg)) {
        is org.json.JSONObject -> v.optInt("min", 0)
        is Number -> v.toInt()
        else -> 0
    }

    private fun hmToMin(s: String): Int? {
        val p = s.split(":"); if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    /**
     * True when the app has a time window configured (days + start/end) and the
     * current day/time is OUTSIDE it, so it must be blocked. Days are 0=Mon..6=Sun;
     * an empty/absent day list means every day. Handles overnight windows
     * (end <= start, e.g. 22:00–06:00).
     */
    private fun outsideWindow(pkg: String): Boolean {
        val v = limitVal(pkg) as? org.json.JSONObject ?: return false
        val start = v.optString("start", ""); val end = v.optString("end", "")
        if (start.isEmpty() || end.isEmpty()) return false
        val s = hmToMin(start) ?: return false
        val e = hmToMin(end) ?: return false
        if (s == e) return false // degenerate window -> treat as no restriction
        val cal = java.util.Calendar.getInstance()
        val nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val todayIdx = (cal.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 // 0=Mon..6=Sun
        val ydayIdx = (todayIdx + 6) % 7
        val days = v.optJSONArray("days")
        fun dayOn(i: Int): Boolean {
            if (days == null || days.length() == 0) return true
            for (j in 0 until days.length()) if (days.optInt(j, -1) == i) return true
            return false
        }
        val inWin = if (e > s) {
            dayOn(todayIdx) && nowMin >= s && nowMin < e
        } else {
            // overnight window: the allowed span wraps midnight
            (dayOn(todayIdx) && nowMin >= s) || (dayOn(ydayIdx) && nowMin < e)
        }
        return !inWin
    }

    private fun overAppLimit(pkg: String): Boolean {
        val limitMin = limitMinutes(pkg)
        if (limitMin <= 0) return false
        val now = System.currentTimeMillis()
        val cached = limitUsageCache[pkg]
        val base = if (cached != null && now - cached.first < 30000) cached.second
        else { val u = UsageRepository.todayUsageForPkg(this, pkg); limitUsageCache[pkg] = now to u; u }
        // Add the live time since the app came to the foreground (usage stats lag).
        // `base` (UsageStats for today) already includes the current foreground
        // session, so clamp the live delta to the start of today: this stops the
        // double-count that tripped the limit at ~2x, and stops an open-across-
        // midnight session (base resets to ~0 while fgSince is pre-midnight) from
        // being blocked immediately.
        val live = if (pkg == fgPkg && fgSince > 0)
            (now - maxOf(fgSince, startOfToday())).coerceAtLeast(0L) else 0L
        return (base + live) >= limitMin * 60_000L
    }

    private fun startOfToday(): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun notifyLimit() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(NotificationChannel("owly_block", "Bloklama", NotificationManager.IMPORTANCE_HIGH))
            }
            val n = androidx.core.app.NotificationCompat.Builder(this, "owly_block")
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("Owly C 🦉")
                .setContentText(s("Bu tətbiqin günlük vaxtı bitdi ⏰", "This app's daily time is up ⏰"))
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true).setTimeoutAfter(5000).build()
            nm.notify(7002, n)
        } catch (e: Exception) {}
    }

    private fun notifyWindow() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(NotificationChannel("owly_block", "Bloklama", NotificationManager.IMPORTANCE_HIGH))
            }
            val n = androidx.core.app.NotificationCompat.Builder(this, "owly_block")
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("Owly C 🦉")
                .setContentText(s("Bu tətbiq indi bağlıdır ⏰ (vaxt cədvəli)", "This app is closed now ⏰ (schedule)"))
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true).setTimeoutAfter(5000).build()
            nm.notify(7002, n)
        } catch (e: Exception) {}
    }

    /** Heads-up notification shown when the child opens a blocked app. */
    private fun notifyBlocked() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    "owly_block", "Bloklama", NotificationManager.IMPORTANCE_HIGH
                ).apply { description = s("Bloklanmış tətbiq açılanda bildiriş", "Shown when a blocked app is opened") }
                nm.createNotificationChannel(ch)
            }
            val n = NotificationCompat.Builder(this, "owly_block")
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("Owly C 🦉")
                .setContentText(s("Bu tətbiq Owly tərəfindən bağlanıb 🔒", "This app is blocked by Owly 🔒"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setTimeoutAfter(5000)
                .build()
            nm.notify(7001, n)
        } catch (e: Exception) { /* notifications may be denied */ }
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
    /** A package that can remove Owly / its admin / its accessibility. Matches the
     *  known set plus any OEM sub-package whose name signals Settings, the security
     *  center or the package installer, so no OEM variant slips through unguarded. */
    private fun isGuardPkg(pkg: String): Boolean {
        if (pkg in GUARD_PKGS) return true
        return pkg.contains("settings") || pkg.contains("securitycenter") ||
               pkg.contains("packageinstaller") || pkg.contains(".security")
    }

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
        val tamper = (UNINSTALL_WORDS + DEACTIVATE_WORDS + ACCESS_WORDS).any { text.contains(it) } ||
            // Force-stop words ("stop"/"dayandır") use whole-word matching so they
            // don't over-match inside unrelated words (e.g. "desktop").
            FORCESTOP_WORDS.any { wordPresent(text, it) }
        // Owly's special-access DETAIL pages (display-over-other-apps, usage access,
        // battery optimization, notification access, device admin) show "owly" once
        // and no tamper verb, so add their page keywords to the gate.
        val permPage = PERM_WORDS.any { text.contains(it) }
        if (tamper || permPage || owly >= 2) { bounceToPin(); return true }
        return false
    }

    /** Whole-word presence test (letter boundaries); for multi-word phrases falls
     *  back to a plain substring check. */
    private fun wordPresent(text: String, w: String): Boolean {
        if (w.contains(' ')) return text.contains(w)
        val re = Regex("(^|[^\\p{L}])" + Regex.escape(w) + "([^\\p{L}]|$)")
        return re.containsMatchIn(text)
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
     * True only if the clicked element ITSELF is Owly — its announced text, or
     * the clicked node plus its immediate children (icon + its label). We do NOT
     * walk up to ancestors: in a list, a row's ancestor is the whole list, which
     * also contains the Owly row, and that would wrongly bounce a tap on any
     * other app. Matching the clicked label keeps it precise and instant.
     */
    private fun clickIsOwly(event: AccessibilityEvent): Boolean {
        val announced = event.text?.joinToString(" ")?.lowercase() ?: ""
        if (announced.contains("owly")) return true
        val n = event.source ?: return false
        // Scan the clicked node and a couple of descendant levels (icon + label +
        // their wrappers), not just direct children — some launchers/Settings rows
        // nest the label one or two levels below the clickable row.
        return nodeSubtreeText(n, 0).lowercase().contains("owly")
    }

    private fun nodeSubtreeText(n: AccessibilityNodeInfo?, depth: Int, budget: IntArray = intArrayOf(60)): String {
        if (n == null || depth > 3 || budget[0] <= 0) return ""
        budget[0]--
        val sb = StringBuilder()
        n.text?.let { sb.append(it).append(' ') }
        n.contentDescription?.let { sb.append(it).append(' ') }
        for (i in 0 until n.childCount) sb.append(nodeSubtreeText(n.getChild(i), depth + 1, budget))
        return sb.toString()
    }

    /** Re-scan the just-opened guard page a few times (async lists / late load). */
    private val rescanToken = Any()
    private fun armRescans(pkg: String) {
        // Cancel any still-pending rescans from a previous page before arming new
        // ones, so they don't pile up across rapid window changes.
        handler.removeCallbacksAndMessages(rescanToken)
        for (d in longArrayOf(150L, 350L, 600L, 900L, 1300L, 1800L, 2400L)) {
            handler.postAtTime({
                if (protectOn() && !inGrace() && lastGuardPkg == pkg) scanAndGuard(pkg)
            }, rescanToken, SystemClock.uptimeMillis() + d)
        }
    }

    private fun bounceToPin() {
        // Show the PIN lock on top FIRST (instant), then clear the screen behind
        // it. No BACK step and no animation, so there is no visible delay.
        requestPin()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    /** Launches the PIN lock (debounced so it isn't opened repeatedly). */
    private fun requestPin() {
        val now = System.currentTimeMillis()
        val last = prefs().getLong("pin_prompt_at", 0L)
        if (now - last < 700) return
        prefs().edit().putLong("pin_prompt_at", now).apply()
        try {
            startActivity(Intent(this, PinLockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    or Intent.FLAG_ACTIVITY_NO_ANIMATION))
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
        handler.removeCallbacks(castPoll)
        hideConsentOverlay()
        hideLockOverlay()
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
        // Owly's special-access detail pages (EN + AZ). These pages show "owly" once
        // and no tamper verb, so they are gated by keyword.
        private val PERM_WORDS = listOf(
            "display over other apps", "appear on top", "draw over", "usage access",
            "usage data access", "battery", "notification access", "device admin",
            "üstündə", "üstdə göstər", "istifadə icazəsi", "istifadəyə giriş",
            "batareya", "bildiriş icazəsi", "bildirişə giriş", "cihaz admin")
        // Words that mark an install/update screen — never bounce these.
        private val INSTALL_WORDS = listOf("install", "update", "yenilə", "güncəl", "quraşdır", "replace")
        // Confirm button on the MediaProjection consent dialog (auto-clicked).
        // Samsung localizes "Start now" as "İndi başlayın" on some One UI builds and
        // "İndi paylaşın" (Share now) on others, so include both "başlayın" and "paylaş".
        private val START_WORDS = listOf("start now", "start", "başlat", "başla", "başlayın",
            "indi başla", "paylaş", "paylaşın", "indi paylaş", "share", "icazə ver", "allow", "начать")
        // Cancel/deny buttons on the same dialog — must never be auto-clicked.
        // CRITICAL: the Azerbaijani "Don't allow" ("İcazə vermə") lowercases to
        // "icazə vermə", which contains "icazə ver" and would otherwise match
        // ALLOW_WORDS. Listing its forms (and the bare "vermə") here, combined with
        // the isCancel-before-allow check, guarantees Deny is never clicked.
        private val CANCEL_WORDS = listOf(
            "cancel", "ləğv", "iptal", "imtina", "deny", "отмена", "rədd",
            "icazə vermə", "icazə verməyin", "vermə",
            "don't allow", "do not allow", "not allow", "запрет", "не разреш")
        // Android 14+ shows a "scope" selector at the TOP of the cast dialog — a
        // spinner ("Əhatə dairəsi") whose value/options ("Bütün ekranı paylaşın",
        // "Bir tətbiq paylaşın") also contain "paylaş" and would otherwise match
        // START_WORDS. It sits ABOVE the real confirm button, so matching it taps
        // the dropdown open instead of starting the cast. These must be skipped; the
        // bottom confirm button ("Ekranı paylaşın") contains none of them.
        private val SCOPE_WORDS = listOf(
            "bütün ekran", "bütöv ekran", "bir tətbiq", "tək tətbiq", "əhatə dairəsi",
            "ekranın hamısı", "entire screen", "single app", "one app", "whole screen",
            "share entire", "весь экран", "одно приложение")
        // "Allow"/confirm buttons on permission dialogs (wizard auto-grant). Kept
        // tight: "icazə" only in its full "icazə ver" form (bare "icazə" is too
        // broad), and no bare "ok"/"yes"/"bəli" that could hit an unrelated button.
        private val ALLOW_WORDS = listOf("allow", "icazə ver", "başlat", "разреш")
        // Items that mark a launcher long-press app-shortcut popup (so we bounce
        // the Owly popup without ever bouncing the plain home screen).
        private val POPUP_WORDS = listOf(
            "app info", "tətbiq haqq", "app məlumat", "tətbiq məlumat", "haqqında",
            "uninstall", "sistemdən sil", "widget", "vidjet", "pause app", "app details"
        )
    }
}

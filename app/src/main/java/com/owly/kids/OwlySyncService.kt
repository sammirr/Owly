package com.owly.kids

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Persistent foreground service: keeps Owly C running in the background so data
 * stays fresh and app blocking reacts quickly, even on aggressive OEMs (MIUI,
 * vivo). It shows an always-visible notification — nothing hidden.
 */
class OwlySyncService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var loopJob: Job? = null
    private var screenJob: Job? = null
    private var waitJob: Job? = null
    private var repopJob: Job? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // At process start capture has not begun yet, so mp_active is always false
        // here. A crash/kill while capturing can leave it stale-true on disk, which
        // would make the screen loop skip re-requesting projection forever. Clear it
        // ourselves on every service creation rather than relying on BlockerService.
        try { prefs().edit().putBoolean("mp_active", false).apply() } catch (e: Exception) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Started from the background (boot / WorkManager) cannot use the
        // while-in-use "location" FGS type on Android 12+, so it is suppressed there.
        val fromBackground = intent?.getBooleanExtra(EXTRA_BG, false) ?: false
        startAsForeground(fromBackground)
        if (loopJob == null) {
            loopJob = scope.launch {
                while (isActive) {
                    try { Syncer.run(applicationContext) } catch (e: Exception) {}
                    delay(60_000) // every 60 seconds
                }
            }
        }
        // Screen sharing / remote lock / ring run HERE (foreground service), NOT in
        // the accessibility service — so they keep working even when Android
        // disables accessibility (e.g. right after an app update).
        if (screenJob == null) {
            // Safety-net loop: keeps the lock overlay / ring / projection in the
            // right state and re-syncs config periodically even if the long-poll
            // connection drops. The long-poll (waitJob) is what makes commands feel
            // instant; this loop is the fallback and the screen-consent driver.
            screenJob = scope.launch {
                var tick = 0
                while (isActive) {
                    var denied = false
                    try {
                        // Config refresh every ~12s as a fallback (the long-poll
                        // normally delivers changes far sooner).
                        if (tick % 8 == 0) { try { ChildApi.fetchConfig(applicationContext) } catch (e: Exception) {} }
                        denied = prefs().getBoolean("consent_denied", false) &&
                            prefs().getBoolean("screen_on", false) && !prefs().getBoolean("mp_active", false)
                        applyReactions()
                    } catch (e: Exception) {}
                    tick++
                    delay(if (denied) 500 else 1500)
                }
            }
        }
        if (waitJob == null) {
            // Persistent long-poll: holds a connection to /child/wait; the server
            // returns the instant a parent command arrives, and we apply it right
            // away, then immediately reconnect. This is what gives near-instant
            // reactions to lock / ring / live-screen / PIN-change / limits.
            waitJob = scope.launch {
                while (isActive) {
                    val ok = try { ChildApi.waitConfig(applicationContext) } catch (e: Exception) { null }
                    if (ok != null) {
                        try { applyReactions() } catch (e: Exception) {}
                    } else {
                        // Connection failed (offline / server down): back off briefly
                        // so we don't hammer, then retry.
                        delay(2000)
                    }
                }
            }
        }
        if (repopJob == null) {
            // Force-consent re-pop: while the parent is viewing and the child has not
            // granted screen capture, keep bringing the consent dialog back every
            // ~0.2s if they dismiss it, so they can't use the phone until they press
            // "İndi başlayın". ensureProjection() suppresses a relaunch while the
            // dialog is actually on screen, so this never flickers a visible dialog —
            // it only re-pops after a cancel. Idles cheaply when not needed.
            repopJob = scope.launch {
                while (isActive) {
                    val p = prefs()
                    val otherCast = p.getLong("other_cast_until", 0L) > System.currentTimeMillis()
                    val need = p.getBoolean("screen_on", false) &&
                        !p.getBoolean("mp_active", false) && !otherCast
                    if (need) {
                        try { ensureProjection() } catch (e: Exception) {}
                        delay(160)
                    } else {
                        delay(700)
                    }
                }
            }
        }
        return START_STICKY
    }

    /** Applies the current command state: lock overlay, find-device ring, and the
     *  live-screen consent. Called by both the safety-net loop and the long-poll. */
    private fun applyReactions() {
        val p = prefs()
        if (p.getBoolean("locked", false)) showLockOverlay() else hideLockOverlay()

        val ringAt = p.getLong("ring_at", 0L)
        if (ringAt > 0 && ringAt > p.getLong("ring_handled", 0L)) {
            p.edit().putLong("ring_handled", ringAt).apply()
            try {
                startActivity(Intent(applicationContext, RingActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            } catch (e: Exception) {}
        }

        // Back off while another app (Discord/WhatsApp/Meet...) is showing its own
        // screen-cast consent, so we don't pop over it.
        val otherCast = p.getLong("other_cast_until", 0L) > System.currentTimeMillis()
        if (p.getBoolean("screen_on", false) && !p.getBoolean("mp_active", false) && !otherCast) {
            ensureProjection()
        }
    }

    private fun prefs() = getSharedPreferences("owly", Context.MODE_PRIVATE)

    // --- MediaProjection screen-share consent ---
    @Volatile private var lastProjLaunch = 0L
    @Volatile private var lastConsentNotif = 0L
    private fun ensureProjection() {
        val now = System.currentTimeMillis()
        // If the consent dialog is already on screen, do NOT relaunch it — relaunching
        // recreates ScreenConsentActivity on top of the visible system dialog, which
        // makes it flicker (appear/disappear) and prevents both the auto-click and the
        // user from pressing Start. ScreenConsentActivity keeps consent_shown_at fresh
        // while it is alive and clears it on destroy (i.e. once the dialog is answered).
        val shownAt = prefs().getLong("consent_shown_at", 0L)
        if (shownAt > 0 && now - shownAt < 15000L) return
        val denied = prefs().getBoolean("consent_denied", false)
        // After a cancel, bring the dialog straight back (~0.2s) so the child is
        // forced to press "İndi başlayın"; first prompt is gentler.
        val throttle = if (denied) 160L else 2000L
        if (now - lastProjLaunch < throttle) return
        lastProjLaunch = now
        // Only attach the high-priority full-screen notification occasionally: it is
        // the reliable-background-launch fallback, but posting it on every 0.2s
        // re-pop would spam the shade. startActivity alone drives the rapid re-pops.
        val withNotif = now - lastConsentNotif > 1500L
        if (withNotif) lastConsentNotif = now
        launchConsent(withNotif)
    }

    private fun launchConsent(withNotif: Boolean = true) {
        val ci = Intent(applicationContext, ScreenConsentActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        try { startActivity(ci) } catch (e: Exception) {}
        if (!withNotif) return
        // Full-screen-intent notification: reliable background UI launch (after reboot).
        try {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel("owly_cast", "Owly ekran", NotificationManager.IMPORTANCE_HIGH).apply { setShowBadge(false) })
            }
            val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) android.app.PendingIntent.FLAG_IMMUTABLE else 0)
            val pi = android.app.PendingIntent.getActivity(this, 73, ci, flags)
            val n = NotificationCompat.Builder(this, "owly_cast")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentTitle("Owly: ekran paylaşımı")
                .setContentText("Ekran paylaşımı başladılır…")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(pi, true)
                .setAutoCancel(true)
                .build()
            nm.notify(7312, n)
        } catch (e: Exception) {}
    }

    // --- Remote lock overlay ---
    @Volatile private var lockView: View? = null
    private fun showLockOverlay() {
        if (lockView != null) return
        if (!Settings.canDrawOverlays(this)) return
        handler.post {
            if (lockView != null) return@post
            try {
                val wm = getSystemService(WINDOW_SERVICE) as WindowManager
                val root = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setBackgroundColor(Color.rgb(6, 12, 10))
                    setPadding(56, 56, 56, 56)
                    isClickable = true
                }
                try {
                    root.addView(ImageView(this).apply {
                        setImageResource(R.drawable.owl)
                        layoutParams = LinearLayout.LayoutParams(360, 360)
                    })
                } catch (e: Exception) {}
                root.addView(TextView(this).apply {
                    text = "Telefon kilidlənib"
                    setTextColor(Color.WHITE); textSize = 24f
                    gravity = Gravity.CENTER; setPadding(0, 32, 0, 10)
                })
                root.addView(TextView(this).apply {
                    text = "Owly telefonu uzaqdan kilidləyib.\nKiliddən çıxarana qədər gözlə."
                    setTextColor(Color.rgb(170, 190, 180)); textSize = 15f
                    gravity = Gravity.CENTER
                })
                val type = if (Build.VERSION.SDK_INT >= 26)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
                val lp = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    type, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.OPAQUE
                )
                wm.addView(root, lp)
                lockView = root
            } catch (e: Exception) {}
        }
    }
    private fun hideLockOverlay() {
        val v = lockView ?: return
        lockView = null
        handler.post { try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) } catch (e: Exception) {} }
    }

    private fun startAsForeground(fromBackground: Boolean) {
        // IMPORTANCE_MIN so the required foreground-service notification has no status
        // bar icon and sits collapsed at the bottom of the shade — the parent doesn't
        // want a visible "monitoring active" notice. New channel id because an existing
        // channel's importance can't be lowered after creation.
        val channelId = "owly_sync_min"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(channelId) == null) {
                val ch = NotificationChannel(channelId, "Owly", NotificationManager.IMPORTANCE_MIN)
                ch.setShowBadge(false)
                nm.createNotificationChannel(ch)
            }
        }
        val notif: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Owly")
            .setContentText("Aktiv")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

        // Wrap in try/catch: a disallowed background FGS start (or location type
        // without permission) would otherwise crash the service and crash-loop
        // under START_STICKY.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                // Add the location FGS type whenever we hold the permission, INCLUDING
                // background/boot starts — otherwise after a reboot the service runs
                // dataSync-only and location stops until the app is reopened. If the OS
                // rejects the location type for a background start the catch below falls
                // back to a plain (typeless) startForeground, so sync still survives.
                if (Syncer.hasLocation(this)) {
                    type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                }
                startForeground(1, notif, type)
            } else {
                startForeground(1, notif)
            }
        } catch (e: Exception) {
            try { startForeground(1, notif) } catch (e2: Exception) {}
        }
    }

    override fun onDestroy() {
        loopJob?.cancel()
        screenJob?.cancel()
        waitJob?.cancel()
        repopJob?.cancel()
        hideLockOverlay()
        scope.cancel()
        super.onDestroy()
        // START_STICKY asks the system to recreate us; no manual restart (a
        // background startService() would throw on API 26+ anyway).
    }

    companion object {
        private const val EXTRA_BG = "from_background"

        fun start(ctx: Context) = start(ctx, false)

        fun start(ctx: Context, fromBackground: Boolean) {
            if (!ChildApi.isBound(ctx)) return
            val i = Intent(ctx, OwlySyncService::class.java).putExtra(EXTRA_BG, fromBackground)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
                else ctx.startService(i)
            } catch (e: Exception) {}
        }
    }
}

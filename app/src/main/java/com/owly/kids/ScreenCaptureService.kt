package com.owly.kids

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Base64
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

/**
 * Captures the screen with MediaProjection (works on all OEMs, unlike the
 * accessibility screenshot API which MIUI/vivo block). Needs a one-time consent
 * obtained by ScreenConsentActivity. While running, it uploads a downsized JPEG
 * every ~1.5s whenever the parent has requested the live screen.
 */
class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var vdisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var bgThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    @Volatile private var running = false
    private var w = 0
    private var h = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)

        if (projection == null && data != null && code != 0) {
            try { startProjection(code, data) }
            catch (e: Exception) { diag("start ${e.javaClass.simpleName}: ${e.message}"); stopSelf() }
        } else if (projection == null) {
            // Restarted without a token (process was killed) — can't recapture
            // without a new consent; idle out.
            stopSelf()
        }
        // START_NOT_STICKY: a null-intent system restart has no projection token, so
        // it could only flash the foreground notification and stopSelf. Don't ask the
        // system to recreate us; OwlySyncService re-requests projection when needed.
        return START_NOT_STICKY
    }

    private fun startProjection(code: Int, data: Intent) {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(code, data)

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        // Capture at half resolution to keep frames small.
        w = (metrics.widthPixels / 2).coerceAtLeast(360)
        h = (metrics.heightPixels / 2).coerceAtLeast(640)
        val dpi = metrics.densityDpi

        bgThread = HandlerThread("owly-capture").apply { start() }
        bgHandler = Handler(bgThread!!.looper)

        reader = ImageReader.newInstance(w, h, android.graphics.PixelFormat.RGBA_8888, 2)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, bgHandler)
        vdisplay = projection?.createVirtualDisplay(
            "owly-screen", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader!!.surface, null, bgHandler
        )

        // Fully up now — tell BlockerService's screenshot loop to stand down and
        // clear any pending re-prompt so the consent dialog never returns until
        // screen sharing is turned off (or the projection stops).
        getSharedPreferences("owly", Context.MODE_PRIVATE).edit()
            .putBoolean("mp_active", true).putBoolean("consent_denied", false).apply()

        running = true
        thread(name = "owly-screen-upload") {
            var tick = 0
            var offSince = 0L
            while (running) {
                try {
                    // Per-view capture (user's choice): share the screen ONLY while the
                    // parent is actively viewing, and fully tear the projection down when
                    // they stop, so nothing is captured and Android's recording indicator
                    // clears. The consent dialog reappears each view; Samsung blocks apps
                    // from auto-pressing it, so the child taps "İndi başlayın" per view.
                    if (tick % 3 == 0) { try { ChildApi.fetchConfig(this) } catch (e: Exception) {} }
                    if (ChildApi.screenRequested(this)) {
                        offSince = 0L
                        grabFrame()?.let { ChildApi.sendScreen(this, it) }
                    } else {
                        // Short grace in case the flag briefly drops between polls, then
                        // stop the projection, virtual display and foreground service.
                        val now = System.currentTimeMillis()
                        if (offSince == 0L) offSince = now
                        else if (now - offSince >= 4000L) { stopSelf(); break }
                    }
                } catch (e: Exception) {}
                tick++
                try { Thread.sleep(1500) } catch (e: InterruptedException) { break }
            }
        }
    }

    private fun grabFrame(): String? {
        val r = reader ?: return null
        val image = r.acquireLatestImage() ?: return null
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * w
            val bmp = Bitmap.createBitmap(w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buffer)
            val cropped = if (rowPadding == 0) bmp else Bitmap.createBitmap(bmp, 0, 0, w, h)
            val bos = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.JPEG, 45, bos)
            Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        } finally {
            image.close()
        }
    }

    /** DIAGNOSTIC: upload a readable error frame so MediaProjection failures are
     *  visible in the parent live view. Runs off the main thread (network). */
    private fun diag(msg: String) {
        thread {
            try {
                val bmp = Bitmap.createBitmap(360, 640, Bitmap.Config.ARGB_8888)
                val cv = android.graphics.Canvas(bmp)
                cv.drawColor(android.graphics.Color.rgb(40, 18, 18))
                val p = android.graphics.Paint().apply {
                    color = android.graphics.Color.rgb(255, 180, 180); textSize = 20f; isAntiAlias = true
                }
                cv.drawText("OWLY MP DIAG", 16f, 40f, p)
                var y = 78f
                for (line in msg.chunked(26)) { cv.drawText(line, 16f, y, p); y += 28f }
                val bos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 60, bos)
                bmp.recycle()
                ChildApi.sendScreen(this, Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))
            } catch (e: Exception) {}
        }
    }

    private fun startAsForeground() {
        // IMPORTANCE_MIN: no status-bar icon, collapsed at the bottom of the shade.
        // (Android still shows its OWN unavoidable "screen is being recorded" privacy
        // indicator while capturing — that one can't be hidden by any app.)
        val channelId = "owly_screen_min"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(channelId, "Owly", NotificationManager.IMPORTANCE_MIN)
                        .apply { setShowBadge(false) })
            }
        }
        val notif: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Owly")
            .setContentText("Aktiv")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(2, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(2, notif)
            }
        } catch (e: Exception) {
            try { startForeground(2, notif) } catch (e2: Exception) {}
        }
    }

    override fun onDestroy() {
        running = false
        // Release the lock so the accessibility-screenshot loop can take over
        // (e.g. after a reboot, when this projection no longer exists).
        try { getSharedPreferences("owly", Context.MODE_PRIVATE).edit().putBoolean("mp_active", false).apply() } catch (e: Exception) {}
        try { vdisplay?.release() } catch (e: Exception) {}
        try { reader?.close() } catch (e: Exception) {}
        try { projection?.stop() } catch (e: Exception) {}
        try { bgThread?.quitSafely() } catch (e: Exception) {}
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"

        fun start(ctx: Context, code: Int, data: Intent) {
            val i = Intent(ctx, ScreenCaptureService::class.java)
                .putExtra(EXTRA_CODE, code).putExtra(EXTRA_DATA, data)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
            else ctx.startService(i)
        }
    }
}

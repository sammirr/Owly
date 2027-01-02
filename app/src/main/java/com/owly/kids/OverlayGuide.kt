package com.owly.kids

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Floating guide that hovers ABOVE the Settings screen (like port2port's wizard):
 * shows the Owly icon and numbered steps ("find Owly → turn the switch on"), plus
 * the restricted-settings note. It watches the target permission and disappears by
 * itself the moment it is granted. Needs the "display over other apps" permission,
 * so it only appears for steps opened after that permission is on.
 *
 * All UI strings are Azerbaijani; code/comments English.
 */
class OverlayGuide : Service() {

    companion object {
        const val EX_TITLE = "title"
        const val EX_BODY = "body"
        const val EX_STEPS = "steps"
        const val EX_WATCH = "watch"   // permission key to watch; bubble self-closes when granted

        fun canDraw(c: Context): Boolean = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c)

        fun start(c: Context, title: String?, body: String?, watch: String, steps: Array<String>) {
            if (!canDraw(c)) return
            try {
                c.startService(
                    Intent(c, OverlayGuide::class.java)
                        .putExtra(EX_TITLE, title).putExtra(EX_BODY, body)
                        .putExtra(EX_WATCH, watch).putExtra(EX_STEPS, steps)
                )
            } catch (e: Exception) { /* background-start limits: the hint is optional */ }
        }

        fun stop(c: Context) {
            try { c.stopService(Intent(c, OverlayGuide::class.java)) } catch (e: Exception) {}
        }

        /** Evaluate whether the watched permission is now granted. */
        fun granted(c: Context, key: String): Boolean = when (key) {
            "core" -> coreGranted(c)
            "usage" -> UsageRepository.hasUsageAccess(c)
            "acc" -> isAccessibilityOn(c)
            "overlay" -> OemGuide.canOverlay(c)
            "notif" -> OemGuide.notifAccessOn(c)
            "battery" -> OemGuide.batteryUnrestricted(c)
            "admin" -> isAdminOn(c)
            "bgloc" -> OemGuide.hasBackgroundLocation(c)
            else -> false
        }
    }

    private val ui = Handler(Looper.getMainLooper())
    private var wm: WindowManager? = null
    private var bubble: View? = null
    private var line1: TextView? = null
    private var line2: TextView? = null
    private var way: LinearLayout? = null
    private var steps: Array<String> = arrayOf()
    private var title: String? = null
    private var body: String? = null
    private var watch: String = ""
    private var ticks = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null) {
            title = intent.getStringExtra(EX_TITLE)
            body = intent.getStringExtra(EX_BODY)
            watch = intent.getStringExtra(EX_WATCH) ?: ""
            steps = intent.getStringArrayExtra(EX_STEPS) ?: arrayOf()
        }
        ticks = 0
        if (bubble == null) show() else applyTexts()
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun card(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor("#12181C"))
        cornerRadius = dp(16).toFloat()
        setStroke(dp(1), Color.parseColor("#14B8A6"))
    }

    private fun pill(bg: String): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(bg)); cornerRadius = dp(12).toFloat()
    }

    private fun tv(text: String, size: Float, color: String, bold: Boolean): TextView =
        TextView(this).apply {
            this.text = text; textSize = size; setTextColor(Color.parseColor(color))
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun show() {
        try {
            wm = getSystemService(WINDOW_SERVICE) as WindowManager
            val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = card(); setPadding(dp(14), dp(14), dp(14), dp(14)) }

            val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val icon = ImageView(this).apply {
                try { setImageDrawable(packageManager.getApplicationIcon(packageName)) } catch (e: Exception) {}
            }
            head.addView(icon, LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(10) })
            line1 = tv("", 16f, "#EAF3F3", true)
            head.addView(line1, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(head)

            way = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, 0) }
            c.addView(way)

            line2 = tv("", 12f, "#8CA0A0", false).apply { setPadding(0, dp(4), 0, 0) }
            c.addView(line2)
            applyTexts()

            val row = LinearLayout(this).apply { setPadding(0, dp(10), 0, 0) }
            val back = tv(s(" Proqrama qayıt ", " Back to app "), 13f, "#EAF3F3", true).apply {
                background = pill("#1E2A26"); setPadding(dp(12), dp(7), dp(12), dp(7))
                setOnClickListener { backToApp() }
            }
            row.addView(back)
            val close = tv(s("   ✕ Bağla", "   ✕ Close"), 13f, "#8CA0A0", true).apply {
                setPadding(dp(12), dp(7), dp(8), dp(7)); setOnClickListener { stopSelf() }
            }
            row.addView(close)
            c.addView(row)

            val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                       else WindowManager.LayoutParams.TYPE_PHONE
            val lp = WindowManager.LayoutParams(
                minOf(resources.displayMetrics.widthPixels - dp(20), dp(360)),
                WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(56) }
            dragging(c, lp)
            wm?.addView(c, lp)
            bubble = c
            ui.postDelayed(poll, 1200)
        } catch (e: Exception) { stopSelf() }
    }

    private fun applyTexts() {
        val l1 = line1 ?: return
        drawWay()
        l1.setTextColor(Color.parseColor("#EAF3F3"))
        l1.text = title ?: s("👇  Siyahıda \"Owly\"-ni tap", "👇  Find \"Owly\" in the list")
        line2?.visibility = if (steps.isNotEmpty() && body == null) View.GONE else View.VISIBLE
        line2?.text = body ?: s("sonra açarı aç. \"Məhdudlaşdırılmış ayar\" çıxsa — OK bas və proqrama qayıt; sihirbaz növbəti addımı göstərəcək.", "then turn the switch on. If \"Restricted setting\" appears — tap OK and return to the app; the wizard will show the next step.")
    }

    /** Numbered way: ① section → ② Owly → ③ switch. */
    private fun drawWay() {
        val w = way ?: return
        w.removeAllViews()
        w.visibility = if (steps.isEmpty()) View.GONE else View.VISIBLE
        for (i in steps.indices) {
            if (i > 0) {
                val join = View(this).apply { setBackgroundColor(Color.parseColor("#2A4A44")) }
                w.addView(join, LinearLayout.LayoutParams(dp(2), dp(8)).apply { leftMargin = dp(11) })
            }
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val num = tv((i + 1).toString(), 13f, "#06201D", true).apply {
                gravity = Gravity.CENTER; background = pill("#14B8A6")
            }
            row.addView(num, LinearLayout.LayoutParams(dp(24), dp(24)))
            val t = tv(steps[i], 14f, "#EAF3F3", true).apply { setPadding(dp(10), 0, 0, 0) }
            row.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
            w.addView(row)
        }
    }

    private fun dragging(v: View, lp: WindowManager.LayoutParams) {
        v.setOnTouchListener(object : View.OnTouchListener {
            var ox = 0; var oy = 0; var tx = 0f; var ty = 0f
            override fun onTouch(view: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { ox = lp.x; oy = lp.y; tx = e.rawX; ty = e.rawY }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x = ox + (e.rawX - tx).toInt()
                        lp.y = maxOf(0, oy - (e.rawY - ty).toInt())
                        try { wm?.updateViewLayout(v, lp) } catch (ex: Exception) {}
                    }
                }
                return false
            }
        })
    }

    private val poll = object : Runnable {
        override fun run() {
            ticks++
            if (watch.isNotEmpty() && granted(this@OverlayGuide, watch)) {
                line1?.text = s("✓ İcazə verildi!", "✓ Granted!")
                line1?.setTextColor(Color.parseColor("#34D399"))
                way?.visibility = View.GONE
                line2?.visibility = View.VISIBLE
                line2?.text = s("İndi proqrama qayıt, sihirbaz növbəti addımı göstərəcək.", "Now return to the app; the wizard will show the next step.")
                ui.postDelayed({ stopSelf() }, 2200)
                return
            }
            if (ticks > 90) { stopSelf(); return }   // self-remove after ~110s
            ui.postDelayed(this, 1200)
        }
    }

    private fun backToApp() {
        try {
            startActivity(
                Intent(this, SetupWizardActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (e: Exception) {}
        stopSelf()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        try { if (bubble != null) wm?.removeView(bubble) } catch (e: Exception) {}
        bubble = null
        super.onDestroy()
    }
}

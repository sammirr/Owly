package com.owly.parent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlin.concurrent.thread

/**
 * Foreground service on the PARENT phone that watches the backend and raises a
 * local heads-up notification when a child receives a new cellular call
 * (incoming or missed). No Firebase/FCM is used — it polls the accumulating
 * calls feed every ~60s. On first run per child it only records a baseline, so
 * existing history is never announced.
 */
class AlertService : Service() {

    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Lang.init(this)
        startForegroundCompat()
        if (!running) { running = true; thread(name = "owly-alert") { loop() } }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    private fun loop() {
        val p = getSharedPreferences("owly", Context.MODE_PRIVATE)
        while (running) {
            try {
                // Not logged in yet → nothing to watch.
                val children = try { Api.children(applicationContext) } catch (e: Exception) { emptyList() }
                for (c in children) {
                    val key = "lastcall_${c.id}"
                    val last = p.getLong(key, -1L)
                    val calls = try { Api.calls(applicationContext, c.id) } catch (e: Exception) { continue }
                    if (last < 0L) {
                        // First time we see this child: baseline to the newest call so
                        // we never flood with old history.
                        val newest = calls.maxOfOrNull { it.ts } ?: 0L
                        p.edit().putLong(key, newest).apply()
                        continue
                    }
                    val fresh = calls.filter { (it.type == "in" || it.type == "missed") && it.ts > last }
                        .sortedBy { it.ts }
                    var maxTs = last
                    // Cap to the last few so a long offline gap doesn't spam.
                    for (call in fresh.takeLast(5)) {
                        notifyCall(c, call)
                        if (call.ts > maxTs) maxTs = call.ts
                    }
                    if (maxTs > last) p.edit().putLong(key, maxTs).apply()
                }
            } catch (e: Exception) {}
            try { Thread.sleep(60_000) } catch (e: InterruptedException) { break }
        }
    }

    private fun notifyCall(c: Api.Child, call: Api.CallRec) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                nm.createNotificationChannel(
                    NotificationChannel("owly_call", s("Zəng bildirişləri", "Call alerts"), NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val missed = call.type == "missed"
            val who = if (call.name.isNotBlank()) call.name else if (call.number.isNotBlank()) call.number else s("Naməlum", "Unknown")
            val typeLabel = if (missed) s("Buraxılmış zəng", "Missed call") else s("Gələn zəng", "Incoming call")
            val title = if (missed)
                s("📞 ${c.name}: buraxılmış zəng", "📞 ${c.name}: missed call")
            else
                s("📞 ${c.name}-ə zəng gəlir", "📞 Call to ${c.name}")
            val pi = android.app.PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 23) android.app.PendingIntent.FLAG_IMMUTABLE else 0)
            )
            val n = NotificationCompat.Builder(this, "owly_call")
                .setSmallIcon(R.drawable.owl)
                .setContentTitle(title)
                .setContentText("$typeLabel · $who")
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setColor(if (missed) 0xFFE0556A.toInt() else 0xFF2DD4A0.toInt())
                .setAutoCancel(true)
                .build()
            // Unique id per call so multiple alerts don't overwrite each other.
            nm.notify(("call" + c.id + "_" + call.ts).hashCode(), n)
        } catch (e: Exception) {}
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel("owly_alert_bg", s("İzləmə", "Monitoring"), NotificationManager.IMPORTANCE_MIN)
            )
        }
        val ongoing = NotificationCompat.Builder(this, "owly_alert_bg")
            .setSmallIcon(R.drawable.owl)
            .setContentTitle("Owly")
            .setContentText(s("Zəng bildirişləri aktiv", "Call alerts active"))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ONGOING_ID, ongoing, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ONGOING_ID, ongoing)
        }
    }

    companion object {
        private const val ONGOING_ID = 9100
        fun start(ctx: Context) {
            try {
                val i = Intent(ctx, AlertService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
            } catch (e: Exception) {}
        }
    }
}

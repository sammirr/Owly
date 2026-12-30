package com.owly.kids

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

    override fun onBind(intent: Intent?): IBinder? = null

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
        return START_STICKY
    }

    private fun startAsForeground(fromBackground: Boolean) {
        val channelId = "owly_sync"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(channelId) == null) {
                val ch = NotificationChannel(channelId, "Owly aktiv", NotificationManager.IMPORTANCE_LOW)
                ch.setShowBadge(false)
                nm.createNotificationChannel(ch)
            }
        }
        val notif: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Owly C aktiv")
            .setContentText("Ailə nəzarəti işləyir")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        // Wrap in try/catch: a disallowed background FGS start (or location type
        // without permission) would otherwise crash the service and crash-loop
        // under START_STICKY.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                // Only add the location type for a foreground start with permission.
                if (!fromBackground && Syncer.hasLocation(this)) {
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

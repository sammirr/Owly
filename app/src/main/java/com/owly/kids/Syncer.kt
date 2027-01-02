package com.owly.kids

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Tasks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Shared sync routine used by both the foreground service and the backup
 * WorkManager job. Sends usage, location, call log, SMS and installed apps,
 * and fetches the blocked-app list. Each part is guarded so one failure never
 * stops the rest.
 */
object Syncer {

    fun run(ctx: Context) {
        if (!ChildApi.isBound(ctx)) return

        // Screen-time / usage
        try {
            if (UsageRepository.hasUsageAccess(ctx)) {
                val usage = UsageRepository.todayUsage(ctx)
                val total = UsageRepository.totalScreenMillis(usage)
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                ChildApi.sendUsage(ctx, date, total, usage)
            }
        } catch (e: Exception) {}

        // Location (fresh fix if possible, else last known)
        try {
            if (hasLocation(ctx)) {
                val client = LocationServices.getFusedLocationProviderClient(ctx)
                var loc = try {
                    // HIGH_ACCURACY asks for a real GPS fix; BALANCED can be off by
                    // hundreds of metres (wifi/cell only) and showed the wrong place.
                    Tasks.await(client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token))
                } catch (e: Exception) { null }
                if (loc == null) loc = try { Tasks.await(client.lastLocation) } catch (e: Exception) { null }
                if (loc != null) ChildApi.sendLocation(ctx, loc.latitude, loc.longitude, System.currentTimeMillis() / 1000)
            }
        } catch (e: Exception) {}

        // Device status: battery + current Wi-Fi name (cheap, sent every cycle).
        try { ChildApi.sendStatus(ctx, Collectors.deviceStatus(ctx)) } catch (e: Exception) {}

        // Call log, SMS
        try { ChildApi.sendItems(ctx, "/child/calls", Collectors.calls(ctx)) } catch (e: Exception) {}
        try { ChildApi.sendItems(ctx, "/child/messages", Collectors.messages(ctx)) } catch (e: Exception) {}

        // Installed apps (with icons) — throttled: icons rarely change and the
        // payload is larger, so send at most every ~10 minutes.
        try {
            val p = ctx.getSharedPreferences("owly", Context.MODE_PRIVATE)
            if (System.currentTimeMillis() - p.getLong("apps_sent_at", 0L) > 600_000) {
                ChildApi.sendApps(ctx, Collectors.installedApps(ctx))
                p.edit().putLong("apps_sent_at", System.currentTimeMillis()).apply()
            }
        } catch (e: Exception) {}

        // Blocked-app list -> store for the BlockerService.
        // Only overwrite when the fetch succeeded (non-null); a failed fetch
        // must keep the previous list, never clear it.
        try {
            val blocked = ChildApi.fetchBlocked(ctx)
            if (blocked != null) {
                ctx.getSharedPreferences("owly", Context.MODE_PRIVATE).edit().putStringSet("blocked", blocked).apply()
            }
        } catch (e: Exception) {}

        // Protection PIN config
        try { ChildApi.fetchConfig(ctx) } catch (e: Exception) {}
    }

    fun hasLocation(ctx: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }
}

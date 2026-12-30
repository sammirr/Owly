package com.owly.kids

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Tasks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Runs periodically in the background: sends the screen-time report and the
 * location to the server. Only runs if the device is bound (paired).
 */
class SyncWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result {
        val ctx = applicationContext
        if (!ChildApi.isBound(ctx)) return Result.success()

        // Screen-time / usage report
        try {
            if (UsageRepository.hasUsageAccess(ctx)) {
                val usage = UsageRepository.todayUsage(ctx)
                val total = UsageRepository.totalScreenMillis(usage)
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                ChildApi.sendUsage(ctx, date, total, usage)
            }
        } catch (e: Exception) { /* retry next time */ }

        // Location
        try {
            val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
            val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)
            if (fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED) {
                val client = LocationServices.getFusedLocationProviderClient(ctx)
                val loc = Tasks.await(client.lastLocation)
                if (loc != null) {
                    ChildApi.sendLocation(ctx, loc.latitude, loc.longitude, System.currentTimeMillis() / 1000)
                }
            }
        } catch (e: Exception) { /* skip */ }

        return Result.success()
    }
}

package com.owly.kids

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import java.util.Calendar

/**
 * Tətbiq istifadə məlumatını Android-in rəsmi UsageStatsManager API-si ilə toplayır.
 * Heç bir gizli iş yoxdur — yalnız sistemin verdiyi statistika oxunur.
 */
data class AppUsage(
    val packageName: String,
    val label: String,
    val foregroundMillis: Long
)

object UsageRepository {

    /** İstifadəçi "Usage access" icazəsini verib-vermədiyini yoxlayır. */
    fun hasUsageAccess(context: Context): Boolean {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                now - 1000L * 60 * 60,
                now
            )
            stats != null && stats.isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }

    /** Bu günün tətbiq üzrə istifadəsini qaytarır (çox istifadədən aza doğru sıralanmış). */
    fun todayUsage(context: Context): List<AppUsage> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val pm = context.packageManager
        val start = startOfToday()
        val end = System.currentTimeMillis()

        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) ?: emptyList()

        // Eyni paket bir neçə dəfə gələ bilər — cəmləyirik.
        val totals = HashMap<String, Long>()
        for (s in stats) {
            if (s.totalTimeInForeground > 0) {
                totals[s.packageName] = (totals[s.packageName] ?: 0L) + s.totalTimeInForeground
            }
        }

        val result = ArrayList<AppUsage>()
        for ((pkg, millis) in totals) {
            if (millis < 1000) continue // 1 saniyədən az olanları atırıq
            result.add(AppUsage(pkg, appLabel(pm, pkg), millis))
        }
        result.sortByDescending { it.foregroundMillis }
        return result
    }

    fun totalScreenMillis(usage: List<AppUsage>): Long =
        usage.sumOf { it.foregroundMillis }

    private fun appLabel(pm: PackageManager, pkg: String): String {
        return try {
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString()
        } catch (e: Exception) {
            pkg
        }
    }

    private fun startOfToday(): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }
}

package com.owly.kids

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import java.util.Calendar

/**
 * Collects app-usage data via Android's official UsageStatsManager API.
 * Nothing hidden — only the stats the system exposes are read.
 */
data class AppUsage(
    val packageName: String,
    val label: String,
    val foregroundMillis: Long
)

object UsageRepository {

    /** Whether the user has granted the special "Usage access" permission. */
    fun hasUsageAccess(context: Context): Boolean {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val now = System.currentTimeMillis()
            // Probe a 24h window, not 1h: right after boot or just past local midnight
            // a 1h window can be empty and wrongly report "no usage access".
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                now - 1000L * 60 * 60 * 24,
                now
            )
            stats != null && stats.isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }

    /** Returns today's per-app usage, sorted from most to least used. */
    fun todayUsage(context: Context): List<AppUsage> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val pm = context.packageManager
        val start = startOfToday()
        val end = System.currentTimeMillis()

        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end) ?: emptyList()

        // The same package can appear multiple times — aggregate it.
        val totals = HashMap<String, Long>()
        for (s in stats) {
            if (s.totalTimeInForeground > 0) {
                totals[s.packageName] = (totals[s.packageName] ?: 0L) + s.totalTimeInForeground
            }
        }

        val result = ArrayList<AppUsage>()
        for ((pkg, millis) in totals) {
            if (millis < 1000) continue // skip anything under 1 second
            result.add(AppUsage(pkg, appLabel(pm, pkg), millis))
        }
        result.sortByDescending { it.foregroundMillis }
        return result
    }

    fun totalScreenMillis(usage: List<AppUsage>): Long =
        usage.sumOf { it.foregroundMillis }

    /** Today's foreground time (ms) for one package — used for per-app limits. */
    fun todayUsageForPkg(context: Context, pkg: String): Long {
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfToday(), System.currentTimeMillis()) ?: return 0L
            stats.filter { it.packageName == pkg }.sumOf { it.totalTimeInForeground }
        } catch (e: Exception) { 0L }
    }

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

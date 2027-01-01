package com.owly.kids

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * OEM detection + per-device deep-links and status checks for the setup wizard.
 * All code/comments are English; the user-facing step text lives in the wizard UI.
 *
 * We can only DEEP-LINK to each settings screen and re-check state on resume;
 * none of these toggles can be flipped programmatically. Every explicit OEM
 * component is tried in order and falls back to the app-details page.
 */
object OemGuide {

    enum class Oem { SAMSUNG, XIAOMI, OPPO, ONEPLUS, REALME, VIVO, HUAWEI, HONOR, MOTOROLA, PIXEL, ASUS, OTHER }

    fun oem(): Oem {
        val m = Build.MANUFACTURER.lowercase()
        val b = Build.BRAND.lowercase()
        return when {
            m.contains("samsung") -> Oem.SAMSUNG
            m.contains("xiaomi") || b.contains("redmi") || b.contains("poco") -> Oem.XIAOMI
            m.contains("oneplus") -> Oem.ONEPLUS
            m.contains("oppo") -> Oem.OPPO
            m.contains("realme") -> Oem.REALME
            m.contains("vivo") -> Oem.VIVO
            m.contains("honor") -> Oem.HONOR
            m.contains("huawei") -> Oem.HUAWEI
            m.contains("motorola") -> Oem.MOTOROLA
            m.contains("google") -> Oem.PIXEL
            m.contains("asus") -> Oem.ASUS
            else -> Oem.OTHER
        }
    }

    fun deviceLabel(): String = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"

    /** OEMs that ship an autostart/background-run manager worth guiding the user to. */
    fun hasAutostart(): Boolean = when (oem()) {
        Oem.XIAOMI, Oem.OPPO, Oem.ONEPLUS, Oem.REALME, Oem.VIVO, Oem.HUAWEI, Oem.HONOR, Oem.ASUS -> true
        else -> false
    }

    // ---------- open helpers ----------

    /** True if some installed activity can handle [i] on this device. Used to hide
     *  or reroute a settings step whose screen doesn't exist on this OEM. */
    fun pageExists(ctx: Context, i: Intent): Boolean =
        try { i.resolveActivity(ctx.packageManager) != null } catch (e: Exception) { false }

    private fun start(ctx: Context, i: Intent): Boolean = try {
        // Only force NEW_TASK when launching from a non-Activity context (e.g. the
        // overlay service). From an Activity, NEW_TASK can send Back to the launcher
        // instead of the wizard, delaying the on-resume refresh.
        if (ctx !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (i.resolveActivity(ctx.packageManager) != null) { ctx.startActivity(i); true } else false
    } catch (e: Exception) { false }

    fun openAppDetails(ctx: Context) {
        start(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    }

    fun openAccessibility(ctx: Context) {
        if (!start(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) openAppDetails(ctx)
    }

    fun openUsage(ctx: Context) {
        if (!start(ctx, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))) openAppDetails(ctx)
    }

    fun openOverlay(ctx: Context) {
        if (!start(ctx, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))) openAppDetails(ctx)
    }

    fun openNotifAccess(ctx: Context) {
        val comp = ComponentName(ctx, OwlyNotificationListener::class.java).flattenToString()
        if (Build.VERSION.SDK_INT >= 30) {
            val i = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, comp)
            if (start(ctx, i)) return
        }
        if (!start(ctx, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) openAppDetails(ctx)
    }

    fun openBattery(ctx: Context) {
        @Suppress("BatteryLife")
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
        if (start(ctx, direct)) return
        if (!start(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) openAppDetails(ctx)
    }

    /** Background location: app-details → Permissions → Location → "Allow all the time". */
    fun openLocation(ctx: Context) = openAppDetails(ctx)

    fun openAutostart(ctx: Context) {
        for (c in autostartComponents(oem())) {
            if (start(ctx, Intent().setComponent(ComponentName(c.first, c.second)))) return
        }
        openAppDetails(ctx)
    }

    private fun autostartComponents(o: Oem): List<Pair<String, String>> = when (o) {
        Oem.XIAOMI -> listOf(
            "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
            // HyperOS (MIUI successor) renamed the activity; try it as a fallback.
            "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutostartManagementActivity"
        )
        Oem.OPPO, Oem.REALME -> listOf(
            "com.oplus.battery" to "com.oplus.startupapp.view.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity"
        )
        // OnePlus dropped the old com.oneplus.security ChainLaunch activity on modern
        // OxygenOS; it now shares OPPO/ColorOS (com.coloros.safecenter / com.oplus.battery).
        Oem.ONEPLUS -> listOf(
            "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
            "com.oplus.battery" to "com.oplus.startupapp.view.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity"
        )
        Oem.VIVO -> listOf(
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
        )
        Oem.HUAWEI, Oem.HONOR -> listOf(
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity"
        )
        Oem.ASUS -> listOf("com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity")
        else -> emptyList()
    }

    // ---------- status checks ----------

    fun canOverlay(ctx: Context) = try { Settings.canDrawOverlays(ctx) } catch (e: Exception) { false }

    fun notifAccessOn(ctx: Context) =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun batteryUnrestricted(ctx: Context): Boolean = try {
        (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)
    } catch (e: Exception) { false }

    fun hasBackgroundLocation(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun postNotifGranted(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

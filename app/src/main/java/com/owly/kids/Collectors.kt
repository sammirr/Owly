package com.owly.kids

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.CallLog
import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * Reads call log, SMS and installed apps (with the needed permissions granted).
 * Each reader is wrapped in try/catch so a missing permission never crashes sync.
 */
object Collectors {

    fun calls(ctx: Context, limit: Int = 50): JSONArray {
        val arr = JSONArray()
        try {
            val cols = arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE)
            ctx.contentResolver.query(CallLog.Calls.CONTENT_URI, cols, null, null, CallLog.Calls.DATE + " DESC")?.use { cur ->
                var n = 0
                while (cur.moveToNext() && n < limit) {
                    val type = when (cur.getInt(2)) {
                        CallLog.Calls.INCOMING_TYPE -> "in"
                        CallLog.Calls.OUTGOING_TYPE -> "out"
                        CallLog.Calls.MISSED_TYPE -> "missed"
                        else -> "other"
                    }
                    arr.put(JSONObject()
                        .put("name", cur.getString(0) ?: "")
                        .put("number", cur.getString(1) ?: "")
                        .put("type", type)
                        .put("duration", cur.getLong(3))
                        .put("ts", cur.getLong(4)))
                    n++
                }
            }
        } catch (e: Exception) { /* no permission or no provider */ }
        return arr
    }

    fun messages(ctx: Context, limit: Int = 50): JSONArray {
        val arr = JSONArray()
        try {
            val uri = Uri.parse("content://sms")
            val cols = arrayOf("address", "body", "date", "type")
            ctx.contentResolver.query(uri, cols, null, null, "date DESC")?.use { cur ->
                var n = 0
                while (cur.moveToNext() && n < limit) {
                    val body = cur.getString(1) ?: ""
                    val type = if (cur.getInt(3) == 2) "sent" else "in"
                    arr.put(JSONObject()
                        .put("number", cur.getString(0) ?: "")
                        .put("snippet", if (body.length > 80) body.substring(0, 80) else body)
                        .put("type", type)
                        .put("ts", cur.getLong(2)))
                    n++
                }
            }
        } catch (e: Exception) { /* no permission */ }
        return arr
    }

    /** User-installed apps (system apps excluded), label + package. */
    fun installedApps(ctx: Context): JSONArray {
        val arr = JSONArray()
        try {
            val pm = ctx.packageManager
            val apps = pm.getInstalledApplications(0)
            for (ai in apps) {
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val launchable = pm.getLaunchIntentForPackage(ai.packageName) != null
                if (isSystem && !launchable) continue
                if (ai.packageName == ctx.packageName) continue
                arr.put(JSONObject()
                    .put("pkg", ai.packageName)
                    .put("label", pm.getApplicationLabel(ai).toString())
                    .put("icon", iconB64(pm, ai.packageName)))
            }
        } catch (e: Exception) { /* ignore */ }
        return arr
    }

    /**
     * Current battery level (%), charging flag and Wi-Fi network name (SSID).
     * Each part is guarded; unknown values fall back to -1 / false / "".
     * SSID needs location permission and location services on (Android 9+);
     * when unavailable it is simply "", which the parent shows as "Wi-Fi yox".
     */
    fun deviceStatus(ctx: Context): JSONObject {
        val o = JSONObject().put("battery", -1).put("charging", false).put("wifi", "")
        try {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
            val lvl = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (lvl in 0..100) o.put("battery", lvl)
            val status = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            if (status != null) {
                val plugged = status.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0)
                o.put("charging", plugged != 0)
                if (o.getInt("battery") < 0) {
                    val l = status.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
                    val sc = status.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
                    if (l >= 0 && sc > 0) o.put("battery", (l * 100) / sc)
                }
            }
        } catch (e: Exception) {}
        try {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
            @Suppress("DEPRECATION")
            val info = wm.connectionInfo
            var ssid = info?.ssid ?: ""
            // WifiInfo wraps the SSID in quotes; "<unknown ssid>" means no permission / not connected.
            if (ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length >= 2)
                ssid = ssid.substring(1, ssid.length - 1)
            if (ssid.isBlank() || ssid.contains("unknown", ignoreCase = true) || ssid == "02:00:00:00:00:00")
                ssid = ""
            o.put("wifi", ssid)
        } catch (e: Exception) {}
        return o
    }

    /** 48px base64 PNG of an app icon (empty string on failure). */
    private fun iconB64(pm: PackageManager, pkg: String): String {
        return try {
            val d = pm.getApplicationIcon(pkg)
            val size = 48
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            d.setBounds(0, 0, size, size)
            d.draw(canvas)
            val bos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) { "" }
    }
}

package com.owly.kids

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Owly backend client (child side).
 * Binds with a pairing code, then reports data using the device token.
 */
object ChildApi {
    const val DEFAULT_BASE = "http://31.57.156.77:8700"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("owly", Context.MODE_PRIVATE)
    fun baseUrl(ctx: Context) = prefs(ctx).getString("base_url", DEFAULT_BASE) ?: DEFAULT_BASE
    fun deviceToken(ctx: Context): String? = prefs(ctx).getString("device_token", null)
    fun isBound(ctx: Context) = deviceToken(ctx) != null
    fun setBound(ctx: Context, token: String, childId: Int) =
        prefs(ctx).edit().putString("device_token", token).putInt("child_id", childId).apply()
    fun unbind(ctx: Context) = prefs(ctx).edit().remove("device_token").remove("child_id").apply()

    data class ApiException(val msgText: String) : Exception(msgText)

    private fun post(ctx: Context, path: String, body: JSONObject): String {
        val conn = (URL(baseUrl(ctx) + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000; readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val detail = try { JSONObject(text).optString("detail", text) } catch (e: Exception) { text }
                throw ApiException(detail.ifBlank { s("Xəta ($code)", "Error ($code)") })
            }
            return text
        } finally {
            try { conn.disconnect() } catch (e: Exception) {}
        }
    }

    /** Binds with the pairing code; on success stores the device token. */
    fun bind(ctx: Context, code: String, deviceName: String) {
        val r = JSONObject(post(ctx, "/child/bind",
            JSONObject().put("code", code).put("device_name", deviceName)))
        setBound(ctx, r.getString("device_token"), r.getInt("child_id"))
    }

    fun sendUsage(ctx: Context, date: String, totalMs: Long, apps: List<AppUsage>) {
        val token = deviceToken(ctx) ?: return
        val arr = JSONArray()
        apps.take(50).forEach { arr.put(JSONObject().put("pkg", it.packageName).put("label", it.label).put("ms", it.foregroundMillis)) }
        post(ctx, "/child/usage", JSONObject()
            .put("device_token", token).put("date", date).put("total_ms", totalMs).put("apps", arr))
    }

    fun sendLocation(ctx: Context, lat: Double, lng: Double, ts: Long) {
        val token = deviceToken(ctx) ?: return
        post(ctx, "/child/location", JSONObject()
            .put("device_token", token).put("lat", lat).put("lng", lng).put("ts", ts))
    }

    fun sendItems(ctx: Context, path: String, items: JSONArray) {
        val token = deviceToken(ctx) ?: return
        post(ctx, path, JSONObject().put("device_token", token).put("items", items))
    }

    fun sendStatus(ctx: Context, status: JSONObject) {
        val token = deviceToken(ctx) ?: return
        post(ctx, "/child/status", JSONObject()
            .put("device_token", token)
            .put("battery", status.optInt("battery", -1))
            .put("charging", status.optBoolean("charging", false))
            .put("wifi", status.optString("wifi", "")))
    }

    fun sendApps(ctx: Context, items: JSONArray) {
        val token = deviceToken(ctx) ?: return
        post(ctx, "/child/apps", JSONObject().put("device_token", token).put("apps", items))
    }

    /**
     * Fetches the package names the parent has blocked.
     * Returns null on any failure (no token, HTTP error, exception) so callers
     * can keep the previously stored list instead of wiping it — a transient
     * network error must NOT unblock every app. An empty set is a valid answer
     * ("parent blocked nothing") and is distinct from null.
     */
    fun fetchBlocked(ctx: Context): Set<String>? {
        val token = deviceToken(ctx) ?: return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(baseUrl(ctx) + "/child/blocked?device_token=$token").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 15000; readTimeout = 15000
            }
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONObject(text).optJSONArray("packages") ?: JSONArray()
            val set = HashSet<String>()
            for (i in 0 until arr.length()) set.add(arr.getString(i))
            set
        } catch (e: Exception) { null }
        finally { try { conn?.disconnect() } catch (e: Exception) {} }
    }

    /**
     * Fetches protection config (parent PIN). Returns null on failure so the
     * caller keeps the last known PIN. Stores pin/protect into prefs for the
     * BlockerService to read.
     */
    fun fetchConfig(ctx: Context): Boolean? {
        val token = deviceToken(ctx) ?: return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(baseUrl(ctx) + "/child/config?device_token=$token").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 15000; readTimeout = 15000
            }
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            applyConfig(ctx, JSONObject(text))
        } catch (e: Exception) { null }
        finally { try { conn?.disconnect() } catch (e: Exception) {} }
    }

    /**
     * Long-poll the backend: the server holds the connection open until a parent
     * command arrives (the child's `rev` changes) or ~25s pass, then returns the
     * full config. This makes remote commands (lock, ring, live screen, PIN
     * re-lock, limits) take about one network round-trip instead of a polling
     * interval. Returns the config's protect flag, or null on failure (so the
     * caller backs off briefly and reconnects).
     */
    fun waitConfig(ctx: Context): Boolean? {
        val token = deviceToken(ctx) ?: return null
        val rev = prefs(ctx).getInt("config_rev", 0)
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(baseUrl(ctx) + "/child/wait?device_token=$token&rev=$rev").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"; connectTimeout = 15000; readTimeout = 35000  // > server's 25s hold
            }
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            applyConfig(ctx, JSONObject(text))
        } catch (e: Exception) { null }
        finally { try { conn?.disconnect() } catch (e: Exception) {} }
    }

    /**
     * Writes a config payload (from /child/config or /child/wait) into prefs and
     * detects a remote PIN change. When the parent changes the PIN, any active
     * unlock window must end immediately and the child must re-lock with the NEW
     * PIN at once (even inside the 2-minute grace). Only a change of an existing
     * PIN counts — not the initial setup. The re-lock itself is performed by
     * BlockerService (an accessibility service can launch an activity from the
     * background; a plain service cannot), triggered via the pin_relock flag.
     */
    private fun applyConfig(ctx: Context, o: JSONObject): Boolean {
        val pin = o.optString("pin", "")
        val protect = o.optBoolean("protect", false)
        val screenOn = o.optBoolean("screen_on", false)
        val locked = o.optBoolean("locked", false)
        val ringAt = o.optLong("ring_at", 0L)
        val limits = o.optJSONObject("limits")?.toString() ?: "{}"
        val rev = o.optInt("rev", prefs(ctx).getInt("config_rev", 0))
        val oldPin = prefs(ctx).getString("protect_pin", "") ?: ""
        val pinChanged = protect && pin.isNotEmpty() && oldPin.isNotEmpty() && pin != oldPin
        prefs(ctx).edit()
            .putString("protect_pin", pin)
            .putBoolean("protect_on", protect)
            .putBoolean("screen_on", screenOn)
            .putBoolean("locked", locked)
            .putLong("ring_at", ringAt)
            .putString("app_limits", limits)
            .putInt("config_rev", rev)
            .apply {
                if (pinChanged) {
                    putLong("protect_grace_until", 0L)   // cancel the open 2-min window
                    putBoolean("pin_relock", true)       // ask BlockerService to re-lock now
                }
            }
            .apply()
        return protect
    }

    /** Whether the parent has requested the live screen (read from prefs). */
    fun screenRequested(ctx: Context): Boolean = prefs(ctx).getBoolean("screen_on", false)

    /** Uploads one screen frame (base64 JPEG). */
    fun sendScreen(ctx: Context, b64: String) {
        val token = deviceToken(ctx) ?: return
        post(ctx, "/child/screen", JSONObject()
            .put("device_token", token).put("img", b64).put("ts", System.currentTimeMillis() / 1000))
    }
}

package com.owly.parent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Owly backend client (parent side).
 * The server address is fixed; it can later be changed from Settings.
 */
object Api {
    // keyubu VPS — HTTPS qurulandan sonra https://owly.nxy.io olacaq
    const val DEFAULT_BASE = "http://31.57.156.77:8700"

    fun baseUrl(ctx: Context): String =
        prefs(ctx).getString("base_url", DEFAULT_BASE) ?: DEFAULT_BASE

    fun setBaseUrl(ctx: Context, url: String) =
        prefs(ctx).edit().putString("base_url", url).apply()

    fun token(ctx: Context): String? = prefs(ctx).getString("token", null)
    fun setToken(ctx: Context, t: String?) = prefs(ctx).edit().putString("token", t).apply()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("owly", Context.MODE_PRIVATE)

    data class Child(
        val id: Int, val name: String, val lastSeen: Long,
        val lat: Double?, val lng: Double?, val locTs: Long?
    )

    data class ApiException(val msgText: String) : Exception(msgText)

    private fun request(ctx: Context, method: String, path: String, body: JSONObject? = null, auth: Boolean = false): String {
        val conn = (URL(baseUrl(ctx) + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            if (auth) token(ctx)?.let { setRequestProperty("Authorization", it) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        if (body != null) conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            val detail = try { JSONObject(text).optString("detail", text) } catch (e: Exception) { text }
            throw ApiException(detail.ifBlank { "Xəta ($code)" })
        }
        return text
    }

    fun register(ctx: Context, user: String, pass: String): String {
        val r = JSONObject(request(ctx, "POST", "/parent/register",
            JSONObject().put("username", user).put("password", pass)))
        val t = r.getString("token"); setToken(ctx, t); return t
    }

    fun login(ctx: Context, user: String, pass: String): String {
        val r = JSONObject(request(ctx, "POST", "/parent/login",
            JSONObject().put("username", user).put("password", pass)))
        val t = r.getString("token"); setToken(ctx, t); return t
    }

    fun newPairCode(ctx: Context): String {
        val r = JSONObject(request(ctx, "POST", "/parent/pair/new", JSONObject(), auth = true))
        return r.getString("code")
    }

    fun children(ctx: Context): List<Child> {
        val r = JSONObject(request(ctx, "GET", "/parent/children", auth = true))
        val arr: JSONArray = r.getJSONArray("children")
        val out = ArrayList<Child>()
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            out.add(
                Child(
                    c.getInt("id"), c.getString("name"), c.optLong("last_seen", 0),
                    if (c.isNull("last_lat")) null else c.getDouble("last_lat"),
                    if (c.isNull("last_lng")) null else c.getDouble("last_lng"),
                    if (c.isNull("last_loc_ts")) null else c.getLong("last_loc_ts")
                )
            )
        }
        return out
    }

    data class AppTime(val label: String, val ms: Long)
    data class DayUsage(val date: String, val totalMs: Long, val apps: List<AppTime>)

    /** Recent days of screen time + per-app, most recent day first. */
    fun usageDetailed(ctx: Context, childId: Int): List<DayUsage> {
        val r = JSONObject(request(ctx, "GET", "/parent/child/$childId/usage", auth = true))
        val arr = r.getJSONArray("usage")
        val out = ArrayList<DayUsage>()
        for (i in 0 until arr.length()) {
            val u = arr.getJSONObject(i)
            val appsArr = u.optJSONArray("apps") ?: JSONArray()
            val apps = ArrayList<AppTime>()
            for (j in 0 until appsArr.length()) {
                val a = appsArr.getJSONObject(j)
                apps.add(AppTime(a.optString("label", a.optString("pkg", "?")), a.optLong("ms", 0)))
            }
            apps.sortByDescending { it.ms }
            out.add(DayUsage(u.getString("date"), u.optLong("total_ms", 0), apps))
        }
        return out
    }
}

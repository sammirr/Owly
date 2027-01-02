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
        val lat: Double?, val lng: Double?, val locTs: Long?,
        val locked: Boolean = false,
        val battery: Int = -1, val charging: Boolean = false,
        val wifi: String = "", val statusTs: Long = 0
    )

    data class ApiException(val msgText: String, val code: Int = 0) : Exception(msgText)

    // Parse a response body as JSON, surfacing a non-JSON 200 as ApiException instead of an uncaught JSONException.
    private fun parseObj(text: String): JSONObject =
        try { JSONObject(text) } catch (e: Exception) { throw ApiException(s("Serverdən düzgün cavab gəlmədi", "Server returned an invalid response")) }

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
            throw ApiException(detail.ifBlank { s("Xəta ($code)", "Error ($code)") }, code)
        }
        return text
    }

    fun register(ctx: Context, user: String, pass: String): String {
        val r = parseObj(request(ctx, "POST", "/parent/register",
            JSONObject().put("username", user).put("password", pass)))
        val t = r.optString("token", "")
        if (t.isBlank()) throw ApiException(s("Token alınmadı", "Couldn't get token"))
        setToken(ctx, t); return t
    }

    fun login(ctx: Context, user: String, pass: String): String {
        val r = parseObj(request(ctx, "POST", "/parent/login",
            JSONObject().put("username", user).put("password", pass)))
        val t = r.optString("token", "")
        if (t.isBlank()) throw ApiException(s("Token alınmadı", "Couldn't get token"))
        setToken(ctx, t); return t
    }

    fun newPairCode(ctx: Context): String {
        val r = parseObj(request(ctx, "POST", "/parent/pair/new", JSONObject(), auth = true))
        val code = r.optString("code", "")
        if (code.isBlank()) throw ApiException(s("Kod alınmadı", "Couldn't get code"))
        return code
    }

    fun renameChild(ctx: Context, childId: Int, name: String) {
        request(ctx, "POST", "/parent/child/$childId/rename", JSONObject().put("name", name), auth = true)
    }

    fun deleteChild(ctx: Context, childId: Int) {
        request(ctx, "DELETE", "/parent/child/$childId", auth = true)
    }

    /** Protection PIN — required on the child to uninstall or change settings. */
    fun getPin(ctx: Context): String =
        JSONObject(request(ctx, "GET", "/parent/pin", auth = true)).optString("pin", "")

    fun setPin(ctx: Context, pin: String) {
        request(ctx, "POST", "/parent/pin", JSONObject().put("pin", pin), auth = true)
    }

    /** Live screen: toggle the request, and fetch the latest frame. */
    fun screenRequest(ctx: Context, childId: Int, on: Boolean) {
        request(ctx, "POST", "/parent/child/$childId/screen_request", JSONObject().put("on", on), auth = true)
    }

    data class Screen(val img: String, val ts: Long)
    fun screen(ctx: Context, childId: Int): Screen {
        val o = JSONObject(request(ctx, "GET", "/parent/child/$childId/screen", auth = true))
        return Screen(o.optString("img", ""), o.optLong("ts", 0))
    }

    fun children(ctx: Context): List<Child> {
        val r = JSONObject(request(ctx, "GET", "/parent/children", auth = true))
        val arr: JSONArray = r.optJSONArray("children") ?: JSONArray()
        val out = ArrayList<Child>()
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            out.add(
                Child(
                    c.getInt("id"), c.getString("name"), c.optLong("last_seen", 0),
                    if (c.isNull("last_lat")) null else c.getDouble("last_lat"),
                    if (c.isNull("last_lng")) null else c.getDouble("last_lng"),
                    if (c.isNull("last_loc_ts")) null else c.getLong("last_loc_ts"),
                    c.optInt("locked", 0) == 1,
                    c.optInt("battery", -1), c.optInt("charging", 0) == 1,
                    c.optString("wifi", ""), c.optLong("status_ts", 0)
                )
            )
        }
        return out
    }

    fun setLock(ctx: Context, childId: Int, on: Boolean) {
        request(ctx, "POST", "/parent/child/$childId/lock", JSONObject().put("on", on), auth = true)
    }
    fun ring(ctx: Context, childId: Int) {
        request(ctx, "POST", "/parent/child/$childId/ring", JSONObject(), auth = true)
    }
    /**
     * A per-app limit: an optional daily-minute cap AND/OR a time window
     * (selected weekdays + start/end hour). days are 0=Mon..6=Sun; an empty set
     * means every day. winOn marks whether the time window is active.
     */
    data class AppLimit(
        val min: Int = 0,
        val winOn: Boolean = false,
        val days: Set<Int> = emptySet(),
        val start: String = "18:00",
        val end: String = "19:00"
    ) {
        val isEmpty: Boolean get() = min <= 0 && !winOn
    }

    fun getLimits(ctx: Context, childId: Int): Map<String, AppLimit> {
        val r = JSONObject(request(ctx, "GET", "/parent/child/$childId/limits", auth = true))
        val o = r.optJSONObject("limits") ?: return emptyMap()
        val m = HashMap<String, AppLimit>()
        for (k in o.keys()) {
            val v = o.opt(k)
            if (v is JSONObject) {
                val days = HashSet<Int>()
                v.optJSONArray("days")?.let { arr -> for (i in 0 until arr.length()) days.add(arr.optInt(i)) }
                val start = v.optString("start", "")
                val end = v.optString("end", "")
                val winOn = start.isNotEmpty() && end.isNotEmpty()
                m[k] = AppLimit(
                    min = v.optInt("min", 0),
                    winOn = winOn,
                    days = days,
                    start = if (start.isNotEmpty()) start else "18:00",
                    end = if (end.isNotEmpty()) end else "19:00"
                )
            } else {
                m[k] = AppLimit(min = o.optInt(k, 0))
            }
        }
        return m
    }

    fun setLimits(ctx: Context, childId: Int, limits: Map<String, AppLimit>) {
        val lim = JSONObject()
        for ((k, v) in limits) {
            when {
                v.winOn -> {
                    val obj = JSONObject().put("win", 1).put("start", v.start).put("end", v.end)
                    if (v.min > 0) obj.put("min", v.min)
                    val arr = org.json.JSONArray()
                    for (d in v.days.sorted()) arr.put(d)
                    obj.put("days", arr)
                    lim.put(k, obj)
                }
                v.min > 0 -> lim.put(k, v.min) // legacy compact form
                // else: no limit -> omit
            }
        }
        request(ctx, "POST", "/parent/child/$childId/limits", JSONObject().put("limits", lim), auth = true)
    }

    data class AppTime(val label: String, val ms: Long)
    data class DayUsage(val date: String, val totalMs: Long, val apps: List<AppTime>)

    /** Recent days of screen time + per-app, most recent day first. */
    fun usageDetailed(ctx: Context, childId: Int): List<DayUsage> {
        val r = JSONObject(request(ctx, "GET", "/parent/child/$childId/usage", auth = true))
        val arr = r.optJSONArray("usage") ?: JSONArray()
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

    data class CallRec(val name: String, val number: String, val type: String, val duration: Long, val ts: Long, val key: String = "")
    data class MsgRec(val number: String, val snippet: String, val type: String, val ts: Long, val key: String = "")
    data class AppRec(val label: String, val pkg: String, val icon: String = "")

    fun calls(ctx: Context, childId: Int): List<CallRec> {
        val arr = JSONObject(request(ctx, "GET", "/parent/child/$childId/calls", auth = true)).optJSONArray("calls") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            CallRec(o.optString("name", ""), o.optString("number", ""), o.optString("type", "other"), o.optLong("duration", 0), o.optLong("ts", 0), o.optString("key", ""))
        }
    }

    fun messages(ctx: Context, childId: Int): List<MsgRec> {
        val arr = JSONObject(request(ctx, "GET", "/parent/child/$childId/messages", auth = true)).optJSONArray("messages") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            MsgRec(o.optString("number", ""), o.optString("snippet", ""), o.optString("type", "in"), o.optLong("ts", 0), o.optString("key", ""))
        }
    }

    data class NotifRec(val pkg: String, val app: String, val title: String, val text: String, val ts: Long, val key: String = "")
    fun notifications(ctx: Context, childId: Int): List<NotifRec> {
        val arr = JSONObject(request(ctx, "GET", "/parent/child/$childId/notifications", auth = true)).optJSONArray("notifications") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            NotifRec(o.optString("pkg", ""), o.optString("app", "?"),
                o.optString("title", ""), o.optString("text", ""), o.optLong("ts", 0), o.optString("key", ""))
        }
    }

    /** Delete selected feed items (kind = "calls" | "messages" | "notifications")
     *  by their keys. Server-side only; does not touch the child device. */
    fun feedDelete(ctx: Context, childId: Int, kind: String, keys: List<String>) {
        val arr = JSONArray(); for (k in keys) arr.put(k)
        request(ctx, "POST", "/parent/child/$childId/feed/$kind/delete", JSONObject().put("keys", arr), auth = true)
    }

    /** Clear a whole feed. Items at/older than now won't return on the next sync. */
    fun feedClear(ctx: Context, childId: Int, kind: String) {
        request(ctx, "POST", "/parent/child/$childId/feed/$kind/clear", JSONObject(), auth = true)
    }

    fun apps(ctx: Context, childId: Int): List<AppRec> {
        val arr = JSONObject(request(ctx, "GET", "/parent/child/$childId/apps", auth = true)).optJSONArray("apps") ?: JSONArray()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            AppRec(o.optString("label", o.optString("pkg", "?")), o.optString("pkg", ""), o.optString("icon", ""))
        }.sortedBy { it.label.lowercase() }
    }

    fun blocked(ctx: Context, childId: Int): Set<String> {
        val arr = JSONObject(request(ctx, "GET", "/parent/child/$childId/blocked", auth = true)).optJSONArray("packages") ?: JSONArray()
        return (0 until arr.length()).map { arr.getString(it) }.toHashSet()
    }

    fun setBlocked(ctx: Context, childId: Int, packages: Set<String>) {
        val body = JSONObject().put("packages", JSONArray(packages.toList()))
        request(ctx, "POST", "/parent/child/$childId/blocked", body, auth = true)
    }
}

package com.owly.kids

import android.app.Notification
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Captures notifications posted on the child device (WhatsApp, Instagram,
 * Telegram, SMS, ...) so the parent can see who is messaging the child while
 * they are away. Transparent: the child sees Owly is installed and that
 * notification access is granted.
 *
 * Notifications stream in one at a time, so we buffer them and flush the batch
 * to the backend every few seconds to avoid a request per notification.
 */
class OwlyNotificationListener : NotificationListenerService() {

    private val buffer = ArrayList<JSONObject>()
    private val lock = Object()
    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var flushScheduled = false
    private val flushRunnable = Runnable { flush() }

    // Dedup: drop an identical notification re-posted within a short window
    // (messaging apps re-post the same notification repeatedly on content change).
    private val recentKeys = HashMap<String, Long>()
    private val dedupWindowMs = 5000L

    private fun prefs() = getSharedPreferences("owly", Context.MODE_PRIVATE)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val pkg = sbn.packageName ?: return

        // Skip our own app, the OS, and persistent/ongoing status notifications.
        if (pkg == packageName || pkg == "android" || pkg == "com.android.systemui") return
        val n = sbn.notification ?: return
        if (sbn.isOngoing) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim() ?: ""
        if (title.isEmpty() && text.isEmpty()) return

        val appName = try {
            val pm = packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) { pkg }

        val item = JSONObject()
            .put("pkg", pkg)
            .put("app", appName)
            .put("title", title)   // usually the sender / chat name
            .put("text", text)     // the message preview
            .put("ts", System.currentTimeMillis())

        val dedupKey = (sbn.key ?: pkg) + "|" + title + "|" + text
        val nowMs = System.currentTimeMillis()
        synchronized(lock) {
            val last = recentKeys[dedupKey]
            if (last != null && nowMs - last < dedupWindowMs) return
            recentKeys[dedupKey] = nowMs
            // Prune stale dedup entries so the map can't grow unbounded.
            if (recentKeys.size > 200) {
                val it = recentKeys.entries.iterator()
                while (it.hasNext()) { if (nowMs - it.next().value > dedupWindowMs) it.remove() }
            }
            buffer.add(item)
            // Flush immediately if the batch is large, else debounce-flush soon.
            if (buffer.size >= 15) { scheduleFlush(0) } else scheduleFlush(8000)
        }
    }

    private fun scheduleFlush(delayMs: Long) {
        if (delayMs <= 0) {
            // Immediate flush: drop any pending delayed flush so we don't double-fire.
            handler.removeCallbacks(flushRunnable)
            flushScheduled = true
            handler.post(flushRunnable)
            return
        }
        if (flushScheduled) return
        flushScheduled = true
        handler.postDelayed(flushRunnable, delayMs)
    }

    private fun flush() {
        flushScheduled = false
        // Check bound state BEFORE draining the buffer: if we aren't paired yet, keep
        // the pre-pairing notifications and retry later instead of dropping them.
        if (ChildApi.deviceToken(applicationContext) == null) {
            synchronized(lock) { if (buffer.isEmpty()) return }
            scheduleFlush(30_000)
            return
        }
        val batch: List<JSONObject>
        synchronized(lock) {
            if (buffer.isEmpty()) return
            batch = ArrayList(buffer)
            buffer.clear()
        }
        io.execute {
            try {
                val arr = JSONArray()
                for (o in batch) arr.put(o)
                ChildApi.sendItems(applicationContext, "/child/notifications", arr)
            } catch (e: Exception) {
                // On failure, keep them for the next flush AND schedule a delayed retry
                // so a flush stays pending while the buffer is non-empty (otherwise the
                // items sit in memory and are lost if the service dies).
                synchronized(lock) { buffer.addAll(0, batch) }
                handler.post { scheduleFlush(30_000) }
            }
        }
    }

    override fun onListenerDisconnected() {
        // Try to reconnect so the capture keeps working after updates/reboots.
        try { NotificationListenerService.requestRebind(android.content.ComponentName(this, OwlyNotificationListener::class.java)) } catch (e: Exception) {}
    }
}

package com.owly.kids

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * App language (az = Azerbaijani, en = English). `code` is a Compose-observable
 * state so activities recompose when it changes. It is loaded process-wide in
 * OwlyApp.onCreate so services (wizard auto-grant, notifications, etc.) also get
 * the right language. User-facing strings are written inline as s("Az", "En").
 */
object Lang {
    var code by mutableStateOf("az")
    val en: Boolean get() = code == "en"

    fun init(ctx: Context) {
        code = ctx.getSharedPreferences("owly", Context.MODE_PRIVATE).getString("lang", "az") ?: "az"
    }

    fun set(ctx: Context, value: String) {
        code = value
        ctx.getSharedPreferences("owly", Context.MODE_PRIVATE).edit().putString("lang", value).apply()
    }
}

/** Pick the string for the current language. */
fun s(az: String, en: String): String = if (Lang.en) en else az

/** Loads the saved language as early as possible, for the whole process. */
class OwlyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Lang.init(this)
    }
}

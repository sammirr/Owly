package com.owly.parent

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * App language (az = Azerbaijani, en = English). `code` is a Compose-observable
 * state so changing it recomposes every screen. User-facing strings are written
 * inline as s("Azərbaycanca", "English") so the translation lives at the call
 * site; reading Lang.code inside a composable subscribes it to language changes.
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

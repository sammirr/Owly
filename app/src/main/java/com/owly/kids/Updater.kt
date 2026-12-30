package com.owly.kids

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Uşaq tətbiqinin öz-özünü GitHub Release-dən yeniləməsi.
 * Repo iki tətbiq paylaşdığı üçün yalnız "owly-child.apk" olan Release-ə baxır.
 */
object Updater {
    private const val RELEASES = "https://api.github.com/repos/sammirr/Owly/releases"
    private const val ASSET = "owly-child.apk"

    data class Release(val versionCode: Int, val name: String, val apkUrl: String)

    fun fetchLatest(): Release? {
        return try {
            val conn = (URL(RELEASES).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = 15000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Owly-Child")
            }
            if (conn.responseCode != 200) return null
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            for (i in 0 until arr.length()) {
                val rel = arr.getJSONObject(i)
                val assets = rel.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.optString("name") == ASSET) {
                        val tag = rel.optString("tag_name", "")
                        val code = tag.substringAfterLast('.').toIntOrNull() ?: continue
                        return Release(code, rel.optString("name", tag), a.optString("browser_download_url"))
                    }
                }
            }
            null
        } catch (e: Exception) { null }
    }

    fun isNewer(r: Release) = r.versionCode > BuildConfig.VERSION_CODE

    fun downloadApk(context: Context, url: String): File? {
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true; connectTimeout = 20000; readTimeout = 60000
                setRequestProperty("User-Agent", "Owly-Child")
            }
            if (conn.responseCode !in 200..299) return null
            val file = File(context.getExternalFilesDir(null), "owly-child-update.apk")
            conn.inputStream.use { input -> FileOutputStream(file).use { output -> input.copyTo(output) } }
            file
        } catch (e: Exception) { null }
    }

    fun installApk(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()
}

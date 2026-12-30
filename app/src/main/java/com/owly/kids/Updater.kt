package com.owly.kids

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Self-update from the GitHub release.
 * There is a single "latest" release; the version is read from the release
 * name (Owly v1.0.N) and the APK from the "owly-child.apk" asset.
 */
object Updater {
    private const val LATEST = "https://api.github.com/repos/sammirr/Owly/releases/latest"
    private const val ASSET = "owly-child.apk"

    data class Release(val versionCode: Int, val name: String, val apkUrl: String)

    fun fetchLatest(): Release? {
        return try {
            val conn = (URL(LATEST).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000; readTimeout = 15000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Owly-Child")
            }
            if (conn.responseCode != 200) return null
            val rel = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val name = rel.optString("name", "")
            val code = name.substringAfterLast('.').trim().toIntOrNull() ?: return null
            val assets = rel.optJSONArray("assets") ?: return null
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                if (a.optString("name") == ASSET) {
                    return Release(code, name, a.optString("browser_download_url"))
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

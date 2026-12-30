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
 * Tətbiqin öz-özünü GitHub Release-dən yeniləməsi — port2port-dakı məntiq kimi.
 * Gizli heç nə yoxdur: yalnız açıq repo-nun son versiyasını yoxlayır.
 */
object Updater {

    // Son Release-in məlumatı
    private const val LATEST_API = "https://api.github.com/repos/sammirr/Owly/releases/latest"

    data class Release(
        val versionCode: Int,   // teqdəki rəqəm: v1.0.N -> N
        val name: String,
        val apkUrl: String?
    )

    /** GitHub-dan son Release-i oxuyur. Şəbəkə işi — IO dispetçerindən çağır. */
    fun fetchLatest(): Release? {
        return try {
            val conn = (URL(LATEST_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 15000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Owly-Updater")
            }
            if (conn.responseCode != 200) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(text)
            val tag = json.optString("tag_name", "")          // məs. v1.0.7
            val code = tag.substringAfterLast('.').toIntOrNull() ?: return null
            var apkUrl: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url")
                        break
                    }
                }
            }
            Release(code, json.optString("name", tag), apkUrl)
        } catch (e: Exception) {
            null
        }
    }

    /** Hazırkı versiyadan yeni olub-olmadığını yoxlayır. */
    fun isNewer(release: Release): Boolean = release.versionCode > BuildConfig.VERSION_CODE

    /** APK-nı endirir, uğurlu olsa faylı qaytarır. */
    fun downloadApk(context: Context, url: String): File? {
        return try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20000
                readTimeout = 60000
                setRequestProperty("User-Agent", "Owly-Updater")
            }
            if (conn.responseCode !in 200..299) return null
            val dir = context.getExternalFilesDir(null)
            val file = File(dir, "owly-update.apk")
            conn.inputStream.use { input ->
                FileOutputStream(file).use { output -> input.copyTo(output) }
            }
            file
        } catch (e: Exception) {
            null
        }
    }

    /** Sistem quraşdırıcısını açır. */
    fun installApk(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    /** Bu tətbiq "naməlum mənbə"dən quraşdıra bilirmi? (Android 8+) */
    fun canInstall(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }
}

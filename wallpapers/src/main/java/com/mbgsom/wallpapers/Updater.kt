package com.mbgsom.wallpapers

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Atualiza o app baixando o APK da release "latest" do GitHub. */
object Updater {
    private const val BASE = "https://github.com/nosmika-sys/MBG-Som/releases/latest/download/"
    private const val APK = "MBG-Wallpapers.apk"

    fun currentVersion(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    /** "1.0.12" -> 12 */
    fun build(v: String): Int = v.trim().substringAfterLast('.').toIntOrNull() ?: 0

    private fun open(url: String): HttpURLConnection {
        var u = URL(url)
        repeat(6) {
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 8000
            c.readTimeout = 20000
            val code = c.responseCode
            when {
                code in 300..399 -> {
                    val loc = c.getHeaderField("Location") ?: throw Exception("redirect")
                    u = URL(u, loc)
                    c.disconnect()
                }
                code == 200 -> return c
                else -> {
                    c.disconnect()
                    throw Exception("HTTP $code")
                }
            }
        }
        throw Exception("muitos redirects")
    }

    suspend fun latestVersion(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val c = open(BASE + "wallpapers_version.txt")
            c.inputStream.bufferedReader().use { it.readText().trim() }.also { c.disconnect() }
        }.getOrNull()?.takeIf { it.isNotBlank() && it.length < 20 }
    }

    suspend fun download(ctx: Context, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        val f = File(dir, APK)
        val c = open(BASE + APK)
        val total = c.contentLengthLong
        c.inputStream.use { inp ->
            f.outputStream().use { out ->
                val buf = ByteArray(32 * 1024)
                var done = 0L
                while (true) {
                    val r = inp.read(buf)
                    if (r < 0) break
                    out.write(buf, 0, r)
                    done += r
                    if (total > 0) progress(done.toFloat() / total)
                }
            }
        }
        c.disconnect()
        f
    }

    fun canInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

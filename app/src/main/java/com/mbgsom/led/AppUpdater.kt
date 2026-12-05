package com.mbgsom.led

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Atualiza o próprio app baixando o APK da release "latest" do GitHub. */
object AppUpdater {
    private const val BASE = "https://github.com/nosmika-sys/MBG-Som/releases/latest/download/"

    fun currentVersion(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    /** "1.0.12" -> 12 (compara pelo número da compilação). */
    fun build(v: String): Int = v.trim().substringAfterLast('.').toIntOrNull() ?: 0

    /** Redes com internet de verdade (dados móveis ou Wi-Fi de casa), nunca o Wi-Fi do controlador. */
    private fun internetNetworks(ctx: Context): List<Network?> {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val nets = cm.allNetworks.filter { n ->
            val c = cm.getNetworkCapabilities(n) ?: return@filter false
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        return nets + listOf<Network?>(null)
    }

    private fun open(net: Network?, url: String): HttpURLConnection {
        var u = URL(url)
        repeat(6) {
            val c = (if (net != null) net.openConnection(u) else u.openConnection()) as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 8000
            c.readTimeout = 20000
            val code = c.responseCode
            if (code in 300..399) {
                val loc = c.getHeaderField("Location") ?: throw Exception("redirect")
                u = URL(u, loc)
                c.disconnect()
            } else if (code == 200) {
                return c
            } else {
                c.disconnect()
                throw Exception("HTTP $code")
            }
        }
        throw Exception("muitos redirects")
    }

    suspend fun latestVersion(ctx: Context): String? = withContext(Dispatchers.IO) {
        for (n in internetNetworks(ctx)) {
            val v = runCatching {
                val c = open(n, BASE + "version.txt")
                c.inputStream.bufferedReader().use { it.readText().trim() }.also { c.disconnect() }
            }.getOrNull()
            if (!v.isNullOrBlank() && v.length < 20) return@withContext v
        }
        null
    }

    suspend fun download(ctx: Context, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "update").apply { mkdirs() }
        val f = File(dir, "MBG-Som-LED.apk")
        var last: Exception? = null
        for (n in internetNetworks(ctx)) {
            try {
                val c = open(n, BASE + "MBG-Som-LED.apk")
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
                return@withContext f
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: Exception("sem internet")
    }

    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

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

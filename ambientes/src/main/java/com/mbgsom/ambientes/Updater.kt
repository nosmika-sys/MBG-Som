package com.mbgsom.ambientes

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Atualiza o app baixando o APK da release "ambientes" do GitHub (mesmo esquema da launcher). */
object Updater {
    private const val BASE = "https://github.com/nosmika-sys/MBG-Som/releases/download/ambientes/"
    private const val APK = "MBG-Ambientes.apk"

    fun versao(ctx: Context): String = runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    /** "1.0.12" -> 12 */
    fun build(v: String): Int = v.trim().substringAfterLast('.').toIntOrNull() ?: 0

    private fun abrir(url: String): HttpURLConnection {
        var u = URL(url)
        repeat(6) {
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.connectTimeout = 8000
            c.readTimeout = 20000
            val code = c.responseCode
            when {
                code in 300..399 -> {
                    val loc = c.getHeaderField("Location") ?: throw Exception("redirect")
                    u = URL(u, loc)
                    if (u.protocol != "https") throw Exception("sem https")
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

    /** Primeira linha: versão. As outras: novidades. */
    fun ultima(): List<String> {
        val c = abrir(BASE + "ambientes_version.txt")
        try {
            val l = c.inputStream.bufferedReader().use { it.readText() }.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (l.isEmpty() || build(l[0]) == 0) throw Exception("versão inválida")
            return l
        } finally {
            c.disconnect()
        }
    }

    fun arquivo(ctx: Context) = File(File(ctx.cacheDir, "update").apply { mkdirs() }, APK)

    fun baixar(ctx: Context, progresso: (Int) -> Unit): File {
        val f = arquivo(ctx)
        val c = abrir(BASE + APK)
        try {
            val total = c.contentLengthLong
            var feito = 0L
            var ultimo = -1
            c.inputStream.use { inp ->
                f.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val r = inp.read(buf)
                        if (r < 0) break
                        out.write(buf, 0, r)
                        feito += r
                        val p = if (total > 0) (feito * 100 / total).toInt() else 0
                        if (p != ultimo) {
                            ultimo = p
                            progresso(p)
                        }
                    }
                }
            }
            if (total > 0 && feito != total) throw Exception("download incompleto")
            return f
        } catch (e: Exception) {
            f.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }

    fun podeInstalar(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    fun pedirPermissao(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
    }

    fun instalar(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }
}

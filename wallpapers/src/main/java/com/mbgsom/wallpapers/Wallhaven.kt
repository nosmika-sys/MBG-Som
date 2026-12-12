package com.mbgsom.wallpapers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class Wall(
    val id: String,
    val thumb: String,
    val full: String,
    val width: Int,
    val height: Int,
    val fileSize: Long,
    val favorites: Int,
    /** 0 normal; 1 imagem deitada encaixada inteira; 2 logo montada sobre fundo preto. */
    val mode: Int = 0,
)

class WallPage(val items: List<Wall>, val page: Int, val lastPage: Int, val seed: String?)

/** Busca wallpapers no wallhaven.cc (somente conteúdo livre para todos os públicos). */
object Wallhaven {
    private const val UA = "android:com.mbgsom.wallpapers:v1.0 (MBG Wallpapers)"

    internal fun open(url: String): HttpURLConnection {
        var u = URL(url)
        repeat(5) {
            val c = u.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 10000
            c.readTimeout = 30000
            c.setRequestProperty("User-Agent", UA)
            val code = c.responseCode
            when {
                code in 300..399 -> {
                    val loc = c.getHeaderField("Location") ?: throw Exception("redirect")
                    u = URL(u, loc)
                    c.disconnect()
                }
                code == 200 -> return c
                code == 429 -> {
                    c.disconnect()
                    throw Exception("Muitas buscas seguidas. Espere um minuto.")
                }
                else -> {
                    c.disconnect()
                    throw Exception("Erro HTTP $code")
                }
            }
        }
        throw Exception("muitos redirects")
    }

    /**
     * sorting: toplist, favorites, date_added, random
     * categories: 3 dígitos geral/anime/pessoas, ex. "110"
     */
    suspend fun search(
        query: String,
        sorting: String,
        categories: String,
        only4k: Boolean,
        page: Int,
        seed: String?,
        color: String? = null,
        topRange: String = "1y",
        portraitOnly: Boolean = true,
        fit: Boolean = false,
    ): WallPage = withContext(Dispatchers.IO) {
        val atleast = if (fit) "1920x1080" else "1080x" + Quality.minH
        val sb = StringBuilder("https://wallhaven.cc/api/v1/search?purity=100")
        sb.append("&categories=").append(categories)
        sb.append("&sorting=").append(sorting)
        sb.append("&atleast=").append(atleast)
        sb.append("&page=").append(page)
        if (sorting == "toplist") sb.append("&topRange=").append(topRange)
        if (!color.isNullOrBlank()) sb.append("&colors=").append(color)
        if (query.isNotBlank()) sb.append("&q=").append(URLEncoder.encode(query.trim(), "UTF-8"))
        if (sorting == "random" && seed != null) sb.append("&seed=").append(seed)

        val c = open(sb.toString())
        val txt = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()

        val o = JSONObject(txt)
        val arr = o.getJSONArray("data")
        val items = ArrayList<Wall>()
        for (i in 0 until arr.length()) {
            val w = arr.getJSONObject(i)
            val dx = w.optInt("dimension_x")
            val dy = w.optInt("dimension_y")
            if (fit) {
                // deitada e larga o bastante para encaixar inteira na largura do celular
                if (dx <= dy || dx < 1920) continue
            } else {
                if (portraitOnly && dy <= dx) continue // só imagens em pé
                if (dy < Quality.minH) continue // altura suficiente para a tela do celular
            }
            val thumbs = w.getJSONObject("thumbs")
            items += Wall(
                id = w.getString("id"),
                thumb = thumbs.optString("original", thumbs.optString("large")),
                full = w.getString("path"),
                width = dx,
                height = dy,
                fileSize = w.optLong("file_size"),
                favorites = w.optInt("favorites"),
                mode = if (fit) 1 else 0,
            )
        }
        val meta = o.optJSONObject("meta")
        WallPage(
            items = items,
            page = meta?.optInt("current_page", page) ?: page,
            lastPage = meta?.optInt("last_page", page) ?: page,
            seed = meta?.optString("seed")?.takeIf { it.isNotBlank() && it != "null" },
        )
    }

    /** Baixa a imagem original. Usa arquivo temporário para nunca deixar imagem pela metade. */
    suspend fun download(wall: Wall, dest: File, progress: (Float) -> Unit): Unit = withContext(Dispatchers.IO) {
        if (dest.exists() && dest.length() > 0) {
            progress(1f)
            return@withContext
        }
        if (wall.mode != 0) {
            // baixa o original e monta no formato do celular
            val src = File(dest.path + ".src")
            download(Wall(wall.id, wall.thumb, wall.full, wall.width, wall.height, wall.fileSize, 0), src, progress)
            Compose.make(src, dest, wall.mode)
            src.delete()
            return@withContext
        }
        dest.parentFile?.mkdirs()
        val tmp = File(dest.path + ".part")
        val c = open(wall.full)
        val total = c.contentLengthLong.takeIf { it > 0 } ?: wall.fileSize
        c.inputStream.use { inp ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val r = inp.read(buf)
                    if (r < 0) break
                    out.write(buf, 0, r)
                    done += r
                    if (total > 0) progress((done.toFloat() / total).coerceAtMost(1f))
                }
            }
        }
        c.disconnect()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }
}

package com.mbgsom.wallpapers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Fotos premiadas (Featured pictures) do Wikimedia Commons: alta resolução e uso livre.
 * A maioria é deitada; o app corta para o celular mantendo a nitidez.
 */
object Commons {
    val TOPICS = listOf(
        "" to "Destaques (aleatório)",
        "landscape" to "Paisagens",
        "mountain" to "Montanhas",
        "sea coast" to "Mar e costa",
        "waterfall" to "Cachoeiras",
        "forest" to "Florestas",
        "snow" to "Neve",
        "sunset" to "Pôr do sol",
        "night sky" to "Céu noturno",
        "astronomy" to "Espaço",
        "animal" to "Animais",
        "bird" to "Aves",
        "insect" to "Insetos (macro)",
        "flower" to "Flores",
        "city night" to "Cidades à noite",
        "architecture" to "Arquitetura",
        "church interior" to "Interiores",
        "abstract" to "Abstrato",
    )

    private const val CAT = "Featured_pictures_on_Wikimedia_Commons"
    private const val MAX_BYTES = 40L * 1024 * 1024 // evita arquivos gigantes (panoramas)

    /** offset = posição na busca (null = acabou). */
    suspend fun list(topic: String, query: String, offset: Int, only4k: Boolean, portraitOnly: Boolean):
        Pair<List<Wall>, Int?> = withContext(Dispatchers.IO) {
        val term = query.ifBlank { topic }.trim()
        val search = "incategory:$CAT filetype:bitmap" + if (term.isNotEmpty()) " $term" else ""
        val sb = StringBuilder("https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2")
            .append("&generator=search&gsrnamespace=6&gsrlimit=50")
            .append("&gsrsearch=").append(URLEncoder.encode(search, "UTF-8"))
            .append("&prop=imageinfo&iiprop=url%7Csize%7Cmime&iiurlwidth=400")
        if (term.isEmpty()) sb.append("&gsrsort=random") else sb.append("&gsroffset=").append(offset)

        val c = Wallhaven.open(sb.toString())
        val txt = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()

        val root = JSONObject(txt)
        val pages = root.optJSONObject("query")?.optJSONArray("pages")
        val minH = if (only4k) 3840 else 3088
        val out = ArrayList<Wall>()
        if (pages != null) for (i in 0 until pages.length()) {
            val pg = pages.getJSONObject(i)
            val info = pg.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
            val mime = info.optString("mime")
            if (mime != "image/jpeg" && mime != "image/png") continue
            val w = info.optInt("width")
            val h = info.optInt("height")
            val size = info.optLong("size")
            if (h < minH || size > MAX_BYTES) continue
            if (portraitOnly && h <= w) continue
            out += Wall(
                id = "c_" + pg.optInt("pageid"),
                thumb = info.optString("thumburl", info.optString("url")),
                full = info.optString("url"),
                width = w,
                height = h,
                fileSize = size,
                favorites = 0,
            )
        }
        val next = if (term.isEmpty()) offset + 50 // aleatório: sempre tem mais
        else root.optJSONObject("continue")?.optInt("gsroffset", -1)?.takeIf { it >= 0 }
        out to next
    }
}

package com.mbgsom.wallpapers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Wallpapers das comunidades do Reddit (sem conteúdo adulto). */
object Reddit {
    val SUBS = listOf(
        "MobileWallpaper" to "Celular",
        "Amoledbackgrounds" to "AMOLED",
        "iphonewallpapers" to "iPhone",
        "PhoneWallpapers" to "Phone",
        "VerticalWallpapers" to "Verticais",
        "Animewallpaper" to "Anime",
        "MinimalWallpaper" to "Minimalista",
        "outrun" to "Synthwave",
        "Cyberpunk" to "Cyberpunk",
        "ImaginaryLandscapes" to "Paisagens (arte)",
        "ImaginaryCityscapes" to "Cidades (arte)",
        "ImaginaryTechnology" to "Ficção científica",
        "EarthPorn" to "Natureza (fotos)",
        "SkyPorn" to "Céu (fotos)",
        "SpacePorn" to "Espaço (fotos)",
        "CityPorn" to "Cidades (fotos)",
        "AutumnPorn" to "Outono",
        "WinterPorn" to "Inverno",
        "AnimalPorn" to "Animais (fotos)",
        "carporn" to "Carros (fotos)",
        "wallpaper" to "Geral",
        "wallpapers" to "Geral 2",
    )

    val SORTS = listOf(
        "top:week" to "Top semana", "top:month" to "Top mês", "top:year" to "Top ano",
        "top:all" to "Top sempre", "hot:" to "Em alta", "new:" to "Novos",
    )

    /** Devolve os wallpapers e o marcador da próxima página (null = acabou). */
    suspend fun list(
        sub: String, sort: String, after: String?, only4k: Boolean, portraitOnly: Boolean, query: String = "",
        fit: Boolean = false,
    ): Pair<List<Wall>, String?> = withContext(Dispatchers.IO) {
        val (kind, t) = sort.split(":").let { it[0] to it.getOrElse(1) { "" } }
        val sb = StringBuilder("https://www.reddit.com/r/").append(sub)
        if (query.isNotBlank()) {
            // busca dentro da comunidade
            sb.append("/search.json?limit=60&raw_json=1&restrict_sr=1&q=")
                .append(java.net.URLEncoder.encode(query.trim(), "UTF-8"))
                .append("&sort=").append(if (kind == "new") "new" else if (kind == "hot") "hot" else "top")
            if (t.isNotEmpty()) sb.append("&t=").append(t)
        } else {
            sb.append('/').append(kind).append(".json?limit=60&raw_json=1")
            if (kind == "top" && t.isNotEmpty()) sb.append("&t=").append(t)
        }
        if (after != null) sb.append("&after=").append(after)

        val c = Wallhaven.open(sb.toString())
        val txt = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()

        val data = JSONObject(txt).getJSONObject("data")
        val children = data.getJSONArray("children")
        val minH = Quality.minH
        val out = ArrayList<Wall>()
        for (i in 0 until children.length()) {
            val d = children.getJSONObject(i).optJSONObject("data") ?: continue
            if (d.optBoolean("over_18") || d.optBoolean("spoiler")) continue
            val url = d.optString("url")
            val isImage = url.contains("i.redd.it") || url.matches(Regex(".*\\.(jpe?g|png)(\\?.*)?$", RegexOption.IGNORE_CASE))
            if (!isImage) continue
            val img = d.optJSONObject("preview")?.optJSONArray("images")?.optJSONObject(0) ?: continue
            val src = img.optJSONObject("source") ?: continue
            val w = src.optInt("width")
            val h = src.optInt("height")
            if (fit) {
                if (w <= h || w < 1920) continue
            } else {
                if (h < minH) continue
                if (portraitOnly && h <= w) continue
            }
            val res = img.optJSONArray("resolutions")
            var thumb = src.optString("url")
            if (res != null) {
                for (k in 0 until res.length()) {
                    val r = res.getJSONObject(k)
                    if (r.optInt("width") >= 320) { thumb = r.optString("url"); break }
                }
            }
            out += Wall(
                id = "r_" + d.optString("id"),
                thumb = thumb,
                full = url,
                width = w,
                height = h,
                fileSize = 0L,
                favorites = d.optInt("score"),
                mode = if (fit) 1 else 0,
            )
        }
        out to data.optString("after").takeIf { it.isNotBlank() && it != "null" }
    }
}

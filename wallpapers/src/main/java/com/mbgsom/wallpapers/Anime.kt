package com.mbgsom.wallpapers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.URLEncoder

/** Qualidade mínima escolhida na galeria (altura mínima da imagem, em pixels). */
object Quality {
    @Volatile var minH = 3840
    val LEVELS = listOf(3840 to "4K", 3088 to "QHD+", 2316 to "Full HD+")
}

/** Temas de anime: rótulo, busca (Wallhaven/Reddit) e tag (Safebooru/Konachan). */
class AnimeTopic(val label: String, val query: String, val tag: String)

object Anime {
    val TOPICS = listOf(
        AnimeTopic("Tudo de anime", "anime", ""),
        AnimeTopic("Paisagens", "anime landscape", "scenery"),
        AnimeTopic("Céu e nuvens", "anime sky", "sky"),
        AnimeTopic("Cidade à noite", "anime city night", "city_lights"),
        AnimeTopic("Chuva", "anime rain", "rain"),
        AnimeTopic("Cerejeiras", "anime cherry blossom", "cherry_blossoms"),
        AnimeTopic("Pôr do sol", "anime sunset", "sunset"),
        AnimeTopic("Cyberpunk", "anime cyberpunk", "cyberpunk"),
        AnimeTopic("Fantasia", "anime fantasy", "fantasy"),
        AnimeTopic("Garotas", "anime girl", "1girl"),
        AnimeTopic("Garotos", "anime boy", "1boy"),
        AnimeTopic("Studio Ghibli", "studio ghibli", "studio_ghibli"),
        AnimeTopic("Naruto", "naruto", "naruto"),
        AnimeTopic("One Piece", "one piece", "one_piece"),
        AnimeTopic("Demon Slayer", "kimetsu no yaiba", "kimetsu_no_yaiba"),
        AnimeTopic("Jujutsu Kaisen", "jujutsu kaisen", "jujutsu_kaisen"),
        AnimeTopic("Attack on Titan", "shingeki no kyojin", "shingeki_no_kyojin"),
        AnimeTopic("Dragon Ball", "dragon ball", "dragon_ball"),
        AnimeTopic("Genshin Impact", "genshin impact", "genshin_impact"),
        AnimeTopic("Your Name", "kimi no na wa", "kimi_no_na_wa."),
        AnimeTopic("Evangelion", "neon genesis evangelion", "neon_genesis_evangelion"),
        AnimeTopic("Chainsaw Man", "chainsaw man", "chainsaw_man"),
        AnimeTopic("Spy x Family", "spy x family", "spy_x_family"),
        AnimeTopic("Frieren", "sousou no frieren", "sousou_no_frieren"),
        AnimeTopic("Bleach", "bleach", "bleach"),
        AnimeTopic("Hunter x Hunter", "hunter x hunter", "hunter_x_hunter"),
        AnimeTopic("Tokyo Ghoul", "tokyo ghoul", "tokyo_ghoul"),
        AnimeTopic("Pokémon", "pokemon", "pokemon"),
        AnimeTopic("Solo Leveling", "solo leveling", "solo_leveling"),
        AnimeTopic("Blue Lock", "blue lock", "blue_lock"),
    )

    /** Comunidades do Reddit de wallpapers e cenários de anime. */
    const val SUBS = "Animewallpaper+awwnime+Moescape+streetmoe"

    /** Texto livre -> tag de booru (espaços viram _). */
    fun tagOf(q: String): String = q.trim().lowercase().replace(Regex("\\s+"), "_")

    private fun get(url: String): String {
        val c = Wallhaven.open(url)
        return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }

    /** Safebooru: acervo só de arte de anime para todos os públicos. */
    suspend fun safebooru(tag: String, page: Int, portraitOnly: Boolean): List<Wall> = withContext(Dispatchers.IO) {
        val tags = listOf(tag, "sort:score", "-comic", "-monochrome").filter { it.isNotBlank() }.joinToString(" ")
        val url = "https://safebooru.org/index.php?page=dapi&s=post&q=index&json=1&limit=100&pid=$page&tags=" +
            URLEncoder.encode(tags, "UTF-8")
        val txt = get(url).trim()
        if (!txt.startsWith("[")) return@withContext emptyList()
        val arr = JSONArray(txt)
        val out = ArrayList<Wall>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val rating = o.optString("rating")
            if (rating == "questionable" || rating == "explicit" || rating == "q" || rating == "e") continue
            val w = o.optInt("width")
            val h = o.optInt("height")
            if (h < Quality.minH) continue
            if (portraitOnly && h <= w) continue
            val dir = o.optString("directory")
            val img = o.optString("image")
            if (img.isBlank()) continue
            val full = o.optString("file_url").ifBlank { "https://safebooru.org/images/$dir/$img" }
            val thumb = o.optString("preview_url").ifBlank {
                "https://safebooru.org/thumbnails/$dir/thumbnail_${img.substringBeforeLast('.')}.jpg"
            }
            out += Wall("s_" + o.optString("id"), thumb, full, w, h, 0L, o.optInt("score"))
        }
        out
    }

    /** Konachan.net (versão segura): wallpapers de anime em alta resolução. */
    suspend fun konachan(tag: String, page: Int, portraitOnly: Boolean): List<Wall> = withContext(Dispatchers.IO) {
        val tags = listOf("rating:s", "order:score", if (portraitOnly) "vertical" else "", tag)
            .filter { it.isNotBlank() }.joinToString(" ")
        val url = "https://konachan.net/post.json?limit=60&page=${page + 1}&tags=" + URLEncoder.encode(tags, "UTF-8")
        val txt = get(url).trim()
        if (!txt.startsWith("[")) return@withContext emptyList()
        val arr = JSONArray(txt)
        val out = ArrayList<Wall>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optString("rating") != "s") continue
            val w = o.optInt("width")
            val h = o.optInt("height")
            if (h < Quality.minH) continue
            if (portraitOnly && h <= w) continue
            val full = o.optString("file_url").ifBlank { o.optString("jpeg_url") }
            if (full.isBlank()) continue
            val thumb = o.optString("preview_url").ifBlank { o.optString("sample_url") }
            out += Wall("k_" + o.optString("id"), thumb, full, w, h, o.optLong("file_size"), o.optInt("score"))
        }
        out
    }
}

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

/**
 * Estilo visual (combina com qualquer tema).
 * wh = termo no Wallhaven; color = cor dominante (hex) no Wallhaven; booru = tag no Danbooru/Safebooru/Konachan;
 * subs/rq = comunidades e busca no Reddit; cats = categorias do Wallhaven (logos costumam estar em "geral").
 */
class AnimeStyle(
    val label: String,
    val wh: String,
    val color: String?,
    val booru: String,
    val subs: String,
    val rq: String,
    val cats: String = "010",
)

object AnimeStyles {
    val NONE = AnimeStyle("Qualquer estilo", "", null, "", Anime.SUBS, "")
    val ALL = listOf(
        NONE,
        AnimeStyle("Logo / tipografia", "logo typography", "000000", "logo",
            "Amoledbackgrounds+MinimalWallpaper+Animewallpaper", "logo", cats = "110"),
        AnimeStyle("Fundo preto (AMOLED)", "minimalism dark", "000000", "black_background",
            "Amoledbackgrounds+Animewallpaper", "anime"),
        AnimeStyle("Minimalista", "minimalism", null, "simple_background",
            "MinimalWallpaper+Animewallpaper", "anime minimal"),
        AnimeStyle("Neon", "neon", null, "neon_lights", "Animewallpaper+outrun+Cyberpunk", "neon"),
        AnimeStyle("Silhueta", "silhouette", null, "silhouette", "Animewallpaper+Amoledbackgrounds", "silhouette"),
        AnimeStyle("Texto em destaque", "text", "000000", "text_focus",
            "Amoledbackgrounds+Animewallpaper", "text", cats = "110"),
    )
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
        AnimeTopic("Makoto Shinkai", "makoto shinkai", "makoto_shinkai"),
        AnimeTopic("Weathering With You", "tenki no ko", "tenki_no_ko"),
        AnimeTopic("Suzume", "suzume no tojimari", "suzume_no_tojimari"),
        AnimeTopic("Violet Evergarden", "violet evergarden", "violet_evergarden"),
        AnimeTopic("Oshi no Ko", "oshi no ko", "oshi_no_ko"),
        AnimeTopic("Bocchi the Rock", "bocchi the rock", "bocchi_the_rock!"),
        AnimeTopic("Re:Zero", "re zero", "re:zero_kara_hajimeru_isekai_seikatsu"),
        AnimeTopic("Sword Art Online", "sword art online", "sword_art_online"),
        AnimeTopic("Cyberpunk Edgerunners", "cyberpunk edgerunners", "cyberpunk_edgerunners"),
        AnimeTopic("My Hero Academia", "boku no hero academia", "boku_no_hero_academia"),
        AnimeTopic("Death Note", "death note", "death_note"),
        AnimeTopic("Fullmetal Alchemist", "fullmetal alchemist", "fullmetal_alchemist"),
        AnimeTopic("Haikyuu", "haikyuu", "haikyuu!!"),
        AnimeTopic("One Punch Man", "one punch man", "one-punch_man"),
        AnimeTopic("Mob Psycho 100", "mob psycho 100", "mob_psycho_100"),
        AnimeTopic("Vinland Saga", "vinland saga", "vinland_saga"),
        AnimeTopic("Dandadan", "dandadan", "dandadan"),
        AnimeTopic("Kaiju No. 8", "kaiju no 8", "kaijuu_8-gou"),
        AnimeTopic("Honkai Star Rail", "honkai star rail", "honkai:_star_rail"),
        AnimeTopic("Blue Archive", "blue archive", "blue_archive"),
        AnimeTopic("Arknights", "arknights", "arknights"),
        AnimeTopic("Ghost in the Shell", "ghost in the shell", "ghost_in_the_shell"),
        AnimeTopic("Akira", "akira", "akira_(manga)"),
        AnimeTopic("Cowboy Bebop", "cowboy bebop", "cowboy_bebop"),
        AnimeTopic("Steins;Gate", "steins gate", "steins;gate"),
        AnimeTopic("Hatsune Miku", "hatsune miku", "hatsune_miku"),
        AnimeTopic("Lofi / chill", "anime lofi", "headphones"),
        AnimeTopic("Pixel art", "anime pixel art", "pixel_art"),
        AnimeTopic("Mecha", "anime mecha", "mecha"),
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

    /**
     * Danbooru: o maior acervo de arte de anime. Só posts com classificação "geral" (g).
     * Visitante pode usar 2 tags por busca: rating:g + o tema.
     */
    suspend fun danbooru(tag: String, page: Int, portraitOnly: Boolean): List<Wall> = withContext(Dispatchers.IO) {
        val tags = if (tag.isBlank()) "rating:g order:rank" else "rating:g $tag"
        val url = "https://danbooru.donmai.us/posts.json?limit=100&page=${page + 1}&tags=" + URLEncoder.encode(tags, "UTF-8")
        val txt = get(url).trim()
        if (!txt.startsWith("[")) return@withContext emptyList()
        val arr = JSONArray(txt)
        val out = ArrayList<Wall>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optString("rating") != "g") continue
            val ext = o.optString("file_ext")
            if (ext != "jpg" && ext != "jpeg" && ext != "png" && ext != "webp") continue
            val w = o.optInt("image_width")
            val h = o.optInt("image_height")
            if (h < Quality.minH) continue
            if (portraitOnly && h <= w) continue
            val full = o.optString("file_url")
            if (full.isBlank()) continue
            val thumb = o.optString("preview_file_url").ifBlank { o.optString("large_file_url") }
            out += Wall("d_" + o.optInt("id"), thumb, full, w, h, o.optLong("file_size"), o.optInt("score"))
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

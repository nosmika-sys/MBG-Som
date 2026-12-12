package com.mbgsom.wallpapers

/** Wallpapers de logo (animes, games, marcas, carros, filmes): grupos e nomes mais procurados. */
object Logos {
    class Group(val label: String, val items: List<Pair<String, String>>)

    val GROUPS = listOf(
        Group("Animes", listOf(
            "Todos de anime" to "anime", "Naruto" to "naruto", "One Piece" to "one piece",
            "Demon Slayer" to "demon slayer", "Jujutsu Kaisen" to "jujutsu kaisen",
            "Attack on Titan" to "attack on titan", "Dragon Ball" to "dragon ball", "Evangelion" to "evangelion",
            "Chainsaw Man" to "chainsaw man", "Death Note" to "death note", "Akira" to "akira",
            "Cyberpunk Edgerunners" to "cyberpunk edgerunners", "Tokyo Ghoul" to "tokyo ghoul",
            "Bleach" to "bleach", "Hunter x Hunter" to "hunter x hunter", "Solo Leveling" to "solo leveling",
            "Studio Ghibli" to "studio ghibli", "Pokémon" to "pokemon",
        )),
        Group("Games", listOf(
            "Todos de games" to "game", "Cyberpunk 2077" to "cyberpunk 2077", "PlayStation" to "playstation",
            "Xbox" to "xbox", "Nintendo" to "nintendo", "GTA" to "gta", "The Witcher" to "the witcher",
            "Elden Ring" to "elden ring", "God of War" to "god of war", "The Last of Us" to "the last of us",
            "Halo" to "halo", "Call of Duty" to "call of duty", "Assassin's Creed" to "assassins creed",
            "Valorant" to "valorant", "League of Legends" to "league of legends", "Minecraft" to "minecraft",
            "Fortnite" to "fortnite", "Resident Evil" to "resident evil", "Overwatch" to "overwatch",
            "Apex Legends" to "apex legends", "Counter-Strike" to "counter strike", "Destiny" to "destiny",
            "Doom" to "doom", "Hollow Knight" to "hollow knight", "Persona 5" to "persona 5",
        )),
        Group("Marcas", listOf(
            "Todas as marcas" to "brand", "Apple" to "apple", "Nike" to "nike", "Jordan" to "air jordan",
            "Adidas" to "adidas", "Supreme" to "supreme", "Samsung" to "samsung", "Android" to "android",
            "Red Bull" to "red bull", "Monster Energy" to "monster energy", "Puma" to "puma",
            "Vans" to "vans", "Linux" to "linux", "Spotify" to "spotify", "Razer" to "razer",
            "ROG / Asus" to "republic of gamers", "Nvidia" to "nvidia", "AMD" to "amd",
        )),
        Group("Carros", listOf(
            "Todos de carros" to "car", "BMW" to "bmw", "BMW M" to "bmw m", "Mercedes" to "mercedes",
            "AMG" to "amg", "Audi" to "audi", "Porsche" to "porsche", "Ferrari" to "ferrari",
            "Lamborghini" to "lamborghini", "Volkswagen" to "volkswagen", "Honda" to "honda",
            "Toyota" to "toyota", "Nissan" to "nissan", "Subaru" to "subaru", "Mitsubishi" to "mitsubishi",
            "Ford" to "ford", "Chevrolet" to "chevrolet", "Dodge" to "dodge", "Tesla" to "tesla",
            "Bugatti" to "bugatti", "McLaren" to "mclaren", "Fórmula 1" to "formula 1",
        )),
        Group("Filmes e heróis", listOf(
            "Todos" to "movie", "Marvel" to "marvel", "DC" to "dc comics", "Batman" to "batman",
            "Superman" to "superman", "Homem-Aranha" to "spider-man", "Homem de Ferro" to "iron man",
            "Capitão América" to "captain america", "Venom" to "venom", "Deadpool" to "deadpool",
            "Star Wars" to "star wars", "Harry Potter" to "harry potter", "Stranger Things" to "stranger things",
            "Breaking Bad" to "breaking bad", "Matrix" to "matrix", "Blade Runner" to "blade runner",
            "Interestelar" to "interstellar", "Duna" to "dune",
        )),
    )

    /** Comunidades do Reddit onde aparecem wallpapers de logo para celular. */
    const val SUBS = "Amoledbackgrounds+MinimalWallpaper+iphonewallpapers+MobileWallpaper+VerticalWallpapers+PhoneWallpapers+wallpaper+wallpapers+Animewallpaper"

    /**
     * Gerador: arquivos originais de logo (vetor) do Wikimedia Commons, que o app monta
     * centralizados sobre fundo preto na resolução do celular.
     */
    suspend fun commons(name: String, offset: Int): Pair<List<Wall>, Int?> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val search = "$name logo filetype:drawing"
        val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2" +
            "&generator=search&gsrnamespace=6&gsrlimit=40&gsroffset=$offset&gsrsearch=" +
            java.net.URLEncoder.encode(search, "UTF-8") + "&prop=imageinfo&iiprop=url%7Cmime&iiurlwidth=1600"
        val c = Wallhaven.open(url)
        val txt = c.inputStream.bufferedReader().use { it.readText() }
        c.disconnect()
        val root = org.json.JSONObject(txt)
        val pages = root.optJSONObject("query")?.optJSONArray("pages")
        val out = ArrayList<Wall>()
        if (pages != null) for (i in 0 until pages.length()) {
            val pg = pages.getJSONObject(i)
            val title = pg.optString("title").lowercase()
            if (!title.contains("logo") && !title.contains("wordmark") && !title.contains("emblem")) continue
            val info = pg.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
            val thumb = info.optString("thumburl")
            if (thumb.isBlank()) continue
            out += Wall("g_" + pg.optInt("pageid"), thumb, thumb, Compose.W, Compose.H, 0L, 0, mode = 2)
        }
        val next = root.optJSONObject("continue")?.optInt("gsroffset", -1)?.takeIf { it >= 0 }
        out to next
    }
}

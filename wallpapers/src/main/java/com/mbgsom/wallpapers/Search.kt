package com.mbgsom.wallpapers

import android.content.SharedPreferences
import java.text.Normalizer

/** Ajuda na pesquisa: português -> inglês (os sites são em inglês), temas e buscas recentes. */
object Search {

    private val PHRASES = listOf(
        "por do sol" to "sunset", "nascer do sol" to "sunrise", "ceu estrelado" to "starry sky",
        "via lactea" to "milky way", "aurora boreal" to "aurora", "carro esportivo" to "sports car",
        "carros esportivos" to "sports cars", "arranha ceu" to "skyscraper", "arranha-ceu" to "skyscraper",
        "lua cheia" to "full moon", "buraco negro" to "black hole", "chuva na janela" to "rain window",
        "fundo preto" to "black background", "cidade a noite" to "city night", "cidade de noite" to "city night",
        "flor de cerejeira" to "cherry blossom", "super herois" to "superheroes", "fim de tarde" to "golden hour",
    )

    private val WORDS = mapOf(
        "natureza" to "nature", "praia" to "beach", "praias" to "beach", "mar" to "sea", "oceano" to "ocean",
        "montanha" to "mountain", "montanhas" to "mountains", "floresta" to "forest", "florestas" to "forest",
        "cidade" to "city", "cidades" to "city", "noite" to "night", "ceu" to "sky", "estrela" to "star",
        "estrelas" to "stars", "espaco" to "space", "lua" to "moon", "sol" to "sun", "chuva" to "rain",
        "neve" to "snow", "inverno" to "winter", "verao" to "summer", "outono" to "autumn", "primavera" to "spring",
        "flor" to "flower", "flores" to "flowers", "carro" to "car", "carros" to "cars", "moto" to "motorcycle",
        "motos" to "motorcycle", "aviao" to "airplane", "avioes" to "airplanes", "cachorro" to "dog", "cao" to "dog",
        "caes" to "dogs", "cachorros" to "dogs", "gato" to "cat", "gatos" to "cats", "lobo" to "wolf", "lobos" to "wolves",
        "leao" to "lion", "tigre" to "tiger", "cavalo" to "horse", "passaro" to "bird", "passaros" to "birds",
        "peixe" to "fish", "escuro" to "dark", "escura" to "dark", "preto" to "black", "preta" to "black",
        "branco" to "white", "branca" to "white", "azul" to "blue", "vermelho" to "red", "vermelha" to "red",
        "verde" to "green", "amarelo" to "yellow", "roxo" to "purple", "roxa" to "purple", "rosa" to "pink",
        "laranja" to "orange", "dourado" to "gold", "cinza" to "gray", "abstrato" to "abstract", "abstrata" to "abstract",
        "minimalista" to "minimalist", "paisagem" to "landscape", "paisagens" to "landscape", "lago" to "lake",
        "rio" to "river", "cachoeira" to "waterfall", "cachoeiras" to "waterfall", "deserto" to "desert",
        "ilha" to "island", "ponte" to "bridge", "rua" to "street", "ruas" to "street", "predio" to "building",
        "predios" to "buildings", "castelo" to "castle", "igreja" to "church", "planeta" to "planet",
        "planetas" to "planets", "galaxia" to "galaxy", "nebulosa" to "nebula", "dragao" to "dragon",
        "guerreiro" to "warrior", "anjo" to "angel", "fogo" to "fire", "agua" to "water", "gelo" to "ice",
        "raio" to "lightning", "tempestade" to "storm", "nuvem" to "cloud", "nuvens" to "clouds", "arvore" to "tree",
        "arvores" to "trees", "folhas" to "leaves", "jardim" to "garden", "campo" to "field", "vila" to "village",
        "japao" to "japan", "japones" to "japanese", "futurista" to "futuristic", "retro" to "retro",
        "fumaca" to "smoke", "marmore" to "marble", "madeira" to "wood", "textura" to "texture",
        "geometrico" to "geometric", "gradiente" to "gradient", "musica" to "music", "guitarra" to "guitar",
        "futebol" to "football", "esporte" to "sport", "comida" to "food", "cafe" to "coffee", "tropical" to "tropical",
        "selva" to "jungle", "vulcao" to "volcano", "caverna" to "cave", "farol" to "lighthouse", "barco" to "boat",
        "navio" to "ship", "trem" to "train", "estrada" to "road", "neon" to "neon", "luzes" to "lights",
        "fantasia" to "fantasy", "magia" to "magic", "robo" to "robot", "astronauta" to "astronaut",
        "foguete" to "rocket", "terra" to "earth", "mulher" to "woman", "homem" to "man", "caveira" to "skull",
        "samurai" to "samurai", "ninja" to "ninja", "borboleta" to "butterfly", "aguia" to "eagle", "urso" to "bear",
        "raposa" to "fox", "baleia" to "whale", "tubarao" to "shark", "golfinho" to "dolphin", "cervo" to "deer",
        "com" to "", "de" to "", "do" to "", "da" to "", "e" to "", "a" to "", "o" to "", "no" to "", "na" to "",
    )

    private fun plain(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** Traduz o que der para inglês; o resto fica como está (nomes, marcas, termos em inglês). */
    fun translate(q: String): String {
        if (q.startsWith("like:") || q.isBlank()) return q
        var t = " " + plain(q).trim() + " "
        for ((pt, en) in PHRASES) t = t.replace(" $pt ", " $en ")
        return t.trim().split(Regex("\\s+")).mapNotNull { w ->
            val en = WORDS[w]
            when {
                en == null -> w
                en.isEmpty() -> null
                else -> en
            }
        }.joinToString(" ").ifBlank { q }
    }

    /** Temas extras para o Wallhaven (rótulo -> termo). */
    val MORE_TOPICS = listOf(
        "Lua" to "moon", "Galáxias" to "galaxy", "Planetas" to "planet", "Aurora" to "aurora",
        "Via Láctea" to "milky way", "Cachoeiras" to "waterfall", "Florestas" to "forest", "Desertos" to "desert",
        "Neve" to "snow", "Outono" to "autumn", "Lagos" to "lake", "Tropical" to "tropical", "Japão" to "japan",
        "Tóquio" to "tokyo", "Nova York" to "new york", "Ruas à noite" to "street night", "Chuva" to "rain",
        "Esportivos" to "sports car", "JDM" to "jdm", "Supercarros" to "supercar", "Aviões" to "aircraft",
        "Espaçonaves" to "spaceship", "Cyberpunk" to "cyberpunk", "Vaporwave" to "vaporwave", "Pixel art" to "pixel art",
        "Low poly" to "low poly", "Gradiente" to "gradient", "Geométrico" to "geometry", "Texturas" to "texture",
        "Fumaça" to "smoke", "Fogo" to "fire", "Água" to "water", "Gatos" to "cats", "Cães" to "dog",
        "Lobos" to "wolf", "Leões" to "lion", "Pássaros" to "birds", "Dragões" to "dragon", "Samurai" to "samurai",
        "Astronauta" to "astronaut", "Faróis" to "lighthouse", "Vulcões" to "volcano", "Oceano" to "underwater",
        "Cerejeiras" to "cherry blossom", "Música" to "music", "Caveiras" to "skull", "Robôs" to "robot",
    )

    private const val RECENT = "recent_searches"

    fun recent(p: SharedPreferences): List<String> =
        p.getString(RECENT, "")!!.split('\n').filter { it.isNotBlank() }

    fun remember(p: SharedPreferences, q: String) {
        val t = q.trim()
        if (t.isEmpty() || t.startsWith("like:")) return
        val list = (listOf(t) + recent(p).filter { !it.equals(t, true) }).take(10)
        p.edit().putString(RECENT, list.joinToString("\n")).apply()
    }
}

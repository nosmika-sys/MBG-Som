package com.mbgsom.caixa

import android.content.Context
import java.text.Normalizer

/**
 * Separa gaucha e bandinha do "Sertanejo" (o iTunes chama tudo de sertanejo).
 * Primeiro vale a correcao que o usuario fez no app para o artista,
 * depois a lista de artistas e palavras tipicas.
 */
object Generos {
    private fun limpar(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")

    private val ARTISTAS_GAUCHOS = listOf(
        "teixeirinha", "os monarcas", "os serranos", "tche garotos", "tche barbaridade", "tche guri",
        "garotos de ouro", "porca veia", "mano lima", "gaucho da fronteira", "joao luiz correa", "baitaca",
        "os mirins", "grupo rodeio", "joca martins", "luiz marenco", "cesar oliveira", "jayme caetano braun",
        "os fagundes", "renato borghetti", "pedro ortaca", "noel guarany", "os bertussi", "elton saldanha",
        "shana muller", "grupo minuano", "tche chaleira", "walther morais", "os gauderios", "jose claudio machado",
        "leonel gomez", "berenice azambuja", "jairo lambari", "wilson paim", "cristiano quevedo", "ernesto fagundes",
        "os atuais", "oswaldir", "xiru missioneiro", "gildinho", "os tiranos", "juliana spanevello",
        "dante ramon ledesma", "filhos do rio grande", "os nativos", "grupo querencia", "os angueras", "grupo tradicao", "corrales", "tche loko", "vaneira",
    )
    private val PALAVRAS_GAUCHAS = listOf(
        "vanera", "vaneira", "vanerao", "bugio", "rancheira", "chamame", "milonga", "chimarr", "querencia",
        "galpao", "pampa", "gauder", "gaucho", "gaucha", "guasca", "prenda", "tropeir", "fandango",
        "bombacha", "tradicionalis", "nativis", "rio grande", "missoes", "querencia", "coxilha", "gaita", "tche ",
    )
    private val ARTISTAS_BANDINHA = listOf(
        "bandinha", "os montanari", "banda cavalinho branco", "banda alpina", "os alpinos", "banda sonho alemao",
        "banda alema", "banda germania", "os bavaros", "banda edelweiss", "trio alemao", "os colonos",
    )
    private val PALAVRAS_BANDINHA = listOf(
        "bandinha", "polca", "polka", "oktober", "kerb", "schlager", "volksmusik", "blasmusik", "tirol",
    )

    /** "Gaucha", "Bandinha" ou null */
    fun regional(artista: String, titulo: String, album: String): String? {
        val a = limpar(artista); val tudo = limpar("$artista $titulo $album")
        if (ARTISTAS_BANDINHA.any { a.contains(it) } || PALAVRAS_BANDINHA.any { tudo.contains(it) }) return "Bandinha"
        if (ARTISTAS_GAUCHOS.any { a.contains(it) } || PALAVRAS_GAUCHAS.any { tudo.contains(it) }) return "Gaucha"
        return null
    }

    // ------ correcoes do usuario: artista -> genero (fica salvo no celular)
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("generos", Context.MODE_PRIVATE)
    private fun chave(artista: String) = limpar(artista).trim()

    fun doArtista(ctx: Context, artista: String): String? =
        if (artista.isBlank()) null else prefs(ctx).getString(chave(artista), null)

    fun corrigir(ctx: Context, artista: String, genero: String?) {
        if (artista.isBlank()) return
        prefs(ctx).edit().apply { if (genero == null) remove(chave(artista)) else putString(chave(artista), genero) }.apply()
    }
}

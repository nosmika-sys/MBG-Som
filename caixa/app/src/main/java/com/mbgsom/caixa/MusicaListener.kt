package com.mbgsom.caixa

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Fica de olho na musica que esta tocando no celular (YouTube Music, Spotify...).
 * Quando ela troca, descobre o genero na busca do iTunes (gratis, sem cadastro)
 * e manda pra caixa: "GENERO Funk".
 *
 * O Android so deixa ler a musica de outros apps se o usuario liberar
 * "Acesso a notificacoes" para o MBG Som Caixa.
 */
class MusicaListener : NotificationListenerService() {

    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controle: MediaController? = null
    private var ultimaChave = ""
    private val cache = HashMap<String, String>()

    private val sessoesMudaram = MediaSessionManager.OnActiveSessionsChangedListener { lista ->
        escolher(lista ?: emptyList())
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) { verificar(metadata) }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Caixa.iniciar(this)
        val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val eu = ComponentName(this, MusicaListener::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessoesMudaram, eu)
            escolher(msm.getActiveSessions(eu))
        } catch (_: SecurityException) { /* acesso ainda nao liberado */ }
    }

    override fun onListenerDisconnected() {
        controle?.unregisterCallback(callback)
        controle = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        escopo.cancel()
        super.onDestroy()
    }

    private fun escolher(lista: List<MediaController>) {
        val novo = lista.firstOrNull() ?: return          // a sessao mais recente (a que esta tocando)
        if (novo.sessionToken == controle?.sessionToken) return
        controle?.unregisterCallback(callback)
        controle = novo
        novo.registerCallback(callback)
        verificar(novo.metadata)
    }

    private fun verificar(m: MediaMetadata?) {
        m ?: return
        val titulo = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return
        val artista = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
        val album = m.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val chave = "$artista|$titulo"
        if (chave == ultimaChave) return
        ultimaChave = chave
        Caixa.musicaAtual(artista)

        // 1) o usuario ja corrigiu esse artista no app
        Generos.doArtista(this, artista)?.let { Caixa.informarGenero(it); return }
        // 2) musica gaucha / bandinha pelo nome do artista ou palavras do titulo
        Generos.regional(artista, titulo, album)?.let { Caixa.informarGenero(it); return }

        // se o proprio app de musica informar o genero, usa ele
        val doApp = m.getString(MediaMetadata.METADATA_KEY_GENRE)
        if (!doApp.isNullOrBlank()) { Caixa.informarGenero(doApp); return }

        cache[chave]?.let { Caixa.informarGenero(it); return }
        escopo.launch {
            val g = buscarGenero(artista, titulo)
            if (chave != ultimaChave) return@launch          // ja trocou de musica
            cache[chave] = g
            Caixa.informarGenero(g)
        }
    }

    companion object {
        /** Busca do iTunes: devolve o genero (ex.: "Sertanejo", "Hip-Hop/Rap") ou "" */
        suspend fun buscarGenero(artista: String, titulo: String): String = withContext(Dispatchers.IO) {
            try {
                val limpo = titulo
                    .replace(Regex("\\(.*?\\)|\\[.*?]"), " ")             // tira (Official Video), [Remix]...
                    .replace(Regex("(?i)official|video|audio|lyrics|clipe|ao vivo"), " ")
                    .trim()
                val termo = URLEncoder.encode("$artista $limpo".trim(), "UTF-8")
                val url = URL("https://itunes.apple.com/search?term=$termo&entity=song&limit=1&country=BR")
                val c = url.openConnection() as HttpURLConnection
                c.connectTimeout = 5000; c.readTimeout = 5000
                val txt = c.inputStream.bufferedReader().use { it.readText() }
                c.disconnect()
                val r = JSONObject(txt).optJSONArray("results")
                if (r == null || r.length() == 0) return@withContext ""
                val musica = r.getJSONObject(0)
                val doSom = musica.optString("primaryGenreName", "")
                // o genero principal do ARTISTA vale mais que o da musica
                // (ex.: Dax e rap, mesmo numa musica marcada como Country)
                val idArtista = musica.optLong("artistId", 0L)
                if (idArtista == 0L) return@withContext doSom
                generoArtista[idArtista]?.let { return@withContext it.ifBlank { doSom } }
                val doArtista = try {
                    val c2 = URL("https://itunes.apple.com/lookup?id=$idArtista&country=BR").openConnection() as HttpURLConnection
                    c2.connectTimeout = 5000; c2.readTimeout = 5000
                    val t2 = c2.inputStream.bufferedReader().use { it.readText() }
                    c2.disconnect()
                    val r2 = JSONObject(t2).optJSONArray("results")
                    if (r2 == null || r2.length() == 0) "" else r2.getJSONObject(0).optString("primaryGenreName", "")
                } catch (_: Exception) { "" }
                generoArtista[idArtista] = doArtista
                doArtista.ifBlank { doSom }
            } catch (_: Exception) { "" }
        }

        private val generoArtista = HashMap<Long, String>()

        fun acessoLiberado(ctx: Context): Boolean {
            val lista = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            return lista.contains(ctx.packageName)
        }
    }
}

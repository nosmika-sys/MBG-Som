package com.mbgsom.ambientes

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.MotionEvent
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Guarda se o botão da S Pen está apertado, para o app trocar para a borracha. */
@SuppressLint("ViewConstructor")
class CanetaWebView(ctx: Context) : WebView(ctx) {
    @Volatile var botao = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // A Samsung usa 211..214 (apertar, soltar, mover, cancelar) com o botão da caneta apertado.
        val acao = ev.action
        val samsung = acao in 211..214
        val caneta = ev.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
        val apertado = samsung || (caneta && ev.buttonState and
            (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY) != 0)
        if (samsung || ev.actionMasked == MotionEvent.ACTION_DOWN) botao = apertado
        if (!samsung) return super.dispatchTouchEvent(ev)
        val copia = MotionEvent.obtain(ev)
        copia.action = when (acao) {
            211 -> MotionEvent.ACTION_DOWN
            212 -> MotionEvent.ACTION_UP
            213 -> MotionEvent.ACTION_MOVE
            else -> MotionEvent.ACTION_CANCEL
        }
        return try { super.dispatchTouchEvent(copia) } finally { copia.recycle() }
    }
}

class MainActivity : Activity() {
    private lateinit var web: CanetaWebView
    private var escolha: ValueCallback<Array<Uri>>? = null
    private var entrada: Uri? = null
    private var pendente: Intent? = null
    private var pronta = false
    private var esperandoPermissao = false
    @Volatile private var ocupado = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(salvo: Bundle?) {
        super.onCreate(salvo)
        web = CanetaWebView(this)
        setContentView(web)
        web.setBackgroundColor(getColor(R.color.fundo))
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            textZoom = 100
        }
        val arquivos = WebViewAssetLoader.Builder()
            .addPathHandler("/app/", WebViewAssetLoader.AssetsPathHandler(this).let { h ->
                WebViewAssetLoader.PathHandler { caminho -> h.handle("app/$caminho") }
            })
            .build()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
                if (r.url.host == HOST && r.url.path == "/entrada/arquivo") {
                    val uri = entrada ?: return null
                    val s = runCatching { contentResolver.openInputStream(uri) }.getOrNull() ?: return null
                    return WebResourceResponse("application/octet-stream", null, s)
                }
                return arquivos.shouldInterceptRequest(r.url)
            }

            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.host != HOST

            override fun onPageFinished(v: WebView, url: String) {
                pronta = true
                pendente?.let { receber(it) }
                pendente = null
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                v: WebView, retorno: ValueCallback<Array<Uri>>, p: FileChooserParams
            ): Boolean {
                escolha?.onReceiveValue(null)
                escolha = retorno
                val pdf = p.acceptTypes.any { it.contains("pdf") }
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(if (pdf) "application/pdf" else "*/*")
                return try {
                    startActivityForResult(i, PEDIDO)
                    true
                } catch (e: Exception) {
                    escolha = null
                    false
                }
            }
        }
        web.addJavascriptInterface(Ponte(), "Nativo")
        if (salvo == null) pendente = intent
        web.loadUrl("https://$HOST/app/index.html")
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (pronta) receber(i) else pendente = i
    }

    override fun onResume() {
        super.onResume()
        // voltou da tela de permissão: segue a instalação sozinho
        if (esperandoPermissao) {
            esperandoPermissao = false
            if (Updater.podeInstalar(this)) instalarAtualizacao()
        }
    }

    private fun avisar(estado: String, mais: JSONObject.() -> Unit = {}) {
        val o = JSONObject().put("e", estado).apply(mais)
        runOnUiThread { web.evaluateJavascript("window.atualizacao&&atualizacao($o)", null) }
    }

    private fun emSegundoPlano(falha: String, tarefa: () -> Unit) {
        if (ocupado) return
        ocupado = true
        Thread {
            try { tarefa() } catch (e: Exception) { avisar(falha) } finally { ocupado = false }
        }.start()
    }

    private fun instalarAtualizacao() {
        val f = Updater.arquivo(this)
        when {
            !f.exists() -> avisar("falha")
            !Updater.podeInstalar(this) -> avisar("permissao")
            else -> try {
                Updater.instalar(this, f)
                avisar("pronto")
            } catch (e: Exception) {
                avisar("falha")
            }
        }
    }

    private fun receber(i: Intent) {
        @Suppress("DEPRECATION")
        val uri: Uri = when (i.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        } ?: return
        entrada = uri
        val nome = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "Arquivo"
        val projeto = nome.endsWith(".mdflow", true) || nome.endsWith(".json", true)
        web.evaluateJavascript(
            "entradaAndroid('${if (projeto) "mdflow" else "pdf"}',${JSONObject.quote(nome)})", null
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(pedido: Int, resultado: Int, dados: Intent?) {
        super.onActivityResult(pedido, resultado, dados)
        if (pedido != PEDIDO) return
        val uri = if (resultado == RESULT_OK) dados?.data else null
        escolha?.onReceiveValue(uri?.let { arrayOf(it) })
        escolha = null
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("window.voltarAndroid?voltarAndroid():0") { if (it != "1") moveTaskToBack(true) }
    }

    private inner class Ponte {
        @JavascriptInterface
        fun botao() = web.botao

        @JavascriptInterface
        fun versao(): String = Updater.versao(this@MainActivity)

        @JavascriptInterface
        fun procurar() = emSegundoPlano("erro") {
            val l = Updater.ultima()
            if (Updater.build(l[0]) > Updater.build(versao()))
                avisar("nova") { put("v", l[0]); put("n", JSONArray(l.drop(1))) }
            else avisar("atual")
        }

        @JavascriptInterface
        fun baixar() = emSegundoPlano("falha") {
            Updater.baixar(this@MainActivity) { p -> avisar("baixando") { put("p", p) } }
            runOnUiThread { instalarAtualizacao() }
        }

        @JavascriptInterface
        fun instalar() = runOnUiThread {
            if (Updater.podeInstalar(this@MainActivity)) instalarAtualizacao()
            else {
                esperandoPermissao = true
                Updater.pedirPermissao(this@MainActivity)
            }
        }

        /** Salva em Downloads/MDFlow. */
        @JavascriptInterface
        fun salvar(nome: String, texto: String): String = try {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, nome)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MDFlow")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
            contentResolver.openOutputStream(uri)!!.use { it.write(texto.toByteArray()) }
            "Salvo em Downloads/MDFlow: $nome"
        } catch (e: Exception) {
            "Não consegui salvar (${e.message}). Use o botão Enviar."
        }

        @JavascriptInterface
        fun enviar(nome: String, texto: String) {
            val pasta = File(cacheDir, "envio").apply { deleteRecursively(); mkdirs() }
            val arq = File(pasta, nome.replace('/', '-')).apply { writeText(texto) }
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", arq)
            val i = Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runOnUiThread { startActivity(Intent.createChooser(i, "Enviar projeto")) }
        }
    }

    companion object {
        private const val PEDIDO = 7
        private const val HOST = "appassets.androidplatform.net"
    }
}

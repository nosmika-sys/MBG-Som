package com.mbgsom.wallpapers

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Separa o objeto principal da imagem (pessoa, carro, animal, prédio…) do fundo,
 * no próprio celular, com o ML Kit. O resultado é uma máscara salva ao lado da imagem.
 */
object Depth {
    private const val WORK_W = 768

    fun maskFile(img: File) = File(img.path + ".mask.png")

    private val segmenter by lazy {
        SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
        )
    }

    /**
     * Cria a máscara. Devolve true se achou um objeto que vale separar.
     * onStatus recebe mensagens para mostrar na tela (ex.: baixando o modelo na 1ª vez).
     */
    /** Último motivo de falha (para mostrar na tela). */
    @Volatile var lastError: String? = null

    /** Garante que o modelo do Google está baixado (no app fora da Play Store ele não baixa sozinho). */
    private suspend fun ensureModel(ctx: Context, onStatus: (String) -> Unit) {
        val api = (segmenter as Any) as? OptionalModuleApi ?: return
        val client = ModuleInstall.getClient(ctx)
        val ok = runCatching { client.areModulesAvailable(api).await().areModulesAvailable() }.getOrDefault(false)
        if (ok) return
        onStatus("Baixando o modelo de camadas do Google (só na 1ª vez)…")
        runCatching { client.installModules(ModuleInstallRequest.newBuilder().addApi(api).build()).await() }
        repeat(45) {
            if (runCatching { client.areModulesAvailable(api).await().areModulesAvailable() }.getOrDefault(false)) return
            delay(2000)
        }
    }

    suspend fun makeMask(ctx: Context, img: File, onStatus: (String) -> Unit = {}): Boolean = withContext(Dispatchers.Default) {
        lastError = null
        val out = maskFile(img)
        if (out.exists() && out.length() > 0) return@withContext true

        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(img.path, b)
        if (b.outWidth <= 0) return@withContext false
        var s = 1
        while (b.outWidth / (s * 2) >= WORK_W) s *= 2
        val raw = BitmapFactory.decodeFile(img.path, BitmapFactory.Options().apply { inSampleSize = s })
            ?: return@withContext false
        val h = (raw.height * WORK_W.toFloat() / raw.width).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(raw, WORK_W, h, true)
        if (small != raw) raw.recycle()

        val w = small.width
        val hh = small.height
        var conf: FloatArray? = null

        // 1) U²-Net embutido no app (não depende do Google Play)
        if (Saliency.available(ctx)) {
            try {
                onStatus("Encontrando o objeto principal…")
                val sal = Saliency.run(ctx.applicationContext, small)
                val sp = IntArray(sal.size) { i -> ((sal[i] * 255f).toInt().coerceIn(0, 255) shl 24) or 0xFFFFFF }
                val sb = Bitmap.createBitmap(sp, Saliency.SIZE, Saliency.SIZE, Bitmap.Config.ARGB_8888)
                val up = Bitmap.createScaledBitmap(sb, w, hh, true)
                val upx = IntArray(w * hh)
                up.getPixels(upx, 0, w, 0, 0, w, hh)
                if (up !== sb) up.recycle()
                sb.recycle()
                conf = FloatArray(w * hh) { i -> ((upx[i] ushr 24) and 0xFF) / 255f }
            } catch (e: Throwable) {
                lastError = "U²-Net: ${e.message ?: e.javaClass.simpleName}"
            }
        } else {
            lastError = "modelo U²-Net não veio no app"
        }

        // 2) reserva: recorte do Google (ML Kit)
        if (conf == null) {
            ensureModel(ctx.applicationContext, onStatus)
            for (attempt in 0 until 3) {
                try {
                    val r = segmenter.process(InputImage.fromBitmap(small, 0)).await()
                    val fb = r.foregroundConfidenceMask
                    if (fb != null) {
                        fb.rewind()
                        conf = FloatArray(w * hh) { if (fb.hasRemaining()) fb.get() else 0f }
                    }
                    break
                } catch (e: Exception) {
                    lastError = (lastError?.let { "$it; " } ?: "") + "Google: ${e.message ?: e.javaClass.simpleName}"
                    delay(2500)
                }
            }
        }
        small.recycle()
        val c0 = conf ?: return@withContext false

        keepMainObject(c0, w, hh)

        val px = IntArray(w * hh)
        var covered = 0
        for (i in 0 until w * hh) {
            // borda firme, mas ainda suave
            val t = ((c0[i] - 0.35f) / 0.3f).coerceIn(0f, 1f)
            val a = (t * t * (3f - 2f * t) * 255f).toInt()
            if (a > 128) covered++
            px[i] = (a shl 24) or 0xFFFFFF
        }

        val ratio = covered.toFloat() / (w * hh)
        // objeto muito pequeno ou ocupando quase tudo: não vale separar
        if (ratio < 0.01f || ratio > 0.9f) {
            lastError = if (ratio < 0.01f) "nenhum objeto em destaque na foto" else "o objeto ocupa a foto inteira"
            out.delete()
            return@withContext false
        }

        val mb = Bitmap.createBitmap(px, w, hh, Bitmap.Config.ARGB_8888)
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { mb.compress(Bitmap.CompressFormat.PNG, 100, it) }
        mb.recycle()
        tmp.renameTo(out)
    }

    /**
     * Fica só com o elemento principal: separa as manchas do recorte, dá nota para cada uma
     * (tamanho x proximidade do centro) e apaga as manchas pequenas ou afastadas.
     */
    private fun keepMainObject(c: FloatArray, w: Int, h: Int) {
        val n = w * h
        val label = IntArray(n)
        val queue = IntArray(n)
        val areas = ArrayList<Int>()
        val scores = ArrayList<Double>()
        var next = 0
        for (start in 0 until n) {
            if (label[start] != 0 || c[start] < 0.5f) continue
            next++
            var qh = 0
            var qt = 0
            queue[qt++] = start
            label[start] = next
            var area = 0
            var sx = 0.0
            var sy = 0.0
            while (qh < qt) {
                val p = queue[qh++]
                area++
                val px = p % w
                val py = p / w
                sx += px; sy += py
                if (px > 0) { val q = p - 1; if (label[q] == 0 && c[q] >= 0.5f) { label[q] = next; queue[qt++] = q } }
                if (px < w - 1) { val q = p + 1; if (label[q] == 0 && c[q] >= 0.5f) { label[q] = next; queue[qt++] = q } }
                if (py > 0) { val q = p - w; if (label[q] == 0 && c[q] >= 0.5f) { label[q] = next; queue[qt++] = q } }
                if (py < h - 1) { val q = p + w; if (label[q] == 0 && c[q] >= 0.5f) { label[q] = next; queue[qt++] = q } }
            }
            val cx = sx / area / w - 0.5
            val cy = sy / area / h - 0.5
            val center = kotlin.math.exp(-(cx * cx + cy * cy) / (2 * 0.3 * 0.3))
            areas += area
            scores += area * (0.35 + 0.65 * center)
        }
        if (next <= 1) return
        val best = scores.maxOrNull() ?: return
        val keep = BooleanArray(next + 1)
        for (i in 0 until next) keep[i + 1] = scores[i] >= best * 0.35
        for (i in 0 until n) {
            val l = label[i]
            if (l != 0 && !keep[l]) c[i] = 0f
        }
    }
}

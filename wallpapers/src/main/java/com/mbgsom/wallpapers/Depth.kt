package com.mbgsom.wallpapers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Separa o elemento principal da imagem do fundo, no próprio celular.
 * Só separa quando tem certeza: dois modelos precisam concordar sobre o objeto,
 * e o recorte precisa ser limpo. Se não, deixa a imagem inteira (sem estragar).
 */
object Depth {
    private const val WORK_W = 1080
    private const val GRID = 256

    fun depthFile(img: File) = File(img.path + ".depth.png")
    fun maskFile(img: File) = File(img.path + ".mask2.png") // .mask2: recortes antigos (modelo fraco) são ignorados

    /** Motivo de não ter separado (para mostrar na tela). */
    @Volatile var lastError: String? = null

    /** Calcula a profundidade de cada ponto da foto (perto = claro). Sempre dá um resultado. */
    suspend fun makeDepth(ctx: Context, img: File, onStatus: (String) -> Unit = {}): Boolean = withContext(Dispatchers.Default) {
        val out = depthFile(img)
        if (out.exists() && out.length() > 0) return@withContext true
        val app = ctx.applicationContext
        if (!Saliency.available(app, Saliency.DEPTH)) { lastError = "modelo de profundidade não veio no app"; return@withContext false }
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(img.path, b)
        if (b.outWidth <= 0) return@withContext false
        var s = 1
        while (b.outWidth / (s * 2) >= 1036 && b.outHeight / (s * 2) >= 1036) s *= 2
        val raw = BitmapFactory.decodeFile(img.path, BitmapFactory.Options().apply { inSampleSize = s })
            ?: return@withContext false
        onStatus("Calculando a profundidade da imagem…")
        val d = try {
            Saliency.run(app, raw, Saliency.DEPTH)
        } catch (e: Throwable) {
            lastError = "erro na profundidade: ${e.message ?: e.javaClass.simpleName}"
            null
        } finally {
            raw.recycle()
        }
        if (d == null) return@withContext false
        val n = Saliency.DEPTH.size
        val px = IntArray(n * n) { i ->
            val v = (d[i] * 255f).toInt().coerceIn(0, 255)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val bmp = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        tmp.renameTo(out)
    }

    suspend fun makeMask(ctx: Context, img: File, onStatus: (String) -> Unit = {}): Boolean = withContext(Dispatchers.Default) {
        lastError = null
        val out = maskFile(img)
        if (out.exists() && out.length() > 0) return@withContext true
        val app = ctx.applicationContext

        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(img.path, b)
        if (b.outWidth <= 0) { lastError = "imagem inválida"; return@withContext false }
        var s = 1
        while (b.outWidth / (s * 2) >= WORK_W) s *= 2
        val raw = BitmapFactory.decodeFile(img.path, BitmapFactory.Options().apply { inSampleSize = s })
        if (raw == null) { lastError = "imagem inválida"; return@withContext false }
        val w = minOf(WORK_W, raw.width)
        val h = (raw.height * w.toFloat() / raw.width).toInt().coerceAtLeast(1)
        val small = if (raw.width == w) raw else Bitmap.createScaledBitmap(raw, w, h, true).also { raw.recycle() }

        val hasIs = Saliency.available(app, Saliency.ISNET)
        val hasU2 = Saliency.available(app, Saliency.U2NETP)
        if (!hasIs && !hasU2) {
            small.recycle()
            lastError = "modelos de recorte não vieram no app"
            return@withContext false
        }

        var main: FloatArray? = null
        var mainSize = 0
        var check: FloatArray? = null
        try {
            onStatus("Analisando a imagem…")
            if (hasIs) {
                main = Saliency.run(app, small, Saliency.ISNET)
                mainSize = Saliency.ISNET.size
                if (hasU2) {
                    onStatus("Conferindo o recorte…")
                    check = Saliency.run(app, small, Saliency.U2NETP)
                }
            } else {
                main = Saliency.run(app, small, Saliency.U2NETP)
                mainSize = Saliency.U2NETP.size
            }
        } catch (e: Throwable) {
            lastError = "erro no recorte: ${e.message ?: e.javaClass.simpleName}"
        }
        val mainMap = main
        if (mainMap == null) {
            small.recycle()
            return@withContext false
        }

        // ---- verificação de qualidade (numa grade 256x256) ----
        fun sample(map: FloatArray, size: Int, gx: Int, gy: Int): Float =
            map[(gy * size / GRID).coerceAtMost(size - 1) * size + (gx * size / GRID).coerceAtMost(size - 1)]
        var inMain = 0
        var unsure = 0
        var inter = 0
        var union = 0
        val chk = check
        for (gy in 0 until GRID) for (gx in 0 until GRID) {
            val v = sample(mainMap, mainSize, gx, gy)
            val a = v > 0.5f
            if (a) inMain++
            if (v > 0.15f && v < 0.85f) unsure++
            if (chk != null) {
                val bb = sample(chk, Saliency.U2NETP.size, gx, gy) > 0.5f
                if (a && bb) inter++
                if (a || bb) union++
            }
        }
        val cover = inMain.toFloat() / (GRID * GRID)
        val unsureRatio = unsure.toFloat() / maxOf(1, inMain)
        val iou = if (chk != null) inter.toFloat() / maxOf(1, union) else 1f
        val reason = when {
            cover < 0.03f -> "nenhum objeto em destaque"
            cover > 0.85f -> "o objeto ocupa a imagem inteira"
            iou < 0.7f -> "imagem confusa, os modelos não concordaram sobre o objeto"
            unsureRatio > 0.35f -> "borda do objeto indefinida"
            else -> null
        }
        if (reason != null) {
            small.recycle()
            lastError = reason
            out.delete()
            return@withContext false
        }

        // ---- máscara na resolução de trabalho ----
        val sp = IntArray(mainMap.size) { i -> ((mainMap[i] * 255f).toInt().coerceIn(0, 255) shl 24) or 0xFFFFFF }
        val sb = Bitmap.createBitmap(sp, mainSize, mainSize, Bitmap.Config.ARGB_8888)
        val up = Bitmap.createScaledBitmap(sb, w, h, true)
        val upx = IntArray(w * h)
        up.getPixels(upx, 0, w, 0, 0, w, h)
        if (up !== sb) up.recycle()
        sb.recycle()
        small.recycle()
        val conf = FloatArray(w * h) { i -> ((upx[i] ushr 24) and 0xFF) / 255f }

        keepMainObject(conf, w, h)
        fillHoles(conf, w, h)

        val px = IntArray(w * h)
        for (i in 0 until w * h) {
            // borda firme e limpa
            val t = ((conf[i] - 0.4f) / 0.2f).coerceIn(0f, 1f)
            val a = (t * t * (3f - 2f * t) * 255f).toInt()
            px[i] = (a shl 24) or 0xFFFFFF
        }
        val mb = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { mb.compress(Bitmap.CompressFormat.PNG, 100, it) }
        mb.recycle()
        tmp.renameTo(out)
    }

    /** Fica só com o elemento principal: maior mancha e mais central; apaga manchas pequenas ou afastadas. */
    private fun keepMainObject(c: FloatArray, w: Int, h: Int) {
        val n = w * h
        val label = IntArray(n)
        val queue = IntArray(n)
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

    /** Preenche buracos dentro do objeto (partes do fundo totalmente cercadas pelo objeto). */
    private fun fillHoles(c: FloatArray, w: Int, h: Int) {
        val n = w * h
        val outside = BooleanArray(n)
        val queue = IntArray(n)
        var qt = 0
        fun push(p: Int) {
            if (!outside[p] && c[p] < 0.5f) {
                outside[p] = true
                queue[qt++] = p
            }
        }
        for (x in 0 until w) { push(x); push((h - 1) * w + x) }
        for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
        var qh = 0
        while (qh < qt) {
            val p = queue[qh++]
            val x = p % w
            val y = p / w
            if (x > 0) push(p - 1)
            if (x < w - 1) push(p + 1)
            if (y > 0) push(p - w)
            if (y < h - 1) push(p + w)
        }
        for (i in 0 until n) if (c[i] < 0.5f && !outside[i]) c[i] = 1f
    }
}

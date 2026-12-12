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

    fun layersFile(img: File) = File(img.path + ".mid.png")

    /**
     * Camada do meio (cenário mais perto que o fundo), tirada do mapa de profundidade.
     * Só é criada se o corte seguir as bordas reais da foto — senão apareceria halo.
     */
    suspend fun makeLayers(ctx: Context, img: File): Boolean = withContext(Dispatchers.Default) {
        val out = layersFile(img)
        if (out.exists()) return@withContext true
        val df = depthFile(img)
        if (!df.exists()) return@withContext false
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(img.path, b)
        if (b.outWidth <= 0) return@withContext false
        var s = 1
        while (b.outWidth / (s * 2) >= 720) s *= 2
        val raw = BitmapFactory.decodeFile(img.path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return@withContext false
        val w = minOf(720, raw.width)
        val h = (raw.height * w.toFloat() / raw.width).toInt().coerceAtLeast(1)
        val n = w * h
        val g = FloatArray(n)
        run {
            val sm = Bitmap.createScaledBitmap(raw, w, h, true)
            val px = IntArray(n)
            sm.getPixels(px, 0, w, 0, 0, w, h)
            if (sm !== raw) sm.recycle()
            raw.recycle()
            for (i in 0 until n) {
                val c = px[i]
                g[i] = (0.299f * ((c shr 16) and 0xFF) + 0.587f * ((c shr 8) and 0xFF) + 0.114f * (c and 0xFF)) / 255f
            }
        }
        val d = readGray(df, w, h) ?: return@withContext false
        // borda da profundidade "grudada" nas bordas da foto (filtro guiado)
        val dg = guided(g, d, w, h, (w / 50).coerceAtLeast(4), 1e-3f)

        // limiar: os ~40% mais perto viram a camada do meio
        val sample = FloatArray(4096) { dg[(it.toLong() * n / 4096).toInt()] }
        sample.sort()
        val t = sample[(sample.size * 0.6f).toInt()]
        val near = FloatArray(n) {
            val x = ((dg[it] - (t - 0.012f)) / 0.024f).coerceIn(0f, 1f)
            x * x * (3f - 2f * x)
        }
        // tira o objeto principal (ele é a camada da frente)
        val mf = maskFile(img)
        val subj = if (mf.exists()) readAlpha(mf, w, h) else null
        if (subj != null) {
            for (y in 0 until h) for (x in 0 until w) {
                var mx = 0f
                for (dy in -2..2) for (dx in -2..2) {
                    val xx = (x + dx).coerceIn(0, w - 1)
                    val yy = (y + dy).coerceIn(0, h - 1)
                    val v = subj[yy * w + xx]
                    if (v > mx) mx = v
                }
                near[y * w + x] *= (1f - mx)
            }
        }
        var area = 0f
        for (v in near) area += v
        area /= n
        if (area < 0.06f || area > 0.6f) { out.delete(); return@withContext false }

        // nota da borda: o corte precisa passar por bordas de verdade da foto
        var edgeSum = 0.0
        var edgeCnt = 0
        var allSum = 0.0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val gx = g[i + 1] - g[i - 1]
            val gy = g[i + w] - g[i - w]
            val mag = kotlin.math.sqrt(gx * gx + gy * gy)
            allSum += mag
            val inside = near[i] > 0.5f
            if (inside != (near[i + 1] > 0.5f) || inside != (near[i + w] > 0.5f)) { edgeSum += mag; edgeCnt++ }
        }
        val score = if (edgeCnt < 50) 0.0 else (edgeSum / edgeCnt) / (allSum / ((w - 2) * (h - 2)) + 1e-6)
        if (score < 2.0) { out.delete(); return@withContext false }

        val px = IntArray(n) { (((near[it] * 255f).toInt().coerceIn(0, 255)) shl 24) or 0xFFFFFF }
        val bmp = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        tmp.renameTo(out)
    }

    private fun readGray(f: File, w: Int, h: Int): FloatArray? {
        val bm = BitmapFactory.decodeFile(f.path) ?: return null
        val sc = Bitmap.createScaledBitmap(bm, w, h, true)
        val px = IntArray(w * h)
        sc.getPixels(px, 0, w, 0, 0, w, h)
        if (sc !== bm) sc.recycle()
        bm.recycle()
        return FloatArray(w * h) { ((px[it] shr 8) and 0xFF) / 255f }
    }

    private fun readAlpha(f: File, w: Int, h: Int): FloatArray? {
        val bm = BitmapFactory.decodeFile(f.path) ?: return null
        val sc = Bitmap.createScaledBitmap(bm, w, h, true)
        val px = IntArray(w * h)
        sc.getPixels(px, 0, w, 0, 0, w, h)
        if (sc !== bm) sc.recycle()
        bm.recycle()
        return FloatArray(w * h) { ((px[it] ushr 24) and 0xFF) / 255f }
    }

    /** Média em janela (2r+1)^2, separável, O(n). */
    private fun box(a: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            var s = 0f
            val row = y * w
            for (x in -r..r) s += a[row + x.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = s / (2 * r + 1)
                s += a[row + (x + r + 1).coerceAtMost(w - 1)] - a[row + (x - r).coerceAtLeast(0)]
            }
        }
        for (x in 0 until w) {
            var s = 0f
            for (y in -r..r) s += tmp[y.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                out[y * w + x] = s / (2 * r + 1)
                s += tmp[(y + r + 1).coerceAtMost(h - 1) * w + x] - tmp[(y - r).coerceAtLeast(0) * w + x]
            }
        }
        return out
    }

    private fun guided(i: FloatArray, p: FloatArray, w: Int, h: Int, r: Int, eps: Float): FloatArray {
        val n = w * h
        val mI = box(i, w, h, r)
        val mP = box(p, w, h, r)
        val ip = FloatArray(n) { i[it] * p[it] }
        val ii = FloatArray(n) { i[it] * i[it] }
        val mIP = box(ip, w, h, r)
        val mII = box(ii, w, h, r)
        val a = FloatArray(n)
        val bb = FloatArray(n)
        for (k in 0 until n) {
            val cov = mIP[k] - mI[k] * mP[k]
            val v = mII[k] - mI[k] * mI[k]
            a[k] = cov / (v + eps)
            bb[k] = mP[k] - a[k] * mI[k]
        }
        val ma = box(a, w, h, r)
        val mb = box(bb, w, h, r)
        return FloatArray(n) { (ma[it] * i[it] + mb[it]).coerceIn(0f, 1f) }
    }

    fun fillFile(img: File) = File(img.path + ".fill.png")

    /**
     * Redesenha o fundo atrás do objeto (e da camada do meio) com o big-LaMa.
     * Salva só a parte reconstruída (com transparência no resto).
     */
    suspend fun makeFill(ctx: Context, img: File): Boolean = withContext(Dispatchers.Default) {
        val out = fillFile(img)
        if (out.exists()) return@withContext true
        val app = ctx.applicationContext
        if (!Inpaint.available(app)) return@withContext false
        val mf = maskFile(img)
        val lf = layersFile(img)
        if (!mf.exists() && !lf.exists()) return@withContext false
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(img.path, b)
        if (b.outWidth <= 0) return@withContext false
        var s = 1
        while (b.outWidth / (s * 2) >= 1024) s *= 2
        val raw = BitmapFactory.decodeFile(img.path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return@withContext false
        val w = minOf(1024, raw.width)
        val h = (raw.height * w.toFloat() / raw.width).toInt().coerceAtLeast(1)
        val base = if (raw.width == w) raw else Bitmap.createScaledBitmap(raw, w, h, true).also { raw.recycle() }

        // buraco = objeto + meio, um pouco maior (o quanto as camadas podem se afastar)
        val hole = BooleanArray(w * h)
        for (f in listOf(mf, lf)) {
            if (!f.exists()) continue
            val a = readAlpha(f, w, h) ?: continue
            for (i in a.indices) if (a[i] > 0.3f) hole[i] = true
        }
        val r = (0.035f * w).toInt().coerceAtLeast(4)
        val dil = dilate(hole, w, h, r)
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (dil[y * w + x]) {
            if (x < x0) x0 = x; if (x > x1) x1 = x
            if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        if (x1 < 0) { base.recycle(); return@withContext false }
        val pad = (maxOf(x1 - x0, y1 - y0) * 0.15f).toInt().coerceAtLeast(48)
        x0 = (x0 - pad).coerceAtLeast(0); y0 = (y0 - pad).coerceAtLeast(0)
        x1 = (x1 + pad).coerceAtMost(w - 1); y1 = (y1 + pad).coerceAtMost(h - 1)
        val cw = x1 - x0 + 1
        val ch = y1 - y0 + 1

        val crop = Bitmap.createBitmap(base, x0, y0, cw, ch)
        val in512 = Bitmap.createScaledBitmap(crop, Inpaint.SIZE, Inpaint.SIZE, true)
        val hole512 = BooleanArray(Inpaint.SIZE * Inpaint.SIZE) { i ->
            val yy = y0 + (i / Inpaint.SIZE) * ch / Inpaint.SIZE
            val xx = x0 + (i % Inpaint.SIZE) * cw / Inpaint.SIZE
            dil[yy.coerceIn(0, h - 1) * w + xx.coerceIn(0, w - 1)]
        }
        val res = try {
            Inpaint.run(app, in512, hole512)
        } catch (e: Throwable) {
            lastError = "reconstrução: ${e.message ?: e.javaClass.simpleName}"
            null
        }
        if (in512 !== crop) in512.recycle()
        crop.recycle()
        base.recycle()
        if (res == null) return@withContext false
        val back = Bitmap.createScaledBitmap(res, cw, ch, true)
        if (back !== res) res.recycle()

        // imagem do tamanho de trabalho, só com a parte reconstruída (borda suave)
        val bp = IntArray(cw * ch)
        back.getPixels(bp, 0, cw, 0, 0, cw, ch)
        back.recycle()
        val outPx = IntArray(w * h)
        val soft = (r * 0.25f).toInt().coerceAtLeast(2)
        val inner = dilate(hole, w, h, (r - soft).coerceAtLeast(1))
        for (y in y0..y1) for (x in x0..x1) {
            val i = y * w + x
            if (!dil[i]) continue
            val alpha = if (inner[i]) 255 else 160
            outPx[i] = (alpha shl 24) or (bp[(y - y0) * cw + (x - x0)] and 0xFFFFFF)
        }
        val fb = Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { fb.compress(Bitmap.CompressFormat.PNG, 100, it) }
        fb.recycle()
        tmp.renameTo(out)
    }

    /** Dilatação quadrada (separável). */
    private fun dilate(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        for (y in 0 until h) {
            var last = -1_000_000
            for (x in 0 until w) { if (src[y * w + x]) last = x; if (x - last <= r) tmp[y * w + x] = true }
            last = 1_000_000
            for (x in w - 1 downTo 0) { if (src[y * w + x]) last = x; if (last - x <= r) tmp[y * w + x] = true }
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            var last = -1_000_000
            for (y in 0 until h) { if (tmp[y * w + x]) last = y; if (y - last <= r) out[y * w + x] = true }
            last = 1_000_000
            for (y in h - 1 downTo 0) { if (tmp[y * w + x]) last = y; if (last - y <= r) out[y * w + x] = true }
        }
        return out
    }
}

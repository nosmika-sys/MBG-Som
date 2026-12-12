package com.mbgsom.wallpapers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import java.io.File
import kotlin.math.max

object Photos {
    /** Imagem aplicada como papel de parede. */
    fun currentFile(ctx: Context) = File(ctx.filesDir, "wallpaper.jpg")

    /** Imagem própria da tela de bloqueio (quando não está ligada à tela inicial). */
    fun lockFile(ctx: Context) = File(ctx.filesDir, "lock.jpg")

    /** Qual imagem a tela de bloqueio usa agora. */
    fun lockSource(ctx: Context): File {
        val lf = lockFile(ctx)
        return if (Prefs.link(Prefs.of(ctx)) || !lf.exists()) currentFile(ctx) else lf
    }

    fun setLock(ctx: Context, src: File, withMask: Boolean = true) = copyWithMask(src, lockFile(ctx), withMask)

    /** Pasta das imagens baixadas para pré-visualizar. */
    fun previewDir(ctx: Context) = File(ctx.cacheDir, "preview")

    /** Copia a imagem escolhida para ser o papel de parede (troca de uma vez, sem arquivo pela metade). */
    fun setCurrent(ctx: Context, src: File, withMask: Boolean = true) = copyWithMask(src, currentFile(ctx), withMask)

    /** Copia a imagem e a máscara de camadas (se houver). A máscara vai primeiro para a imagem nova já achar ela. */
    fun copyWithMask(src: File, dest: File, withMask: Boolean = true) {
        val sm = Depth.maskFile(src)
        val dm = Depth.maskFile(dest)
        if (withMask && sm.exists()) copyAtomic(sm, dm) else dm.delete()
        val sd = Depth.depthFile(src)
        val dd = Depth.depthFile(dest)
        if (withMask && sd.exists()) copyAtomic(sd, dd) else dd.delete()
        copyAtomic(src, dest)
    }

    private fun copyAtomic(src: File, dest: File) {
        val tmp = File(dest.path + ".tmp")
        src.copyTo(tmp, overwrite = true)
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    /** Apaga as prévias antigas, mantendo só a indicada. */
    fun cleanPreviews(ctx: Context, keep: File?) {
        previewDir(ctx).listFiles()?.forEach { if (keep == null || !it.name.startsWith(keep.name)) it.delete() }
    }

    /**
     * Carrega a foto cortada para a tela (w x h) + sobra do movimento.
     * Com mapa de profundidade: a imagem INTEIRA se deforma suavemente pela distância de cada ponto
     * (estilo dos iPhones antigos) — nada é recortado, então não aparece sombra nem fantasma.
     * Com máscara: uma cópia só do objeto, com a mesma deformação, para o relógio passar atrás dele.
     */
    fun loadScene(file: File, w: Int, h: Int, intensity: Float, layered: Boolean = true, blurBg: Boolean = false, depthAmt: Float = 0.3f): Scene? {
        if (!file.exists() || w <= 0 || h <= 0) return null
        val m = (0.06f * w * intensity).toInt().coerceAtLeast(2)
        val fw = w + 2 * m
        val fh = h + 2 * m

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= fw && bounds.outHeight / (sample * 2) >= fh) sample *= 2

        val src = BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null

        // corte central para a proporção da tela (em fração da imagem; vale também para os mapas)
        val scale = max(fw.toFloat() / src.width, fh.toFloat() / src.height)
        val fl = ((src.width - fw / scale) / 2f) / src.width
        val ft = ((src.height - fh / scale) / 2f) / src.height
        val fr = 1f - fl
        val fb = 1f - ft
        fun rectFor(bw: Int, bh: Int) = Rect((fl * bw).toInt(), (ft * bh).toInt(), (fr * bw).toInt(), (fb * bh).toInt())

        val filter = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val out = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, rectFor(src.width, src.height), Rect(0, 0, fw, fh), filter)
        src.recycle()

        // ---- grade de profundidade ----
        val cols = 48
        val rows = (cols * fh.toFloat() / fw).toInt().coerceIn(48, 128)
        var grid: FloatArray? = null
        val depthFile = Depth.depthFile(file)
        if (layered && depthFile.exists()) {
            val dm = BitmapFactory.decodeFile(depthFile.path)
            if (dm != null) {
                // recorta igual à foto e reduz em etapas (suaviza para a imagem não "rasgar")
                val crop = Bitmap.createBitmap(cols * 4 + 4, rows * 4 + 4, Bitmap.Config.ARGB_8888)
                Canvas(crop).drawBitmap(dm, rectFor(dm.width, dm.height), Rect(0, 0, crop.width, crop.height), filter)
                dm.recycle()
                val small = Bitmap.createScaledBitmap(crop, cols + 1, rows + 1, true)
                val px = IntArray((cols + 1) * (rows + 1))
                small.getPixels(px, 0, cols + 1, 0, 0, cols + 1, rows + 1)
                if (small !== crop) small.recycle()
                crop.recycle()
                val raw = FloatArray(px.size) { ((px[it] shr 8) and 0xFF) / 255f }
                // suavização extra 3x3 (duas passadas)
                var cur = raw
                repeat(5) {
                    val nx = FloatArray(cur.size)
                    for (r in 0..rows) for (c in 0..cols) {
                        var sum = 0f
                        var cnt = 0
                        for (dr in -1..1) for (dc in -1..1) {
                            val rr = r + dr
                            val cc = c + dc
                            if (rr in 0..rows && cc in 0..cols) { sum += cur[rr * (cols + 1) + cc]; cnt++ }
                        }
                        nx[r * (cols + 1) + c] = sum / cnt
                    }
                    cur = nx
                }
                // a imagem inteira se move junto; a profundidade só dá um toque (perto um pouco mais, longe um pouco menos)
                val amt = depthAmt.coerceIn(0f, 1f) * 0.6f
                grid = FloatArray(cur.size) { (0.7f + amt * (cur[it] - 0.5f)).coerceIn(0f, 1f) }
            }
        }

        val base = if (grid != null) Layer(out, 1f, grid = grid, cols = cols, rows = rows) else Layer(out, 1f)

        // ---- cópia só do objeto (para o relógio passar atrás) ----
        val maskFile = Depth.maskFile(file)
        val mask = if (layered && maskFile.exists()) BitmapFactory.decodeFile(maskFile.path) else null
        if (mask == null) return Scene(listOf(base), w, h, m)

        val mc = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        Canvas(mc).drawBitmap(mask, rectFor(mask.width, mask.height), Rect(0, 0, fw, fh), filter)
        mask.recycle()
        val fg = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        val fgc = Canvas(fg)
        fgc.drawBitmap(out, 0f, 0f, null)
        fgc.drawBitmap(mc, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        mc.recycle()
        if (!hasVisible(fg)) {
            fg.recycle()
            return Scene(listOf(base), w, h, m)
        }
        val front = if (grid != null) Layer(fg, 1f, grid = grid, cols = cols, rows = rows) else Layer(fg, 1f)
        return Scene(listOf(base, front), w, h, m)
    }

    /** Confere (por amostragem) se a camada tem algum pixel visível. */
    private fun hasVisible(b: Bitmap): Boolean {
        val stepX = maxOf(1, b.width / 64)
        val stepY = maxOf(1, b.height / 128)
        var y = 0
        while (y < b.height) {
            var x = 0
            while (x < b.width) {
                if ((b.getPixel(x, y) ushr 24) > 100) return true
                x += stepX
            }
            y += stepY
        }
        return false
    }
}

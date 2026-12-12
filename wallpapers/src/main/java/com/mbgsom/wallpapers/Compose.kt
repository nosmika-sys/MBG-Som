package com.mbgsom.wallpapers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Monta wallpapers no formato do celular:
 *  - modo 1 (encaixar): imagem deitada inteira, sem cortar, completando em cima e embaixo com a cor do fundo;
 *  - modo 2 (logo): logo centralizada sobre fundo preto (logos escuras viram brancas).
 */
object Compose {
    const val W = 1440   // tela nativa do Galaxy S22 Ultra
    const val H = 3088

    fun make(src: File, dest: File, mode: Int) {
        val out = when (mode) {
            1 -> fit(src)
            2 -> logo(src)
            else -> null
        } ?: throw IllegalStateException("não foi possível montar a imagem")
        val tmp = File(dest.path + ".tmp")
        tmp.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        out.recycle()
        if (!tmp.renameTo(dest)) { tmp.copyTo(dest, true); tmp.delete() }
    }

    private fun decode(src: File, minW: Int): Bitmap? {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.path, b)
        if (b.outWidth <= 0) return null
        var s = 1
        while (b.outWidth / (s * 2) >= minW) s *= 2
        return BitmapFactory.decodeFile(src.path, BitmapFactory.Options().apply {
            inSampleSize = s
            inPreferredConfig = Bitmap.Config.ARGB_8888
        })
    }

    /** Cor média e "variação" das bordas (para saber se o fundo é liso). */
    private fun border(b: Bitmap): Pair<Int, Float> {
        var r = 0L; var g = 0L; var bl = 0L; var n = 0
        val samples = ArrayList<Int>()
        val stepX = max(1, b.width / 80)
        val stepY = max(1, b.height / 40)
        for (x in 0 until b.width step stepX) { samples += b.getPixel(x, 0); samples += b.getPixel(x, b.height - 1) }
        for (y in 0 until b.height step stepY) { samples += b.getPixel(0, y); samples += b.getPixel(b.width - 1, y) }
        for (c in samples) { r += Color.red(c); g += Color.green(c); bl += Color.blue(c); n++ }
        val ar = (r / n).toInt(); val ag = (g / n).toInt(); val ab = (bl / n).toInt()
        var dev = 0f
        for (c in samples) dev += (abs(Color.red(c) - ar) + abs(Color.green(c) - ag) + abs(Color.blue(c) - ab)) / 3f
        return Color.rgb(ar, ag, ab) to dev / n / 255f
    }

    private fun fit(src: File): Bitmap? {
        val img = decode(src, W) ?: return null
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val filter = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val (color, dev) = border(img)
        if (dev < 0.06f) {
            c.drawColor(color)                   // fundo liso (ex.: preto): emenda invisível
        } else {
            // fundo variado: a própria imagem ampliada, bem escura e suave por trás
            val tiny = Bitmap.createScaledBitmap(img, max(4, img.width / 32), max(4, img.height / 32), true)
            val cover = max(W.toFloat() / tiny.width, H.toFloat() / tiny.height)
            val cw = tiny.width * cover
            val ch = tiny.height * cover
            val dark = Paint(filter).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(0.35f, 0.35f, 0.35f, 1f) })
            }
            c.drawBitmap(tiny, null, RectF((W - cw) / 2f, (H - ch) / 2f, (W + cw) / 2f, (H + ch) / 2f), dark)
            tiny.recycle()
        }
        val s = W.toFloat() / img.width
        val dh = img.height * s
        val top = (H - dh) * 0.45f
        c.drawBitmap(img, Rect(0, 0, img.width, img.height), RectF(0f, top, W.toFloat(), top + dh), filter)
        img.recycle()
        return out
    }

    private fun logo(src: File): Bitmap? {
        val raw = decode(src, 1200) ?: return null
        val img = raw.copy(Bitmap.Config.ARGB_8888, true)
        raw.recycle()
        val n = img.width * img.height
        val px = IntArray(n)
        img.getPixels(px, 0, img.width, 0, 0, img.width, img.height)

        // logo sem transparência (fundo liso): tira o fundo pela cor do canto
        val corner = px[0]
        if (Color.alpha(corner) > 250) {
            for (i in 0 until n) {
                val p = px[i]
                val d = abs(Color.red(p) - Color.red(corner)) + abs(Color.green(p) - Color.green(corner)) + abs(Color.blue(p) - Color.blue(corner))
                if (d < 40) px[i] = 0
            }
        }
        // brilho e saturação da logo: escura e sem cor -> vira branca para aparecer no preto
        var lum = 0.0; var sat = 0.0; var cnt = 0
        var x0 = img.width; var y0 = img.height; var x1 = -1; var y1 = -1
        for (i in 0 until n) {
            val p = px[i]
            if (Color.alpha(p) < 40) continue
            val r = Color.red(p) / 255f; val g = Color.green(p) / 255f; val b = Color.blue(p) / 255f
            lum += 0.299 * r + 0.587 * g + 0.114 * b
            sat += (max(r, max(g, b)) - min(r, min(g, b)))
            cnt++
            val x = i % img.width; val y = i / img.width
            if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        if (cnt < 50 || x1 < 0) { img.recycle(); return null }
        if (lum / cnt < 0.3 && sat / cnt < 0.25) {
            for (i in 0 until n) {
                val p = px[i]
                if (Color.alpha(p) == 0) continue
                px[i] = Color.argb(Color.alpha(p), 255 - Color.red(p), 255 - Color.green(p), 255 - Color.blue(p))
            }
        }
        img.setPixels(px, 0, img.width, 0, 0, img.width, img.height)

        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.BLACK)
        val bw = (x1 - x0 + 1).toFloat()
        val bh = (y1 - y0 + 1).toFloat()
        val s = min(W * 0.72f / bw, H * 0.38f / bh)
        val dw = bw * s
        val dh = bh * s
        val left = (W - dw) / 2f
        val top = H * 0.46f - dh / 2f
        c.drawBitmap(img, Rect(x0, y0, x1 + 1, y1 + 1), RectF(left, top, left + dw, top + dh),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        img.recycle()
        return out
    }
}

package com.mbgsom.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Redesenha o ícone de qualquer app no estilo da launcher. */
object IconStyler {
    private val cache = LruCache<String, Bitmap>(400)

    fun clear() = cache.evictAll()

    /** Cor de destaque: a cor mais viva do wallpaper (clareada para aparecer) ou a escolhida. */
    fun accent(ctx: Context, cfg: IconCfg): Int {
        if (!cfg.autoAccent) return cfg.accent
        val wc = runCatching { WallpaperManager.getInstance(ctx).getWallpaperColors(WallpaperManager.FLAG_SYSTEM) }.getOrNull()
            ?: return Color.WHITE
        val cands = listOfNotNull(wc.primaryColor, wc.secondaryColor, wc.tertiaryColor).map { it.toArgb() }
        val best = cands.maxByOrNull { sat(it) } ?: return Color.WHITE
        if (sat(best) < 0.18f) return Color.WHITE
        val hsv = FloatArray(3)
        Color.colorToHSV(best, hsv)
        hsv[1] = max(hsv[1], 0.55f)
        hsv[2] = max(hsv[2], 0.95f)
        return Color.HSVToColor(hsv)
    }

    private fun sat(c: Int): Float {
        val r = Color.red(c) / 255f; val g = Color.green(c) / 255f; val b = Color.blue(c) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        return if (mx == 0f) 0f else (mx - mn) / mx
    }

    fun get(ctx: Context, app: AppItem, cfg: IconCfg, accent: Int, size: Int): Bitmap {
        val k = app.key + "|" + cfg.key(accent) + "|" + size
        cache.get(k)?.let { return it }
        val d = app.info.getIcon(ctx.resources.displayMetrics.densityDpi.coerceAtLeast(480))
        val b = runCatching { render(d, cfg, accent, size) }.getOrElse { plain(d, size) }
        cache.put(k, b)
        return b
    }

    // ------------------------------------------------------------------ formas

    fun shapePath(shape: Int, s: Float): Path {
        val p = Path()
        when (shape) {
            0 -> p.addCircle(s / 2f, s / 2f, s / 2f, Path.Direction.CW)
            2 -> p.addRoundRect(RectF(0f, 0f, s, s), s * 0.22f, s * 0.22f, Path.Direction.CW)
            3 -> { // gota: arredondada com o canto superior direito reto
                val r = s / 2f
                p.addRoundRect(RectF(0f, 0f, s, s), floatArrayOf(r, r, s * 0.12f, s * 0.12f, r, r, r, r), Path.Direction.CW)
            }
            else -> { // squircle
                val k = 0.84f
                p.moveTo(s / 2f, 0f)
                p.cubicTo(s * k, 0f, s, s * (1 - k), s, s / 2f)
                p.cubicTo(s, s * k, s * k, s, s / 2f, s)
                p.cubicTo(s * (1 - k), s, 0f, s * k, 0f, s / 2f)
                p.cubicTo(0f, s * (1 - k), s * (1 - k), 0f, s / 2f, 0f)
                p.close()
            }
        }
        return p
    }

    // ------------------------------------------------------------------ camadas

    private fun plain(d: Drawable, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, size, size)
        d.draw(Canvas(b))
        return b
    }

    /** Camada adaptativa (108dp com área útil de 72dp): desenha ampliada para ocupar o quadro. */
    private fun layer(d: Drawable?, size: Int, zoom: Float = 1.5f): Bitmap? {
        d ?: return null
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val ext = ((zoom - 1f) / 2f * size).toInt()
        d.setBounds(-ext, -ext, size + ext, size + ext)
        d.draw(Canvas(b))
        return b
    }

    /** Ícone antigo (sem camadas) com fundo liso: tira o fundo pela cor do canto. */
    private fun keyOut(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val corner = px[(h / 10) * w + w / 2].let { if (Color.alpha(it) > 250) it else px[w * h / 2] }
        val c0 = px[0]
        if (Color.alpha(c0) > 250) {
            for (i in px.indices) {
                val p = px[i]
                val dd = abs(Color.red(p) - Color.red(c0)) + abs(Color.green(p) - Color.green(c0)) + abs(Color.blue(p) - Color.blue(c0))
                if (dd < 60) px[i] = 0
            }
        } else if (Color.alpha(corner) > 250) {
            // ícone redondo antigo: tira a cor do "disco" em volta do símbolo
            for (i in px.indices) {
                val p = px[i]
                if (Color.alpha(p) < 10) continue
                val dd = abs(Color.red(p) - Color.red(corner)) + abs(Color.green(p) - Color.green(corner)) + abs(Color.blue(p) - Color.blue(corner))
                if (dd < 50) px[i] = 0
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** Só o símbolo do app (com cores), sem a forma de fundo. */
    private fun symbol(d: Drawable, size: Int): Bitmap =
        if (d is AdaptiveIconDrawable && d.foreground != null) layer(d.foreground, size)!!
        else keyOut(plain(d, size))

    /** Silhueta do símbolo (para os estilos monocromático e neon). */
    private fun silhouette(d: Drawable, size: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= 33 && d is AdaptiveIconDrawable && d.monochrome != null) {
            return layer(d.monochrome, size)!!
        }
        val s = symbol(d, size)
        // símbolo colorido em cima de um fundo também colorido na própria camada: separa pelo brilho
        val w = s.width; val h = s.height
        val px = IntArray(w * h)
        s.getPixels(px, 0, w, 0, 0, w, h)
        var opaque = 0
        for (p in px) if (Color.alpha(p) > 200) opaque++
        if (opaque > w * h * 0.85f) {
            val c0 = px[0]
            for (i in px.indices) {
                val p = px[i]
                val dd = abs(Color.red(p) - Color.red(c0)) + abs(Color.green(p) - Color.green(c0)) + abs(Color.blue(p) - Color.blue(c0))
                if (dd < 70) px[i] = 0
            }
            s.setPixels(px, 0, w, 0, 0, w, h)
        }
        return s
    }

    private fun drawCentered(c: Canvas, b: Bitmap, size: Int, scale: Float, paint: Paint?) {
        val dw = size * scale
        val off = (size - dw) / 2f
        c.drawBitmap(b, Rect(0, 0, b.width, b.height), RectF(off, off, off + dw, off + dw), paint)
    }

    private fun render(d: Drawable, cfg: IconCfg, accent: Int, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val filter = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        when (cfg.style) {
            0 -> { // monocromático na cor de destaque
                val sil = silhouette(d, size)
                val p = Paint(filter).apply { colorFilter = PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN) }
                drawCentered(c, sil, size, 0.92f, p)
                sil.recycle()
            }
            1 -> { // neon: brilho difuso + traço claro
                val sil = silhouette(d, size)
                val small = Bitmap.createScaledBitmap(sil, (size * 0.8f).toInt(), (size * 0.8f).toInt(), true)
                sil.recycle()
                val glow = Paint().apply { maskFilter = BlurMaskFilter(size * 0.06f, BlurMaskFilter.Blur.NORMAL) }
                val off = IntArray(2)
                val alpha = small.extractAlpha(glow, off)
                val gp = Paint(filter).apply { color = accent; this.alpha = 230 }
                val base = (size - small.width) / 2f
                c.drawBitmap(alpha, base + off[0], base + off[1], gp)
                c.drawBitmap(alpha, base + off[0], base + off[1], gp)
                alpha.recycle()
                val light = blend(accent, Color.WHITE, 0.45f)
                val sp = Paint(filter).apply { colorFilter = PorterDuffColorFilter(light, PorterDuff.Mode.SRC_IN) }
                c.drawBitmap(small, base, base, sp)
                small.recycle()
            }
            2 -> { // formato único com o ícone original
                c.save()
                c.clipPath(shapePath(cfg.shape, size.toFloat()))
                if (d is AdaptiveIconDrawable) {
                    layer(d.background, size)?.let { c.drawBitmap(it, 0f, 0f, filter); it.recycle() }
                    layer(d.foreground, size)?.let { c.drawBitmap(it, 0f, 0f, filter); it.recycle() }
                } else {
                    val raw = plain(d, size)
                    c.drawColor(edgeColor(raw))
                    drawCentered(c, raw, size, 0.78f, filter)
                    raw.recycle()
                }
                c.restore()
            }
            else -> { // minimalista: só o símbolo colorido
                val sym = symbol(d, size)
                drawCentered(c, sym, size, 0.95f, filter)
                sym.recycle()
            }
        }
        return out
    }

    private fun edgeColor(b: Bitmap): Int {
        val c = b.getPixel(b.width / 2, (b.height * 0.06f).toInt())
        return if (Color.alpha(c) > 200) c or 0xFF000000.toInt() else Color.WHITE
    }

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
        (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
        (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt(),
    )
}

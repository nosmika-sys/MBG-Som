package com.mbgsom.wallpapers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.Random
import kotlin.math.sin

/** Uma camada já desenhada. depth 0 = parada (fundo), 1 = mexe o máximo (frente). */
class Layer(val bitmap: Bitmap, val depth: Float)

/**
 * Conjunto de camadas prontas.
 * renderW/renderH = área visível; margin = sobra desenhada em cada lado para o movimento.
 */
class Scene(
    private val layers: List<Layer>,
    val renderW: Int,
    val renderH: Int,
    private val margin: Int,
) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** fx/fy entre -1 e 1 (inclinação). Desenha preenchendo targetW x targetH. */
    fun draw(canvas: Canvas, fx: Float, fy: Float, targetW: Int, targetH: Int) {
        canvas.drawColor(Color.BLACK)
        val k = maxOf(targetW.toFloat() / renderW, targetH.toFloat() / renderH)
        val x = fx.coerceIn(-1f, 1f)
        val y = fy.coerceIn(-1f, 1f)
        canvas.save()
        canvas.translate((targetW - renderW * k) / 2f, (targetH - renderH * k) / 2f)
        canvas.scale(k, k)
        for (l in layers) {
            if (l.bitmap.isRecycled) continue
            val dx = -margin - x * margin * l.depth
            val dy = -margin - y * margin * l.depth
            canvas.drawBitmap(l.bitmap, dx, dy, paint)
        }
        canvas.restore()
    }

    fun recycle() {
        layers.forEach { it.bitmap.recycle() }
    }
}

/** Ferramentas de desenho. Coordenadas em fração da área visível: x(0..1), y(0..1). */
class Painter(val w: Int, val h: Int, val m: Int) {
    val fullW = w + 2 * m
    val fullH = h + 2 * m
    /** Fator de escala em relação a uma tela de 1080 px de largura. */
    val s = w / 1080f

    fun x(f: Float) = m + f * w
    fun y(f: Float) = m + f * h

    fun layer(depth: Float, block: (Canvas) -> Unit): Layer {
        val b = Bitmap.createBitmap(fullW, fullH, Bitmap.Config.ARGB_8888)
        block(Canvas(b))
        return Layer(b, depth)
    }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun vGradient(y0: Float, y1: Float, colors: IntArray, pos: FloatArray? = null) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = LinearGradient(0f, y0, 0f, y1, colors, pos, Shader.TileMode.CLAMP)
        }

    fun sky(c: Canvas, colors: IntArray, pos: FloatArray? = null) {
        c.drawRect(0f, 0f, fullW.toFloat(), fullH.toFloat(), vGradient(y(0f), y(1f), colors, pos))
    }

    fun glow(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        p.shader = RadialGradient(cx, cy, r, intArrayOf(color, color and 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
    }

    /** Linha de montanhas preenchida até o chão. */
    fun ridge(c: Canvas, baseY: Float, amp: Float, seed: Int, paint: Paint, rough: Float = 1f) {
        val r = Random(seed.toLong())
        val fr = floatArrayOf(1.3f, 2.9f, 6.1f, 13.7f)
        val am = floatArrayOf(1f, 0.5f, 0.22f * rough, 0.08f * rough)
        val ph = FloatArray(4) { r.nextFloat() * 6.2832f }
        val path = Path()
        path.moveTo(0f, fullH.toFloat())
        val step = maxOf(2f, fullW / 300f)
        var px = 0f
        while (px <= fullW + step) {
            val t = px / fullW
            var n = 0f
            for (i in 0..3) n += am[i] * sin(t * fr[i] * 6.2832f + ph[i])
            path.lineTo(px, y(baseY) - n / 1.8f * amp * h)
            px += step
        }
        path.lineTo(fullW.toFloat(), fullH.toFloat())
        path.close()
        c.drawPath(path, paint)
    }

    fun stars(c: Canvas, count: Int, seed: Int, minR: Float, maxR: Float, maxY: Float = 1f, color: Int = Color.WHITE) {
        val r = Random(seed.toLong())
        val p = fill(color)
        repeat(count) {
            val sx = r.nextFloat() * fullW
            val sy = r.nextFloat() * (y(maxY))
            val rad = (minR + r.nextFloat() * (maxR - minR)) * s
            p.alpha = 90 + r.nextInt(166)
            c.drawCircle(sx, sy, rad, p)
            if (rad > 2.2f * s) glow(c, sx, sy, rad * 5f, (p.alpha / 3 shl 24) or (color and 0xFFFFFF))
        }
    }

    /** Pinheiro em camadas. */
    fun pine(c: Canvas, cx: Float, baseY: Float, height: Float, width: Float, paint: Paint) {
        c.drawRect(cx - width * 0.05f, baseY - height * 0.15f, cx + width * 0.05f, baseY, paint)
        val tiers = 4
        for (i in 0 until tiers) {
            val top = baseY - height + i * height * 0.19f
            val bottom = top + height * 0.36f
            val half = width / 2f * (0.35f + 0.65f * (i + 1) / tiers)
            val path = Path()
            path.moveTo(cx, top)
            path.lineTo(cx + half, bottom)
            path.lineTo(cx - half, bottom)
            path.close()
            c.drawPath(path, paint)
        }
    }

    fun pineRow(c: Canvas, baseY: Float, minH: Float, maxH: Float, color: Int, seed: Int, gap: Float = 0.03f) {
        val r = Random(seed.toLong())
        val p = fill(color)
        var px = -0.05f * w
        while (px < fullW + 0.05f * w) {
            val th = (minH + r.nextFloat() * (maxH - minH)) * h
            val by = y(baseY) + r.nextFloat() * 0.015f * h
            pine(c, px, by, th, th * 0.42f, p)
            px += (gap + r.nextFloat() * gap) * w
        }
        c.drawRect(0f, y(baseY) + 0.01f * h, fullW.toFloat(), fullH.toFloat(), p)
    }

    /** Prédios com janelas acesas. */
    fun skyline(
        c: Canvas, baseY: Float, minH: Float, maxH: Float, minW: Float, maxW: Float,
        color: Int, windows: IntArray, lit: Float, seed: Int,
    ) {
        val r = Random(seed.toLong())
        val body = fill(color)
        val win = fill(Color.WHITE)
        val ws = 0.011f * w
        var px = -0.02f * w
        while (px < fullW) {
            val bw = (minW + r.nextFloat() * (maxW - minW)) * w
            val bh = (minH + r.nextFloat() * (maxH - minH)) * h
            val top = y(baseY) - bh
            c.drawRect(px, top, px + bw, fullH.toFloat(), body)
            if (r.nextFloat() < 0.25f) {
                c.drawRect(px + bw * 0.48f, top - 0.04f * h, px + bw * 0.52f, top, body)
            }
            var wy = top + ws * 1.5f
            while (wy < fullH) {
                var wx = px + ws
                while (wx + ws < px + bw - ws * 0.5f) {
                    if (r.nextFloat() < lit) {
                        win.color = windows[r.nextInt(windows.size)]
                        win.alpha = 140 + r.nextInt(115)
                        c.drawRect(wx, wy, wx + ws, wy + ws * 1.3f, win)
                    }
                    wx += ws * 2f
                }
                wy += ws * 2.4f
            }
            px += bw + r.nextFloat() * 0.012f * w
        }
    }

    /** Faixa de aurora boreal. */
    fun aurora(c: Canvas, baseY: Float, amp: Float, len: Float, color: Int, topColor: Int, seed: Int) {
        val r = Random(seed.toLong())
        val ph = FloatArray(3) { r.nextFloat() * 6.2832f }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val step = maxOf(1.5f, 2f * s)
        p.strokeWidth = step * 1.6f
        var px = 0f
        while (px <= fullW) {
            val t = px / fullW
            val yy = y(baseY) + (sin(t * 7f + ph[0]) * 0.6f + sin(t * 17f + ph[1]) * 0.3f) * amp * h
            val l = len * h * (0.6f + 0.4f * sin(t * 11f + ph[2]))
            p.shader = LinearGradient(
                px, yy - l, px, yy,
                intArrayOf(topColor and 0x00FFFFFF, (0x40 shl 24) or (topColor and 0xFFFFFF), (0x90 shl 24) or (color and 0xFFFFFF), color and 0x00FFFFFF),
                floatArrayOf(0f, 0.5f, 0.9f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawLine(px, yy - l, px, yy, p)
            px += step
        }
    }
}

package com.mbgsom.wallpapers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * Uma camada já desenhada. depth 0 = parada (fundo), 1 = mexe o máximo (frente).
 * depthTop/depthBottom diferentes = profundidade em degradê (céu longe, chão perto),
 * desenhada entortando a imagem suavemente, sem cortes.
 */
class Layer(val bitmap: Bitmap, val depth: Float, val depthTop: Float = depth, val depthBottom: Float = depth)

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
    private val rows = 48
    private val verts = FloatArray(2 * (rows + 1) * 2)

    val layerCount: Int get() = layers.size

    /**
     * fx/fy entre -1 e 1 (inclinação). Desenha preenchendo targetW x targetH.
     * from/to escolhem quais camadas desenhar (para pôr o relógio entre elas).
     */
    fun draw(
        canvas: Canvas, fx: Float, fy: Float, targetW: Int, targetH: Int,
        from: Int = 0, to: Int = layers.size, clear: Boolean = true,
    ) {
        if (clear) canvas.drawColor(Color.BLACK)
        val k = maxOf(targetW.toFloat() / renderW, targetH.toFloat() / renderH)
        val x = fx.coerceIn(-1f, 1f)
        val y = fy.coerceIn(-1f, 1f)
        canvas.save()
        canvas.translate((targetW - renderW * k) / 2f, (targetH - renderH * k) / 2f)
        canvas.scale(k, k)
        for (i in from until minOf(to, layers.size)) {
            val l = layers[i]
            if (l.bitmap.isRecycled) continue
            if (l.depthTop == l.depthBottom) {
                val dx = -margin - x * margin * l.depth
                val dy = -margin - y * margin * l.depth
                canvas.drawBitmap(l.bitmap, dx, dy, paint)
            } else {
                val bw = l.bitmap.width.toFloat()
                val bh = l.bitmap.height.toFloat()
                var k = 0
                for (r in 0..rows) {
                    val f = r.toFloat() / rows
                    val d = l.depthTop + (l.depthBottom - l.depthTop) * f
                    val ox = -margin - x * margin * d
                    val oy = -margin - y * margin * d + f * bh
                    verts[k++] = ox; verts[k++] = oy
                    verts[k++] = ox + bw; verts[k++] = oy
                }
                canvas.drawBitmapMesh(l.bitmap, 1, rows, verts, 0, null, 0, paint)
            }
        }
        canvas.restore()
    }

    fun recycle() {
        layers.forEach { it.bitmap.recycle() }
    }
}


package com.mbgsom.wallpapers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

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


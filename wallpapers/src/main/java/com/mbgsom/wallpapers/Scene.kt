package com.mbgsom.wallpapers

import android.graphics.Bitmap
import android.graphics.Camera
import android.graphics.Matrix
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * Uma camada já desenhada. depth 0 = parada (fundo), 1 = mexe o máximo (frente).
 * depthTop/depthBottom diferentes = profundidade em degradê (céu longe, chão perto),
 * desenhada entortando a imagem suavemente, sem cortes.
 */
class Layer(
    val bitmap: Bitmap,
    val depth: Float,
    val depthTop: Float = depth,
    val depthBottom: Float = depth,
    /** Mapa de profundidade em grade (cols+1)*(rows+1): cada ponto se move conforme a distância. */
    val grid: FloatArray? = null,
    val cols: Int = 0,
    val rows: Int = 0,
)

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
    private val camera = Camera()
    private val mtx = Matrix()
    private var gridVerts = FloatArray(0)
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
        rot3d: Float = 0f, zoom: Float = 1f,
    ) {
        if (clear) canvas.drawColor(Color.BLACK)
        val k = maxOf(targetW.toFloat() / renderW, targetH.toFloat() / renderH)
        val x = fx.coerceIn(-1f, 1f)
        val y = fy.coerceIn(-1f, 1f)
        canvas.save()
        canvas.translate((targetW - renderW * k) / 2f, (targetH - renderH * k) / 2f)
        canvas.scale(k, k)
        val cx = renderW / 2f
        val cy = renderH / 2f
        // no 3D amplia um pouco para a borda nunca aparecer ao inclinar
        val z = zoom * (if (rot3d > 0f) 1f + rot3d * 0.008f else 1f)
        if (z != 1f) canvas.scale(z, z, cx, cy)
        for (i in from until minOf(to, layers.size)) {
            val l = layers[i]
            if (l.bitmap.isRecycled) continue
            canvas.save()
            if (rot3d > 0f) {
                // inclinação em perspectiva: o objeto (frente) inclina mais que o fundo
                val f = if (l.depth > 0.5f) 1f else 0.55f
                camera.save()
                camera.setLocation(0f, 0f, -(renderW / 72f) * 2.6f)
                camera.rotateY(x * rot3d * f)
                camera.rotateX(-y * rot3d * f)
                camera.getMatrix(mtx)
                camera.restore()
                mtx.preTranslate(-cx, -cy)
                mtx.postTranslate(cx, cy)
                canvas.concat(mtx)
            }
            val g = l.grid
            if (g != null && l.cols > 0 && l.rows > 0) {
                // estilo iPhone: a imagem inteira, sem recorte, se deforma pela profundidade
                val need = (l.cols + 1) * (l.rows + 1) * 2
                if (gridVerts.size < need) gridVerts = FloatArray(need)
                val v = gridVerts
                val cw = l.bitmap.width.toFloat() / l.cols
                val ch = l.bitmap.height.toFloat() / l.rows
                var k = 0
                var gi = 0
                for (r in 0..l.rows) {
                    for (c in 0..l.cols) {
                        val d = g[gi++]
                        v[k++] = c * cw - margin - x * margin * d
                        v[k++] = r * ch - margin - y * margin * d
                    }
                }
                canvas.drawBitmapMesh(l.bitmap, l.cols, l.rows, v, 0, null, 0, paint)
            } else if (l.depthTop == l.depthBottom) {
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
            canvas.restore()
        }
        canvas.restore()
    }

    fun recycle() {
        layers.forEach { it.bitmap.recycle() }
    }
}


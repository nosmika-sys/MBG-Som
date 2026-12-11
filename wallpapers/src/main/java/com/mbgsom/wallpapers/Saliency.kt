package com.mbgsom.wallpapers

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.nio.FloatBuffer

/**
 * Encontra o elemento principal da imagem com o modelo U²-Net (u2netp, licença Apache-2.0),
 * que vem dentro do app e roda no próprio celular, sem internet.
 * Devolve um mapa 320x320 com valores 0..1 (1 = objeto principal).
 */
object Saliency {
    const val SIZE = 320
    private const val MODEL = "u2netp.onnx"

    private var env: OrtEnvironment? = null
    private var session: OrtSession? = null

    @Synchronized
    private fun session(ctx: Context): OrtSession {
        session?.let { return it }
        val e = OrtEnvironment.getEnvironment()
        val bytes = ctx.assets.open(MODEL).use { it.readBytes() }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
        }
        val s = e.createSession(bytes, opts)
        env = e
        session = s
        return s
    }

    fun available(ctx: Context): Boolean = runCatching { ctx.assets.open(MODEL).close(); true }.getOrDefault(false)

    @Synchronized
    fun run(ctx: Context, src: Bitmap): FloatArray {
        val s = session(ctx)
        val e = env!!
        val img = Bitmap.createScaledBitmap(src, SIZE, SIZE, true)
        val px = IntArray(SIZE * SIZE)
        img.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        if (img !== src) img.recycle()

        var maxV = 1
        for (c in px) {
            maxV = maxOf(maxV, (c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
        }
        val mean = floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = floatArrayOf(0.229f, 0.224f, 0.225f)
        val n = SIZE * SIZE
        val fb = FloatBuffer.allocate(3 * n)
        val arr = fb.array()
        for (i in 0 until n) {
            val c = px[i]
            arr[i] = (((c shr 16) and 0xFF).toFloat() / maxV - mean[0]) / std[0]
            arr[n + i] = (((c shr 8) and 0xFF).toFloat() / maxV - mean[1]) / std[1]
            arr[2 * n + i] = ((c and 0xFF).toFloat() / maxV - mean[2]) / std[2]
        }
        val input = OnnxTensor.createTensor(e, fb, longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong()))
        val out = FloatArray(n)
        input.use {
            s.run(mapOf(s.inputNames.first() to input)).use { res ->
                @Suppress("UNCHECKED_CAST")
                val v = res.get(0).value as Array<Array<Array<FloatArray>>>
                val plane = v[0][0]
                var mn = Float.MAX_VALUE
                var mx = -Float.MAX_VALUE
                for (y in 0 until SIZE) for (x in 0 until SIZE) {
                    val f = plane[y][x]
                    out[y * SIZE + x] = f
                    if (f < mn) mn = f
                    if (f > mx) mx = f
                }
                val range = (mx - mn).takeIf { it > 1e-6f } ?: 1f
                for (i in 0 until n) out[i] = (out[i] - mn) / range
            }
        }
        return out
    }
}

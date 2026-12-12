package com.mbgsom.wallpapers

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.nio.FloatBuffer

/**
 * Modelos de recorte que vêm dentro do app e rodam no celular, sem internet:
 * - ISNet (isnet-general-use, 1024x1024): preciso, borda limpa;
 * - U²-Net lite (u2netp, 320x320): rápido, usado para conferir o ISNet.
 * Cada um devolve um mapa size x size com valores 0..1 (1 = objeto principal).
 */
object Saliency {
    class Model(
        val asset: String,
        val size: Int,
        val mean: FloatArray,
        val std: FloatArray,
        val divMax: Boolean = true, // true: divide pelo maior pixel (U²-Net/ISNet); false: por 255
    )

    val ISNET = Model("isnet.onnx", 1024, floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(1f, 1f, 1f))
    /** Depth Anything V2 (small): estima a profundidade de cada ponto da foto. */
    val DEPTH = Model("depth.onnx", 518, floatArrayOf(0.485f, 0.456f, 0.406f), floatArrayOf(0.229f, 0.224f, 0.225f), divMax = false)
    val U2NETP = Model("u2netp.onnx", 320, floatArrayOf(0.485f, 0.456f, 0.406f), floatArrayOf(0.229f, 0.224f, 0.225f))

    private val sessions = HashMap<String, OrtSession>()

    /** Fecha os modelos carregados (libera centenas de MB para o wallpaper não ser fechado pelo Android). */
    @Synchronized
    fun release() {
        sessions.values.forEach { runCatching { it.close() } }
        sessions.clear()
    }

    fun available(ctx: Context, m: Model): Boolean =
        runCatching { ctx.assets.open(m.asset).close(); true }.getOrDefault(false)

    /** O modelo grande é copiado uma vez para o armazenamento do app (não cabe bem na memória do Java). */
    private fun modelFile(ctx: Context, m: Model): File {
        val f = File(ctx.filesDir, "models/${m.asset}")
        val expected = runCatching { ctx.assets.openFd(m.asset).use { it.length } }.getOrDefault(-1L)
        if (f.exists() && (expected <= 0 || f.length() == expected)) return f
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        ctx.assets.open(m.asset).use { inp -> tmp.outputStream().use { inp.copyTo(it, 1 shl 20) } }
        tmp.renameTo(f)
        return f
    }

    @Synchronized
    private fun session(ctx: Context, m: Model): OrtSession {
        sessions[m.asset]?.let { return it }
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val s = env.createSession(modelFile(ctx, m).path, opts)
        sessions[m.asset] = s
        return s
    }

    @Synchronized
    fun run(ctx: Context, src: Bitmap, m: Model): FloatArray {
        val s = session(ctx, m)
        val env = OrtEnvironment.getEnvironment()
        val size = m.size
        val img = Bitmap.createScaledBitmap(src, size, size, true)
        val n = size * size
        val px = IntArray(n)
        img.getPixels(px, 0, size, 0, 0, size, size)
        if (img !== src) img.recycle()

        var maxV = 1
        if (m.divMax) for (c in px) maxV = maxOf(maxV, (c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
        else maxV = 255
        val fb = FloatBuffer.allocate(3 * n)
        val arr = fb.array()
        for (i in 0 until n) {
            val c = px[i]
            arr[i] = (((c shr 16) and 0xFF).toFloat() / maxV - m.mean[0]) / m.std[0]
            arr[n + i] = (((c shr 8) and 0xFF).toFloat() / maxV - m.mean[1]) / m.std[1]
            arr[2 * n + i] = ((c and 0xFF).toFloat() / maxV - m.mean[2]) / m.std[2]
        }
        val input = OnnxTensor.createTensor(env, fb, longArrayOf(1, 3, size.toLong(), size.toLong()))
        val out = FloatArray(n)
        input.use {
            s.run(mapOf(s.inputNames.first() to input)).use { res ->
                val raw = res.get(0).value
                @Suppress("UNCHECKED_CAST")
                val plane: Array<FloatArray> = when (raw) {
                    is Array<*> -> {
                        val a0 = raw[0]
                        if (a0 is Array<*> && a0.isNotEmpty() && a0[0] is Array<*>) {
                            (a0 as Array<Array<FloatArray>>)[0]      // [1,1,H,W]
                        } else {
                            a0 as Array<FloatArray>                   // [1,H,W]
                        }
                    }
                    else -> throw IllegalStateException("saída inesperada do modelo")
                }
                var mn = Float.MAX_VALUE
                var mx = -Float.MAX_VALUE
                for (y in 0 until size) {
                    val row = plane[y]
                    for (x in 0 until size) {
                        val f = row[x]
                        out[y * size + x] = f
                        if (f < mn) mn = f
                        if (f > mx) mx = f
                    }
                }
                val range = (mx - mn).takeIf { it > 1e-6f } ?: 1f
                for (i in 0 until n) out[i] = (out[i] - mn) / range
            }
        }
        return out
    }
}

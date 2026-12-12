package com.mbgsom.wallpapers

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.nio.FloatBuffer

/**
 * Reconstrução de fundo com o LaMa (versão do OpenCV Zoo): redesenha o cenário que estaria atrás
 * do objeto recortado, com textura de verdade — assim, quando a camada da frente se mexe,
 * aparece fundo real e não um borrão.
 */
object Inpaint {
    private const val ASSET = "lama.onnx"
    const val SIZE = 512
    private var session: OrtSession? = null

    @Synchronized
    fun release() {
        runCatching { session?.close() }
        session = null
    }

    fun available(ctx: Context) = runCatching { ctx.assets.open(ASSET).close(); true }.getOrDefault(false)

    @Synchronized
    private fun session(ctx: Context): OrtSession {
        session?.let { return it }
        val f = File(ctx.filesDir, "models/$ASSET")
        val expected = runCatching { ctx.assets.openFd(ASSET).use { it.length } }.getOrDefault(-1L)
        if (!f.exists() || (expected > 0 && f.length() != expected)) {
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp")
            ctx.assets.open(ASSET).use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 20) } }
            tmp.renameTo(f)
        }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        return OrtEnvironment.getEnvironment().createSession(f.path, opts).also { session = it }
    }

    /** img: 512x512; hole: 512*512 (true = reconstruir). Devolve a imagem 512x512 reconstruída. */
    @Synchronized
    fun run(ctx: Context, img: Bitmap, hole: BooleanArray): Bitmap {
        val s = session(ctx)
        val env = OrtEnvironment.getEnvironment()
        val n = SIZE * SIZE
        val px = IntArray(n)
        img.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        val ib = FloatBuffer.allocate(3 * n)
        val a = ib.array()
        for (i in 0 until n) {
            val c = px[i]
            a[i] = ((c shr 16) and 0xFF) / 255f
            a[n + i] = ((c shr 8) and 0xFF) / 255f
            a[2 * n + i] = (c and 0xFF) / 255f
        }
        val mb = FloatBuffer.allocate(n)
        val ma = mb.array()
        for (i in 0 until n) ma[i] = if (hole[i]) 1f else 0f

        // descobre qual entrada é a imagem (3 canais) e qual é a máscara (1 canal)
        var imgName = s.inputNames.first()
        var maskName = s.inputNames.last()
        for ((name, info) in s.inputInfo) {
            val shape = (info.info as? ai.onnxruntime.TensorInfo)?.shape ?: continue
            if (shape.size == 4 && shape[1] == 1L) maskName = name
            if (shape.size == 4 && shape[1] == 3L) imgName = name
        }
        val it1 = OnnxTensor.createTensor(env, ib, longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong()))
        val it2 = OnnxTensor.createTensor(env, mb, longArrayOf(1, 1, SIZE.toLong(), SIZE.toLong()))
        val out = IntArray(n)
        it1.use { it2.use {
            s.run(mapOf(imgName to it1, maskName to it2)).use { res ->
                @Suppress("UNCHECKED_CAST")
                val v = (res.get(0).value as Array<Array<Array<FloatArray>>>)[0]
                var mx = 0f
                for (c in 0 until 3) for (y in 0 until SIZE) for (x in 0 until SIZE) if (v[c][y][x] > mx) mx = v[c][y][x]
                val k = if (mx > 2f) 1f else 255f // alguns modelos devolvem 0..255, outros 0..1
                for (y in 0 until SIZE) for (x in 0 until SIZE) {
                    val r = (v[0][y][x] * k).toInt().coerceIn(0, 255)
                    val g = (v[1][y][x] * k).toInt().coerceIn(0, 255)
                    val b = (v[2][y][x] * k).toInt().coerceIn(0, 255)
                    out[y * SIZE + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        } }
        return Bitmap.createBitmap(out, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }
}

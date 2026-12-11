package com.mbgsom.wallpapers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Separa o objeto principal da imagem (pessoa, carro, animal, prédio…) do fundo,
 * no próprio celular, com o ML Kit. O resultado é uma máscara salva ao lado da imagem.
 */
object Depth {
    private const val WORK_W = 768

    fun maskFile(img: File) = File(img.path + ".mask.png")

    private val segmenter by lazy {
        SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
        )
    }

    /**
     * Cria a máscara. Devolve true se achou um objeto que vale separar.
     * onStatus recebe mensagens para mostrar na tela (ex.: baixando o modelo na 1ª vez).
     */
    suspend fun makeMask(img: File, onStatus: (String) -> Unit = {}): Boolean = withContext(Dispatchers.Default) {
        val out = maskFile(img)
        if (out.exists() && out.length() > 0) return@withContext true

        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(img.path, b)
        if (b.outWidth <= 0) return@withContext false
        var s = 1
        while (b.outWidth / (s * 2) >= WORK_W) s *= 2
        val raw = BitmapFactory.decodeFile(img.path, BitmapFactory.Options().apply { inSampleSize = s })
            ?: return@withContext false
        val h = (raw.height * WORK_W.toFloat() / raw.width).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(raw, WORK_W, h, true)
        if (small != raw) raw.recycle()

        // na 1ª vez o Google Play baixa o modelo; tenta algumas vezes
        var result: com.google.mlkit.vision.segmentation.subject.SubjectSegmentationResult? = null
        for (attempt in 0 until 8) {
            try {
                result = segmenter.process(InputImage.fromBitmap(small, 0)).await()
                break
            } catch (e: Exception) {
                onStatus("Baixando o modelo de camadas (só na 1ª vez)…")
                delay(4000)
            }
        }
        val mask = result?.foregroundConfidenceMask
        if (mask == null) {
            small.recycle()
            return@withContext false
        }

        val w = small.width
        val hh = small.height
        val px = IntArray(w * hh)
        mask.rewind()
        var covered = 0
        for (i in 0 until w * hh) {
            if (!mask.hasRemaining()) break
            val c = mask.get()
            // deixa a borda mais firme, mas ainda suave
            val t = ((c - 0.35f) / 0.3f).coerceIn(0f, 1f)
            val a = (t * t * (3f - 2f * t) * 255f).toInt()
            if (a > 128) covered++
            px[i] = (a shl 24) or 0xFFFFFF
        }
        small.recycle()

        val ratio = covered.toFloat() / (w * hh)
        // objeto muito pequeno ou ocupando quase tudo: não vale separar
        if (ratio < 0.02f || ratio > 0.85f) {
            out.delete()
            return@withContext false
        }

        val mb = Bitmap.createBitmap(px, w, hh, Bitmap.Config.ARGB_8888)
        val tmp = File(out.path + ".tmp")
        tmp.outputStream().use { mb.compress(Bitmap.CompressFormat.PNG, 100, it) }
        mb.recycle()
        tmp.renameTo(out)
    }
}

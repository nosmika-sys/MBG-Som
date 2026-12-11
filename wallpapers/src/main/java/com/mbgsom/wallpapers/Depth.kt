package com.mbgsom.wallpapers

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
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
    /** Último motivo de falha (para mostrar na tela). */
    @Volatile var lastError: String? = null

    /** Garante que o modelo do Google está baixado (no app fora da Play Store ele não baixa sozinho). */
    private suspend fun ensureModel(ctx: Context, onStatus: (String) -> Unit) {
        val api = (segmenter as Any) as? OptionalModuleApi ?: return
        val client = ModuleInstall.getClient(ctx)
        val ok = runCatching { client.areModulesAvailable(api).await().areModulesAvailable() }.getOrDefault(false)
        if (ok) return
        onStatus("Baixando o modelo de camadas do Google (só na 1ª vez)…")
        runCatching { client.installModules(ModuleInstallRequest.newBuilder().addApi(api).build()).await() }
        repeat(45) {
            if (runCatching { client.areModulesAvailable(api).await().areModulesAvailable() }.getOrDefault(false)) return
            delay(2000)
        }
    }

    suspend fun makeMask(ctx: Context, img: File, onStatus: (String) -> Unit = {}): Boolean = withContext(Dispatchers.Default) {
        lastError = null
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

        ensureModel(ctx.applicationContext, onStatus)
        var result: com.google.mlkit.vision.segmentation.subject.SubjectSegmentationResult? = null
        for (attempt in 0 until 6) {
            try {
                result = segmenter.process(InputImage.fromBitmap(small, 0)).await()
                break
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                onStatus("Preparando o recorte… (tentativa ${attempt + 2})")
                delay(3000)
            }
        }
        val mask = result?.foregroundConfidenceMask
        if (mask == null) {
            if (lastError == null) lastError = "o Google não devolveu o recorte"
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
            lastError = if (ratio < 0.02f) "nenhum objeto em destaque na foto" else "o objeto ocupa a foto inteira"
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

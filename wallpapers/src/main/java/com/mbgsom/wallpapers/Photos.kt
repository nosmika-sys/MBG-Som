package com.mbgsom.wallpapers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import java.io.File
import kotlin.math.max

object Photos {
    /** Imagem aplicada como papel de parede. */
    fun currentFile(ctx: Context) = File(ctx.filesDir, "wallpaper.jpg")

    /** Imagem própria da tela de bloqueio (quando não está ligada à tela inicial). */
    fun lockFile(ctx: Context) = File(ctx.filesDir, "lock.jpg")

    /** Qual imagem a tela de bloqueio usa agora. */
    fun lockSource(ctx: Context): File {
        val lf = lockFile(ctx)
        return if (Prefs.link(Prefs.of(ctx)) || !lf.exists()) currentFile(ctx) else lf
    }

    fun setLock(ctx: Context, src: File) = copyAtomic(src, lockFile(ctx))

    /** Pasta das imagens baixadas para pré-visualizar. */
    fun previewDir(ctx: Context) = File(ctx.cacheDir, "preview")

    /** Copia a imagem escolhida para ser o papel de parede (troca de uma vez, sem arquivo pela metade). */
    fun setCurrent(ctx: Context, src: File) = copyAtomic(src, currentFile(ctx))

    private fun copyAtomic(src: File, dest: File) {
        val tmp = File(dest.path + ".tmp")
        src.copyTo(tmp, overwrite = true)
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
    }

    /** Apaga as prévias antigas, mantendo só a indicada. */
    fun cleanPreviews(ctx: Context, keep: File?) {
        previewDir(ctx).listFiles()?.forEach { if (it != keep) it.delete() }
    }

    /**
     * Carrega a foto já cortada e redimensionada para w x h + sobra do movimento.
     * Decodifica só o necessário (inSampleSize) para economizar memória, mantendo a nitidez.
     */
    fun loadScene(file: File, w: Int, h: Int, intensity: Float): Scene? {
        if (!file.exists() || w <= 0 || h <= 0) return null
        val m = (0.05f * w * intensity).toInt().coerceAtLeast(2)
        val fw = w + 2 * m
        val fh = h + 2 * m

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= fw && bounds.outHeight / (sample * 2) >= fh) sample *= 2

        val src = BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null

        // corte central para a proporção da tela
        val scale = max(fw.toFloat() / src.width, fh.toFloat() / src.height)
        val cw = fw / scale
        val ch = fh / scale
        val left = ((src.width - cw) / 2f).toInt()
        val top = ((src.height - ch) / 2f).toInt()
        val out = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            src,
            Rect(left, top, left + cw.toInt(), top + ch.toInt()),
            Rect(0, 0, fw, fh),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG),
        )
        if (out != src) src.recycle()
        return Scene(listOf(Layer(out, 1f)), w, h, m)
    }
}

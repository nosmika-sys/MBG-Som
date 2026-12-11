package com.mbgsom.wallpapers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.palette.graphics.Palette
import java.io.File

/** Cores tiradas do wallpaper, para o relógio combinar com a imagem. */
class WallColors(private val small: Bitmap, val swatches: List<Int>) {

    /** Brilho médio (0..1) da faixa da imagem onde o relógio fica. */
    fun luminanceAt(posY: Float, band: Float = 0.12f): Float {
        val h = small.height
        val y0 = ((posY - band / 2f).coerceIn(0f, 1f) * h).toInt()
        val y1 = ((posY + band).coerceIn(0f, 1f) * h).toInt().coerceAtLeast(y0 + 1).coerceAtMost(h)
        var sum = 0.0
        var n = 0
        val step = maxOf(1, small.width / 60)
        for (y in y0 until y1) {
            var x = 0
            while (x < small.width) {
                val c = small.getPixel(x, y)
                sum += (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0
                n++
                x += step
            }
        }
        return if (n == 0) 0f else (sum / n).toFloat()
    }

    /** Branco em fundo escuro, quase preto em fundo claro. */
    fun autoClockColor(posY: Float): Int =
        if (luminanceAt(posY) > 0.62f) 0xFF141414.toInt() else 0xFFFFFFFF.toInt()

    companion object {
        fun from(file: File): WallColors? {
            if (!file.exists()) return null
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, b)
            if (b.outWidth <= 0) return null
            var s = 1
            while (b.outWidth / (s * 2) >= 200) s *= 2
            val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
            val pal = Palette.from(bmp).maximumColorCount(16).generate()
            val list = listOfNotNull(
                pal.lightVibrantSwatch, pal.vibrantSwatch, pal.darkVibrantSwatch,
                pal.lightMutedSwatch, pal.mutedSwatch, pal.dominantSwatch,
            ).map { it.rgb or 0xFF000000.toInt() }.distinct().take(6)
            return WallColors(bmp, list)
        }
    }
}

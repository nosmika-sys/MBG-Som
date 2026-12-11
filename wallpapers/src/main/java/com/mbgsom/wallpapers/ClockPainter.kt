package com.mbgsom.wallpapers

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Desenha o relógio MBG direto no wallpaper (para aparecer no bloqueio da Samsung). */
class ClockPainter(private val density: Float, private val scaledDensity: Float) {
    private val pt = Locale("pt", "BR")
    private val big = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val small = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    private fun typeface(font: Int): Typeface = when (font) {
        0 -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
        1 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        2 -> Typeface.create("sans-serif-black", Typeface.NORMAL)
        3 -> Typeface.SERIF
        4 -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        else -> Typeface.create("cursive", Typeface.NORMAL)
    }

    fun draw(canvas: Canvas, style: ClockStyle, colors: WallColors?, w: Int, h: Int, fx: Float, fy: Float) {
        val color = if (style.autoColor) colors?.autoClockColor(style.posY) ?: 0xFFFFFFFF.toInt() else style.color
        val r = (color shr 16) and 0xFF
        val g = (color shr 8) and 0xFF
        val b = color and 0xFF
        val dark = r + g + b < 300
        val shadowColor = if (dark) 0x55FFFFFF else 0x88000000.toInt()

        val align = when (style.align) { 0 -> Paint.Align.LEFT; 2 -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
        for (p in listOf(big, small)) {
            p.color = color
            p.textAlign = align
            if (style.shadow) p.setShadowLayer(14f * density, 0f, 2f * density, shadowColor) else p.clearShadowLayer()
        }
        big.typeface = typeface(style.font)
        big.textSize = style.size * scaledDensity
        small.typeface = Typeface.DEFAULT
        small.textSize = 17f * scaledDensity

        val pad = 26f * density
        val shift = 36f * density * style.depth
        val x = when (style.align) { 0 -> pad; 2 -> w - pad; else -> w / 2f } - fx.coerceIn(-1f, 1f) * shift
        var y = h * 0.72f * style.posY.coerceIn(0f, 1f) + 24f * density - fy.coerceIn(-1f, 1f) * shift

        val now = LocalDateTime.now()
        val hh = now.format(DateTimeFormatter.ofPattern(if (style.h24) "HH" else "h"))
        val mm = now.format(DateTimeFormatter.ofPattern("mm"))
        val ss = now.format(DateTimeFormatter.ofPattern("ss"))

        if (style.showDate) {
            val date = now.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", pt)).replaceFirstChar { it.titlecase(pt) }
            y += -small.ascent()
            canvas.drawText(date, x, y, small)
            y += small.descent()
        }
        val lineH = big.textSize * 0.98f
        if (style.stacked) {
            y += -big.ascent() * 0.92f
            canvas.drawText(hh, x, y, big)
            y += lineH
            canvas.drawText(mm, x, y, big)
            if (style.seconds) {
                val t = big.textSize
                big.textSize = t * 0.4f
                y += big.textSize * 1.3f
                canvas.drawText(ss, x, y, big)
                big.textSize = t
            }
        } else {
            y += -big.ascent() * 0.92f
            canvas.drawText(if (style.seconds) "$hh:$mm:$ss" else "$hh:$mm", x, y, big)
        }
    }
}

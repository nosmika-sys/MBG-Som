package com.mbgsom.wallpapers

import android.content.SharedPreferences
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

class ClockFont(val label: String, val family: FontFamily, val weight: FontWeight)

val CLOCK_FONTS = listOf(
    ClockFont("Fina", FontFamily.SansSerif, FontWeight.Thin),
    ClockFont("Leve", FontFamily.SansSerif, FontWeight.Light),
    ClockFont("Forte", FontFamily.SansSerif, FontWeight.Black),
    ClockFont("Clássica", FontFamily.Serif, FontWeight.Normal),
    ClockFont("Digital", FontFamily.Monospace, FontWeight.Medium),
    ClockFont("Manuscrita", FontFamily.Cursive, FontWeight.Normal),
)

/** Tudo que dá para ajustar no relógio da tela de bloqueio. */
data class ClockStyle(
    val font: Int = 1,
    val size: Float = 96f,         // sp
    val autoColor: Boolean = true, // cor escolhida pelo wallpaper
    val color: Int = 0xFFFFFFFF.toInt(),
    val posY: Float = 0.18f,       // 0 = topo, 1 = embaixo
    val align: Int = 1,            // 0 esquerda, 1 centro, 2 direita
    val stacked: Boolean = false,  // horas em cima dos minutos
    val h24: Boolean = true,
    val seconds: Boolean = false,
    val showDate: Boolean = true,
    val showBattery: Boolean = true,
    val shadow: Boolean = true,
    val depth: Float = 0.6f,       // quanto o relógio "flutua" sobre o wallpaper
) {
    fun save(p: SharedPreferences) {
        p.edit()
            .putInt("clock_font", font)
            .putFloat("clock_size", size)
            .putBoolean("clock_auto", autoColor)
            .putInt("clock_color", color)
            .putFloat("clock_pos", posY)
            .putInt("clock_align", align)
            .putBoolean("clock_stacked", stacked)
            .putBoolean("clock_24", h24)
            .putBoolean("clock_sec", seconds)
            .putBoolean("clock_date", showDate)
            .putBoolean("clock_batt", showBattery)
            .putBoolean("clock_shadow", shadow)
            .putFloat("clock_depth", depth)
            .apply()
    }

    companion object {
        fun load(p: SharedPreferences): ClockStyle {
            val d = ClockStyle()
            return ClockStyle(
                font = p.getInt("clock_font", d.font).coerceIn(0, CLOCK_FONTS.size - 1),
                size = p.getFloat("clock_size", d.size),
                autoColor = p.getBoolean("clock_auto", d.autoColor),
                color = p.getInt("clock_color", d.color),
                posY = p.getFloat("clock_pos", d.posY),
                align = p.getInt("clock_align", d.align),
                stacked = p.getBoolean("clock_stacked", d.stacked),
                h24 = p.getBoolean("clock_24", d.h24),
                seconds = p.getBoolean("clock_sec", d.seconds),
                showDate = p.getBoolean("clock_date", d.showDate),
                showBattery = p.getBoolean("clock_batt", d.showBattery),
                shadow = p.getBoolean("clock_shadow", d.shadow),
                depth = p.getFloat("clock_depth", d.depth),
            )
        }
    }
}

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
    val behind: Boolean = true,    // relógio atrás do objeto da foto (quando há camadas)
) {
    fun save(p: SharedPreferences, prefix: String = "") {
        p.edit()
            .putInt(prefix + "clock_font", font)
            .putFloat(prefix + "clock_size", size)
            .putBoolean(prefix + "clock_auto", autoColor)
            .putInt(prefix + "clock_color", color)
            .putFloat(prefix + "clock_pos", posY)
            .putInt(prefix + "clock_align", align)
            .putBoolean(prefix + "clock_stacked", stacked)
            .putBoolean(prefix + "clock_24", h24)
            .putBoolean(prefix + "clock_sec", seconds)
            .putBoolean(prefix + "clock_date", showDate)
            .putBoolean(prefix + "clock_batt", showBattery)
            .putBoolean(prefix + "clock_shadow", shadow)
            .putFloat(prefix + "clock_depth", depth)
            .putBoolean(prefix + "clock_behind", behind)
            .apply()
    }

    companion object {
        fun has(p: SharedPreferences, prefix: String) = p.contains(prefix + "clock_font")

        fun load(p: SharedPreferences, prefix: String = ""): ClockStyle {
            val d = ClockStyle()
            return ClockStyle(
                font = p.getInt(prefix + "clock_font", d.font).coerceIn(0, CLOCK_FONTS.size - 1),
                size = p.getFloat(prefix + "clock_size", d.size),
                autoColor = p.getBoolean(prefix + "clock_auto", d.autoColor),
                color = p.getInt(prefix + "clock_color", d.color),
                posY = p.getFloat(prefix + "clock_pos", d.posY),
                align = p.getInt(prefix + "clock_align", d.align),
                stacked = p.getBoolean(prefix + "clock_stacked", d.stacked),
                h24 = p.getBoolean(prefix + "clock_24", d.h24),
                seconds = p.getBoolean(prefix + "clock_sec", d.seconds),
                showDate = p.getBoolean(prefix + "clock_date", d.showDate),
                showBattery = p.getBoolean(prefix + "clock_batt", d.showBattery),
                shadow = p.getBoolean(prefix + "clock_shadow", d.shadow),
                depth = p.getFloat(prefix + "clock_depth", d.depth),
                behind = p.getBoolean(prefix + "clock_behind", d.behind),
            )
        }
    }
}

/** Prefixo para guardar o relógio de cada wallpaper do bloqueio. */
fun clockPrefix(id: String?) = if (id.isNullOrBlank()) null else "w_${id}_"

package com.mbgsom.launcher

import android.content.Context
import android.content.SharedPreferences

/** Ajustes da launcher. */
object LPrefs {
    fun of(ctx: Context): SharedPreferences = ctx.getSharedPreferences("mbg_launcher", Context.MODE_PRIVATE)

    fun list(p: SharedPreferences, key: String): List<String> =
        p.getString(key, "")!!.split('\n').filter { it.isNotBlank() }

    fun putList(p: SharedPreferences, key: String, v: List<String>) {
        p.edit().putString(key, v.joinToString("\n")).apply()
    }
}

/** Como os ícones são desenhados. */
data class IconCfg(
    val style: Int = 1,          // 0 monocromático, 1 neon, 2 formato único, 3 minimalista sem fundo
    val shape: Int = 1,          // 0 círculo, 1 squircle, 2 quadrado arredondado, 3 gota
    val autoAccent: Boolean = true,
    val accent: Int = 0xFF00E5FF.toInt(),
) {
    fun key(accentNow: Int) = "$style-$shape-$accentNow"

    companion object {
        fun load(p: SharedPreferences) = IconCfg(
            style = p.getInt("icon_style", 1),
            shape = p.getInt("icon_shape", 1),
            autoAccent = p.getBoolean("accent_auto", true),
            accent = p.getInt("accent", 0xFF00E5FF.toInt()),
        )
    }

    fun save(p: SharedPreferences) {
        p.edit().putInt("icon_style", style).putInt("icon_shape", shape)
            .putBoolean("accent_auto", autoAccent).putInt("accent", accent).apply()
    }
}

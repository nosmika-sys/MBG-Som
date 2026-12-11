package com.mbgsom.wallpapers

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val THEME = "theme"
    const val INTENSITY = "intensity"
    const val RECENTER = "recenter"
    const val SCROLL = "scroll"

    fun of(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("mbg_wallpapers", Context.MODE_PRIVATE)

    fun theme(p: SharedPreferences): String = p.getString(THEME, "sunset") ?: "sunset"
    fun intensity(p: SharedPreferences): Float = p.getFloat(INTENSITY, 1f)
    fun recenter(p: SharedPreferences): Float = p.getFloat(RECENTER, 0.8f)
    fun scroll(p: SharedPreferences): Boolean = p.getBoolean(SCROLL, true)
}

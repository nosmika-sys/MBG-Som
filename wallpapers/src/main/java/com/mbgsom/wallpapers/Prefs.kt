package com.mbgsom.wallpapers

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    const val PHOTO = "photo_version"
    const val INTENSITY = "intensity"
    const val RECENTER = "recenter"
    const val SCROLL = "scroll"
    const val LINK = "lock_link"
    const val LOCK_VER = "lock_version"
    const val LOCK_ON = "lock_enabled"

    fun of(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("mbg_wallpapers", Context.MODE_PRIVATE)

    fun intensity(p: SharedPreferences): Float = p.getFloat(INTENSITY, 1f)
    fun recenter(p: SharedPreferences): Float = p.getFloat(RECENTER, 0.8f)
    fun scroll(p: SharedPreferences): Boolean = p.getBoolean(SCROLL, true)
    fun link(p: SharedPreferences): Boolean = p.getBoolean(LINK, true)
    fun lockOn(p: SharedPreferences): Boolean = p.getBoolean(LOCK_ON, false)
}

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
    const val LOCK_MODE = "lock_mode"   // 0 igual à inicial, 1 combinando automático, 2 escolhido
    const val HOME_ID = "home_id"
    const val LOCK_ID = "lock_id"
    const val UNLOCK = "unlock_mode"    // 0 arrastar, 1 dois toques, 2 um toque
    const val LAYERS = "layers"
    const val WALL_CLOCK = "wall_clock2"   // relógio MBG desenhado no wallpaper do bloqueio da Samsung
    const val FP_Y = "fp_y"               // altura do sensor de digital (fração da tela)
    const val EFFECT = "effect"           // 0 suave (deslizar), 1 3D (perspectiva)
    const val ZOOM_WAKE = "zoom_wake"
    const val DEPTH_AMT = "layer_amt"   // 0..1: quanto a profundidade deforma
    const val BLUR_BG = "blur_bg"
    const val FP_EAGER = "fp_eager"       // chama o leitor da Samsung assim que a tela liga
    const val LOCK_TYPE = "lock_type"     // 0 bloqueio da Samsung com wallpaper MBG, 1 tela MBG por cima

    fun of(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("mbg_wallpapers", Context.MODE_PRIVATE)

    fun intensity(p: SharedPreferences): Float = p.getFloat(INTENSITY, 1f)
    fun recenter(p: SharedPreferences): Float = p.getFloat(RECENTER, 0.5f)
    fun scroll(p: SharedPreferences): Boolean = p.getBoolean(SCROLL, true)
    fun lockMode(p: SharedPreferences): Int =
        p.getInt(LOCK_MODE, if (p.getBoolean(LINK, true)) 0 else 2)
    fun link(p: SharedPreferences): Boolean = lockMode(p) == 0
    fun unlock(p: SharedPreferences): Int = p.getInt(UNLOCK, 3)
    fun fpEager(p: SharedPreferences): Boolean = p.getBoolean(FP_EAGER, false)
    fun fpY(p: SharedPreferences): Float = p.getFloat(FP_Y, 0.835f)
    fun layers(p: SharedPreferences): Boolean = p.getBoolean(LAYERS, true)
    fun effect(p: SharedPreferences): Int = p.getInt(EFFECT, 1)
    fun depthAmt(p: SharedPreferences): Float = p.getFloat(DEPTH_AMT, 0.6f)
    fun zoomWake(p: SharedPreferences): Boolean = p.getBoolean(ZOOM_WAKE, true)
    fun blurBg(p: SharedPreferences): Boolean = p.getBoolean(BLUR_BG, false)
    /** Graus máximos de inclinação 3D (0 = desligado). */
    fun rot3d(p: SharedPreferences): Float = if (effect(p) == 1) 3.5f else 0f
    fun wallClock(p: SharedPreferences): Boolean = p.getBoolean(WALL_CLOCK, false)
    fun lockType(p: SharedPreferences): Int = p.getInt(LOCK_TYPE, if (p.getBoolean(LOCK_ON, false)) 1 else 0)
    fun homeId(p: SharedPreferences): String? = p.getString(HOME_ID, null)
    /** id (wallhaven) do wallpaper que está no bloqueio agora. */
    fun lockId(p: SharedPreferences): String? = if (link(p)) homeId(p) else p.getString(LOCK_ID, null)
    fun lockOn(p: SharedPreferences): Boolean = p.getBoolean(LOCK_ON, false)
}

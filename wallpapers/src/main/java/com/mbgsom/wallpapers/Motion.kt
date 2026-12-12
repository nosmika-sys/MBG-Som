package com.mbgsom.wallpapers

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Movimento com física de mola: acelera e desacelera de forma natural, sem tranco.
 * Um pouquinho "elástico" para parecer vivo.
 */
class Spring2D(private val stiffness: Float = 90f, damping: Float = 0.82f) {
    private val c = 2f * sqrt(stiffness) * damping
    var x = 0f; private set
    var y = 0f; private set
    private var vx = 0f
    private var vy = 0f
    private var last = 0L

    /** Avança até o alvo. Devolve true enquanto ainda está se mexendo. */
    fun step(tx: Float, ty: Float, nowNanos: Long): Boolean {
        val dt = if (last == 0L) 0.016f else ((nowNanos - last) * 1e-9f).coerceIn(0.001f, 0.05f)
        last = nowNanos
        vx += (stiffness * (tx - x) - c * vx) * dt
        vy += (stiffness * (ty - y) - c * vy) * dt
        x += vx * dt
        y += vy * dt
        return abs(tx - x) > 0.0008f || abs(ty - y) > 0.0008f || abs(vx) > 0.002f || abs(vy) > 0.002f
    }

    fun reset() {
        last = 0L
    }
}

/** Curva de zoom ao ligar a tela / desbloquear: começa ampliado e assenta suave. */
fun wakeZoom(startMs: Long, now: Long, durMs: Long = 650L, amount: Float = 0.07f): Float {
    if (startMs == 0L) return 1f
    val t = ((now - startMs).toFloat() / durMs).coerceIn(0f, 1f)
    val e = 1f - (1f - t) * (1f - t) * (1f - t)
    return 1f + amount * (1f - e)
}

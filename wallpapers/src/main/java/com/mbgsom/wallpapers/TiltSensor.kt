package com.mbgsom.wallpapers

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.exp

/**
 * Inclinação do celular entre -1 e 1, medida pelo sensor de GRAVIDADE (ângulo real do aparelho).
 * Diferente de somar o giroscópio, não acumula erro: com o celular parado a imagem fica parada.
 * A posição "neutra" acompanha devagar o jeito que você segura o celular.
 */
class TiltSensor(context: Context, private val onChange: () -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? =
        sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val isGravity = sensor?.type == Sensor.TYPE_GRAVITY

    /** Inclinação atual, -1..1. */
    @Volatile var x = 0f
        private set
    @Volatile var y = 0f
        private set

    /** Velocidade com que a posição neutra acompanha o celular (maior = volta ao centro mais rápido). */
    var recenter = 0.5f

    private var gx = 0f
    private var gy = 0f
    private var bx = 0f
    private var by = 0f
    private var lastTs = 0L
    private var running = false

    val available: Boolean get() = sensor != null

    fun start() {
        if (running || sensor == null) return
        running = true
        lastTs = 0L
        sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        val nx = e.values[0] / SensorManager.GRAVITY_EARTH
        val ny = e.values[1] / SensorManager.GRAVITY_EARTH
        if (lastTs == 0L) {
            gx = nx; gy = ny; bx = nx; by = ny
        } else {
            val dt = ((e.timestamp - lastTs) * 1e-9f).coerceIn(0f, 0.1f)
            // acelerômetro puro treme: suaviza; o de gravidade já vem limpo
            val k = if (isGravity) 1f else 1f - exp(-dt * 12f)
            gx += (nx - gx) * k
            gy += (ny - gy) * k
            // posição neutra segue devagar (alguns segundos)
            val kb = 1f - exp(-dt * recenter * 0.35f)
            bx += (gx - bx) * kb
            by += (gy - by) * kb
        }
        lastTs = e.timestamp
        var tx = ((gx - bx) / RANGE).coerceIn(-1f, 1f)
        var ty = ((gy - by) / RANGE).coerceIn(-1f, 1f)
        // zona morta minúscula para não tremer
        if (abs(tx) < 0.015f) tx = 0f
        if (abs(ty) < 0.015f) ty = 0f
        // celular inclinado para a direita -> conteúdo vai para a esquerda, como olhar por uma janela
        x = -tx
        y = ty
        onChange()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    companion object {
        /** Variação da gravidade (fração de g) que leva o efeito ao máximo: ~17°. */
        private const val RANGE = 0.3f
    }
}

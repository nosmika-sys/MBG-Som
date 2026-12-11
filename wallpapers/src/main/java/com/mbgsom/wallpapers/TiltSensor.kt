package com.mbgsom.wallpapers

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.exp

/**
 * Lê o giroscópio e transforma em inclinação entre -1 e 1.
 * A inclinação volta sozinha ao centro, então funciona em qualquer posição
 * (deitado, em pé, na mão) sem precisar calibrar.
 */
class TiltSensor(context: Context, private val onChange: () -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyro: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    /** Inclinação atual, -1..1. */
    @Volatile var x = 0f
        private set
    @Volatile var y = 0f
        private set

    /** Velocidade com que volta ao centro (por segundo). */
    var recenter = 0.8f

    private var lastTs = 0L
    private var running = false

    val available: Boolean get() = gyro != null

    fun start() {
        if (running || gyro == null) return
        running = true
        lastTs = 0L
        sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!running) return
        running = false
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (lastTs != 0L) {
            val dt = ((e.timestamp - lastTs) * 1e-9f).coerceIn(0f, 0.1f)
            // values[1] = giro em torno do eixo Y (inclinar para os lados)
            // values[0] = giro em torno do eixo X (inclinar para frente/trás)
            x = (x + e.values[1] * dt / MAX_ANGLE).coerceIn(-1f, 1f)
            y = (y + e.values[0] * dt / MAX_ANGLE).coerceIn(-1f, 1f)
            val decay = exp(-dt * recenter)
            x *= decay
            y *= decay
        }
        lastTs = e.timestamp
        onChange()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    companion object {
        /** Ângulo (rad) que leva o efeito ao máximo: ~25°. */
        private const val MAX_ANGLE = 0.45f
    }
}

package com.jarvisfriday.app.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

class ShakeToWakeDetector(
    context: Context,
    private val onShakeDetected: () -> Unit
) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var lastTriggerTimeMillis: Long = 0L
    private var lastAccelMagnitude: Float = SensorManager.GRAVITY_EARTH
    private var filteredAccel: Float = 0f
    private var isRegistered = false

    fun start() {
        if (isRegistered || accelerometer == null) return
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
        isRegistered = true
    }

    fun stop() {
        if (!isRegistered) return
        sensorManager.unregisterListener(this)
        isRegistered = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val currentMag = sqrt(x * x + y * y + z * z)
        val delta = currentMag - lastAccelMagnitude
        lastAccelMagnitude = currentMag
        filteredAccel = filteredAccel * 0.85f + delta

        val now = System.currentTimeMillis()
        if (filteredAccel > SHAKE_THRESHOLD && now - lastTriggerTimeMillis > COOLDOWN_MS) {
            lastTriggerTimeMillis = now
            onShakeDetected()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val SHAKE_THRESHOLD = 11.5f
        private const val COOLDOWN_MS = 2500L
    }
}

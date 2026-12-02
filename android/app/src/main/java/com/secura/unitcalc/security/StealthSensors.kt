package com.secura.unitcalc.security

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/**
 * Monitors accelerometer for shake (with configurable sensitivity 0.1..1.0) or face-down flip
 * while the Vault is unlocked, triggering immediate memory scrub & lock.
 */
class StealthSensors(
    context: Context,
    private val sensitivity: Float = 0.5f,
    private val onPanicLock: () -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var lastTriggerMs = 0L
    private var armedFaceDown = false

    // Higher sensitivity (1.0f) -> lower g-force threshold (~1.85g); gentler (0.1f) -> higher threshold (~3.45g)
    private val gThreshold = (3.65f - sensitivity.coerceIn(0.1f, 1.0f) * 1.80f).coerceIn(1.75f, 3.6f)

    fun start() {
        armedFaceDown = false
        accelerometer?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 1500) return

        val gForce = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (gForce > gThreshold) {
            lastTriggerMs = now
            onPanicLock()
            return
        }

        if (z > 4.0f) {
            armedFaceDown = true
        } else if (armedFaceDown && z < -8.2f && kotlin.math.abs(x) < 4.5f && kotlin.math.abs(y) < 4.5f) {
            armedFaceDown = false
            lastTriggerMs = now
            onPanicLock()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

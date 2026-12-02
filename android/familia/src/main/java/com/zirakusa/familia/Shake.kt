package com.zirakusa.familia

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.sqrt

/**
 * Stone's shake detector: a deliberate shake from linear acceleration, not from the constant pull of gravity. The
 * threshold is in g so it stays comparable across phones; the cooldown keeps one shake from opening several forms.
 * Pure (no Android), so it can be tested with made-up samples.
 */
class ShakeMath(private val thresholdG: Float = 2.7f, private val cooldownMs: Long = 1_200L) {
    private var gx = 0f; private var gy = 0f; private var gz = 0f
    private var started = false
    private var lastShake = Long.MIN_VALUE

    /** One accelerometer sample (m/s²) at [timeMs]; true when it completes a shake. */
    fun sample(x: Float, y: Float, z: Float, timeMs: Long): Boolean {
        if (!started) { gx = x; gy = y; gz = z; started = true; return false }
        gx = ALPHA * gx + (1f - ALPHA) * x
        gy = ALPHA * gy + (1f - ALPHA) * y
        gz = ALPHA * gz + (1f - ALPHA) * z
        val lx = x - gx; val ly = y - gy; val lz = z - gz
        val g = sqrt(lx * lx + ly * ly + lz * lz) / SensorManager.GRAVITY_EARTH
        if (g < thresholdG || (lastShake != Long.MIN_VALUE && timeMs - lastShake < cooldownMs)) return false
        lastShake = timeMs
        return true
    }

    private companion object { const val ALPHA = .8f }
}

/** Listens for a shake only while the screen is in front and [enabled] («Agitar para reportar»). */
@Composable internal fun ShakeEffect(enabled: Boolean, onShake: () -> Unit) {
    val context = LocalContext.current
    val latest = rememberUpdatedState(onShake)
    LifecycleResumeEffect(enabled) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val sensor = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val math = ShakeMath()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.size >= 3 && math.sample(event.values[0], event.values[1], event.values[2], event.timestamp / 1_000_000L))
                    latest.value()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (enabled && sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose { sensors?.unregisterListener(listener) }
    }
}

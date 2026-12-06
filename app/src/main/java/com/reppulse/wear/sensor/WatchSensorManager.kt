package com.reppulse.wear.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import com.reppulse.wear.BuildConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

interface SensorSource {
    fun sampleFlow(): Flow<SensorSample>
}

/**
 * Hardware IMU stream wrapping Android [SensorManager] at ~50 Hz (SENSOR_DELAY_GAME).
 * Always unregisters the listener on collection cancellation.
 */
class WatchSensorManager(
    context: Context,
) : SensorSource {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    override fun sampleFlow(): Flow<SensorSample> = callbackFlow {
        val linearAccel = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val fallbackAccel = if (linearAccel == null) {
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        } else {
            null
        }
        val gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        val latestAccel = FloatArray(3)
        val latestGyro = FloatArray(3)
        val gravityEstimate = FloatArray(3)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_LINEAR_ACCELERATION -> {
                        latestAccel[0] = event.values[0]
                        latestAccel[1] = event.values[1]
                        latestAccel[2] = event.values[2]
                        emitSample()
                    }

                    Sensor.TYPE_ACCELEROMETER -> {
                        // Simple high-pass fallback if TYPE_LINEAR_ACCELERATION is absent
                        val alpha = 0.8f
                        for (i in 0..2) {
                            gravityEstimate[i] = alpha * gravityEstimate[i] + (1f - alpha) * event.values[i]
                            latestAccel[i] = event.values[i] - gravityEstimate[i]
                        }
                        emitSample()
                    }

                    Sensor.TYPE_GYROSCOPE -> {
                        latestGyro[0] = event.values[0]
                        latestGyro[1] = event.values[1]
                        latestGyro[2] = event.values[2]
                        if (linearAccel == null && fallbackAccel == null) {
                            emitSample()
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

            private fun emitSample() {
                trySend(
                    SensorSample(
                        timestampMs = SystemClock.elapsedRealtime(),
                        ax = latestAccel[0],
                        ay = latestAccel[1],
                        az = latestAccel[2],
                        gx = latestGyro[0],
                        gy = latestGyro[1],
                        gz = latestGyro[2],
                    )
                )
            }
        }

        val activeAccel = linearAccel ?: fallbackAccel
        if (activeAccel != null) {
            sensorManager.registerListener(listener, activeAccel, SensorManager.SENSOR_DELAY_GAME)
        }
        if (gyro != null) {
            sensorManager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
        }

        awaitClose {
            sensorManager.unregisterListener(listener)
        }
    }
}

/**
 * Debug-only synthetic 50 Hz rep pulse generator for emulator / desk testing without moving.
 * Release builds must never select this source.
 */
class SimulatedSensorSource(
    private val repPeriodMs: Long = 1600L,
) : SensorSource {
    override fun sampleFlow(): Flow<SensorSample> = flow {
        if (!BuildConfig.DEBUG) return@flow
        var elapsedMs = 0L
        val stepMs = 20L
        while (true) {
            val phase = (elapsedMs % repPeriodMs).toDouble() / repPeriodMs.toDouble()
            // Half-sine concentric/eccentric pulse during first 60% of cycle, rest in remaining 40%
            val wave = if (phase < 0.60) {
                sin(PI * (phase / 0.60)).toFloat()
            } else {
                0f
            }
            val accelZ = max(0f, wave) * 4.2f
            val gyroX = max(0f, wave) * 2.1f
            emit(
                SensorSample(
                    timestampMs = elapsedMs,
                    ax = 0.15f * wave,
                    ay = 0.25f * wave,
                    az = accelZ,
                    gx = gyroX,
                    gy = 0.2f * wave,
                    gz = 0.1f * wave,
                )
            )
            delay(stepMs)
            elapsedMs += stepMs
        }
    }
}

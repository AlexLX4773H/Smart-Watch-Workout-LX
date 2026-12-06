package com.reppulse.wear.sensor

import kotlin.math.sqrt

/**
 * Pure Kotlin representation of a synchronized IMU sample (linear acceleration in m/s^2,
 * angular velocity in rad/s).
 */
data class SensorSample(
    val timestampMs: Long,
    val ax: Float,
    val ay: Float,
    val az: Float,
    val gx: Float,
    val gy: Float,
    val gz: Float,
) {
    fun linearMagnitude(): Float = sqrt(ax * ax + ay * ay + az * az)

    fun gyroMagnitude(): Float = sqrt(gx * gx + gy * gy + gz * gz)

    fun linearComponent(axisIndex: Int): Float = when (axisIndex) {
        0 -> ax
        1 -> ay
        2 -> az
        else -> linearMagnitude()
    }

    fun gyroComponent(axisIndex: Int): Float = when (axisIndex) {
        0 -> gx
        1 -> gy
        2 -> gz
        else -> gyroMagnitude()
    }
}

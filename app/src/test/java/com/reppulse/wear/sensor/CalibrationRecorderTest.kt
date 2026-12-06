package com.reppulse.wear.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class CalibrationRecorderTest {

    @Test
    fun detectsDominantAxisAndDerivesThresholdsFromThreeReps() {
        val recorder = CalibrationRecorder(MotionProfileType.SHOULDER_PRESS)
        var t = 0L
        val repPeriodMs = 1500L
        var latestProgress: CalibrationProgress? = null

        repeat(3) {
            var localMs = 0L
            while (localMs < repPeriodMs) {
                val wave = if (localMs <= 900L) {
                    sin(PI * localMs.toDouble() / 900.0).toFloat()
                } else {
                    0f
                }
                latestProgress = recorder.addSample(
                    SensorSample(
                        timestampMs = t,
                        ax = 0.2f * wave,
                        ay = 5.0f * wave, // Dominant Y axis
                        az = 0.3f * wave,
                        gx = 0.4f * wave,
                        gy = 0.1f * wave,
                        gz = 0.1f * wave,
                    )
                )
                t += 20L
                localMs += 20L
            }
        }
        // Settle final descent
        repeat(10) {
            latestProgress = recorder.addSample(SensorSample(t, 0f, 0f, 0f, 0f, 0f, 0f))
            t += 20L
        }

        val progress = latestProgress
        assertNotNull(progress)
        assertTrue(progress!!.isComplete)
        val result = progress.result!!
        assertEquals(DominantAxis.Y, result.dominantAxis)
        assertTrue(result.upperThreshold in 1.5f..4.5f)
        assertTrue(result.minRepDurationMs in 600L..900L)
    }
}

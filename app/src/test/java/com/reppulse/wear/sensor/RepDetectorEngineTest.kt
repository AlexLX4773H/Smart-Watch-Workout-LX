package com.reppulse.wear.sensor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class RepDetectorEngineTest {

    @Test
    fun countsExactTenPushupRepsFromSyntheticSinusoidalSignal() {
        val engine = RepDetectorEngine(ExerciseMotionProfile.preset(MotionProfileType.PUSH_UPS))
        val counted = feedRepeatedReps(
            engine = engine,
            repCount = 10,
            repDurationMs = 1300L,
            peakAccelZ = 4.2f,
            peakGyroX = 0.8f,
        )
        assertEquals(10, counted)
    }

    @Test
    fun countsExactFifteenBicepCurlRepsFromRotationalSignal() {
        val engine = RepDetectorEngine(ExerciseMotionProfile.preset(MotionProfileType.BICEP_CURLS))
        val counted = feedRepeatedReps(
            engine = engine,
            repCount = 15,
            repDurationMs = 1200L,
            peakAccelZ = 1.5f,
            peakGyroX = 3.0f,
        )
        assertEquals(15, counted)
    }

    @Test
    fun rejectsLowAmplitudeNoisyJitter() {
        val engine = RepDetectorEngine(ExerciseMotionProfile.preset(MotionProfileType.PUSH_UPS))
        var t = 0L
        repeat(250) { i ->
            val jitter = 0.35f * sin(i * 0.8f)
            engine.process(
                SensorSample(
                    timestampMs = t,
                    ax = jitter,
                    ay = jitter * 0.5f,
                    az = jitter,
                    gx = jitter * 0.3f,
                    gy = 0f,
                    gz = 0f,
                )
            )
            t += 20L
        }
        assertEquals(0, engine.currentRepCount())
    }

    @Test
    fun rejectsBriefClankSpikesShorterThan150ms() {
        val engine = RepDetectorEngine(ExerciseMotionProfile.preset(MotionProfileType.PUSH_UPS))
        // Two 80ms spikes above threshold separated by 1 second
        val spikes = listOf(1000L, 2500L)
        var t = 0L
        while (t <= 3500L) {
            val inSpike = spikes.any { start -> t in start..(start + 80L) }
            engine.process(
                SensorSample(
                    timestampMs = t,
                    ax = 0f,
                    ay = 0f,
                    az = if (inSpike) 6.5f else 0.1f,
                    gx = 0f,
                    gy = 0f,
                    gz = 0f,
                )
            )
            t += 20L
        }
        assertEquals(0, engine.currentRepCount())
    }

    @Test
    fun rejectsQuickDoubleWristFlickDuringCooldownWindow() {
        val engine = RepDetectorEngine(ExerciseMotionProfile.preset(MotionProfileType.PUSH_UPS))
        // First real rep completes around t=900ms; second rapid flick completes 350ms later (< 750ms cooldown)
        var t = 0L
        while (t <= 2200L) {
            val signal1 = if (t in 200L..800L) sin(PI * (t - 200L) / 600.0).toFloat() * 4.5f else 0f
            val signal2 = if (t in 950L..1200L) sin(PI * (t - 950L) / 250.0).toFloat() * 4.5f else 0f
            engine.process(
                SensorSample(
                    timestampMs = t,
                    ax = 0f,
                    ay = 0f,
                    az = signal1 + signal2,
                    gx = 0f,
                    gy = 0f,
                    gz = 0f,
                )
            )
            t += 20L
        }
        assertEquals(1, engine.currentRepCount())
    }

    @Test
    fun resetClearsRepCounterAndInternalState() {
        val engine = RepDetectorEngine(ExerciseMotionProfile.preset(MotionProfileType.SQUATS))
        val before = feedRepeatedReps(
            engine = engine,
            repCount = 3,
            repDurationMs = 1500L,
            peakAccelZ = 3.8f,
            peakGyroX = 0.5f,
        )
        assertEquals(3, before)
        engine.reset()
        assertEquals(0, engine.currentRepCount())
        assertTrue(engine.process(SensorSample(0L, 0f, 0f, 0f, 0f, 0f, 0f)).repCount == 0)
    }

    private fun feedRepeatedReps(
        engine: RepDetectorEngine,
        repCount: Int,
        repDurationMs: Long,
        peakAccelZ: Float,
        peakGyroX: Float,
    ): Int {
        var timestampMs = 0L
        val stepMs = 20L
        val activeMs = (repDurationMs * 0.65).toLong()

        repeat(repCount) {
            var localMs = 0L
            while (localMs < repDurationMs) {
                val wave = if (localMs <= activeMs) {
                    sin(PI * localMs.toDouble() / activeMs.toDouble()).toFloat()
                } else {
                    0f
                }
                engine.process(
                    SensorSample(
                        timestampMs = timestampMs,
                        ax = 0.1f * wave,
                        ay = 0.1f * wave,
                        az = peakAccelZ * wave,
                        gx = peakGyroX * wave,
                        gy = 0.1f * wave,
                        gz = 0f,
                    )
                )
                timestampMs += stepMs
                localMs += stepMs
            }
        }
        // Feed trailing idle samples to settle final descent
        repeat(15) {
            engine.process(SensorSample(timestampMs, 0f, 0f, 0f, 0f, 0f, 0f))
            timestampMs += stepMs
        }
        return engine.currentRepCount()
    }
}

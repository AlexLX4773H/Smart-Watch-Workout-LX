package com.reppulse.wear.sensor

import kotlin.math.abs

enum class RepPhase {
    WAITING_FOR_START,
    IN_REP_ASCENT,
    IN_REP_DESCENT,
}

data class RepDetectionUpdate(
    val signal: Float,
    val phase: RepPhase,
    val repCount: Int,
    val repJustCounted: Boolean,
    val currentPeak: Float,
    val upperThreshold: Float,
    val lowerThreshold: Float,
    val rejectedReason: String? = null,
)

/**
 * Pure Kotlin hysteresis peak-valley state machine for wrist IMU repetition detection.
 * Zero Android framework imports so it runs directly inside fast JVM unit tests.
 */
class RepDetectorEngine(
    private var profile: ExerciseMotionProfile,
) {
    private var filter = LowPassFilter(profile.smoothingAlpha)
    private var phase: RepPhase = RepPhase.WAITING_FOR_START
    private var repCount: Int = 0
    private var currentPeak: Float = 0f
    private var firstRawActiveMs: Long = Long.MIN_VALUE
    private var lastRawActiveMs: Long = Long.MIN_VALUE
    private var lastRepTimestampMs: Long = Long.MIN_VALUE

    fun updateProfile(newProfile: ExerciseMotionProfile) {
        val alphaChanged = newProfile.smoothingAlpha != profile.smoothingAlpha
        profile = newProfile
        if (alphaChanged) {
            filter = LowPassFilter(newProfile.smoothingAlpha)
        }
        resetStateOnly()
    }

    fun reset() {
        filter.reset()
        repCount = 0
        lastRepTimestampMs = Long.MIN_VALUE
        resetStateOnly()
    }

    private fun resetStateOnly() {
        phase = RepPhase.WAITING_FOR_START
        currentPeak = 0f
        firstRawActiveMs = Long.MIN_VALUE
        lastRawActiveMs = Long.MIN_VALUE
    }

    fun currentRepCount(): Int = repCount

    fun process(rawSample: SensorSample): RepDetectionUpdate {
        val rawProjected = projectSignal(rawSample)
        val smoothed = filter.filter(rawSample)
        val signal = projectSignal(smoothed)
        var repJustCounted = false
        var rejectedReason: String? = null

        val rawActiveGate = profile.upperThreshold * 0.70f
        if (rawProjected >= rawActiveGate) {
            if (firstRawActiveMs == Long.MIN_VALUE) {
                firstRawActiveMs = rawSample.timestampMs
            }
            lastRawActiveMs = rawSample.timestampMs
        } else if (phase == RepPhase.WAITING_FOR_START) {
            firstRawActiveMs = Long.MIN_VALUE
            lastRawActiveMs = Long.MIN_VALUE
        }

        when (phase) {
            RepPhase.WAITING_FOR_START -> {
                if (signal >= profile.upperThreshold) {
                    phase = RepPhase.IN_REP_ASCENT
                    currentPeak = signal
                    if (firstRawActiveMs == Long.MIN_VALUE) {
                        firstRawActiveMs = rawSample.timestampMs
                        lastRawActiveMs = rawSample.timestampMs
                    }
                }
            }

            RepPhase.IN_REP_ASCENT -> {
                if (signal > currentPeak) {
                    currentPeak = signal
                }
                if (signal <= currentPeak - profile.hysteresisDelta) {
                    phase = RepPhase.IN_REP_DESCENT
                }
            }

            RepPhase.IN_REP_DESCENT -> {
                if (signal > currentPeak) {
                    currentPeak = signal
                }
            }
        }

        // Evaluate rep completion immediately if descent reached lowerThreshold (even in same sample step)
        if (phase == RepPhase.IN_REP_DESCENT && signal <= profile.lowerThreshold) {
            val activeSpikeDurationMs = if (firstRawActiveMs != Long.MIN_VALUE && lastRawActiveMs >= firstRawActiveMs) {
                lastRawActiveMs - firstRawActiveMs
            } else {
                0L
            }
            val sinceLastRepMs = if (lastRepTimestampMs == Long.MIN_VALUE) {
                Long.MAX_VALUE
            } else {
                (rawSample.timestampMs - lastRepTimestampMs).coerceAtLeast(0L)
            }

            when {
                activeSpikeDurationMs < profile.minPeakDurationMs -> {
                    rejectedReason = "Spike too brief (${activeSpikeDurationMs}ms)"
                }

                sinceLastRepMs < profile.minRepDurationMs -> {
                    rejectedReason = "Cooldown active (${sinceLastRepMs}ms)"
                }

                else -> {
                    repCount += 1
                    lastRepTimestampMs = rawSample.timestampMs
                    repJustCounted = true
                }
            }

            resetStateOnly()
        }

        return RepDetectionUpdate(
            signal = signal,
            phase = phase,
            repCount = repCount,
            repJustCounted = repJustCounted,
            currentPeak = currentPeak,
            upperThreshold = profile.upperThreshold,
            lowerThreshold = profile.lowerThreshold,
            rejectedReason = rejectedReason,
        )
    }

    private fun projectSignal(sample: SensorSample): Float {
        val linear = when (profile.dominantAxis) {
            DominantAxis.MAGNITUDE -> sample.linearMagnitude()
            DominantAxis.X -> abs(sample.ax)
            DominantAxis.Y -> abs(sample.ay)
            DominantAxis.Z -> abs(sample.az)
        }
        return (linear * profile.linearWeight) + (sample.gyroMagnitude() * profile.gyroWeight)
    }
}

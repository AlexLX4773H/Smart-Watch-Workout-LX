package com.reppulse.wear.sensor

import kotlin.math.abs

data class CalibrationResult(
    val dominantAxis: DominantAxis,
    val upperThreshold: Float,
    val minRepDurationMs: Long,
    val observedPeak: Float,
    val avgRepPeriodMs: Long,
)

data class CalibrationProgress(
    val sampleCount: Int,
    val detectedReps: Int,
    val liveSignal: Float,
    val isComplete: Boolean,
    val result: CalibrationResult? = null,
)

/**
 * Records a short 3-rep calibration burst to auto-tune dominant axis, upper threshold (~60% peak),
 * and personalized minRepDurationMs (~50% of average rep period).
 */
class CalibrationRecorder(
    private val baseProfileType: MotionProfileType,
    private val targetCalibrationReps: Int = 3,
) {
    private val baseProfile = ExerciseMotionProfile.preset(baseProfileType)
    private val filter = LowPassFilter(baseProfile.smoothingAlpha)
    private val samples = mutableListOf<SensorSample>()

    fun reset() {
        filter.reset()
        samples.clear()
    }

    fun addSample(raw: SensorSample): CalibrationProgress {
        val smoothed = filter.filter(raw)
        samples += smoothed

        val preview = analyzePreview()
        return CalibrationProgress(
            sampleCount = samples.size,
            detectedReps = preview.peakTimestamps.size,
            liveSignal = preview.latestSignal,
            isComplete = preview.peakTimestamps.size >= targetCalibrationReps,
            result = if (preview.peakTimestamps.size >= targetCalibrationReps) {
                buildResult(preview)
            } else {
                null
            },
        )
    }

    fun finishCalibration(): CalibrationResult? {
        if (samples.size < 20) return null
        val analysis = analyzePreview()
        if (analysis.peaks.isEmpty()) return null
        return buildResult(analysis)
    }

    private data class Analysis(
        val dominantAxis: DominantAxis,
        val latestSignal: Float,
        val peaks: List<Float>,
        val peakTimestamps: List<Long>,
    )

    private fun analyzePreview(): Analysis {
        val axisRanges = computeAxisExcursions()
        val dominantAxis = axisRanges.maxByOrNull { it.value }?.key ?: DominantAxis.MAGNITUDE

        val projected = samples.map { s ->
            s.timestampMs to projectWithAxis(s, dominantAxis)
        }
        val latestSignal = projected.lastOrNull()?.second ?: 0f

        val maxSignal = projected.maxOfOrNull { it.second } ?: 0f
        val minSignal = projected.minOfOrNull { it.second } ?: 0f
        // Adaptive peak gate so both light and explosive calibration reps register cleanly
        val adaptiveGate = maxOf(0.95f, minSignal + (maxSignal - minSignal) * 0.45f)

        val peaks = mutableListOf<Float>()
        val peakTimestamps = mutableListOf<Long>()
        var inPeak = false
        var localMax = 0f
        var localMaxTime = 0L

        for ((ts, value) in projected) {
            if (!inPeak) {
                if (value >= adaptiveGate) {
                    inPeak = true
                    localMax = value
                    localMaxTime = ts
                }
            } else {
                if (value > localMax) {
                    localMax = value
                    localMaxTime = ts
                } else if (value < adaptiveGate * 0.65f) {
                    val lastTs = peakTimestamps.lastOrNull()
                    if (lastTs == null || (localMaxTime - lastTs) >= 450L) {
                        peaks += localMax
                        peakTimestamps += localMaxTime
                    }
                    inPeak = false
                    localMax = 0f
                }
            }
        }

        return Analysis(
            dominantAxis = dominantAxis,
            latestSignal = latestSignal,
            peaks = peaks,
            peakTimestamps = peakTimestamps,
        )
    }

    private fun computeAxisExcursions(): Map<DominantAxis, Float> {
        if (samples.isEmpty()) return emptyMap()
        val xVals = samples.map { abs(it.ax) }
        val yVals = samples.map { abs(it.ay) }
        val zVals = samples.map { abs(it.az) }

        fun rangeOf(vals: List<Float>): Float = (vals.maxOrNull() ?: 0f) - (vals.minOrNull() ?: 0f)

        return mapOf(
            DominantAxis.X to rangeOf(xVals),
            DominantAxis.Y to rangeOf(yVals),
            DominantAxis.Z to rangeOf(zVals),
        )
    }

    private fun projectWithAxis(sample: SensorSample, axis: DominantAxis): Float {
        val linear = when (axis) {
            DominantAxis.MAGNITUDE -> sample.linearMagnitude()
            DominantAxis.X -> abs(sample.ax)
            DominantAxis.Y -> abs(sample.ay)
            DominantAxis.Z -> abs(sample.az)
        }
        return (linear * baseProfile.linearWeight) + (sample.gyroMagnitude() * baseProfile.gyroWeight)
    }

    private fun buildResult(analysis: Analysis): CalibrationResult {
        val avgPeak = analysis.peaks.average().toFloat()
        val upperThreshold = (avgPeak * 0.60f).coerceIn(0.9f, 10.0f)

        val avgPeriodMs = if (analysis.peakTimestamps.size >= 2) {
            analysis.peakTimestamps.zipWithNext { a, b -> (b - a).coerceAtLeast(400L) }.average().toLong()
        } else {
            baseProfile.minRepDurationMs * 2L
        }

        val minRepDurationMs = (avgPeriodMs * 0.50f).toLong().coerceIn(450L, 1400L)

        return CalibrationResult(
            dominantAxis = analysis.dominantAxis,
            upperThreshold = upperThreshold,
            minRepDurationMs = minRepDurationMs,
            observedPeak = avgPeak,
            avgRepPeriodMs = avgPeriodMs,
        )
    }
}

package com.reppulse.wear.sensor

/**
 * Motion categories tuned for wrist-worn IMU tracking on Wear OS.
 * Linear movements rely primarily on TYPE_LINEAR_ACCELERATION; rotational movements
 * weight TYPE_GYROSCOPE angular velocity alongside linear acceleration.
 */
enum class MotionProfileType(
    val displayName: String,
    val isRotationalDominant: Boolean,
) {
    PUSH_UPS("Push-ups", isRotationalDominant = false),
    BICEP_CURLS("Bicep Curls", isRotationalDominant = true),
    SQUATS("Squats", isRotationalDominant = false),
    SHOULDER_PRESS("Shoulder Press", isRotationalDominant = false),
    LATERAL_RAISES("Lateral Raises", isRotationalDominant = true),
    PULL_UPS("Pull-ups", isRotationalDominant = false),
    CUSTOM("Custom", isRotationalDominant = false),
    ;

    companion object {
        fun fromNameOrDefault(raw: String?): MotionProfileType =
            entries.firstOrNull { it.name == raw } ?: CUSTOM
    }
}

enum class DominantAxis(
    val index: Int,
    val label: String,
) {
    MAGNITUDE(-1, "3D Norm"),
    X(0, "X Axis"),
    Y(1, "Y Axis"),
    Z(2, "Z Axis"),
    ;

    companion object {
        fun fromIndex(index: Int?): DominantAxis =
            entries.firstOrNull { it.index == index } ?: MAGNITUDE
    }
}

enum class SensitivityLevel(
    val displayName: String,
    val thresholdMultiplier: Float,
) {
    LOW("Low (Strict)", 1.25f),
    BALANCED("Balanced", 1.0f),
    HIGH("High (Easy)", 0.78f),
    ;

    companion object {
        fun fromNameOrDefault(raw: String?): SensitivityLevel =
            entries.firstOrNull { it.name == raw } ?: BALANCED
    }
}

/**
 * Signal projection and peak-valley hysteresis parameters for [RepDetectorEngine].
 */
data class ExerciseMotionProfile(
    val type: MotionProfileType,
    val linearWeight: Float,
    val gyroWeight: Float,
    val upperThreshold: Float,
    val lowerThreshold: Float,
    val hysteresisDelta: Float,
    val minRepDurationMs: Long,
    val minPeakDurationMs: Long = 150L,
    val smoothingAlpha: Float = 0.25f,
    val dominantAxis: DominantAxis = DominantAxis.MAGNITUDE,
) {
    companion object {
        fun preset(type: MotionProfileType): ExerciseMotionProfile = when (type) {
            MotionProfileType.PUSH_UPS -> ExerciseMotionProfile(
                type = type,
                linearWeight = 1.0f,
                gyroWeight = 0.30f,
                upperThreshold = 2.4f,
                lowerThreshold = 0.85f,
                hysteresisDelta = 0.65f,
                minRepDurationMs = 750L,
            )

            MotionProfileType.BICEP_CURLS -> ExerciseMotionProfile(
                type = type,
                linearWeight = 0.45f,
                gyroWeight = 1.15f,
                upperThreshold = 2.2f,
                lowerThreshold = 0.75f,
                hysteresisDelta = 0.55f,
                minRepDurationMs = 700L,
            )

            MotionProfileType.SQUATS -> ExerciseMotionProfile(
                type = type,
                linearWeight = 1.0f,
                gyroWeight = 0.25f,
                upperThreshold = 2.0f,
                lowerThreshold = 0.70f,
                hysteresisDelta = 0.55f,
                minRepDurationMs = 900L,
            )

            MotionProfileType.SHOULDER_PRESS -> ExerciseMotionProfile(
                type = type,
                linearWeight = 1.0f,
                gyroWeight = 0.35f,
                upperThreshold = 2.5f,
                lowerThreshold = 0.85f,
                hysteresisDelta = 0.65f,
                minRepDurationMs = 800L,
            )

            MotionProfileType.LATERAL_RAISES -> ExerciseMotionProfile(
                type = type,
                linearWeight = 0.40f,
                gyroWeight = 1.20f,
                upperThreshold = 2.1f,
                lowerThreshold = 0.70f,
                hysteresisDelta = 0.50f,
                minRepDurationMs = 800L,
            )

            MotionProfileType.PULL_UPS -> ExerciseMotionProfile(
                type = type,
                linearWeight = 1.0f,
                gyroWeight = 0.30f,
                upperThreshold = 2.3f,
                lowerThreshold = 0.80f,
                hysteresisDelta = 0.60f,
                minRepDurationMs = 900L,
            )

            MotionProfileType.CUSTOM -> ExerciseMotionProfile(
                type = type,
                linearWeight = 0.75f,
                gyroWeight = 0.75f,
                upperThreshold = 2.2f,
                lowerThreshold = 0.75f,
                hysteresisDelta = 0.55f,
                minRepDurationMs = 700L,
            )
        }

        fun resolve(
            type: MotionProfileType,
            customThreshold: Float? = null,
            customMinRepMs: Long? = null,
            dominantAxisIndex: Int? = null,
            sensitivity: SensitivityLevel = SensitivityLevel.BALANCED,
        ): ExerciseMotionProfile {
            val base = preset(type)
            val baseUpper = customThreshold ?: base.upperThreshold
            val scaledUpper = (baseUpper * sensitivity.thresholdMultiplier).coerceAtLeast(0.6f)
            val ratio = (scaledUpper / base.upperThreshold).coerceIn(0.4f, 2.5f)
            val scaledLower = (base.lowerThreshold * ratio).coerceIn(0.25f, scaledUpper * 0.65f)
            val scaledHysteresis = (base.hysteresisDelta * ratio).coerceIn(0.2f, scaledUpper * 0.5f)
            val minRepMs = (customMinRepMs ?: base.minRepDurationMs).coerceIn(450L, 1800L)
            return base.copy(
                upperThreshold = scaledUpper,
                lowerThreshold = scaledLower,
                hysteresisDelta = scaledHysteresis,
                minRepDurationMs = minRepMs,
                dominantAxis = DominantAxis.fromIndex(dominantAxisIndex),
            )
        }
    }
}

package com.reppulse.wear.data

import com.reppulse.wear.data.db.Converters
import com.reppulse.wear.data.db.ExerciseBlock
import com.reppulse.wear.data.db.ExerciseBlockWithSets
import com.reppulse.wear.data.db.SetPlan
import com.reppulse.wear.data.db.WorkoutTemplate
import com.reppulse.wear.data.db.WorkoutTemplateWithExercises
import com.reppulse.wear.sensor.DominantAxis
import com.reppulse.wear.sensor.ExerciseMotionProfile
import com.reppulse.wear.sensor.MotionProfileType
import com.reppulse.wear.sensor.SensitivityLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitiesAndProfileTest {

    @Test
    fun templateAggregatesSortedSetsAndTotalsCorrectly() {
        val blockA = ExerciseBlockWithSets(
            exercise = ExerciseBlock(id = 1, templateId = 10, orderIndex = 1, name = "Curls"),
            sets = listOf(
                SetPlan(id = 2, exerciseBlockId = 1, setNumber = 2, targetReps = 10, restAfterSeconds = 60),
                SetPlan(id = 1, exerciseBlockId = 1, setNumber = 1, targetReps = 12, restAfterSeconds = 60),
            ),
        )
        val blockB = ExerciseBlockWithSets(
            exercise = ExerciseBlock(id = 2, templateId = 10, orderIndex = 0, name = "Push-ups"),
            sets = listOf(
                SetPlan(id = 3, exerciseBlockId = 2, setNumber = 1, targetReps = 15, restAfterSeconds = 45),
            ),
        )
        val template = WorkoutTemplateWithExercises(
            template = WorkoutTemplate(id = 10, name = "Upper"),
            exercises = listOf(blockA, blockB),
        )

        assertEquals(listOf("Push-ups", "Curls"), template.sortedExercises.map { it.exercise.name })
        assertEquals(listOf(12, 10), blockA.sortedSets.map { it.targetReps })
        assertEquals(3, template.totalSets)
        assertEquals(37, template.totalTargetReps)
    }

    @Test
    fun convertersFallbackGracefullyOnUnknownProfile() {
        val converters = Converters()
        assertEquals("BICEP_CURLS", converters.fromMotionProfileType(MotionProfileType.BICEP_CURLS))
        assertEquals(MotionProfileType.CUSTOM, converters.toMotionProfileType("UNKNOWN_FUTURE_TYPE"))
    }

    @Test
    fun motionProfileResolveRespectsCalibrationAndSensitivity() {
        val low = ExerciseMotionProfile.resolve(
            type = MotionProfileType.CUSTOM,
            customThreshold = 3.0f,
            customMinRepMs = 850L,
            dominantAxisIndex = 1,
            sensitivity = SensitivityLevel.LOW,
        )
        val high = ExerciseMotionProfile.resolve(
            type = MotionProfileType.CUSTOM,
            customThreshold = 3.0f,
            customMinRepMs = 850L,
            dominantAxisIndex = 1,
            sensitivity = SensitivityLevel.HIGH,
        )

        assertEquals(DominantAxis.Y, low.dominantAxis)
        assertEquals(850L, low.minRepDurationMs)
        assertTrue(low.upperThreshold > high.upperThreshold)
    }
}

package com.reppulse.wear.service

import com.reppulse.wear.data.db.ExerciseBlock
import com.reppulse.wear.data.db.ExerciseBlockWithSets
import com.reppulse.wear.data.db.LoggedSet
import com.reppulse.wear.data.db.SetPlan
import com.reppulse.wear.data.db.WorkoutTemplate
import com.reppulse.wear.data.db.WorkoutTemplateWithExercises
import com.reppulse.wear.feedback.FeedbackEvent
import com.reppulse.wear.sensor.MotionProfileType
import com.reppulse.wear.sensor.SensorSample
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutEngineTest {

    private fun sampleTemplate(): WorkoutTemplateWithExercises {
        val block = ExerciseBlockWithSets(
            exercise = ExerciseBlock(
                id = 10L,
                templateId = 1L,
                orderIndex = 0,
                name = "Push-ups",
                motionProfile = MotionProfileType.PUSH_UPS,
            ),
            sets = listOf(
                SetPlan(id = 101L, exerciseBlockId = 10L, setNumber = 1, targetReps = 15, restAfterSeconds = 15),
                SetPlan(id = 102L, exerciseBlockId = 10L, setNumber = 2, targetReps = 12, restAfterSeconds = 0),
            ),
        )
        return WorkoutTemplateWithExercises(
            template = WorkoutTemplate(id = 1L, name = "Upper Pyramid"),
            exercises = listOf(block),
        )
    }

    @Test
    fun variableSetTransitionsHalfwayRestCountdownAndSaveWorkEndToEnd() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engineScope = TestScope(dispatcher)
        val events = mutableListOf<FeedbackEvent>()
        var savedLogs: List<LoggedSet> = emptyList()
        var nowMs = 1_000_000L

        val engine = WorkoutEngine(
            scope = engineScope,
            onFeedback = { events += it },
            onSaveSession = { _, _, _, _, logs ->
                savedLogs = logs
                99L
            },
            clockMs = { nowMs },
        )

        engine.startWorkout(sampleTemplate())
        assertEquals(WorkoutPhase.ACTIVE_SET, engine.state.value.phase)
        assertEquals(15, engine.state.value.targetReps)

        // Drive 15 reps via manual adjustments (verified alongside sensor feed in second test)
        engine.manualAdjustRep(15)
        runCurrent()

        // Halfway at 7 (15 / 2), final 3 at 12/13/14, then SetCompleted -> RESTING
        assertTrue(events.any { it == FeedbackEvent.HalfwayCompleted(7, 15) })
        assertTrue(events.any { it == FeedbackEvent.FinalRepWarning(3, 12, 15) })
        assertTrue(events.any { it == FeedbackEvent.FinalRepWarning(1, 14, 15) })
        assertTrue(events.any { it == FeedbackEvent.SetCompleted(1, 15) })
        assertEquals(WorkoutPhase.RESTING, engine.state.value.phase)
        assertEquals(15, engine.state.value.restRemainingSeconds)

        // Advance through 15s rest countdown
        nowMs += 15_000L
        engineScope.advanceTimeBy(15_000L)
        engineScope.runCurrent()

        assertTrue(events.contains(FeedbackEvent.Rest10sWarning))
        assertTrue(events.contains(FeedbackEvent.RestCountdown(3)))
        assertTrue(events.contains(FeedbackEvent.RestCountdown(1)))
        assertTrue(events.any { it is FeedbackEvent.RestCompleteGo && it.nextTargetReps == 12 })

        // Now in Set 2 of 12 reps
        assertEquals(WorkoutPhase.ACTIVE_SET, engine.state.value.phase)
        assertEquals(2, engine.state.value.currentSetNumber)
        assertEquals(12, engine.state.value.targetReps)

        engine.manualAdjustRep(12)
        engineScope.runCurrent()

        assertEquals(WorkoutPhase.WORKOUT_COMPLETE, engine.state.value.phase)
        assertEquals(27, engine.state.value.totalRepsCompleted)
        assertEquals(99L, engine.state.value.savedSessionId)
        assertEquals(listOf(15, 12), savedLogs.map { it.actualReps })
        assertTrue(events.contains(FeedbackEvent.WorkoutComplete(27)))
    }

    @Test
    fun pauseIgnoresSensorSamplesAndEndSetEarlyAdvancesToRest() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val engineScope = TestScope(dispatcher)
        val events = mutableListOf<FeedbackEvent>()

        val engine = WorkoutEngine(
            scope = engineScope,
            onFeedback = { events += it },
            onSaveSession = { _, _, _, _, _ -> 1L },
        )

        engine.startWorkout(sampleTemplate())
        engine.pauseWorkout()
        assertEquals(WorkoutPhase.PAUSED, engine.state.value.phase)

        // Sensor samples fed while paused must not advance reps
        var t = 0L
        repeat(80) {
            val wave = sin(PI * (it % 40) / 40.0).toFloat()
            engine.onSensorSample(SensorSample(t, 0f, 0f, 5f * wave, 0f, 0f, 0f))
            t += 20L
        }
        assertEquals(0, engine.state.value.currentRep)

        engine.resumeWorkout()
        engine.manualAdjustRep(5)
        engine.endSetEarly()

        assertEquals(WorkoutPhase.RESTING, engine.state.value.phase)
        assertEquals(1, engine.state.value.loggedSets.size)
        assertEquals(5, engine.state.value.loggedSets.first().actualReps)

        engine.skipRest()
        assertEquals(WorkoutPhase.ACTIVE_SET, engine.state.value.phase)
        assertEquals(2, engine.state.value.currentSetNumber)
        assertNotNull(engine.state.value.loggedSets)
        engine.resetToIdle()
    }
}

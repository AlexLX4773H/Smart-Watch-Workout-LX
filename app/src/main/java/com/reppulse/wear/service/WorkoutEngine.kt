package com.reppulse.wear.service

import com.reppulse.wear.data.db.LoggedSet
import com.reppulse.wear.data.db.WorkoutTemplateWithExercises
import com.reppulse.wear.feedback.FeedbackEvent
import com.reppulse.wear.sensor.ExerciseMotionProfile
import com.reppulse.wear.sensor.MotionProfileType
import com.reppulse.wear.sensor.RepDetectionUpdate
import com.reppulse.wear.sensor.RepDetectorEngine
import com.reppulse.wear.sensor.SensorSample
import com.reppulse.wear.sensor.SensitivityLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class WorkoutPhase {
    IDLE,
    ACTIVE_SET,
    PAUSED,
    RESTING,
    WAITING_TO_START_SET,
    WORKOUT_COMPLETE,
}

data class WorkoutStep(
    val exerciseBlockId: Long,
    val exerciseName: String,
    val motionProfile: MotionProfileType,
    val customThreshold: Float?,
    val customMinRepMs: Long?,
    val dominantAxis: Int?,
    val setNumber: Int,
    val totalSetsInExercise: Int,
    val targetReps: Int,
    val restAfterSeconds: Int,
)

data class WorkoutState(
    val phase: WorkoutPhase = WorkoutPhase.IDLE,
    val templateId: Long? = null,
    val templateName: String = "",
    val currentExerciseName: String = "",
    val currentSetNumber: Int = 0,
    val totalSetsInExercise: Int = 0,
    val overallStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val currentRep: Int = 0,
    val targetReps: Int = 0,
    val restRemainingSeconds: Int = 0,
    val restTotalSeconds: Int = 0,
    val nextSetPreview: String? = null,
    val elapsedWorkoutSeconds: Long = 0L,
    val totalRepsCompleted: Int = 0,
    val loggedSets: List<LoggedSet> = emptyList(),
    val savedSessionId: Long? = null,
    val isMotionActive: Boolean = false,
) {
    val isSessionOngoing: Boolean
        get() = phase == WorkoutPhase.ACTIVE_SET ||
            phase == WorkoutPhase.PAUSED ||
            phase == WorkoutPhase.RESTING ||
            phase == WorkoutPhase.WAITING_TO_START_SET
}

/**
 * Pure coroutine workout state machine coordinating active sets, variable rep targets,
 * rest timers, feedback cues, and post-workout persistence.
 */
class WorkoutEngine(
    private val scope: CoroutineScope,
    private val onFeedback: (FeedbackEvent) -> Unit,
    private val onSaveSession: suspend (
        templateId: Long?,
        templateName: String,
        startedAt: Long,
        endedAt: Long,
        loggedSets: List<LoggedSet>,
    ) -> Long,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val _state = MutableStateFlow(WorkoutState())
    val state: StateFlow<WorkoutState> = _state.asStateFlow()

    // Separate stream for optional debug overlay so 50 Hz sensor ticks do not recompose the main workout UI
    private val _debugTelemetry = MutableStateFlow<RepDetectionUpdate?>(null)
    val debugTelemetry: StateFlow<RepDetectionUpdate?> = _debugTelemetry.asStateFlow()

    private var steps: List<WorkoutStep> = emptyList()
    private var currentSensitivity: SensitivityLevel = SensitivityLevel.BALANCED
    private var autoAdvanceAfterRest: Boolean = true
    @Volatile
    private var debugOverlayEnabled: Boolean = false
    private var lastDebugEmitMs: Long = 0L

    private var detector = RepDetectorEngine(ExerciseMotionProfile.preset(MotionProfileType.CUSTOM))
    private var workoutStartedAtMs: Long = 0L
    private var currentSetStartedAtMs: Long = 0L
    private val completedLogs = mutableListOf<LoggedSet>()

    private var clockJob: Job? = null
    private var restJob: Job? = null

    fun updateRuntimePreferences(
        sensitivity: SensitivityLevel,
        autoAdvance: Boolean,
        sensorDebugOverlay: Boolean = debugOverlayEnabled,
    ) {
        val sensitivityChanged = currentSensitivity != sensitivity
        currentSensitivity = sensitivity
        autoAdvanceAfterRest = autoAdvance
        debugOverlayEnabled = sensorDebugOverlay
        if (!sensorDebugOverlay && _debugTelemetry.value != null) {
            _debugTelemetry.value = null
        }
        if (sensitivityChanged && _state.value.isSessionOngoing) {
            val step = steps.getOrNull(_state.value.overallStepIndex)
            if (step != null) {
                detector.updateProfile(resolveProfile(step))
            }
        }
    }

    fun startWorkout(template: WorkoutTemplateWithExercises) {
        val flattened = buildSteps(template)
        if (flattened.isEmpty()) return

        stopTimers()
        steps = flattened
        completedLogs.clear()
        workoutStartedAtMs = clockMs()
        currentSetStartedAtMs = workoutStartedAtMs
        lastDebugEmitMs = 0L

        val first = steps[0]
        detector = RepDetectorEngine(resolveProfile(first))
        _debugTelemetry.value = null

        _state.value = WorkoutState(
            phase = WorkoutPhase.ACTIVE_SET,
            templateId = template.template.id,
            templateName = template.template.name,
            currentExerciseName = first.exerciseName,
            currentSetNumber = first.setNumber,
            totalSetsInExercise = first.totalSetsInExercise,
            overallStepIndex = 0,
            totalSteps = steps.size,
            currentRep = 0,
            targetReps = first.targetReps,
            restRemainingSeconds = 0,
            restTotalSeconds = 0,
            nextSetPreview = formatPreview(steps.getOrNull(1)),
            elapsedWorkoutSeconds = 0L,
            totalRepsCompleted = 0,
            loggedSets = emptyList(),
            savedSessionId = null,
            isMotionActive = false,
        )

        startWorkoutClock()
    }

    fun onSensorSample(sample: SensorSample) {
        val current = _state.value
        if (current.phase != WorkoutPhase.ACTIVE_SET) return

        val update = detector.process(sample)
        val active = update.signal > update.lowerThreshold

        if (debugOverlayEnabled) {
            val shouldEmitDebug = update.repJustCounted ||
                update.rejectedReason != null ||
                (sample.timestampMs - lastDebugEmitMs) >= 100L
            if (shouldEmitDebug) {
                lastDebugEmitMs = sample.timestampMs
                _debugTelemetry.value = update
            }
        }

        if (active != current.isMotionActive) {
            _state.update { it.copy(isMotionActive = active) }
        }

        if (update.repJustCounted) {
            incrementRep()
        }
    }

    fun manualAdjustRep(delta: Int) {
        val current = _state.value
        if (current.phase != WorkoutPhase.ACTIVE_SET && current.phase != WorkoutPhase.PAUSED) return
        if (delta > 0) {
            repeat(delta) {
                if (_state.value.phase == WorkoutPhase.ACTIVE_SET || _state.value.phase == WorkoutPhase.PAUSED) {
                    incrementRep()
                }
            }
        } else if (delta < 0) {
            val nextRep = (current.currentRep + delta).coerceAtLeast(0)
            _state.update {
                it.copy(
                    currentRep = nextRep,
                    totalRepsCompleted = completedLogs.sumOf { log -> log.actualReps } + nextRep,
                )
            }
        }
    }

    fun pauseWorkout() {
        val current = _state.value
        if (current.phase == WorkoutPhase.ACTIVE_SET) {
            _state.update { it.copy(phase = WorkoutPhase.PAUSED, isMotionActive = false) }
        }
    }

    fun resumeWorkout() {
        val current = _state.value
        if (current.phase == WorkoutPhase.PAUSED) {
            _state.update { it.copy(phase = WorkoutPhase.ACTIVE_SET) }
        }
    }

    fun endSetEarly() {
        val current = _state.value
        if (current.phase != WorkoutPhase.ACTIVE_SET && current.phase != WorkoutPhase.PAUSED) return
        completeCurrentSet()
    }

    fun adjustRestSeconds(deltaSeconds: Int) {
        val current = _state.value
        if (current.phase != WorkoutPhase.RESTING) return
        val updated = (current.restRemainingSeconds + deltaSeconds).coerceAtLeast(0)
        if (updated == 0) {
            skipRest()
        } else {
            _state.update {
                it.copy(
                    restRemainingSeconds = updated,
                    restTotalSeconds = maxOf(it.restTotalSeconds, updated),
                )
            }
        }
    }

    fun skipRest() {
        val current = _state.value
        if (current.phase != WorkoutPhase.RESTING) return
        restJob?.cancel()
        restJob = null
        advanceToNextStep(autoStartOverride = true)
    }

    fun beginNextSet() {
        val current = _state.value
        if (current.phase != WorkoutPhase.WAITING_TO_START_SET) return
        currentSetStartedAtMs = clockMs()
        _state.update { it.copy(phase = WorkoutPhase.ACTIVE_SET) }
    }

    fun finishWorkoutNow() {
        val current = _state.value
        if (!current.isSessionOngoing) return
        val step = steps.getOrNull(current.overallStepIndex)
        if (step != null && current.currentRep > 0 &&
            (current.phase == WorkoutPhase.ACTIVE_SET || current.phase == WorkoutPhase.PAUSED)
        ) {
            val durSec = ((clockMs() - currentSetStartedAtMs) / 1000L).toInt().coerceAtLeast(1)
            completedLogs += LoggedSet(
                sessionId = 0L,
                exerciseName = step.exerciseName,
                setNumber = step.setNumber,
                targetReps = step.targetReps,
                actualReps = current.currentRep,
                durationSeconds = durSec,
            )
        }
        finalizeWorkout()
    }

    fun resetToIdle() {
        stopTimers()
        steps = emptyList()
        completedLogs.clear()
        detector.reset()
        _debugTelemetry.value = null
        _state.value = WorkoutState()
    }

    private fun incrementRep() {
        val current = _state.value
        val nextRep = current.currentRep + 1
        val target = current.targetReps
        val totalReps = completedLogs.sumOf { it.actualReps } + nextRep

        _state.update {
            it.copy(
                currentRep = nextRep,
                totalRepsCompleted = totalReps,
            )
        }

        if (nextRep >= target) {
            completeCurrentSet()
            return
        }

        val remaining = target - nextRep
        when {
            target >= 6 && nextRep == target / 2 -> {
                onFeedback(FeedbackEvent.HalfwayCompleted(nextRep, target))
            }

            remaining in 1..3 -> {
                onFeedback(FeedbackEvent.FinalRepWarning(remaining, nextRep, target))
            }

            else -> {
                onFeedback(FeedbackEvent.RepCounted(nextRep, target))
            }
        }
    }

    private fun completeCurrentSet() {
        val current = _state.value
        val step = steps.getOrNull(current.overallStepIndex) ?: return
        val durationSec = ((clockMs() - currentSetStartedAtMs) / 1000L).toInt().coerceAtLeast(1)

        completedLogs += LoggedSet(
            sessionId = 0L,
            exerciseName = step.exerciseName,
            setNumber = step.setNumber,
            targetReps = step.targetReps,
            actualReps = current.currentRep,
            durationSeconds = durationSec,
        )

        val nextStepIndex = current.overallStepIndex + 1
        if (nextStepIndex >= steps.size) {
            finalizeWorkout()
            return
        }

        val restSec = step.restAfterSeconds
        onFeedback(FeedbackEvent.SetCompleted(step.setNumber, restSec))

        if (restSec <= 0) {
            advanceToNextStep(autoStartOverride = autoAdvanceAfterRest)
            return
        }

        val nextStep = steps[nextStepIndex]
        _debugTelemetry.value = null
        _state.update {
            it.copy(
                phase = WorkoutPhase.RESTING,
                restRemainingSeconds = restSec,
                restTotalSeconds = restSec,
                nextSetPreview = formatPreview(nextStep),
                loggedSets = completedLogs.toList(),
                totalRepsCompleted = completedLogs.sumOf { log -> log.actualReps },
                isMotionActive = false,
            )
        }
        startRestCountdown()
    }

    private fun startRestCountdown() {
        restJob?.cancel()
        restJob = scope.launch {
            while (_state.value.phase == WorkoutPhase.RESTING) {
                delay(1000L)
                val cur = _state.value
                if (cur.phase != WorkoutPhase.RESTING) break
                val nextRemaining = (cur.restRemainingSeconds - 1).coerceAtLeast(0)
                _state.update { it.copy(restRemainingSeconds = nextRemaining) }

                when (nextRemaining) {
                    10 -> onFeedback(FeedbackEvent.Rest10sWarning)
                    in 1..3 -> onFeedback(FeedbackEvent.RestCountdown(nextRemaining))
                    0 -> {
                        advanceToNextStep(autoStartOverride = autoAdvanceAfterRest)
                        break
                    }
                }
            }
        }
    }

    private fun advanceToNextStep(autoStartOverride: Boolean) {
        val nextIndex = _state.value.overallStepIndex + 1
        val nextStep = steps.getOrNull(nextIndex)
        if (nextStep == null) {
            finalizeWorkout()
            return
        }

        detector = RepDetectorEngine(resolveProfile(nextStep))
        currentSetStartedAtMs = clockMs()
        lastDebugEmitMs = 0L
        _debugTelemetry.value = null
        val nextPhase = if (autoStartOverride) {
            WorkoutPhase.ACTIVE_SET
        } else {
            WorkoutPhase.WAITING_TO_START_SET
        }

        onFeedback(
            FeedbackEvent.RestCompleteGo(
                nextSetNumber = nextStep.setNumber,
                nextTargetReps = nextStep.targetReps,
                exerciseName = nextStep.exerciseName,
            )
        )

        _state.update {
            it.copy(
                phase = nextPhase,
                currentExerciseName = nextStep.exerciseName,
                currentSetNumber = nextStep.setNumber,
                totalSetsInExercise = nextStep.totalSetsInExercise,
                overallStepIndex = nextIndex,
                currentRep = 0,
                targetReps = nextStep.targetReps,
                restRemainingSeconds = 0,
                restTotalSeconds = 0,
                nextSetPreview = formatPreview(steps.getOrNull(nextIndex + 1)),
                loggedSets = completedLogs.toList(),
                totalRepsCompleted = completedLogs.sumOf { log -> log.actualReps },
                isMotionActive = false,
            )
        }
    }

    private fun finalizeWorkout() {
        stopTimers()
        val endedAt = clockMs()
        val totalReps = completedLogs.sumOf { it.actualReps }
        val templateId = _state.value.templateId
        val templateName = _state.value.templateName
        val snapshot = completedLogs.toList()

        onFeedback(FeedbackEvent.WorkoutComplete(totalReps))
        _debugTelemetry.value = null

        _state.update {
            it.copy(
                phase = WorkoutPhase.WORKOUT_COMPLETE,
                loggedSets = snapshot,
                totalRepsCompleted = totalReps,
                isMotionActive = false,
            )
        }

        scope.launch {
            val sessionId = onSaveSession(
                templateId,
                templateName,
                workoutStartedAtMs,
                endedAt,
                snapshot,
            )
            _state.update { it.copy(savedSessionId = sessionId) }
        }
    }

    private fun startWorkoutClock() {
        clockJob?.cancel()
        clockJob = scope.launch {
            while (_state.value.isSessionOngoing) {
                delay(1000L)
                val current = _state.value
                if (current.isSessionOngoing) {
                    val elapsed = ((clockMs() - workoutStartedAtMs) / 1000L).coerceAtLeast(0L)
                    _state.update { it.copy(elapsedWorkoutSeconds = elapsed) }
                }
            }
        }
    }

    private fun stopTimers() {
        clockJob?.cancel()
        clockJob = null
        restJob?.cancel()
        restJob = null
    }

    private fun resolveProfile(step: WorkoutStep): ExerciseMotionProfile =
        ExerciseMotionProfile.resolve(
            type = step.motionProfile,
            customThreshold = step.customThreshold,
            customMinRepMs = step.customMinRepMs,
            dominantAxisIndex = step.dominantAxis,
            sensitivity = currentSensitivity,
        )

    private fun buildSteps(template: WorkoutTemplateWithExercises): List<WorkoutStep> =
        template.sortedExercises.flatMap { blockWithSets ->
            val sets = blockWithSets.sortedSets
            val block = blockWithSets.exercise
            sets.map { setPlan ->
                WorkoutStep(
                    exerciseBlockId = block.id,
                    exerciseName = block.name,
                    motionProfile = block.motionProfile,
                    customThreshold = block.customThreshold,
                    customMinRepMs = block.customMinRepMs,
                    dominantAxis = block.dominantAxis,
                    setNumber = setPlan.setNumber,
                    totalSetsInExercise = sets.size,
                    targetReps = setPlan.targetReps,
                    restAfterSeconds = setPlan.restAfterSeconds,
                )
            }
        }

    private fun formatPreview(step: WorkoutStep?): String? =
        step?.let { "${it.exerciseName} • Set ${it.setNumber} • ${it.targetReps} reps" }
}

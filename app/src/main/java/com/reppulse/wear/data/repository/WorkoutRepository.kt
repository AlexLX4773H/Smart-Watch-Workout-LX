package com.reppulse.wear.data.repository

import com.reppulse.wear.data.db.ExerciseBlock
import com.reppulse.wear.data.db.LoggedSet
import com.reppulse.wear.data.db.SetPlan
import com.reppulse.wear.data.db.WorkoutDao
import com.reppulse.wear.data.db.WorkoutSession
import com.reppulse.wear.data.db.WorkoutSessionWithLogs
import com.reppulse.wear.data.db.WorkoutTemplate
import com.reppulse.wear.data.db.WorkoutTemplateWithExercises
import com.reppulse.wear.sensor.MotionProfileType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class WorkoutRepository(
    private val dao: WorkoutDao,
) {
    private val seedMutex = Mutex()
    @Volatile
    private var seededChecked = false

    fun observeTemplates(): Flow<List<WorkoutTemplateWithExercises>> =
        dao.observeTemplatesWithExercises()

    fun observeTemplate(templateId: Long): Flow<WorkoutTemplateWithExercises?> =
        dao.observeTemplateWithExercises(templateId)

    fun observeRecentSessions(limit: Int = 15): Flow<List<WorkoutSessionWithLogs>> =
        dao.observeRecentSessions(limit)

    fun observeAllSessions(): Flow<List<WorkoutSessionWithLogs>> =
        dao.observeAllSessions()

    suspend fun getTemplate(templateId: Long): WorkoutTemplateWithExercises? =
        dao.getTemplateWithExercises(templateId)

    suspend fun getExerciseBlock(exerciseBlockId: Long): ExerciseBlock? =
        dao.getExerciseBlock(exerciseBlockId)

    suspend fun getSession(sessionId: Long): WorkoutSessionWithLogs? =
        dao.getSessionWithLogs(sessionId)

    suspend fun deleteSession(sessionId: Long) {
        dao.deleteSessionById(sessionId)
    }

    suspend fun clearHistory() {
        dao.clearAllSessions()
    }

    suspend fun ensureSeeded() {
        if (seededChecked) return
        seedMutex.withLock {
            if (seededChecked) return
            withContext(Dispatchers.IO) {
                if (dao.getTemplateCount() == 0) {
                    val baseTime = System.currentTimeMillis()
                    val payload = DefaultRoutines.presets.mapIndexed { rIndex, routine ->
                        val template = DefaultRoutines.toTemplate(
                            routine = routine,
                            createdAt = baseTime - (rIndex * 1000L),
                        )
                        val exercises = routine.exercises.mapIndexed { eIndex, exercise ->
                            val block = DefaultRoutines.toExerciseBlock(0L, eIndex, exercise)
                            val sets = DefaultRoutines.toSetPlans(0L, exercise.sets)
                            block to sets
                        }
                        template to exercises
                    }
                    dao.insertSeededRoutines(payload)
                }
            }
            seededChecked = true
        }
    }

    suspend fun createEmptyRoutine(name: String): Long {
        val cleanName = name.trim().ifBlank { "Custom Workout" }
        val templateId = dao.insertTemplate(WorkoutTemplate(name = cleanName))
        addExerciseToRoutine(
            templateId = templateId,
            profile = MotionProfileType.PUSH_UPS,
            customName = MotionProfileType.PUSH_UPS.displayName,
        )
        return templateId
    }

    suspend fun renameRoutine(template: WorkoutTemplate, newName: String) {
        val cleanName = newName.trim()
        if (cleanName.isNotEmpty()) {
            dao.updateTemplate(template.copy(name = cleanName))
        }
    }

    suspend fun deleteRoutine(templateId: Long) {
        dao.deleteTemplateById(templateId)
    }

    suspend fun markRoutineUsed(templateId: Long) {
        dao.touchTemplateLastUsed(templateId, System.currentTimeMillis())
    }

    suspend fun addExerciseToRoutine(
        templateId: Long,
        profile: MotionProfileType,
        customName: String = profile.displayName,
    ): Long {
        val nextOrder = dao.getMaxExerciseOrderIndex(templateId) + 1
        val blockId = dao.insertExerciseBlock(
            ExerciseBlock(
                templateId = templateId,
                orderIndex = nextOrder,
                name = customName.ifBlank { profile.displayName },
                motionProfile = profile,
            )
        )
        dao.insertSetPlans(RepSchemePreset.STRAIGHT_3X10.buildSetPlans(blockId))
        return blockId
    }

    suspend fun deleteExercise(exerciseBlockId: Long) {
        dao.deleteExerciseBlockById(exerciseBlockId)
    }

    suspend fun renameExercise(block: ExerciseBlock, newName: String) {
        val cleanName = newName.trim()
        if (cleanName.isNotEmpty()) {
            dao.updateExerciseBlock(block.copy(name = cleanName))
        }
    }

    suspend fun addSetToExercise(exerciseBlockId: Long) {
        val existing = dao.getSetPlansForExercise(exerciseBlockId)
        val last = existing.lastOrNull()
        val nextSet = SetPlan(
            exerciseBlockId = exerciseBlockId,
            setNumber = (last?.setNumber ?: 0) + 1,
            targetReps = last?.targetReps ?: 10,
            restAfterSeconds = last?.restAfterSeconds ?: 60,
        )
        dao.insertSetPlan(nextSet)
    }

    suspend fun updateSetPlan(setPlan: SetPlan) {
        dao.updateSetPlan(
            setPlan.copy(
                targetReps = setPlan.targetReps.coerceIn(1, 99),
                restAfterSeconds = setPlan.restAfterSeconds.coerceIn(0, 300),
            )
        )
    }

    suspend fun deleteSetFromExercise(exerciseBlockId: Long, setPlanId: Long) {
        val remaining = dao.getSetPlansForExercise(exerciseBlockId)
            .filterNot { it.id == setPlanId }
        dao.replaceSetPlansForExercise(exerciseBlockId, remaining)
    }

    suspend fun applySchemePreset(exerciseBlockId: Long, preset: RepSchemePreset) {
        dao.replaceSetPlansForExercise(
            exerciseBlockId = exerciseBlockId,
            newSets = preset.buildSetPlans(exerciseBlockId),
        )
    }

    suspend fun saveExerciseCalibration(
        exerciseBlockId: Long,
        threshold: Float,
        minRepMs: Long,
        dominantAxis: Int,
    ) {
        dao.updateExerciseCalibration(
            exerciseBlockId = exerciseBlockId,
            threshold = threshold,
            minRepMs = minRepMs,
            dominantAxis = dominantAxis,
        )
    }

    suspend fun resetExerciseCalibration(exerciseBlockId: Long) {
        dao.updateExerciseCalibration(
            exerciseBlockId = exerciseBlockId,
            threshold = null,
            minRepMs = null,
            dominantAxis = null,
        )
    }

    suspend fun saveCompletedWorkout(
        templateId: Long?,
        templateName: String,
        startedAt: Long,
        endedAt: Long,
        loggedSets: List<LoggedSet>,
    ): Long {
        val totalReps = loggedSets.sumOf { it.actualReps }
        val sessionId = dao.saveCompletedSession(
            session = WorkoutSession(
                templateName = templateName,
                startedAt = startedAt,
                endedAt = endedAt,
                totalRepsCompleted = totalReps,
            ),
            loggedSets = loggedSets,
        )
        if (templateId != null) {
            dao.touchTemplateLastUsed(templateId, endedAt)
        }
        return sessionId
    }
}

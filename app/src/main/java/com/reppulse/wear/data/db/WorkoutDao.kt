package com.reppulse.wear.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutDao {

    @Transaction
    @Query("SELECT * FROM workout_templates ORDER BY COALESCE(lastUsedAt, createdAt) DESC, id ASC")
    fun observeTemplatesWithExercises(): Flow<List<WorkoutTemplateWithExercises>>

    @Transaction
    @Query("SELECT * FROM workout_templates WHERE id = :templateId")
    fun observeTemplateWithExercises(templateId: Long): Flow<WorkoutTemplateWithExercises?>

    @Transaction
    @Query("SELECT * FROM workout_templates WHERE id = :templateId")
    suspend fun getTemplateWithExercises(templateId: Long): WorkoutTemplateWithExercises?

    @Query("SELECT COUNT(*) FROM workout_templates")
    suspend fun getTemplateCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: WorkoutTemplate): Long

    @Update
    suspend fun updateTemplate(template: WorkoutTemplate)

    @Query("UPDATE workout_templates SET lastUsedAt = :timestamp WHERE id = :templateId")
    suspend fun touchTemplateLastUsed(templateId: Long, timestamp: Long)

    @Query("DELETE FROM workout_templates WHERE id = :templateId")
    suspend fun deleteTemplateById(templateId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExerciseBlock(block: ExerciseBlock): Long

    @Update
    suspend fun updateExerciseBlock(block: ExerciseBlock)

    @Query("SELECT * FROM exercise_blocks WHERE id = :exerciseBlockId")
    suspend fun getExerciseBlock(exerciseBlockId: Long): ExerciseBlock?

    @Query("SELECT COALESCE(MAX(orderIndex), -1) FROM exercise_blocks WHERE templateId = :templateId")
    suspend fun getMaxExerciseOrderIndex(templateId: Long): Int

    @Query(
        "UPDATE exercise_blocks " +
            "SET customThreshold = :threshold, customMinRepMs = :minRepMs, dominantAxis = :dominantAxis " +
            "WHERE id = :exerciseBlockId"
    )
    suspend fun updateExerciseCalibration(
        exerciseBlockId: Long,
        threshold: Float?,
        minRepMs: Long?,
        dominantAxis: Int?,
    )

    @Query("DELETE FROM exercise_blocks WHERE id = :exerciseBlockId")
    suspend fun deleteExerciseBlockById(exerciseBlockId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetPlan(setPlan: SetPlan): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetPlans(setPlans: List<SetPlan>)

    @Update
    suspend fun updateSetPlan(setPlan: SetPlan)

    @Query("DELETE FROM set_plans WHERE id = :setPlanId")
    suspend fun deleteSetPlanById(setPlanId: Long)

    @Query("DELETE FROM set_plans WHERE exerciseBlockId = :exerciseBlockId")
    suspend fun deleteSetPlansForExercise(exerciseBlockId: Long)

    @Query("SELECT * FROM set_plans WHERE exerciseBlockId = :exerciseBlockId ORDER BY setNumber ASC")
    suspend fun getSetPlansForExercise(exerciseBlockId: Long): List<SetPlan>

    @Transaction
    suspend fun replaceSetPlansForExercise(exerciseBlockId: Long, newSets: List<SetPlan>) {
        deleteSetPlansForExercise(exerciseBlockId)
        val normalized = newSets.mapIndexed { index, setPlan ->
            setPlan.copy(
                id = 0L,
                exerciseBlockId = exerciseBlockId,
                setNumber = index + 1,
            )
        }
        if (normalized.isNotEmpty()) {
            insertSetPlans(normalized)
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: WorkoutSession): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLoggedSets(loggedSets: List<LoggedSet>)

    @Transaction
    suspend fun insertSeededRoutines(
        routines: List<Pair<WorkoutTemplate, List<Pair<ExerciseBlock, List<SetPlan>>>>>,
    ) {
        if (getTemplateCount() > 0) return
        routines.forEach { (template, exercises) ->
            val templateId = insertTemplate(template)
            exercises.forEach { (block, sets) ->
                val blockId = insertExerciseBlock(block.copy(templateId = templateId))
                insertSetPlans(sets.map { it.copy(exerciseBlockId = blockId) })
            }
        }
    }

    @Transaction
    suspend fun saveCompletedSession(
        session: WorkoutSession,
        loggedSets: List<LoggedSet>,
    ): Long {
        val sessionId = insertSession(session)
        if (loggedSets.isNotEmpty()) {
            insertLoggedSets(loggedSets.map { it.copy(id = 0L, sessionId = sessionId) })
        }
        return sessionId
    }

    @Transaction
    @Query("SELECT * FROM workout_sessions ORDER BY endedAt DESC LIMIT :limit")
    fun observeRecentSessions(limit: Int = 15): Flow<List<WorkoutSessionWithLogs>>

    @Transaction
    @Query("SELECT * FROM workout_sessions ORDER BY endedAt DESC")
    fun observeAllSessions(): Flow<List<WorkoutSessionWithLogs>>

    @Transaction
    @Query("SELECT * FROM workout_sessions WHERE id = :sessionId")
    suspend fun getSessionWithLogs(sessionId: Long): WorkoutSessionWithLogs?

    @Query("DELETE FROM workout_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Query("DELETE FROM workout_sessions")
    suspend fun clearAllSessions()
}

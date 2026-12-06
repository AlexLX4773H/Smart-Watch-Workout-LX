package com.reppulse.wear.data

import com.reppulse.wear.data.db.ExerciseBlock
import com.reppulse.wear.data.db.ExerciseBlockWithSets
import com.reppulse.wear.data.db.LoggedSet
import com.reppulse.wear.data.db.SetPlan
import com.reppulse.wear.data.db.WorkoutDao
import com.reppulse.wear.data.db.WorkoutSession
import com.reppulse.wear.data.db.WorkoutSessionWithLogs
import com.reppulse.wear.data.db.WorkoutTemplate
import com.reppulse.wear.data.db.WorkoutTemplateWithExercises
import com.reppulse.wear.data.repository.RepSchemePreset
import com.reppulse.wear.data.repository.WorkoutRepository
import com.reppulse.wear.sensor.MotionProfileType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutRepositoryTest {

    @Test
    fun ensureSeededIsIdempotentAndSupportsRenameSchemeCalibrationAndHistory() = runTest {
        val dao = FakeWorkoutDao()
        val repo = WorkoutRepository(dao)

        repo.ensureSeeded()
        val initialTemplates = repo.observeTemplates().first()
        assertEquals(3, initialTemplates.size)

        // Calling ensureSeeded again must not duplicate starter routines
        repo.ensureSeeded()
        assertEquals(3, repo.observeTemplates().first().size)

        // Create & rename routine and exercise
        val newId = repo.createEmptyRoutine("   ")
        val created = repo.getTemplate(newId)!!
        assertEquals("Custom Workout", created.template.name)

        repo.renameRoutine(created.template, "  Arm Blaster  ")
        val block = created.sortedExercises.first().exercise
        repo.renameExercise(block, "  Hammer Curls  ")

        val renamed = repo.getTemplate(newId)!!
        assertEquals("Arm Blaster", renamed.template.name)
        assertEquals("Hammer Curls", renamed.sortedExercises.first().exercise.name)

        // Apply pyramid scheme, delete set 2, verify renumbering 1..3
        repo.applySchemePreset(block.id, RepSchemePreset.PYRAMID_15_12_10_8)
        val afterPreset = repo.getTemplate(newId)!!.sortedExercises.first().sortedSets
        assertEquals(listOf(15, 12, 10, 8), afterPreset.map { it.targetReps })

        repo.deleteSetFromExercise(block.id, afterPreset[1].id)
        val afterDelete = repo.getTemplate(newId)!!.sortedExercises.first().sortedSets
        assertEquals(listOf(1, 2, 3), afterDelete.map { it.setNumber })
        assertEquals(listOf(15, 10, 8), afterDelete.map { it.targetReps })

        // Save & reset calibration
        repo.saveExerciseCalibration(block.id, threshold = 2.9f, minRepMs = 680L, dominantAxis = 1)
        val calibrated = repo.getExerciseBlock(block.id)!!
        assertEquals(2.9f, calibrated.customThreshold)
        assertEquals(680L, calibrated.customMinRepMs)
        assertEquals(1, calibrated.dominantAxis)

        repo.resetExerciseCalibration(block.id)
        assertNull(repo.getExerciseBlock(block.id)!!.customThreshold)

        // Save & delete workout session
        val sessionId = repo.saveCompletedWorkout(
            templateId = newId,
            templateName = "Arm Blaster",
            startedAt = 1000L,
            endedAt = 61000L,
            loggedSets = listOf(
                LoggedSet(0L, 0L, "Hammer Curls", 1, 15, 15, 30),
                LoggedSet(0L, 0L, "Hammer Curls", 2, 10, 9, 25),
            ),
        )
        val savedSession = repo.getSession(sessionId)
        assertNotNull(savedSession)
        assertEquals(24, savedSession!!.session.totalRepsCompleted)
        assertEquals(1, repo.observeAllSessions().first().size)

        repo.deleteSession(sessionId)
        assertEquals(0, repo.observeAllSessions().first().size)
    }

    private class FakeWorkoutDao : WorkoutDao {
        private var nextTemplateId = 1L
        private var nextBlockId = 1L
        private var nextSetId = 1L
        private var nextSessionId = 1L
        private var nextLoggedId = 1L

        private val templates = mutableListOf<WorkoutTemplate>()
        private val blocks = mutableListOf<ExerciseBlock>()
        private val setPlans = mutableListOf<SetPlan>()
        private val sessions = mutableListOf<WorkoutSession>()
        private val loggedSets = mutableListOf<LoggedSet>()
        private val changeTick = MutableStateFlow(0)

        private fun bump() {
            changeTick.value += 1
        }

        private fun buildTemplate(t: WorkoutTemplate): WorkoutTemplateWithExercises {
            val childBlocks = blocks.filter { it.templateId == t.id }.map { b ->
                ExerciseBlockWithSets(
                    exercise = b,
                    sets = setPlans.filter { it.exerciseBlockId == b.id },
                )
            }
            return WorkoutTemplateWithExercises(t, childBlocks)
        }

        override fun observeTemplatesWithExercises(): Flow<List<WorkoutTemplateWithExercises>> =
            changeTick.map { templates.map(::buildTemplate) }

        override fun observeTemplateWithExercises(templateId: Long): Flow<WorkoutTemplateWithExercises?> =
            changeTick.map { templates.firstOrNull { it.id == templateId }?.let(::buildTemplate) }

        override suspend fun getTemplateWithExercises(templateId: Long): WorkoutTemplateWithExercises? =
            templates.firstOrNull { it.id == templateId }?.let(::buildTemplate)

        override suspend fun getTemplateCount(): Int = templates.size

        override suspend fun insertTemplate(template: WorkoutTemplate): Long {
            val id = if (template.id == 0L) nextTemplateId++ else template.id
            templates.removeAll { it.id == id }
            templates += template.copy(id = id)
            bump()
            return id
        }

        override suspend fun updateTemplate(template: WorkoutTemplate) {
            val idx = templates.indexOfFirst { it.id == template.id }
            if (idx >= 0) {
                templates[idx] = template
                bump()
            }
        }

        override suspend fun touchTemplateLastUsed(templateId: Long, timestamp: Long) {
            val idx = templates.indexOfFirst { it.id == templateId }
            if (idx >= 0) {
                templates[idx] = templates[idx].copy(lastUsedAt = timestamp)
                bump()
            }
        }

        override suspend fun deleteTemplateById(templateId: Long) {
            templates.removeAll { it.id == templateId }
            val removedBlockIds = blocks.filter { it.templateId == templateId }.map { it.id }.toSet()
            blocks.removeAll { it.templateId == templateId }
            setPlans.removeAll { it.exerciseBlockId in removedBlockIds }
            bump()
        }

        override suspend fun insertExerciseBlock(block: ExerciseBlock): Long {
            val id = if (block.id == 0L) nextBlockId++ else block.id
            blocks.removeAll { it.id == id }
            blocks += block.copy(id = id)
            bump()
            return id
        }

        override suspend fun updateExerciseBlock(block: ExerciseBlock) {
            val idx = blocks.indexOfFirst { it.id == block.id }
            if (idx >= 0) {
                blocks[idx] = block
                bump()
            }
        }

        override suspend fun getExerciseBlock(exerciseBlockId: Long): ExerciseBlock? =
            blocks.firstOrNull { it.id == exerciseBlockId }

        override suspend fun getMaxExerciseOrderIndex(templateId: Long): Int =
            blocks.filter { it.templateId == templateId }.maxOfOrNull { it.orderIndex } ?: -1

        override suspend fun updateExerciseCalibration(
            exerciseBlockId: Long,
            threshold: Float?,
            minRepMs: Long?,
            dominantAxis: Int?,
        ) {
            val idx = blocks.indexOfFirst { it.id == exerciseBlockId }
            if (idx >= 0) {
                blocks[idx] = blocks[idx].copy(
                    customThreshold = threshold,
                    customMinRepMs = minRepMs,
                    dominantAxis = dominantAxis,
                )
                bump()
            }
        }

        override suspend fun deleteExerciseBlockById(exerciseBlockId: Long) {
            blocks.removeAll { it.id == exerciseBlockId }
            setPlans.removeAll { it.exerciseBlockId == exerciseBlockId }
            bump()
        }

        override suspend fun insertSetPlan(setPlan: SetPlan): Long {
            val id = if (setPlan.id == 0L) nextSetId++ else setPlan.id
            setPlans.removeAll { it.id == id }
            setPlans += setPlan.copy(id = id)
            bump()
            return id
        }

        override suspend fun insertSetPlans(setPlans: List<SetPlan>) {
            setPlans.forEach { insertSetPlan(it) }
        }

        override suspend fun updateSetPlan(setPlan: SetPlan) {
            val idx = setPlans.indexOfFirst { it.id == setPlan.id }
            if (idx >= 0) {
                setPlans[idx] = setPlan
                bump()
            }
        }

        override suspend fun deleteSetPlanById(setPlanId: Long) {
            setPlans.removeAll { it.id == setPlanId }
            bump()
        }

        override suspend fun deleteSetPlansForExercise(exerciseBlockId: Long) {
            setPlans.removeAll { it.exerciseBlockId == exerciseBlockId }
            bump()
        }

        override suspend fun getSetPlansForExercise(exerciseBlockId: Long): List<SetPlan> =
            setPlans.filter { it.exerciseBlockId == exerciseBlockId }.sortedBy { it.setNumber }

        override suspend fun insertSession(session: WorkoutSession): Long {
            val id = if (session.id == 0L) nextSessionId++ else session.id
            sessions.removeAll { it.id == id }
            sessions += session.copy(id = id)
            bump()
            return id
        }

        override suspend fun insertLoggedSets(loggedSets: List<LoggedSet>) {
            loggedSets.forEach { log ->
                val id = if (log.id == 0L) nextLoggedId++ else log.id
                this.loggedSets += log.copy(id = id)
            }
            bump()
        }

        override fun observeRecentSessions(limit: Int): Flow<List<WorkoutSessionWithLogs>> =
            changeTick.map {
                sessions.sortedByDescending { it.endedAt }.take(limit).map { s ->
                    WorkoutSessionWithLogs(s, loggedSets.filter { it.sessionId == s.id })
                }
            }

        override fun observeAllSessions(): Flow<List<WorkoutSessionWithLogs>> =
            changeTick.map {
                sessions.sortedByDescending { it.endedAt }.map { s ->
                    WorkoutSessionWithLogs(s, loggedSets.filter { it.sessionId == s.id })
                }
            }

        override suspend fun getSessionWithLogs(sessionId: Long): WorkoutSessionWithLogs? =
            sessions.firstOrNull { it.id == sessionId }?.let { s ->
                WorkoutSessionWithLogs(s, loggedSets.filter { it.sessionId == s.id })
            }

        override suspend fun deleteSessionById(sessionId: Long) {
            sessions.removeAll { it.id == sessionId }
            loggedSets.removeAll { it.sessionId == sessionId }
            bump()
        }

        override suspend fun clearAllSessions() {
            sessions.clear()
            loggedSets.clear()
            bump()
        }
    }
}

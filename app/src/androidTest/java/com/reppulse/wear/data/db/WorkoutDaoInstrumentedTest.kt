package com.reppulse.wear.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.reppulse.wear.data.repository.RepSchemePreset
import com.reppulse.wear.sensor.MotionProfileType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutDaoInstrumentedTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: WorkoutDao

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.workoutDao()
    }

    @After
    fun closeDb() {
        db.close()
    }

    @Test
    fun insertTemplateExercisesSetsAndCascadeDeleteWorkInSqlite() = runTest {
        val templateId = dao.insertTemplate(WorkoutTemplate(name = "Push Day"))
        val blockId = dao.insertExerciseBlock(
            ExerciseBlock(
                templateId = templateId,
                orderIndex = 0,
                name = "Push-ups",
                motionProfile = MotionProfileType.PUSH_UPS,
            )
        )
        dao.insertSetPlans(RepSchemePreset.PYRAMID_15_12_10_8.buildSetPlans(blockId))

        val loaded = dao.getTemplateWithExercises(templateId)
        assertNotNull(loaded)
        assertEquals(listOf(15, 12, 10, 8), loaded!!.sortedExercises.first().sortedSets.map { it.targetReps })

        dao.updateExerciseCalibration(blockId, threshold = 2.75f, minRepMs = 720L, dominantAxis = 2)
        val calibratedBlock = dao.getExerciseBlock(blockId)!!
        assertEquals(2.75f, calibratedBlock.customThreshold)
        assertEquals(720L, calibratedBlock.customMinRepMs)
        assertEquals(2, calibratedBlock.dominantAxis)

        dao.deleteTemplateById(templateId)
        assertNull(dao.getTemplateWithExercises(templateId))
        assertEquals(emptyList<SetPlan>(), dao.getSetPlansForExercise(blockId))
    }

    @Test
    fun saveCompletedSessionPersistsAndDeletesLoggedSets() = runTest {
        val sessionId = dao.saveCompletedSession(
            session = WorkoutSession(
                templateName = "Quick Bodyweight",
                startedAt = 1_000L,
                endedAt = 121_000L,
                totalRepsCompleted = 27,
            ),
            loggedSets = listOf(
                LoggedSet(0L, 0L, "Push-ups", 1, 15, 15, 35),
                LoggedSet(0L, 0L, "Squats", 1, 12, 12, 30),
            ),
        )

        val fetched = dao.getSessionWithLogs(sessionId)
        assertNotNull(fetched)
        assertEquals(2, fetched!!.loggedSets.size)
        assertEquals(27, fetched.session.totalRepsCompleted)

        dao.deleteSessionById(sessionId)
        assertEquals(0, dao.observeAllSessions().first().size)
    }
}

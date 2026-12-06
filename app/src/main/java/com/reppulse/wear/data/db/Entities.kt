package com.reppulse.wear.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.reppulse.wear.sensor.MotionProfileType

@Entity(tableName = "workout_templates")
data class WorkoutTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val lastUsedAt: Long? = null,
)

@Entity(
    tableName = "exercise_blocks",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutTemplate::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("templateId")],
)
data class ExerciseBlock(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val templateId: Long,
    val orderIndex: Int,
    val name: String,
    val motionProfile: MotionProfileType = MotionProfileType.CUSTOM,
    val customThreshold: Float? = null,
    val customMinRepMs: Long? = null,
    val dominantAxis: Int? = null,
)

@Entity(
    tableName = "set_plans",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseBlock::class,
            parentColumns = ["id"],
            childColumns = ["exerciseBlockId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("exerciseBlockId")],
)
data class SetPlan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val exerciseBlockId: Long,
    val setNumber: Int,
    val targetReps: Int,
    val restAfterSeconds: Int,
)

@Entity(tableName = "workout_sessions")
data class WorkoutSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val templateName: String,
    val startedAt: Long,
    val endedAt: Long,
    val totalRepsCompleted: Int,
)

@Entity(
    tableName = "logged_sets",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSession::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("sessionId")],
)
data class LoggedSet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val exerciseName: String,
    val setNumber: Int,
    val targetReps: Int,
    val actualReps: Int,
    val durationSeconds: Int,
)

data class ExerciseBlockWithSets(
    @Embedded val exercise: ExerciseBlock,
    @Relation(
        parentColumn = "id",
        entityColumn = "exerciseBlockId",
    )
    val sets: List<SetPlan>,
) {
    val sortedSets: List<SetPlan>
        get() = sets.sortedBy { it.setNumber }
}

data class WorkoutTemplateWithExercises(
    @Embedded val template: WorkoutTemplate,
    @Relation(
        entity = ExerciseBlock::class,
        parentColumn = "id",
        entityColumn = "templateId",
    )
    val exercises: List<ExerciseBlockWithSets>,
) {
    val sortedExercises: List<ExerciseBlockWithSets>
        get() = exercises.sortedBy { it.exercise.orderIndex }

    val totalSets: Int
        get() = exercises.sumOf { it.sets.size }

    val totalTargetReps: Int
        get() = exercises.sumOf { block -> block.sets.sumOf { it.targetReps } }

    fun repSummaryPreview(): String {
        val firstBlock = sortedExercises.firstOrNull() ?: return "No exercises"
        val scheme = firstBlock.sortedSets.joinToString("-") { it.targetReps.toString() }
        return if (exercises.size == 1) {
            scheme
        } else {
            "${exercises.size} exercises • $totalSets sets"
        }
    }
}

data class WorkoutSessionWithLogs(
    @Embedded val session: WorkoutSession,
    @Relation(
        parentColumn = "id",
        entityColumn = "sessionId",
    )
    val loggedSets: List<LoggedSet>,
) {
    val durationSeconds: Long
        get() = ((session.endedAt - session.startedAt) / 1000L).coerceAtLeast(0L)
}

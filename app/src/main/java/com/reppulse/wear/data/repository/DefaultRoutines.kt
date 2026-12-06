package com.reppulse.wear.data.repository

import com.reppulse.wear.data.db.ExerciseBlock
import com.reppulse.wear.data.db.SetPlan
import com.reppulse.wear.data.db.WorkoutTemplate
import com.reppulse.wear.sensor.MotionProfileType

/**
 * Built-in starter routines seeded on first launch so the watch app is immediately usable.
 */
object DefaultRoutines {

    data class SeedSet(
        val targetReps: Int,
        val restAfterSeconds: Int,
    )

    data class SeedExercise(
        val name: String,
        val motionProfile: MotionProfileType,
        val sets: List<SeedSet>,
    )

    data class SeedRoutine(
        val name: String,
        val exercises: List<SeedExercise>,
    )

    val presets: List<SeedRoutine> = listOf(
        SeedRoutine(
            name = "Upper Body Pyramid",
            exercises = listOf(
                SeedExercise(
                    name = "Push-ups",
                    motionProfile = MotionProfileType.PUSH_UPS,
                    sets = listOf(
                        SeedSet(targetReps = 15, restAfterSeconds = 60),
                        SeedSet(targetReps = 12, restAfterSeconds = 60),
                        SeedSet(targetReps = 10, restAfterSeconds = 75),
                        SeedSet(targetReps = 8, restAfterSeconds = 60),
                    ),
                ),
                SeedExercise(
                    name = "Bicep Curls",
                    motionProfile = MotionProfileType.BICEP_CURLS,
                    sets = listOf(
                        SeedSet(targetReps = 15, restAfterSeconds = 60),
                        SeedSet(targetReps = 12, restAfterSeconds = 60),
                        SeedSet(targetReps = 10, restAfterSeconds = 75),
                        SeedSet(targetReps = 8, restAfterSeconds = 60),
                    ),
                ),
                SeedExercise(
                    name = "Shoulder Press",
                    motionProfile = MotionProfileType.SHOULDER_PRESS,
                    sets = listOf(
                        SeedSet(targetReps = 12, restAfterSeconds = 60),
                        SeedSet(targetReps = 10, restAfterSeconds = 60),
                        SeedSet(targetReps = 8, restAfterSeconds = 0),
                    ),
                ),
            ),
        ),
        SeedRoutine(
            name = "Quick Bodyweight",
            exercises = listOf(
                SeedExercise(
                    name = "Push-ups",
                    motionProfile = MotionProfileType.PUSH_UPS,
                    sets = listOf(
                        SeedSet(targetReps = 12, restAfterSeconds = 45),
                        SeedSet(targetReps = 12, restAfterSeconds = 45),
                        SeedSet(targetReps = 12, restAfterSeconds = 60),
                    ),
                ),
                SeedExercise(
                    name = "Squats",
                    motionProfile = MotionProfileType.SQUATS,
                    sets = listOf(
                        SeedSet(targetReps = 15, restAfterSeconds = 60),
                        SeedSet(targetReps = 15, restAfterSeconds = 60),
                        SeedSet(targetReps = 15, restAfterSeconds = 0),
                    ),
                ),
            ),
        ),
        SeedRoutine(
            name = "Dumbbell Drop 12-10-8",
            exercises = listOf(
                SeedExercise(
                    name = "Bicep Curls",
                    motionProfile = MotionProfileType.BICEP_CURLS,
                    sets = listOf(
                        SeedSet(targetReps = 12, restAfterSeconds = 45),
                        SeedSet(targetReps = 10, restAfterSeconds = 45),
                        SeedSet(targetReps = 8, restAfterSeconds = 60),
                    ),
                ),
                SeedExercise(
                    name = "Lateral Raises",
                    motionProfile = MotionProfileType.LATERAL_RAISES,
                    sets = listOf(
                        SeedSet(targetReps = 15, restAfterSeconds = 45),
                        SeedSet(targetReps = 12, restAfterSeconds = 45),
                        SeedSet(targetReps = 10, restAfterSeconds = 0),
                    ),
                ),
            ),
        ),
    )

    fun toTemplate(routine: SeedRoutine, createdAt: Long): WorkoutTemplate =
        WorkoutTemplate(name = routine.name, createdAt = createdAt)

    fun toExerciseBlock(templateId: Long, index: Int, exercise: SeedExercise): ExerciseBlock =
        ExerciseBlock(
            templateId = templateId,
            orderIndex = index,
            name = exercise.name,
            motionProfile = exercise.motionProfile,
        )

    fun toSetPlans(exerciseBlockId: Long, sets: List<SeedSet>): List<SetPlan> =
        sets.mapIndexed { idx, seed ->
            SetPlan(
                exerciseBlockId = exerciseBlockId,
                setNumber = idx + 1,
                targetReps = seed.targetReps,
                restAfterSeconds = seed.restAfterSeconds,
            )
        }
}

package com.reppulse.wear.data.repository

import com.reppulse.wear.data.db.SetPlan

/**
 * One-tap variable-rep schemes so users avoid dialing dozens of individual sets on a watch.
 */
enum class RepSchemePreset(
    val label: String,
    val description: String,
    val repRestPairs: List<Pair<Int, Int>>,
) {
    STRAIGHT_3X10(
        label = "Straight 3x10",
        description = "10-10-10 • 60s rest",
        repRestPairs = listOf(10 to 60, 10 to 60, 10 to 60),
    ),
    STRAIGHT_3X12(
        label = "Straight 3x12",
        description = "12-12-12 • 60s rest",
        repRestPairs = listOf(12 to 60, 12 to 60, 12 to 60),
    ),
    PYRAMID_15_12_10_8(
        label = "Pyramid 15-12-10-8",
        description = "15-12-10-8 • 60/75s rest",
        repRestPairs = listOf(15 to 60, 12 to 60, 10 to 75, 8 to 60),
    ),
    DROP_12_10_8(
        label = "Drop 12-10-8",
        description = "12-10-8 • 45s rest",
        repRestPairs = listOf(12 to 45, 10 to 45, 8 to 45),
    ),
    REVERSE_PYRAMID_8_10_12(
        label = "Rev Pyramid 8-10-12",
        description = "8-10-12 • 75/60s rest",
        repRestPairs = listOf(8 to 75, 10 to 60, 12 to 60),
    ),
    ;

    fun buildSetPlans(exerciseBlockId: Long): List<SetPlan> =
        repRestPairs.mapIndexed { index, (reps, rest) ->
            SetPlan(
                exerciseBlockId = exerciseBlockId,
                setNumber = index + 1,
                targetReps = reps,
                restAfterSeconds = rest,
            )
        }
}

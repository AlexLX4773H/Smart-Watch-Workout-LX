package com.reppulse.wear.data

import com.reppulse.wear.data.repository.RepSchemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepSchemePresetTest {

    @Test
    fun pyramidPresetProducesDescendingVariableReps() {
        val sets = RepSchemePreset.PYRAMID_15_12_10_8.buildSetPlans(exerciseBlockId = 42L)

        assertEquals(4, sets.size)
        assertEquals(listOf(1, 2, 3, 4), sets.map { it.setNumber })
        assertEquals(listOf(15, 12, 10, 8), sets.map { it.targetReps })
        assertTrue(sets.all { it.exerciseBlockId == 42L })
    }

    @Test
    fun dropSetPresetProducesExpectedTargetsAndRest() {
        val sets = RepSchemePreset.DROP_12_10_8.buildSetPlans(exerciseBlockId = 7L)

        assertEquals(listOf(12, 10, 8), sets.map { it.targetReps })
        assertEquals(listOf(45, 45, 45), sets.map { it.restAfterSeconds })
    }
}

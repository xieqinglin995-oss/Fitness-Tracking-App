package com.xieqinglin.fitness.ui

import com.xieqinglin.fitness.domain.*
import org.junit.Assert.*
import org.junit.Test

class SideDraftTest {
    @Test fun unchangedLegacyValuesKeepNullZeroAndPrecision() {
        val values = Values(sets = listOf(SetValue(10, id = "a"), SetValue(12, 0, "b"), SetValue(8, 12555, "c")))
        assertEquals(values, ValuesDraft.from(values, WeightUnit.JIN).parse(ExerciseKind.STRENGTH, WeightUnit.JIN, true))
    }
    @Test fun explicitSideModePreservesLeftCountAndAcceptsDifferentRightCount() {
        val original = ValuesDraft.from(Values(sets = listOf(SetValue(10, id = "a"))), WeightUnit.KG)
        val draft = original.withCountMode(RepetitionMode.EACH_SIDE).withRight(0, "8")
        assertEquals(draft, draft.withCountMode(RepetitionMode.EACH_SIDE))
        val actual = draft.parse(ExerciseKind.STRENGTH, WeightUnit.KG, true)
        assertEquals(10, actual.sets.single().reps); assertEquals(8, actual.sets.single().rightReps)
        assertEquals(RepetitionMode.TOTAL, original.repetitionMode)
        val copy = draft.append(0).remove(0).parse(ExerciseKind.STRENGTH, WeightUnit.KG, true)
        assertEquals(8, copy.sets.single().rightReps); assertNotEquals("a", copy.sets.single().id)
    }
    @Test fun choosingBodyweightIsExplicitAndClearsOnlyTheChosenLoad() {
        val draft = ValuesDraft.from(Values(sets = listOf(SetValue(10, 5000, "a"), SetValue(10, 12555, "b"))), WeightUnit.KG)
        val actual = draft.withLoadMode(0, LoadMode.BODYWEIGHT).parse(ExerciseKind.STRENGTH, WeightUnit.KG, true)
        assertEquals(LoadMode.BODYWEIGHT, actual.sets[0].loadMode); assertNull(actual.sets[0].loadGrams)
        assertEquals(12555L, actual.sets[1].loadGrams)
    }
}

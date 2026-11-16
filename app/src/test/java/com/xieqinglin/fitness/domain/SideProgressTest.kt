package com.xieqinglin.fitness.domain

import org.junit.Assert.*
import org.junit.Test

class SideProgressTest {
    private val actual = Values(sets = listOf(SetValue(10, id = "a", rightReps = 8, loadMode = LoadMode.BODYWEIGHT), SetValue(12, id = "b", rightReps = 11)), repetitionMode = RepetitionMode.EACH_SIDE)
    @Test fun oneSideDoesNotCompleteAGroupAndCountsAsTrainingActivity() {
        val progress = sideProgress(actual, ExecutionStatus.DRAFT, listOf("a"), emptyList())
        assertTrue(progress.completed.isEmpty())
        val record = Execution(date = "2026-01-01", exerciseId = "exercise", nameSnapshot = "死虫式", kindSnapshot = ExerciseKind.STRENGTH,
            targetSnapshot = actual, actual = actual, status = ExecutionStatus.DRAFT, leftCompletedSetIds = progress.left)
        assertTrue(record.hasConfirmedActivity())
        val plan = DailyPlan(date = record.date, exercises = listOf(Exercise(id = record.exerciseId, name = record.nameSnapshot, kind = record.kindSnapshot, target = actual)))
        val data = FitnessData(plans = listOf(plan), executions = listOf(record))
        Rules.validate(data)
        val review = data.review(java.time.LocalDate.parse(record.date), java.time.LocalDate.parse(record.date))
        assertEquals(1, review.days); assertEquals(0, review.sets)
    }
    @Test fun intersectionUsesStableIdsAndDoesNotConfuseSides() {
        assertEquals(listOf(1), sideProgress(actual, ExecutionStatus.DRAFT, listOf("a", "b"), listOf("b")).completed)
        val done = sideProgress(actual, ExecutionStatus.DONE, emptyList(), emptyList())
        assertEquals(listOf("a", "b"), done.left); assertEquals(done.left, done.right)
        assertEquals(emptyList<Int>(), sideProgress(actual, ExecutionStatus.SKIPPED, done.left, done.right).completed)
        assertTrue(runCatching { sideProgress(actual, ExecutionStatus.DRAFT, listOf("deleted"), emptyList()) }.isFailure)
    }
    @Test fun batchCompletionAndUndoPreservePartialSidesAndAsymmetricCounts() {
        val item = Exercise(id = "exercise", name = "死虫式", kind = ExerciseKind.STRENGTH, target = actual)
        val record = Execution(date = "2026-01-01", exerciseId = item.id, nameSnapshot = item.name, kindSnapshot = item.kind, targetSnapshot = actual,
            actual = actual, status = ExecutionStatus.DRAFT, leftCompletedSetIds = listOf("a"))
        val data = FitnessData(plans = listOf(DailyPlan(date = record.date, exercises = listOf(item))), executions = listOf(record))
        val result = TrainingCompletion.complete(data, record.date, setOf(item.id))
        Rules.validate(result.data)
        assertEquals(actual, result.data.executions.single().actual)
        assertEquals(listOf("a", "b"), result.data.executions.single().rightCompletedSetIds)
        assertEquals(data, TrainingCompletion.undo(result.data, result.undo))
    }
    @Test fun oldCountsAndZeroLoadAreNeverReinterpretedAsEachSideOrBodyweight() {
        val old = Values(sets = listOf(SetValue(10), SetValue(10, 0)))
        assertEquals(RepetitionMode.TOTAL, old.repetitionMode)
        assertNull(old.sets[0].rightReps)
        assertEquals(LoadMode.UNSPECIFIED, old.sets[0].loadMode)
        assertEquals(LoadMode.EXTERNAL, old.sets[1].loadMode)
        assertEquals("0.00 kg", old.sets[1].loadLabel(WeightUnit.KG))
    }
    @Test fun contradictorySideAndLoadFieldsAreRejected() {
        listOf(
            Values(sets = listOf(SetValue(10)), repetitionMode = RepetitionMode.EACH_SIDE),
            Values(sets = listOf(SetValue(10, rightReps = 10))),
            Values(sets = listOf(SetValue(10, 0, loadMode = LoadMode.BODYWEIGHT))),
            Values(sets = listOf(SetValue(10, loadMode = LoadMode.EXTERNAL)))
        ).forEach { assertTrue(runCatching { Rules.values(ExerciseKind.STRENGTH, it) }.isFailure) }
    }
}

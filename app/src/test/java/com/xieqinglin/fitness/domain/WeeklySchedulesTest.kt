package com.xieqinglin.fitness.domain

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WeeklySchedulesTest {
    private val start = LocalDate.parse("2026-11-16")
    private val running = WorkoutTemplate(id = "run", name = "跑步", exercises = listOf(Exercise(name = "跑步", kind = ExerciseKind.DURATION, target = Values(seconds = 1800.0))))
    private val strength = WorkoutTemplate(id = "strength", name = "力量", exercises = listOf(Exercise(name = "深蹲", kind = ExerciseKind.STRENGTH, target = Values(sets = listOf(SetValue(12))))))
    private val data = FitnessData(templates = listOf(running, strength))
    private val slots = (1..7).associateWith { if (it == 7) WeeklySchedules.REST else if (it % 2 == 1) running.id else strength.id }
    @Test fun secondWeeklySelectionUpdatesUnstartedDatesWithoutTouchingActuals() {
        val original = WeeklySchedules.apply(data, start, start.plusDays(6), (1..7).associateWith { running.id }, emptyMap(), "first", start)
        val item = original.plan(start.toString())!!.exercises.single()
        val record = Execution(date = start.toString(), exerciseId = item.id, nameSnapshot = item.name, kindSnapshot = item.kind, targetSnapshot = item.target, actual = item.target, status = ExecutionStatus.DRAFT)
        val before = original.copy(executions = listOf(record))
        val changedSlots = (1..7).associateWith { if (it == 7) WeeklySchedules.REST else strength.id }
        val days = WeeklySchedules.preview(before, start, start.plusDays(6), changedSlots, start)
        assertEquals(WeeklySchedules.Changes(0, 0, 7, 1), WeeklySchedules.changes(before, days, emptyMap(), "second"))
        val choices = WeeklySchedules.updateChoices(before, days)
        assertFalse(start.toString() in choices)
        assertEquals(WeeklySchedules.Changes(0, 6, 1, 1), WeeklySchedules.changes(before, days, choices, "second"))
        val after = WeeklySchedules.apply(before, start, start.plusDays(6), changedSlots, choices, "second", start)
        assertEquals(before.plan(start.toString()), after.plan(start.toString()))
        assertEquals(record, after.executions.single())
        assertEquals("力量", after.plan(start.plusDays(1).toString())!!.name)
        assertTrue(after.plan(start.plusDays(6).toString())!!.rest)
        Rules.validate(after)
    }
    @Test fun choosingTheSameArrangementDoesNotReplaceIdsOrReportUpdates() {
        val first = WeeklySchedules.apply(data, start, start.plusDays(6), slots, emptyMap(), "first", start)
        val days = WeeklySchedules.preview(first, start, start.plusDays(6), slots, start)
        val choices = WeeklySchedules.updateChoices(first, days)
        assertEquals(WeeklySchedules.Changes(0, 0, 7, 0), WeeklySchedules.changes(first, days, choices, "second"))
        assertEquals(first, WeeklySchedules.apply(first, start, start.plusDays(6), slots, choices, "second", start))
    }
    @Test fun editingTargetsInTheSameTemplateIsDetectedAsAnUpdate() {
        val initialSlots = (1..7).associateWith { running.id }
        val first = WeeklySchedules.apply(data, start, start.plusDays(6), initialSlots, emptyMap(), "first", start)
        val updatedTemplate = running.copy(exercises = running.exercises.map { it.copy(target = Values(seconds = 2400.0)) })
        val changed = first.copy(templates = listOf(updatedTemplate, strength))
        val days = WeeklySchedules.preview(changed, start, start.plusDays(6), initialSlots, start)
        val choices = WeeklySchedules.updateChoices(changed, days)
        assertEquals(7, WeeklySchedules.changes(changed, days, choices, "second").updated)
        val after = WeeklySchedules.apply(changed, start, start.plusDays(6), initialSlots, choices, "second", start)
        assertTrue(after.plans.all { it.exercises.single().target.seconds == 2400.0 })
    }
    @Test fun fourteenDaysContainBothTemplatesAndExplicitRestAndAreIdempotent() {
        val next = WeeklySchedules.apply(data, start, start.plusDays(13), slots, emptyMap(), "batch", start)
        assertEquals(14, next.plans.size); assertEquals(2, next.plans.count { it.rest })
        assertEquals(6, next.plans.count { it.name == "跑步" }); assertEquals(6, next.plans.count { it.name == "力量" })
        assertEquals(12, next.plans.flatMap { it.exercises }.map { it.id }.distinct().size)
        assertEquals(14, next.settings.sources.size)
        assertEquals(next, WeeklySchedules.apply(next, start, start.plusDays(13), slots, emptyMap(), "batch", start))
        Rules.validate(next)
    }
    @Test fun defaultConflictKeepsExistingActualAndExplicitReplacementIsRejected() {
        val item = running.exercises.single()
        val record = Execution(date = start.toString(), exerciseId = item.id, nameSnapshot = item.name, kindSnapshot = item.kind, targetSnapshot = item.target, actual = item.target, status = ExecutionStatus.DRAFT)
        val original = data.copy(plans = listOf(DailyPlan(date = record.date, exercises = listOf(item))), executions = listOf(record))
        val next = WeeklySchedules.apply(original, start, start.plusDays(6), slots, emptyMap(), "batch", start)
        assertEquals(original.plan(record.date), next.plan(record.date)); assertEquals(record, next.executions.single())
        assertTrue(runCatching { WeeklySchedules.apply(original, start, start.plusDays(6), slots, mapOf(record.date to ConflictChoice.REPLACE), "batch", start) }.isFailure)
    }
    @Test fun pastDatesMissingTemplatesAndOversizedPeriodsAreRejected() {
        assertTrue(runCatching { WeeklySchedules.preview(data, start.minusDays(1), start, slots, start) }.isFailure)
        assertTrue(runCatching { WeeklySchedules.preview(data, start, start.plusWeeks(13), slots, start) }.isFailure)
        assertTrue(runCatching { WeeklySchedules.preview(data, start, start.plusDays(6), mapOf(1 to "deleted"), start) }.isFailure)
    }
    @Test fun batchUpdateCannotBlendDifferentTemplatesOrReplaceRest() {
        val next = WeeklySchedules.apply(data, start, start.plusDays(6), slots, emptyMap(), "batch", start)
        assertTrue(runCatching { RepeatingPlans.updateFuture(next, "batch", running, setOf(start.toString(), start.plusDays(1).toString()), start) }.isFailure)
        assertTrue(runCatching { RepeatingPlans.updateFuture(next, "batch", running, setOf(start.plusDays(6).toString()), start) }.isFailure)
        val updated = RepeatingPlans.updateFuture(next, "batch", running.copy(name = "新跑步"), setOf(start.toString()), start)
        assertEquals(next.plan(start.plusDays(1).toString()), updated.plan(start.plusDays(1).toString()))
        assertEquals(next.plan(start.plusDays(6).toString()), updated.plan(start.plusDays(6).toString()))
    }
}

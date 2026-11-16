package com.xieqinglin.fitness.backup

import com.xieqinglin.fitness.domain.*
import org.junit.Assert.*
import org.junit.Test

class V5BackupTest {
    @Test fun v4PreservesOldCountsNullLoadZeroLoadAndNotes() {
        val text = javaClass.getResource("/legacy-v4.json")!!.readText()
        val old = BackupCodec.decode(text).data
        val item = old.plans.single().exercises.single()
        assertEquals("左右各10次", item.note)
        assertEquals(RepetitionMode.TOTAL, item.target.repetitionMode)
        assertEquals(listOf(10, 10, 10), item.target.sets.map { it.reps })
        assertTrue(item.target.sets.all { it.rightReps == null })
        assertEquals(listOf(null, 0L, 12555L), item.target.sets.map { it.loadGrams })
        assertEquals(listOf(LoadMode.UNSPECIFIED, LoadMode.EXTERNAL, LoadMode.EXTERNAL), item.target.sets.map { it.loadMode })
        assertEquals(listOf(0, 1, 2), old.executions.single().completedSets)
        assertTrue(old.executions.single().leftCompletedSetIds.isEmpty())
        assertEquals(old, BackupCodec.decode(BackupCodec.encode(old)).data)
    }
    @Test fun v5RoundTripsAsymmetricCountsAndPartialSideConfirmation() {
        val values = Values(sets = listOf(SetValue(10, id = "a", rightReps = 8, loadMode = LoadMode.BODYWEIGHT)), repetitionMode = RepetitionMode.EACH_SIDE)
        val item = Exercise(id = "item", name = "死虫式", kind = ExerciseKind.STRENGTH, target = values)
        val record = Execution(date = "2026-01-01", exerciseId = item.id, nameSnapshot = item.name, kindSnapshot = item.kind,
            targetSnapshot = values, actual = values, status = ExecutionStatus.DRAFT, completedSetIds = emptyList(), leftCompletedSetIds = listOf("a"))
        val data = FitnessData(plans = listOf(DailyPlan(date = record.date, exercises = listOf(item))), executions = listOf(record))
        val text = BackupCodec.encode(data)
        assertEquals(5, BackupCodec.decode(text).schemaVersion)
        assertEquals(data, BackupCodec.decode(text).data)
        assertTrue(runCatching { BackupCodec.decode(text.replace(",\"rightCompletedSetIds\":[]", "")) }.isFailure)
        assertTrue(runCatching { BackupCodec.decode(text.replace("\"leftCompletedSetIds\":[\"a\"]", "\"leftCompletedSetIds\":[\"missing\"]")) }.isFailure)
        val csv = CsvExport.training(data)
        assertTrue(csv.contains("左侧次数")); assertTrue(csv.contains("右侧确认")); assertTrue(csv.contains("\"8\"")); assertTrue(csv.contains("自重"))
    }
}

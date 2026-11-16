package com.xieqinglin.fitness.data.repository

import androidx.room.withTransaction
import com.xieqinglin.fitness.backup.BackupCodec
import com.xieqinglin.fitness.data.local.FitnessDatabase
import com.xieqinglin.fitness.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate

class FitnessRepository(private val database: FitnessDatabase, private val clock: Clock? = null) {
    val data: Flow<FitnessData> = database.invalidationTracker
        .createFlow("weights", "plans", "items", "actuals", "templates", "settings")
        .map { database.dao().snapshot() }

    suspend fun snapshot(): FitnessData = database.dao().snapshot()

    suspend fun mutate(transform: (FitnessData) -> FitnessData) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val previous = database.dao().snapshot()
            val next = transform(previous)
            val today = LocalDate.now(clock ?: Clock.systemDefaultZone())
            Rules.validate(next, today, allowFutureHistory = true)
            val oldWeights = previous.weights.associateBy { it.id }
            val oldActuals = previous.executions.associateBy { it.id }
            next.weights.filter { oldWeights[it.id]?.date != it.date }.forEach { Rules.pastDate(it.date, today) }
            next.executions.filter { oldActuals[it.id]?.date != it.date }.forEach { Rules.pastDate(it.date, today) }
            database.dao().write(next, previous)
        }
    }

    suspend fun saveWeight(entry: WeightEntry, originalId: String?, overwrite: Boolean, unit: WeightUnit? = null) = mutate { data ->
        val conflict = data.weights.find { it.date == entry.date && it.id != originalId }
        require(conflict == null || overwrite) { "该日期已有体重，请确认覆盖" }
        data.copy(weights = data.weights.filterNot { it.id == originalId || it.date == entry.date } + entry,
            settings = if (unit == null) data.settings else data.settings.copy(unit = unit))
    }

    suspend fun completeTraining(date: String, ids: Set<String>): CompletionUndo {
        var token: CompletionUndo? = null
        mutate { current -> TrainingCompletion.complete(current, date, ids).let { token = it.undo; it.data } }
        return requireNotNull(token)
    }

    suspend fun undoCompletion(token: CompletionUndo) = mutate { TrainingCompletion.undo(it, token) }

    suspend fun saveExercise(date: String, exercise: Exercise) = mutate { data ->
        val plan = data.plan(date) ?: DailyPlan(date = date)
        val existing = plan.exercises.find { it.id == exercise.id }
        require(existing == null || data.execution(exercise.id) == null || existing.kind == exercise.kind) { "已有实际记录的项目不能改变记录方式，请新增项目" }
        val items = if (existing == null) plan.exercises + exercise else plan.exercises.map { if (it.id == exercise.id) exercise else it }
        val definitions = data.settings.library
        data.copy(plans = data.plans.filterNot { it.date == date } + plan.copy(rest = false, exercises = items),
            settings = if (exercise.definitionId != null && definitions.none { it.id == exercise.definitionId })
                data.settings.copy(library = definitions + ExerciseDefinition(exercise.definitionId, exercise.name, exercise.kind)) else data.settings)
    }

    suspend fun saveExecution(date: String, item: Exercise, actual: Values, status: ExecutionStatus, reason: String, completedSets: List<Int>? = null, note: String? = null,
        leftIds: List<String>? = null, rightIds: List<String>? = null) = mutate { data ->
        val savedItem = data.plan(date)?.exercises?.find { it.id == item.id }
        require(savedItem != null) { "项目已变更，请重新打开" }
        val old = data.execution(item.id)
        val validIds = actual.sets.map { it.id }.toSet()
        val sameMode = old?.actual?.repetitionMode == actual.repetitionMode
        fun unchangedSide(id: String, right: Boolean): Boolean {
            val before = old?.actual?.sets?.find { it.id == id } ?: return false
            val after = actual.sets.find { it.id == id } ?: return false
            return before.loadGrams == after.loadGrams && before.loadMode == after.loadMode &&
                (if (right) before.rightReps == after.rightReps else before.reps == after.reps)
        }
        val sides = sideProgress(actual, status,
            leftIds ?: if (sameMode) old?.leftCompletedSetIds.orEmpty().filter { it in validIds && unchangedSide(it, false) } else emptyList(),
            rightIds ?: if (sameMode) old?.rightCompletedSetIds.orEmpty().filter { it in validIds && unchangedSide(it, true) } else emptyList())
        var record = Execution(old?.id ?: newId(), date, item.id, old?.nameSnapshot ?: item.name,
            old?.kindSnapshot ?: item.kind, old?.targetSnapshot ?: item.target, actual, status, reason,
            completedSets = when {
                item.kind != ExerciseKind.STRENGTH || status == ExecutionStatus.SKIPPED -> emptyList()
                status == ExecutionStatus.DONE -> actual.sets.indices.toList()
                actual.repetitionMode == RepetitionMode.EACH_SIDE -> sides.completed
                else -> (completedSets ?: if (old?.status == ExecutionStatus.DRAFT && (old.actual == actual ||
                    (old.actual.sets.all { it.id.isBlank() } && old.actual.copy(sets = old.actual.sets.map { it.copy(id = "") }) == actual.copy(sets = actual.sets.map { it.copy(id = "") })))) old.completedSets else emptyList())
                    .filter { it in actual.sets.indices }.distinct().sorted()
            }, note = note ?: old?.note.orEmpty(), leftCompletedSetIds = sides.left, rightCompletedSetIds = sides.right)
        if (actual.sets.all { it.id.isNotBlank() }) record = record.copy(completedSetIds = record.completedSets.map { actual.sets[it].id })
        data.copy(executions = data.executions.filterNot { it.exerciseId == item.id } + record)
    }

    suspend fun restore(text: String) = withContext(Dispatchers.IO) {
        val backup = BackupCodec.decode(text, allowFutureHistory = true)
        database.withTransaction { database.dao().write(backup.data, null) }
    }
}

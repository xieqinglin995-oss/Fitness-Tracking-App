package com.xieqinglin.fitness.domain

import java.time.LocalDate

object WeeklySchedules {
    const val REST = "@rest"
    data class Day(val date: String, val assignment: String, val label: String)
    data class Changes(val created: Int, val updated: Int, val kept: Int, val protected: Int) {
        val totalChanges get() = created + updated
        fun label() = "新增 $created 天 · 更新 $updated 天 · 保留 $kept 天"
    }

    fun hasActual(data: FitnessData, date: String) = data.plan(date)?.exercises.orEmpty().any { data.execution(it.id) != null }

    fun unchanged(data: FitnessData, day: Day): Boolean {
        val plan = data.plan(day.date) ?: return false
        if (data.settings.sources.none { it.date == day.date && it.templateId == day.assignment }) return false
        if (day.assignment == REST) return plan.rest
        val template = data.templates.find { it.id == day.assignment } ?: return false
        fun content(item: Exercise) = item.copy(id = "", temporary = false, target = item.target.copy(sets = item.target.sets.map { it.copy(id = "") }))
        return !plan.rest && plan.name == template.name && plan.exercises.map(::content) == template.exercises.map(::content)
    }

    fun updateChoices(data: FitnessData, days: List<Day>): Map<String, ConflictChoice> = days
        .filter { data.plan(it.date) != null && !hasActual(data, it.date) }
        .associate { it.date to ConflictChoice.REPLACE }

    fun changes(data: FitnessData, days: List<Day>, choices: Map<String, ConflictChoice>, batch: String): Changes {
        var created = 0; var updated = 0; var kept = 0; var protected = 0
        days.forEach { day ->
            when {
                hasActual(data, day.date) -> { kept++; protected++ }
                data.settings.sources.any { it.date == day.date && it.batchId == batch } || unchanged(data, day) -> kept++
                data.plan(day.date) == null -> created++
                choices[day.date] == ConflictChoice.REPLACE -> updated++
                else -> kept++
            }
        }
        return Changes(created, updated, kept, protected)
    }

    fun preview(data: FitnessData, start: LocalDate, end: LocalDate, slots: Map<Int, String>, today: LocalDate = LocalDate.now()): List<Day> {
        require(start >= today) { "组合周排期只能从今天或未来开始，旧日期保持原样" }
        require(end >= start && end <= start.plusDays(83)) { "请选择不超过 12 周的起止日期" }
        require(slots.isNotEmpty() && slots.keys.all { it in 1..7 }) { "请至少安排一个星期" }
        require(data.templates.none { it.id == REST }) { "模板标识使用了保留值" }
        val templates = data.templates.associateBy { it.id }
        require(slots.values.all { it == REST || templates[it] != null }) { "所选模板已删除，请重新选择" }
        return generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.mapNotNull { day ->
            slots[day.dayOfWeek.value]?.let { assignment -> Day(day.toString(), assignment, if (assignment == REST) "休息日" else templates.getValue(assignment).name) }
        }.toList().also { require(it.isNotEmpty()) { "所选日期范围没有已安排的星期" } }
    }

    fun apply(data: FitnessData, start: LocalDate, end: LocalDate, slots: Map<Int, String>, choices: Map<String, ConflictChoice>, batch: String, today: LocalDate = LocalDate.now()): FitnessData {
        val days = preview(data, start, end, slots, today)
        require(batch.isNotBlank() && choices.keys.all { key -> days.any { it.date == key } } && choices.values.all { it != ConflictChoice.APPEND }) { "排期确认不合法，请重新预览" }
        return days.fold(data) { result, day ->
            if (result.settings.sources.any { it.date == day.date && it.batchId == batch } || unchanged(result, day)) result
            else if (result.plan(day.date) != null && choices[day.date] != ConflictChoice.REPLACE) result
            else {
                require(result.plan(day.date)?.exercises.orEmpty().none { result.execution(it.id) != null }) { "${day.date} 已有实际记录，保留原安排" }
                val next = if (day.assignment == REST) PlanOperations.rest(result, day.date, true)
                    else data.templates.first { it.id == day.assignment }.let { PlanOperations.apply(result, day.date, it.exercises, it.name, ConflictChoice.REPLACE) }
                next.copy(settings = next.settings.copy(sources = next.settings.sources.filterNot { it.date == day.date } + PlanSource(day.date, day.assignment, batch)))
            }
        }
    }
}

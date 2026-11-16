package com.xieqinglin.fitness.domain

fun Values.stableSets(scope: String) = copy(sets = sets.mapIndexed { index, set -> set.copy(id = set.id.ifBlank { "legacy:$scope:$index" }) })

data class SideProgress(val left: List<String>, val right: List<String>, val completed: List<Int>)
fun sideProgress(actual: Values, status: ExecutionStatus, left: List<String>, right: List<String>): SideProgress {
    if (actual.repetitionMode != RepetitionMode.EACH_SIDE || status == ExecutionStatus.SKIPPED) return SideProgress(emptyList(), emptyList(), emptyList())
    val ids = actual.sets.map { it.id }
    require(ids.all(String::isNotBlank) && ids.distinct().size == ids.size) { "每侧确认需要稳定的训练组标识" }
    require((left + right).all { it in ids }) { "训练组已变更，请重新确认" }
    val l = if (status == ExecutionStatus.DONE) ids else ids.filter { it in left }
    val r = if (status == ExecutionStatus.DONE) ids else ids.filter { it in right }
    return SideProgress(l, r, ids.indices.filter { ids[it] in l && ids[it] in r })
}

fun Execution.sideProgressLabel(): String = if (actual.repetitionMode == RepetitionMode.EACH_SIDE)
    "左侧已确认 ${leftCompletedSetIds.size} 组 / 右侧已确认 ${rightCompletedSetIds.size} 组" else ""

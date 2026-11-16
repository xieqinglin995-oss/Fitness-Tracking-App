package com.xieqinglin.fitness.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xieqinglin.fitness.domain.*
import com.xieqinglin.fitness.presentation.FitnessViewModel
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable fun WeeklyScheduleDialog(data: FitnessData, vm: FitnessViewModel, busy: Boolean, onDismiss: () -> Unit) {
    var start by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var end by rememberSaveable { mutableStateOf(LocalDate.now().plusDays(13).toString()) }
    var slots by rememberSaveable { mutableStateOf(emptyMap<Int, String>()) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var choices by rememberSaveable { mutableStateOf(emptyMap<String, String>()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val batch = rememberSaveable { newId() }
    val rows = runCatching { WeeklySchedules.preview(data, LocalDate.parse(start), LocalDate.parse(end), slots) }.getOrNull()
    fun reset() { preview = false; choices = emptyMap(); error = null }
    FormDialog("组合周排期", busy, onDismiss, dirty = slots.isNotEmpty()) {
        Text("把跑步、力量和休息安排在同一张周表中，再一起续排。只生成今天及以后的日期，默认保留已有安排。", style = MaterialTheme.typography.bodySmall)
        if (!preview) {
        val strength = data.templates.firstOrNull { it.exercises.isNotEmpty() && it.exercises.all { e -> e.kind == ExerciseKind.STRENGTH } }
        val cardio = data.templates.firstOrNull { it.exercises.isNotEmpty() && it.exercises.all { e -> e.kind != ExerciseKind.STRENGTH } }
        TextButton(onClick = { slots = (1..7).associateWith { day -> if (day == 7) WeeklySchedules.REST else if (day % 2 == 1) cardio!!.id else strength!!.id }; reset() }, enabled = !busy && strength != null && cardio != null) { Text("套用跑步＋力量交替示例") }
        if (strength == null || cardio == null) Text("可先建立力量和有氧模板，也可以在下方自由选择已有模板。", style = MaterialTheme.typography.bodySmall)
        listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日").forEachIndexed { i, label ->
            var menu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, Modifier.width(48.dp))
                Box(Modifier.weight(1f)) {
                    val current = slots[i + 1]
                    OutlinedButton(onClick = { menu = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (current == WeeklySchedules.REST) "休息日" else data.templates.find { it.id == current }?.name ?: "不安排")
                    }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("不安排") }, onClick = { slots = slots - (i + 1); menu = false; reset() })
                        DropdownMenuItem(text = { Text("休息日") }, onClick = { slots = slots + (i + 1 to WeeklySchedules.REST); menu = false; reset() })
                        data.templates.forEach { t -> DropdownMenuItem(text = { Text(t.name) }, onClick = { slots = slots + (i + 1 to t.id); menu = false; reset() }) }
                    }
                }
            }
        }
        DateField(start, { start = it; reset() }, "开始日期")
        DateField(end, { end = it; reset() }, "结束日期")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(1L, 2L, 4L).forEach { weeks ->
            TextButton(onClick = { runCatching { LocalDate.parse(start).plusWeeks(weeks).minusDays(1).toString() }.onSuccess { end = it; reset() } }, enabled = !busy) { Text("续排 $weeks 周") }
        } }
        } else {
            Text("$start 至 $end", style = MaterialTheme.typography.titleSmall)
            Text(slots.entries.sortedBy { it.key }.joinToString("；") { (day, id) ->
                "周${"一二三四五六日"[day - 1]}：" + if (id == WeeklySchedules.REST) "休息" else data.templates.find { it.id == id }?.name.orEmpty()
            }, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { reset() }, enabled = !busy) { Text("返回修改周安排") }
        }
        ErrorText(error)
        if (!preview) Button(onClick = {
            runCatching { WeeklySchedules.preview(data, LocalDate.parse(start), LocalDate.parse(end), slots) }
                .onSuccess { preview = true; error = null }.onFailure { error = it.message ?: "请核对排期" }
        }, enabled = !busy) { Text("预览组合日期") }
        else {
            Text("${rows?.size ?: 0} 个日期 · 冲突默认保留 · 已有实际的日期受到保护", style = MaterialTheme.typography.titleSmall)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rows.orEmpty(), key = { it.date }) { day ->
                    val existing = data.plan(day.date)
                    val protected = existing?.exercises.orEmpty().any { data.execution(it.id) != null }
                    Column {
                        Text("${day.date} · ${day.label}")
                        Text(if (existing == null) "新建" else if (protected) "已有实际记录，仅保留原安排" else "已有：${if (existing.rest) "休息日" else existing.name}", style = MaterialTheme.typography.bodySmall)
                        if (existing != null && !protected) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(ConflictChoice.SKIP to "保留原安排", ConflictChoice.REPLACE to "替换此日期").forEach { (choice, label) ->
                                FilterChip((choices[day.date] ?: "SKIP") == choice.name, { choices = choices + (day.date to choice.name) }, label = { Text(label) }, enabled = !busy)
                            }
                        }
                    }
                }
            }
            Button(onClick = { vm.change("组合周计划已生成", onDismiss) { current -> WeeklySchedules.apply(current, LocalDate.parse(start), LocalDate.parse(end), slots, choices.mapValues { ConflictChoice.valueOf(it.value) }, batch) } }, enabled = !busy && !rows.isNullOrEmpty()) { Text("确认生成组合周计划") }
        }
        TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
    }
}

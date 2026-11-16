package com.xieqinglin.fitness.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import com.xieqinglin.fitness.backup.fitnessJson
import com.xieqinglin.fitness.domain.*
import com.xieqinglin.fitness.presentation.FitnessViewModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.time.LocalDate

@Composable fun WeightForm(data: FitnessData, original: WeightEntry?, initialDate: String, vm: FitnessViewModel, busy: Boolean, onDismiss: () -> Unit) {
    var unitName by rememberSaveable { mutableStateOf(data.settings.unit.name) }
    val unit = WeightUnit.valueOf(unitName)
    var date by rememberSaveable { mutableStateOf(original?.date ?: initialDate) }
    var number by rememberSaveable { mutableStateOf(original?.let { formatWeight(it.grams, unit) } ?: "") }
    var exactGrams by rememberSaveable { mutableStateOf(original?.grams) }
    var selectionStart by rememberSaveable { mutableIntStateOf(0) }
    var selectionEnd by rememberSaveable { mutableIntStateOf(number.length) }
    var note by rememberSaveable { mutableStateOf(original?.note ?: "") }
    var details by rememberSaveable { mutableStateOf(initialDate != LocalDate.now().toString()) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var overwrite by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    fun save(allowOverwrite: Boolean) {
        try {
            Rules.pastDate(date)
            val grams = WeightInput(number, unit, exactGrams).grams()
            require(note.length <= 500) { "备注不能超过 500 字" }
            if (data.weights.any { it.date == date && it.id != original?.id } && !allowOverwrite) { overwrite = true; return }
            val entry = WeightEntry(original?.id ?: newId(), date, grams, note, original?.createdAt ?: now())
            vm.action(onSuccess = onDismiss) { vm.repository.saveWeight(entry, original?.id, allowOverwrite, unit) }
        } catch (e: IllegalArgumentException) { error = e.message }
    }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val prior = data.weights.filter { it.date <= date && it.id != original?.id }.maxByOrNull { it.date }
    val currentGrams = runCatching { WeightInput(number, unit, exactGrams).grams() }.getOrNull()
    val dirty = if (original == null) number.isNotBlank() || note.isNotBlank() || date != initialDate
        else currentGrams != original.grams || date != original.date || note != original.note || unit != data.settings.unit
    fun use(input: WeightInput) { unitName = input.unit.name; number = input.text; exactGrams = input.exactGrams; selectionStart = 0; selectionEnd = number.length; error = null }
    FormDialog(if (original == null) "记录体重" else "编辑体重", busy, onDismiss, dirty = dirty) {
        LaunchedEffect(Unit) { focus.requestFocus(); keyboard?.show() }
        Text("记录归属日期：$date" + if (date == LocalDate.now().toString()) " · 今天" else "", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (original == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0L to "今天", 1L to "昨天", 2L to "前天").forEach { (offset, label) ->
                FilterChip(date == LocalDate.now().minusDays(offset).toString(), { date = LocalDate.now().minusDays(offset).toString(); error = null }, enabled = !busy, label = { Text(label) })
            }
        }
        if (original == null && data.weights.any { it.date == date }) Text("该日已有记录；保存前会再次要求确认覆盖。", style = MaterialTheme.typography.bodySmall)
        UnitSelector(unit, !busy) { next ->
            try {
                val converted = WeightInput(number, unit, exactGrams).switchTo(next)
                use(converted)
            } catch (e: IllegalArgumentException) { error = "请先修正数值，再切换单位：${e.message}" }
        }
        OutlinedTextField(TextFieldValue(number, TextRange(selectionStart.coerceIn(0, number.length), selectionEnd.coerceIn(0, number.length))), {
            if (it.text != number) exactGrams = null
            number = it.text; selectionStart = it.selection.start; selectionEnd = it.selection.end; error = null
        }, label = { Text("体重 · ${unit.label}") }, singleLine = true,
            textStyle = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (!busy) save(false) }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus))
        Text(WeightInput(number, unit, exactGrams).equivalent()?.let { "换算为 $it · 保存后记住所选体重单位" }
            ?: "1 公斤 = 2 斤 · 切换单位自动换算数值", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { use(WeightInput(number, unit, exactGrams).adjust(-1)) }, enabled = !busy && currentGrams != null && currentGrams > 100) { Text("−0.1") }
            if (prior != null) TextButton(onClick = { use(WeightInput(formatWeight(prior.grams, unit), unit, prior.grams)) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("沿用上次") }
            OutlinedButton(onClick = { use(WeightInput(number, unit, exactGrams).adjust(1)) }, enabled = !busy && currentGrams != null && currentGrams < Long.MAX_VALUE - 100) { Text("+0.1") }
        }
        if (prior != null && currentGrams != null) Text("较 ${prior.date}：${formatDelta(currentGrams.toDouble() - prior.grams, unit)} ${unit.label}", style = MaterialTheme.typography.bodySmall)
        if (prior != null && currentGrams != null && kotlin.math.abs(currentGrams - prior.grams) > 3000 && runCatching { LocalDate.parse(prior.date).plusDays(7) >= LocalDate.parse(date) }.getOrDefault(false))
            Text("与最近记录差异较大，可以核对一下单位和数字。确认无误后照常保存。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        TextButton(onClick = { details = !details }, enabled = !busy) { Text(if (details) "收起日期与备注" else "修改日期 / 添加备注") }
        if (details) {
            DateField(date, { date = it; error = null }, allowFuture = false)
            OutlinedTextField(note, { note = it }, label = { Text("备注（可选，最多 500 字）") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
        }
        ErrorText(error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (original != null) TextButton(onClick = { deleting = true }, enabled = !busy) { Text("删除", color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
            Button(onClick = { save(false) }, enabled = !busy) { Text(if (busy) "保存中…" else "保存") }
        }
    }
    if (overwrite) ConfirmDialog("覆盖该日期体重？", "$date 已有 ${data.weights.find { it.date == date }?.let { formatWeight(it.grams, unit) }} ${unit.label}，确认后将替换为 $number ${unit.label}。", "覆盖", busy,
        { overwrite = false }, { overwrite = false; save(true) })
    if (deleting && original != null) ConfirmDialog("删除体重记录？", "将删除 ${original.date} 的记录，图表与统计会同步更新。", "删除", busy,
        { deleting = false }, { vm.change("已删除", onDismiss) { it.copy(weights = it.weights.filterNot { w -> w.id == original.id }) } })
}

@Serializable internal data class ValuesDraft(
    val reps: List<String> = listOf("10"), val loads: List<String> = listOf(""),
    val minutes: String = "", val km: String = "",
    val ids: List<String> = emptyList(), val exactLoads: List<Long?> = emptyList(),
    val exactSeconds: Double? = null,
    val repetitionMode: RepetitionMode = RepetitionMode.TOTAL, val rightReps: List<String> = emptyList(),
    val loadModes: List<LoadMode> = emptyList(),
) {
    fun parse(kind: ExerciseKind, unit: WeightUnit, actual: Boolean): Values {
        val value = when (kind) {
            ExerciseKind.STRENGTH -> Values(sets = reps.mapIndexed { i, text ->
                val count = if (actual && text.isBlank()) 0 else text.toIntOrNull()
                require(count != null && ((actual && text.isBlank()) || Regex("[0-9]+").matches(text))) { "第 ${i + 1} 组次数须为整数" }
                val load = loads[i].takeIf { it.isNotBlank() }?.let { text ->
                    exactLoads.getOrNull(i)?.takeIf { formatWeight(it, unit) == text } ?: Rules.weight(text, unit, true)
                }
                val right = if (repetitionMode == RepetitionMode.EACH_SIDE) {
                    val textRight = right(i)
                    require(Regex("[0-9]+").matches(textRight) || (actual && textRight.isBlank())) { "第 ${i + 1} 组右侧次数须为整数" }
                    if (actual && textRight.isBlank()) 0 else textRight.toIntOrNull().also { require(it != null) { "右侧次数过大" } }
                } else null
                val mode = loadMode(i)
                SetValue(count, load, rowIds()[i], right, mode)
            }, repetitionMode = repetitionMode)
            ExerciseKind.DURATION -> Values(seconds = exactSeconds?.takeIf { durationInput(it) == minutes } ?: parseDuration(minutes))
            ExerciseKind.DISTANCE -> {
                require(minutes.isBlank() || parseDuration(minutes) != null) { "请输入有效时长" }
                Values(seconds = minutes.takeIf { it.isNotBlank() }?.let { exactSeconds?.takeIf { durationInput(it) == minutes } ?: parseDuration(it) }, kilometers = km.toDoubleOrNull())
            }
        }
        Rules.values(kind, value, actual)
        return value
    }
    fun rowIds() = reps.indices.map { ids.getOrNull(it) ?: "draft:$it" }
    fun right(index: Int) = rightReps.getOrNull(index) ?: reps[index]
    fun loadMode(index: Int) = if (loads[index].isNotBlank()) LoadMode.EXTERNAL else loadModes.getOrNull(index) ?: LoadMode.UNSPECIFIED
    fun withLoadMode(index: Int, mode: LoadMode) = copy(loadModes = reps.indices.map { if (it == index) mode else loadMode(it) },
        loads = loads.mapIndexed { i, old -> if (i == index && mode != LoadMode.EXTERNAL) "" else old },
        exactLoads = reps.indices.map { if (it == index && mode != LoadMode.EXTERNAL) null else exactLoads.getOrNull(it) })
    fun withCountMode(mode: RepetitionMode) = if (mode == repetitionMode) this else copy(repetitionMode = mode, rightReps = if (mode == RepetitionMode.EACH_SIDE) reps.toList() else emptyList())
    fun withRight(index: Int, text: String) = copy(rightReps = reps.indices.map { if (it == index) text else right(it) })
    fun append(index: Int? = null) = copy(reps = reps + (index?.let { reps[it] } ?: ""),
        loads = loads + (index?.let { loads[it] } ?: ""), ids = rowIds() + newId(),
        exactLoads = reps.indices.map { exactLoads.getOrNull(it) } + index?.let { exactLoads.getOrNull(it) },
        rightReps = reps.indices.map { right(it) } + (index?.let { right(it) } ?: ""),
        loadModes = reps.indices.map { loadMode(it) } + (index?.let { loadMode(it) } ?: loadMode(0)))
    fun remove(index: Int) = copy(reps = reps.filterIndexed { i, _ -> i != index }, loads = loads.filterIndexed { i, _ -> i != index },
        ids = rowIds().filterIndexed { i, _ -> i != index }, exactLoads = reps.indices.filter { it != index }.map { exactLoads.getOrNull(it) },
        rightReps = reps.indices.filter { it != index }.map { right(it) }, loadModes = reps.indices.filter { it != index }.map { loadMode(it) })
    fun copyRow(from: Int, to: Int) = copy(reps = reps.mapIndexed { i, old -> if (i == to) reps[from] else old },
        loads = loads.mapIndexed { i, old -> if (i == to) loads[from] else old },
        exactLoads = reps.indices.map { if (it == to) exactLoads.getOrNull(from) else exactLoads.getOrNull(it) },
        rightReps = reps.indices.map { if (it == to) right(from) else right(it) }, loadModes = reps.indices.map { if (it == to) loadMode(from) else loadMode(it) })
    fun useSet(index: Int, set: SetValue, unit: WeightUnit) = copy(reps = reps.mapIndexed { i, old -> if (i == index) set.reps.toString() else old },
        loads = loads.mapIndexed { i, old -> if (i == index) set.loadGrams?.let { formatWeight(it, unit) }.orEmpty() else old },
        exactLoads = reps.indices.map { if (it == index) set.loadGrams else exactLoads.getOrNull(it) },
        rightReps = reps.indices.map { if (it == index) (set.rightReps ?: set.reps).toString() else right(it) },
        loadModes = reps.indices.map { if (it == index) set.loadMode else loadMode(it) })
    companion object {
        fun from(values: Values?, unit: WeightUnit, scope: String = "") = ValuesDraft(
            reps = values?.sets?.takeIf { it.isNotEmpty() }?.map { it.reps.toString() } ?: listOf("10"),
            loads = values?.sets?.takeIf { it.isNotEmpty() }?.map { it.loadGrams?.let { g -> formatWeight(g, unit) } ?: "" } ?: listOf(""),
            minutes = values?.seconds?.let(::durationInput) ?: "",
            km = values?.kilometers?.let(::formatNumber) ?: "",
            ids = values?.sets?.takeIf { it.isNotEmpty() }?.mapIndexed { i, set -> set.id.ifBlank { "legacy:$scope:$i" } } ?: listOf("legacy:$scope:0"),
            exactLoads = values?.sets?.map { it.loadGrams }.orEmpty(),
            exactSeconds = values?.seconds,
            repetitionMode = values?.repetitionMode ?: RepetitionMode.TOTAL,
            rightReps = values?.sets?.map { (it.rightReps ?: it.reps).toString() }.orEmpty(),
            loadModes = values?.sets?.map { it.loadMode }.orEmpty(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ValuesFields(kind: ExerciseKind, unit: WeightUnit, draft: ValuesDraft,
    completed: List<Int>? = null, onToggle: ((Int) -> Unit)? = null, enabled: Boolean = true, onChange: (ValuesDraft) -> Unit) {
    when (kind) {
        ExerciseKind.STRENGTH -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(draft.repetitionMode == RepetitionMode.TOTAL, { onChange(draft.withCountMode(RepetitionMode.TOTAL)) }, enabled = enabled, label = { Text("普通次数") })
                FilterChip(draft.repetitionMode == RepetitionMode.EACH_SIDE, { onChange(draft.withCountMode(RepetitionMode.EACH_SIDE)) }, enabled = enabled, label = { Text("左右各计") })
            }
            Text(if (draft.repetitionMode == RepetitionMode.EACH_SIDE) "分别填写左右次数；切换到此模式时，右侧先带入左侧数值，请核对。旧记录不会自动换算。" else "原次数保持原意；如需区分左右，请主动选择左右各计并核对。", style = MaterialTheme.typography.bodySmall)
            if (draft.loads.all(String::isBlank) && draft.reps.indices.any { draft.loadMode(it) != LoadMode.BODYWEIGHT }) TextButton(onClick = { onChange(draft.reps.indices.fold(draft) { current, index -> current.withLoadMode(index, LoadMode.BODYWEIGHT) }) }, enabled = enabled) { Text("全部设为自重") }
            draft.reps.forEachIndexed { index, value ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (completed != null) Checkbox(index in completed, { onToggle?.invoke(index) }, enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = "完成第${index + 1}组" })
                    AdaptiveInputPair(first = { field -> OutlinedTextField(value, { text -> onChange(draft.copy(reps = draft.reps.mapIndexed { i, s -> if (i == index) text else s })) },
                        enabled = enabled && completed?.contains(index) != true, label = { Text("${index + 1}组${if (draft.repetitionMode == RepetitionMode.EACH_SIDE) "左侧" else ""}次数") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = field) },
                        second = { field -> if (draft.repetitionMode == RepetitionMode.EACH_SIDE) OutlinedTextField(draft.right(index), { onChange(draft.withRight(index, it)) },
                            enabled = enabled && completed?.contains(index) != true, label = { Text("${index + 1}组右侧次数") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = field)
                        else LoadField(draft, index, unit, enabled && completed?.contains(index) != true, field, onChange) })
                    if (draft.repetitionMode == RepetitionMode.EACH_SIDE) LoadField(draft, index, unit, enabled && completed?.contains(index) != true, Modifier.fillMaxWidth(), onChange)
                    if (completed == null && draft.reps.size > 1) TextButton(onClick = { onChange(draft.remove(index)) }, modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 56.dp)) { Text("删") }
                }
            }
            if (completed == null) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onChange(draft.append(0)) }, enabled = draft.reps.size < 100) { Text("＋ 添加一组") }
                TextButton(onClick = { onChange(draft.reps.indices.fold(draft) { value, index -> value.copyRow(0, index) }) }) { Text("首组复制到全部") }
            }
        }
        ExerciseKind.DURATION -> DurationFields(draft.minutes) { onChange(draft.copy(minutes = it, exactSeconds = null)) }
        ExerciseKind.DISTANCE -> {
            OutlinedTextField(draft.km, { onChange(draft.copy(km = it)) }, label = { Text("距离 · km") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
            DurationFields(draft.minutes, optional = true) { onChange(draft.copy(minutes = it, exactSeconds = null)) }
        }
    }
}

@Composable internal fun LoadField(draft: ValuesDraft, index: Int, unit: WeightUnit, enabled: Boolean, modifier: Modifier = Modifier, onChange: (ValuesDraft) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(modifier) {
        Box {
            TextButton(onClick = { menu = true }, enabled = enabled) { Text("${index + 1}组 · ${draft.loadMode(index).label} ▾") }
            DropdownMenu(menu, { menu = false }) { LoadMode.entries.forEach { mode -> DropdownMenuItem(text = { Text(mode.label) }, onClick = { onChange(draft.withLoadMode(index, mode)); menu = false }) } }
        }
        if (draft.loadMode(index) == LoadMode.EXTERNAL) OutlinedTextField(draft.loads[index], { text -> onChange(draft.copy(loads = draft.loads.mapIndexed { i, old -> if (i == index) text else old },
            exactLoads = draft.reps.indices.map { if (it == index) null else draft.exactLoads.getOrNull(it) })) },
            label = { Text("负重 · ${unit.label}") }, enabled = enabled, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
    }
}

@Composable internal fun DurationFields(value: String, optional: Boolean = false, onChange: (String) -> Unit) {
    val parts = value.split(":")
    val minutes = parts.first(); val seconds = parts.getOrNull(1).orEmpty()
    Text(if (optional) "运动用时（可选）" else "运动用时", style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(minutes, { onChange(if (seconds.isBlank()) it else "$it:$seconds") }, label = { Text("分钟") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
        OutlinedTextField(seconds, { onChange(if (it.isBlank()) minutes else "$minutes:$it") }, label = { Text("秒") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), modifier = Modifier.weight(1f))
    }
}

@Composable fun ExerciseForm(original: Exercise?, unit: WeightUnit, busy: Boolean, temporary: Boolean = false, onDismiss: () -> Unit, seed: Exercise? = null, onSave: (Exercise) -> Unit) {
    val initial = original ?: seed
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var kindName by rememberSaveable { mutableStateOf((initial?.kind ?: ExerciseKind.STRENGTH).name) }
    val kind = ExerciseKind.valueOf(kindName)
    var note by rememberSaveable { mutableStateOf(initial?.note ?: "") }
    var draftText by rememberSaveable { mutableStateOf(fitnessJson.encodeToString(ValuesDraft.from(initial?.target, unit))) }
    val draft = fitnessJson.decodeFromString<ValuesDraft>(draftText)
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    FormDialog(if (original == null) "添加训练项目" else "编辑计划目标", busy, onDismiss,
        dirty = if (original == null) name.isNotBlank() || note.isNotBlank() || draft != ValuesDraft.from(initial?.target, unit)
            else name != original.name || kind != original.kind || note != original.note || draft != ValuesDraft.from(original.target, unit)) {
        OutlinedTextField(name, { name = it }, label = { Text("项目名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (name.isBlank()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("深蹲", "拉伸", "跑步").forEach { suggestion -> SuggestionChip(onClick = {
                val preset = ExercisePresets.all.first { it.name == suggestion }
                name = preset.name; kindName = preset.kind.name; draftText = fitnessJson.encodeToString(ValuesDraft.from(preset.target, unit))
            }, label = { Text(suggestion) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExerciseKind.entries.forEach { type -> FilterChip(kind == type, { kindName = type.name }, label = { Text(type.label) }) }
        }
        ExerciseGuideButton(name, kind, enabled = !busy)
        ValuesFields(kind, unit, draft) { draftText = fitnessJson.encodeToString(it); error = null }
        OutlinedTextField(note, { note = it }, label = { Text("备注（可选）") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
        ErrorText(error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
            Button(onClick = {
                try {
                    val definition = if (original != null && kind == original.kind) original.definitionId
                        else initial?.definitionId?.takeIf { kind == initial.kind } ?: newId()
                    val exercise = Exercise(original?.id ?: newId(), name.trim(), kind, draft.parse(kind, unit, false), note, original?.temporary ?: temporary, definition)
                    Rules.exercise(exercise)
                    onSave(exercise)
                } catch (e: IllegalArgumentException) { error = e.message }
            }, enabled = !busy) { Text("保存项目") }
        }
    }
}

@Composable fun ExecutionForm(date: String, item: Exercise, existing: Execution?, vm: FitnessViewModel, unit: WeightUnit, busy: Boolean, onDismiss: () -> Unit) {
    var draftText by rememberSaveable { mutableStateOf(fitnessJson.encodeToString(ValuesDraft.from(existing?.actual ?: item.target, unit))) }
    var statusName by rememberSaveable { mutableStateOf((existing?.status ?: ExecutionStatus.DRAFT).name) }
    var reason by rememberSaveable { mutableStateOf(existing?.skipReason ?: "") }
    var executionNote by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val draft = fitnessJson.decodeFromString<ValuesDraft>(draftText)
    val status = ExecutionStatus.valueOf(statusName)
    val screen by vm.state.collectAsStateWithLifecycle()
    val activityClock by vm.activityTimer.collectAsStateWithLifecycle()
    val previous = screen.data.previousExecution(item, date)
    FormDialog("记录实际 · ${existing?.nameSnapshot ?: item.name}", busy, onDismiss,
        dirty = draft != ValuesDraft.from(existing?.actual ?: item.target, unit) || status != (existing?.status ?: ExecutionStatus.DRAFT) || reason != existing?.skipReason.orEmpty() || executionNote != existing?.note.orEmpty()) {
        Text("训练归属日期：$date", style = MaterialTheme.typography.titleSmall)
        Text("计划目标：${item.target.description(item.kind, unit)}", style = MaterialTheme.typography.bodyMedium)
        ExerciseGuideButton(item.name, item.kind, enabled = !busy)
        if (existing != null && existing.targetSnapshot != item.target) Text("开始记录时目标：${existing.targetSnapshot.description(existing.kindSnapshot, unit)}")
        Text(if (existing == null) "下方实际值默认使用计划目标，请核对或修改，再明确选择状态。" else "实际与目标分别保存，可修正或撤销完成状态。", style = MaterialTheme.typography.bodySmall)
        if (existing == null && previous != null) {
            Text("上次 ${previous.date}：${previous.actual.summary(previous.kindSnapshot, unit)}", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { draftText = fitnessJson.encodeToString(ValuesDraft.from(previous.actual, unit)); error = null }, enabled = !busy) { Text("使用上次实际") }
        }
        ValuesFields(item.kind, unit, draft) { draftText = fitnessJson.encodeToString(it); error = null }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(ExecutionStatus.DRAFT to "进行中", ExecutionStatus.DONE to "完成", ExecutionStatus.SKIPPED to "跳过").forEach { (s, label) ->
                FilterChip(status == s, { statusName = s.name }, label = { Text(label) })
            }
        }
        if (draft.repetitionMode == RepetitionMode.EACH_SIDE && status == ExecutionStatus.DONE)
            Text("保存为完成会确认所有组的左右两侧；只完成一侧请选进行中，再到训练模式逐侧确认。", style = MaterialTheme.typography.bodySmall)
        if (status == ExecutionStatus.SKIPPED) OutlinedTextField(reason, { reason = it }, label = { Text("跳过原因（可选）") }, modifier = Modifier.fillMaxWidth())
        if (status == ExecutionStatus.SKIPPED && activityClock.exerciseId == item.id)
            Text("保存跳过状态会清除该动作尚未填入的计时。", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(executionNote, { executionNote = it }, label = { Text("本次备注（可选）") }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
        ErrorText(error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (existing != null) TextButton(onClick = { deleting = true }, enabled = !busy) { Text("删除实际") }
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
            Button(onClick = {
                try {
                    Rules.pastDate(date)
                    val value = draft.parse(item.kind, unit, true)
                    require(reason.length <= 500) { "跳过原因不能超过 500 字" }
                    if (status == ExecutionStatus.DONE) vm.validateActivityTime(item, value)
                    vm.action(onSuccess = { if (status != ExecutionStatus.DRAFT && vm.activityTimer.value.exerciseId == item.id) vm.clearActivity(); onDismiss() }) { vm.repository.saveExecution(date, item, value, status, reason, note = executionNote) }
                } catch (e: IllegalArgumentException) { error = e.message }
            }, enabled = !busy) { Text("确认保存") }
        }
    }
    if (deleting && existing != null) ConfirmDialog("删除实际训练记录？", "删除 $date 的该项目实际值与完成状态，计划目标会保留。", "删除", busy,
        { deleting = false }, { vm.change("实际记录已删除", onDismiss) { it.copy(executions = it.executions.filterNot { e -> e.id == existing.id }) } })
}

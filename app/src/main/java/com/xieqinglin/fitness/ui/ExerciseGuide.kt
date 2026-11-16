package com.xieqinglin.fitness.ui

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.xieqinglin.fitness.domain.*
import kotlinx.coroutines.isActive

@Composable fun ExerciseGuideButton(name: String, kind: ExerciseKind, enabled: Boolean = true) {
    val guide = ExerciseGuides.find(name, kind) ?: return
    var open by rememberSaveable(name, kind) { mutableStateOf(false) }
    TextButton(onClick = { open = true }, enabled = enabled) {
        Icon(Icons.Outlined.PlayCircle, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("查看动作示意")
    }
    if (open) ExerciseGuideDialog(guide) { open = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun ExerciseGuideDialog(guide: ExerciseGuide, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val uriHandler = LocalUriHandler.current
    val automatic = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    var playing by rememberSaveable(guide.motion) { mutableStateOf(automatic) }
    var slow by rememberSaveable(guide.motion) { mutableStateOf(false) }
    var phase by rememberSaveable(guide.motion) { mutableFloatStateOf(0f) }
    val step by remember(guide.motion) { derivedStateOf { (phase * guide.steps.size).toInt().coerceIn(0, guide.steps.lastIndex) } }
    var sourceError by remember { mutableStateOf(false) }
    LaunchedEffect(playing, slow, guide.motion, owner) {
        if (playing) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous: Long? = null
            while (isActive) withFrameNanos { frame ->
                previous?.let { phase = (phase + (frame - it) / 1_000_000f / guide.cycleMillis / (if (slow) 2f else 1f)) % 1f }
                previous = frame
            }
        }
    }
    FormDialog("动作示意 · ${guide.name}", false, onDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(guide.subtitle, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "关闭动作示意") }
        }
        ExerciseIllustration(guide, { phase })
        LinearProgressIndicator(progress = { phase }, modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilledTonalButton(onClick = { playing = !playing }) {
                Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null)
                Text(if (playing) "暂停示意" else "播放示意")
            }
            FilterChip(slow, { slow = !slow }, label = { Text("慢速") })
            IconButton(onClick = { playing = false; phase = ((step + guide.steps.size - 1) % guide.steps.size).toFloat() / guide.steps.size }) { Icon(Icons.Outlined.SkipPrevious, "上一步示意") }
            IconButton(onClick = { playing = false; phase = ((step + 1) % guide.steps.size).toFloat() / guide.steps.size }) { Icon(Icons.Outlined.SkipNext, "下一步示意") }
        }
        Text("步骤 ${step + 1} / ${guide.steps.size} · ${guide.steps[step].title}", style = MaterialTheme.typography.titleMedium)
        Text(guide.steps[step].cue)
        Text(guide.checks, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("离线原创示意，播放速度不代表训练节奏。以可控、无痛的幅度练习。", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { sourceError = runCatching { uriHandler.openUri(guide.sourceUrl) }.isFailure }) { Text("参考资料：${guide.sourceName}") }
        if (sourceError) ErrorText("未找到浏览器，可稍后查看参考资料。")
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("返回记录") }
    }
}

@Composable private fun ExerciseIllustration(guide: ExerciseGuide, phase: () -> Float) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val ground = MaterialTheme.colorScheme.outlineVariant
    val body = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.fillMaxWidth().aspectRatio(400f / 260).clip(RoundedCornerShape(18.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .semantics { contentDescription = "${guide.name}动作示意；可通过步骤文字和上一步、下一步了解动作" }) {
        val scale = size.width / 400f
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            fun GuidePoint.offset() = Offset(x, y)
            fun limb(points: List<GuidePoint>, color: androidx.compose.ui.graphics.Color) {
                points.zipWithNext().forEach { (a, b) -> drawLine(color, a.offset(), b.offset(), 9f, StrokeCap.Round) }
                points.drop(1).dropLast(1).forEach { drawCircle(color, 5.5f, it.offset()) }
            }
            drawLine(ground, Offset(18f, 242f), Offset(382f, 242f), 2f, StrokeCap.Round)
            val pose = guidePose(guide.motion, phase())
            limb(pose.leftLeg, secondary.copy(alpha = .65f)); limb(pose.leftArm, secondary.copy(alpha = .65f))
            drawLine(body, pose.shoulder.offset(), pose.hip.offset(), 13f, StrokeCap.Round)
            drawLine(body, pose.shoulder.offset(), pose.head.offset(), 7f, StrokeCap.Round)
            limb(pose.rightLeg, primary); limb(pose.rightArm, primary)
            drawCircle(body, 12f, pose.head.offset(), style = Stroke(width = 6f))
            drawCircle(primary, 5f, pose.hip.offset())
        }
    }
}

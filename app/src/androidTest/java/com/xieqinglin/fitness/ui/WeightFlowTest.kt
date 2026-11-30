package com.xieqinglin.fitness.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.xieqinglin.fitness.MainActivity
import com.xieqinglin.fitness.FitnessApplication
import com.xieqinglin.fitness.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class WeightFlowTest {
    @Test fun reopeningWeeklyScheduleCanActuallyChangeThisWeeksUnstartedTraining() {
        val today = java.time.LocalDate.now()
        val run = Exercise(name = "跑步", kind = ExerciseKind.DURATION, target = Values(seconds = 1800.0))
        val squat = Exercise(name = "深蹲", kind = ExerciseKind.STRENGTH, target = Values(sets = listOf(SetValue(12))))
        val templates = listOf(WorkoutTemplate(name = "有氧模板", exercises = listOf(run)), WorkoutTemplate(name = "力量模板", exercises = listOf(squat)))
        val originalPlan = DailyPlan(date = today.toString(), exercises = listOf(run))
        val actual = Execution(date = today.toString(), exerciseId = run.id, nameSnapshot = run.name, kindSnapshot = run.kind, targetSnapshot = run.target, actual = run.target, status = ExecutionStatus.DRAFT)
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(originalPlan), executions = listOf(actual), templates = templates) } }
        compose.onNodeWithText("计划").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("组合周排期").fetchSemanticsNodes().isNotEmpty() }
        fun openWeek() {
            // A database write can finish before the previous dialog's success callback dismisses it.
            compose.waitUntil(10_000) { compose.onAllNodesWithText("确认生成组合周计划").fetchSemanticsNodes().isEmpty() }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("组合周安排已保存").fetchSemanticsNodes().isEmpty() }
            compose.onNode(hasText("组合周排期") and hasClickAction()).performScrollTo().performClick()
            compose.onNodeWithText("套用跑步＋力量交替示例").performScrollTo().performClick()
            compose.onNodeWithText("续排 1 周").performScrollTo().performClick()
        }
        openWeek()
        compose.onNodeWithText("预览组合日期").performScrollTo().performClick()
        compose.onNodeWithText("确认生成组合周计划").performScrollTo().performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().plans.size == 7 } }
        val first = runBlocking { repo.snapshot() }
        openWeek()
        val changedDate = today.plusDays(1)
        val weekday = changedDate.dayOfWeek.value
        val newTemplate = if (weekday in listOf(1, 3, 5)) templates[1] else templates[0]
        compose.onNodeWithTag("weekly-slot-$weekday").performScrollTo().performClick()
        compose.onAllNodesWithText(newTemplate.name).onLast().performClick()
        compose.onNodeWithText("预览组合日期").performScrollTo().performClick()
        compose.onNodeWithText("新增 0 天 · 更新 0 天 · 保留 7 天").assertExists()
        compose.onNodeWithText("确认生成组合周计划").assertIsNotEnabled()
        compose.onNodeWithText("更新所有未开始安排").performScrollTo().performClick()
        compose.onNodeWithText("新增 0 天 · 更新 1 天 · 保留 6 天").assertExists()
        compose.onNodeWithText("确认生成组合周计划").performScrollTo()
        captureV14("weekly-reapply")
        compose.onNodeWithText("确认生成组合周计划").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().plan(changedDate.toString())?.name == newTemplate.name } }
        val after = runBlocking { repo.snapshot() }
        org.junit.Assert.assertEquals(actual, after.executions.single())
        first.plans.filter { it.date != changedDate.toString() }.forEach { org.junit.Assert.assertEquals(it, after.plan(it.date)) }
        org.junit.Assert.assertEquals(7, after.plans.size)
    }

    @Test fun identicalWeeklySelectionStaysOpenAndCannotPretendToSave() {
        val today = java.time.LocalDate.now()
        val run = WorkoutTemplate(name = "有氧模板", exercises = listOf(Exercise(name = "跑步", kind = ExerciseKind.DURATION, target = Values(seconds = 1800.0))))
        val strength = WorkoutTemplate(name = "力量模板", exercises = listOf(Exercise(name = "深蹲", kind = ExerciseKind.STRENGTH, target = Values(sets = listOf(SetValue(12))))))
        val slots = (1..7).associateWith { if (it == 7) WeeklySchedules.REST else if (it % 2 == 1) run.id else strength.id }
        val before = WeeklySchedules.apply(FitnessData(templates = listOf(run, strength)), today, today.plusDays(6), slots, emptyMap(), "first", today)
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { before } }
        compose.onNodeWithText("计划").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("组合周排期").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("组合周排期").performScrollTo().performClick()
        compose.onNodeWithText("套用跑步＋力量交替示例").performScrollTo().performClick()
        compose.onNodeWithText("续排 1 周").performScrollTo().performClick()
        compose.onNodeWithText("预览组合日期").performScrollTo().performClick()
        compose.onNodeWithText("所选安排已一致，或日期已有实际记录；无需重复生成。").assertExists()
        compose.onNodeWithText("确认生成组合周计划").assertIsNotEnabled()
        compose.onNodeWithText("更新所有未开始安排").assertIsNotEnabled()
        org.junit.Assert.assertEquals(before, runBlocking { repo.snapshot() })
    }
    private fun captureV14(name: String) {
        compose.waitForIdle()
        // UiAutomation captures SurfaceFlinger; allow the rendered frame to catch up with layout.
        Thread.sleep(250)
        val directory = java.io.File(compose.activity.getExternalFilesDir(null), "v14-qa").apply { mkdirs() }
        val bitmap = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
    @Test fun backfillYesterdayKeepsTodaysWeightAndUsesTheExplicitDate() {
        val today = java.time.LocalDate.now()
        val original = WeightEntry(date = today.toString(), grams = 80250)
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(weights = listOf(original)) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("补录昨天体重").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("补录昨天体重").performScrollTo().performClick()
        compose.onNodeWithText("记录归属日期：${today.minusDays(1)}").assertExists()
        compose.onNode(hasSetTextAction() and hasText("体重 · kg")).performTextInput("79.5")
        captureV14("backfill")
        compose.onNodeWithText("保存").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().weights.size == 2 } }
        val weights = runBlocking { repo.snapshot().weights }
        org.junit.Assert.assertEquals(original, weights.first { it.date == today.toString() })
        org.junit.Assert.assertEquals(79500L, weights.first { it.date == today.minusDays(1).toString() }.grams)
    }

    @Test fun eachSideIsSavedIndependentlyAndSurvivesActivityRecreation() {
        val date = java.time.LocalDate.now().toString()
        val values = Values(sets = listOf(SetValue(10, id = "a", rightReps = 8, loadMode = LoadMode.BODYWEIGHT), SetValue(10, id = "b", rightReps = 10)), repetitionMode = RepetitionMode.EACH_SIDE)
        val item = Exercise(name = "死虫式", kind = ExerciseKind.STRENGTH, target = values)
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item)))) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("开始训练").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasContentDescription("确认第1组左侧"))
        compose.onNodeWithContentDescription("确认第1组左侧").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(item.id)?.leftCompletedSetIds == listOf("a") } }
        org.junit.Assert.assertTrue(runBlocking { repo.snapshot().execution(item.id)!!.completedSets.isEmpty() })
        captureV14("sides")
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("training-list").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("training-list").performScrollToNode(hasContentDescription("确认第1组左侧"))
        compose.onNodeWithContentDescription("确认第1组左侧").assertIsOn()
        compose.onNodeWithContentDescription("确认第1组右侧").assertIsOff().performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(item.id)?.completedSets == listOf(0) } }
        val actual = runBlocking { repo.snapshot().execution(item.id)!! }
        org.junit.Assert.assertEquals(8, actual.actual.sets[0].rightReps)
        org.junit.Assert.assertEquals(ExecutionStatus.DRAFT, actual.status)
    }

    @Test fun choosingBodyweightLeavesThePlanAndUnspecifiedOldLoadUnchanged() {
        val date = java.time.LocalDate.now().toString()
        val item = Exercise(name = "深蹲", kind = ExerciseKind.STRENGTH, target = Values(sets = listOf(SetValue(12))))
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item)))) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("开始训练").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("计数与自重方式"))
        compose.onNodeWithText("计数与自重方式").performClick()
        compose.onNodeWithText("全部设为自重").performScrollTo().performClick()
        compose.onNodeWithText("确认保存").performScrollTo().performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(item.id) != null } }
        val data = runBlocking { repo.snapshot() }
        org.junit.Assert.assertEquals(item.target, data.plan(date)!!.exercises.single().target)
        org.junit.Assert.assertNull(data.execution(item.id)!!.actual.sets.single().loadGrams)
        org.junit.Assert.assertEquals(LoadMode.BODYWEIGHT, data.execution(item.id)!!.actual.sets.single().loadMode)
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("1组 · 自重 ▾"))
        compose.onNodeWithText("1组 · 自重 ▾").assertExists()
        captureV14("bodyweight")
    }

    @Test fun combinedWeekPreviewKeepsTheStartedDayAndGeneratesBothTemplatesAndRest() {
        val today = java.time.LocalDate.now()
        val run = Exercise(name = "跑步", kind = ExerciseKind.DURATION, target = Values(seconds = 1800.0))
        val strength = Exercise(name = "深蹲", kind = ExerciseKind.STRENGTH, target = Values(sets = listOf(SetValue(12))))
        val templates = listOf(WorkoutTemplate(name = "有氧模板", exercises = listOf(run)), WorkoutTemplate(name = "力量模板", exercises = listOf(strength)))
        val originalPlan = DailyPlan(date = today.toString(), exercises = listOf(run))
        val actual = Execution(date = today.toString(), exerciseId = run.id, nameSnapshot = run.name, kindSnapshot = run.kind, targetSnapshot = run.target, actual = run.target, status = ExecutionStatus.DONE)
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(originalPlan), executions = listOf(actual), templates = templates) } }
        compose.onNodeWithText("计划").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("组合周排期").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("组合周排期").performScrollTo().performClick()
        compose.onNodeWithText("套用跑步＋力量交替示例").performScrollTo().performClick()
        compose.onNodeWithText("预览组合日期").performScrollTo().performClick()
        compose.onNodeWithText("确认生成组合周计划").performScrollTo()
        captureV14("weekly-preview")
        compose.onNodeWithText("确认生成组合周计划").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().plans.size == 14 } }
        val data = runBlocking { repo.snapshot() }
        org.junit.Assert.assertEquals(originalPlan, data.plan(today.toString()))
        org.junit.Assert.assertEquals(actual, data.executions.single())
        org.junit.Assert.assertEquals(2, data.plans.count { it.rest })
        org.junit.Assert.assertTrue(data.plans.any { it.name == "力量模板" })
        org.junit.Assert.assertTrue(data.plans.any { it.name == "有氧模板" })
    }
    @Test fun exerciseIllustrationSupportsStepsWithoutChangingRecords() {
        val date = java.time.LocalDate.now().toString()
        val item = Exercise(name = "死虫式", kind = ExerciseKind.STRENGTH, target = Values(sets = List(3) { SetValue(10) }), note = "左右各10次")
        val repo = (compose.activity.application as FitnessApplication).repository
        val before = FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item))))
        runBlocking { repo.mutate { before } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("开始训练").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("查看动作示意"))
        compose.onNodeWithText("查看动作示意").performClick()
        compose.onNodeWithText("动作示意 · 死虫式").assertExists()
        if (compose.onAllNodesWithText("暂停示意").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("暂停示意").performClick()
        compose.onNodeWithContentDescription("下一步示意").performClick()
        compose.onNodeWithContentDescription("上一步示意").assertExists()
        compose.onNodeWithText("慢速").performClick()
        compose.onNodeWithText("返回记录").performScrollTo().performClick()
        compose.onNodeWithTag("training-list").assertExists()
        org.junit.Assert.assertEquals(before, runBlocking { repo.snapshot() })
    }

    @Test fun illustrationDoesNotDiscardUnsavedActualInput() {
        val date = java.time.LocalDate.now().toString()
        val item = Exercise(name = "跑步", kind = ExerciseKind.DURATION, target = Values(seconds = 1800.0))
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item)))) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("填写实际 / 跳过"))
        compose.onNodeWithText("填写实际 / 跳过").performClick()
        compose.onNode(hasSetTextAction() and hasText("分钟")).performTextReplacement("28")
        compose.onAllNodesWithText("查看动作示意").onLast().performScrollTo().performClick()
        compose.onNodeWithText("动作示意 · 跑步").assertExists()
        compose.onNodeWithText("返回记录").performScrollTo().performClick()
        compose.onNode(hasSetTextAction() and hasText("28")).assertExists()
        org.junit.Assert.assertTrue(runBlocking { repo.snapshot().executions.isEmpty() })
    }
    @Test fun bulkCompletionDoesNotReplaceUnfiledTimerWithTargetValues() {
        val date = java.time.LocalDate.now().toString()
        val item = Exercise(name = "计时有氧", kind = ExerciseKind.DURATION, target = Values(seconds = 600.0))
        val repo = (compose.activity.application as FitnessApplication).repository
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.xieqinglin.fitness.presentation.FitnessViewModel::class.java]
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item)))) } }
        try {
            compose.runOnUiThread { vm.startActivity(item.id); vm.pauseActivity(); vm.completeTraining(date, setOf(item.id)) }
            compose.waitUntil(10_000) { !vm.busy.value }
            org.junit.Assert.assertNull(runBlocking { repo.snapshot().execution(item.id) })
            org.junit.Assert.assertEquals(item.id, vm.activityTimer.value.exerciseId)
        } finally { compose.runOnUiThread { vm.clearActivity() } }
    }
    @Test fun movingFromStrengthToCardioShowsTheTimerAtTheTop() {
        val date = java.time.LocalDate.now().toString()
        val strength = Exercise(name = "力量", kind = ExerciseKind.STRENGTH, target = Values(sets = List(3) { SetValue(10, 0) }))
        val cardio = Exercise(name = "有氧", kind = ExerciseKind.DURATION, target = Values(seconds = 600.0))
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(strength, cardio)))) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("开始训练").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("下一个动作"))
        compose.onNodeWithText("下一个动作").performClick()
        compose.onNodeWithText("开始正计时").assertIsDisplayed()
    }
    @Test fun ordinaryActualFormProtectsUnsavedInputOnBack() {
        val date = java.time.LocalDate.now().toString()
        val item = Exercise(name = "拉伸", kind = ExerciseKind.DURATION, target = Values(seconds = 600.0))
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item)))) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("填写实际 / 跳过"))
        compose.onNodeWithText("填写实际 / 跳过").performClick()
        compose.onNode(hasSetTextAction() and hasText("分钟")).performTextReplacement("21")
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        if (compose.onAllNodesWithText("放弃未保存的修改？").fetchSemanticsNodes().isEmpty()) instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        compose.onNodeWithText("放弃未保存的修改？").assertExists()
        compose.onAllNodesWithText("取消").onLast().performClick()
        compose.onNode(hasSetTextAction() and hasText("21")).assertExists()
        org.junit.Assert.assertTrue(runBlocking { repo.snapshot().executions.isEmpty() })
    }

    @Test fun removingUnconfirmedMiddleSetKeepsLastConfirmedSetIdentity() {
        val date = java.time.LocalDate.now().toString()
        val item = Exercise(name = "深蹲", kind = ExerciseKind.STRENGTH,
            target = Values(sets = listOf(SetValue(10, 0, "a"), SetValue(12, 0, "b"), SetValue(8, 0, "c"))))
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item)))) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("开始训练").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasContentDescription("完成第3组"))
        compose.onNodeWithContentDescription("完成第3组").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(item.id)?.completedSetIds == listOf("c") } }
        compose.onNodeWithTag("training-list").performScrollToNode(hasContentDescription("第2组快捷填写"))
        compose.onNodeWithContentDescription("第2组快捷填写").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasContentDescription("移除第2组"))
        compose.onNodeWithContentDescription("移除第2组").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("保存草稿"))
        compose.onNodeWithText("保存草稿").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(item.id)?.actual?.sets?.size == 2 } }
        val saved = runBlocking { repo.snapshot().execution(item.id)!! }
        org.junit.Assert.assertEquals(listOf("a", "c"), saved.actual.sets.map { it.id })
        org.junit.Assert.assertEquals(listOf(1), saved.completedSets)
        org.junit.Assert.assertEquals(listOf("c"), saved.completedSetIds)
    }

    @Test fun cardioTimerAndPartialEndNeverCompleteTheExerciseAutomatically() {
        val date = java.time.LocalDate.now().toString()
        val item = Exercise(name = "跑步", kind = ExerciseKind.DISTANCE, target = Values(seconds = 600.0, kilometers = 3.0))
        val repo = (compose.activity.application as FitnessApplication).repository
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.xieqinglin.fitness.presentation.FitnessViewModel::class.java]
        compose.runOnUiThread { vm.clearActivity() }
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item)))) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("开始训练").performClick()
        compose.onNodeWithText("开始正计时").performClick()
        compose.waitUntil(5_000) { vm.activityTimer.value.elapsed(android.os.SystemClock.elapsedRealtime()) >= 1_000 }
        compose.onNodeWithText("暂停运动").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("完成动作"))
        compose.onNodeWithText("完成动作").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("请先暂停并填入计时用时，或清除计时后手动记录").fetchSemanticsNodes().isNotEmpty() }
        org.junit.Assert.assertNull(runBlocking { repo.snapshot().execution(item.id) })
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("填入用时"))
        compose.onNodeWithText("填入用时").performClick()
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("保存草稿"))
        compose.onNodeWithText("保存草稿").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(item.id) != null } }
        val actual = runBlocking { repo.snapshot().execution(item.id)!! }
        org.junit.Assert.assertEquals(ExecutionStatus.DRAFT, actual.status)
        org.junit.Assert.assertTrue(actual.actual.seconds!! in 1.0..10.0)
        compose.onNodeWithTag("training-list").performScrollToNode(hasText("结束本次训练"))
        compose.onNodeWithText("结束本次训练").performClick()
        compose.onNodeWithText("保留部分并结束").performScrollTo().performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().settings.sessions.isNotEmpty() } }
        org.junit.Assert.assertEquals(ExecutionStatus.DRAFT, runBlocking { repo.snapshot().execution(item.id)!!.status })
    }
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun clearTestData() = runBlocking {
        (compose.activity.application as FitnessApplication).repository.mutate { FitnessData() }
        val vm = androidx.lifecycle.ViewModelProvider(compose.activity)[com.xieqinglin.fitness.presentation.FitnessViewModel::class.java]
        compose.runOnUiThread { vm.cancelRest(); vm.clearActivity() }
    }

    @Test fun recordsWeightAndRecreatesActivityWithoutLosingIt() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("记录今日体重").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("记录今日体重").performClick()
        compose.onNode(hasSetTextAction() and hasText("体重 · kg")).performTextInput("80.25")
        compose.onNodeWithText("保存").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("80.25").fetchSemanticsNodes().isNotEmpty() }
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("编辑今日体重").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("80.25").assertExists()
    }

    @Test fun invalidWeightKeepsInputOpenWithAnError() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("记录今日体重").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("记录今日体重").performClick()
        compose.onNode(hasSetTextAction() and hasText("体重 · kg")).performTextInput("0")
        compose.onNodeWithText("保存").performClick()
        compose.onNodeWithText("数值必须大于 0").assertExists()
        compose.onNode(hasSetTextAction() and hasText("0")).assertExists()
    }

    @Test fun jinInputConvertsWithoutDriftAndRemembersBodyUnitOnly() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("记录今日体重").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("记录今日体重").performClick()
        compose.onNodeWithText("斤").performClick()
        compose.onNode(hasSetTextAction() and hasText("体重 · 斤")).performTextInput("160.25")
        compose.onNodeWithText("公斤 kg").performClick()
        compose.onNodeWithText("斤").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("160.25").fetchSemanticsNodes().isNotEmpty() }
        val repo = (compose.activity.application as FitnessApplication).repository
        val saved = runBlocking { repo.snapshot() }
        org.junit.Assert.assertEquals(80125L, saved.weights.single().grams)
        org.junit.Assert.assertEquals(WeightUnit.JIN, saved.settings.unit)
        org.junit.Assert.assertEquals(WeightUnit.KG, saved.settings.loadUnit)
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("编辑今日体重").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("编辑今日体重").performClick()
        compose.onNode(hasSetTextAction() and hasText("体重 · 斤")).assertExists()
    }

    @Test fun batchCompletionAndUndoPreserveExistingActualAndSkippedValues() {
        val date = java.time.LocalDate.now().toString()
        val items = (1..4).map { Exercise(name = "验收动作 $it", kind = ExerciseKind.DURATION, target = Values(seconds = 600.0)) }
        fun record(i: Int, status: ExecutionStatus) = Execution(date = date, exerciseId = items[i].id, nameSnapshot = items[i].name,
            kindSnapshot = items[i].kind, targetSnapshot = items[i].target, actual = Values(seconds = 480.0), status = status)
        val data = FitnessData(plans = listOf(DailyPlan(date = date, exercises = items)),
            executions = listOf(record(1, ExecutionStatus.DRAFT), record(2, ExecutionStatus.DONE), record(3, ExecutionStatus.SKIPPED)))
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { data } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("批量完成").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("批量完成").performClick()
        compose.onNodeWithText("完成所选（2 项）").performScrollTo().performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(items[0].id)?.status == ExecutionStatus.DONE } }
        val completed = runBlocking { repo.snapshot() }
        org.junit.Assert.assertEquals(480.0, completed.execution(items[1].id)!!.actual.seconds!!, .001)
        org.junit.Assert.assertEquals(data.execution(items[3].id), completed.execution(items[3].id))
        compose.onNodeWithText("撤销").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().executions.toSet() == data.executions.toSet() } }
    }

    @Test fun focusedTrainingPersistsConfirmedSetsAcrossRecreation() {
        val date = java.time.LocalDate.now().toString()
        val item = Exercise(name = "深蹲", kind = ExerciseKind.STRENGTH, target = Values(sets = listOf(SetValue(10, 0), SetValue(10, 0))))
        val repo = (compose.activity.application as FitnessApplication).repository
        runBlocking { repo.mutate { FitnessData(plans = listOf(DailyPlan(date = date, exercises = listOf(item)))) } }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("开始训练").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("开始训练").performScrollTo().performClick()
        compose.onNodeWithContentDescription("完成第1组").performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(item.id)?.completedSets == listOf(0) } }
        compose.activityRule.scenario.recreate()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("training-list").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("完成第1组").performScrollTo().assertIsOn()
        compose.onNodeWithContentDescription("完成第2组").performScrollTo().performClick()
        compose.waitUntil(10_000) { runBlocking { repo.snapshot().execution(item.id)?.status == ExecutionStatus.DONE } }
    }

    @Test fun trendsRangeIsRetainedAfterVisitingSettings() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("记录今日体重").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("趋势").performClick()
        compose.onNodeWithText("近 90 天").performClick()
        compose.onNodeWithContentDescription("设置").performClick()
        compose.onNodeWithContentDescription("返回上一页").performClick()
        compose.onNodeWithText("近 90 天").assertIsSelected()
    }
}

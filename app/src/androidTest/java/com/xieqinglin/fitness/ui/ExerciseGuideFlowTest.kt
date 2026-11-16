package com.xieqinglin.fitness.ui

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.xieqinglin.fitness.MainActivity
import com.xieqinglin.fitness.domain.ExerciseGuides
import com.xieqinglin.fitness.platform.ThemeChoice
import org.junit.Rule
import org.junit.Test
import java.io.File

class ExerciseGuideFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun allFiveGuidesRenderAndAdvanceThroughAllFourSteps() {
        val selected = mutableStateOf(ExerciseGuides.all.first())
        compose.runOnUiThread { compose.activity.setContent { FitnessTheme(ThemeChoice.LIGHT) { ExerciseGuideDialog(selected.value) {} } } }
        val output = File(compose.activity.getExternalFilesDir(null), "guide-qa").apply { mkdirs() }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ExerciseGuides.all.forEach { guide ->
            compose.runOnUiThread { selected.value = guide }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("动作示意 · ${guide.name}").fetchSemanticsNodes().isNotEmpty() }
            if (compose.onAllNodesWithText("暂停示意").fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("暂停示意").performScrollTo().performClick()
            // Normalize to preparation even when animations are enabled on a developer's device.
            repeat(4) {
                if (compose.onAllNodesWithText("步骤 1 / 4", substring = true).fetchSemanticsNodes().isEmpty())
                    compose.onNodeWithContentDescription("下一步示意").performScrollTo().performClick()
            }
            repeat(4) { index ->
                compose.onNodeWithContentDescription("下一步示意").performScrollTo().performClick()
                compose.onNodeWithText("步骤 ${(index + 1) % 4 + 1} / 4", substring = true).assertExists()
                compose.onNodeWithText("动作示意 · ${guide.name}").performScrollTo()
                compose.waitForIdle()
                automation.takeScreenshot().let { bitmap ->
                    File(output, "${guide.motion.name}-$index.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
            compose.onNodeWithText("返回记录").performScrollTo().assertIsDisplayed()
        }
    }
}

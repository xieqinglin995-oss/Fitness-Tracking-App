package com.xieqinglin.fitness.domain

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class ExerciseGuideTest {
    @Test fun unsupportedVariantsNeverReceiveAnUnrelatedIllustration() {
        assertNotNull(ExerciseGuides.find(" 深蹲 ", ExerciseKind.STRENGTH))
        assertNotNull(ExerciseGuides.find("徒手深蹲", ExerciseKind.STRENGTH))
        assertNotNull(ExerciseGuides.find("跑步", ExerciseKind.DURATION))
        assertNotNull(ExerciseGuides.find("跑步", ExerciseKind.DISTANCE))
        assertNull(ExerciseGuides.find("杠铃深蹲", ExerciseKind.STRENGTH))
        assertNull(ExerciseGuides.find("跪姿俯卧撑", ExerciseKind.STRENGTH))
        assertNull(ExerciseGuides.find("单腿臀桥", ExerciseKind.STRENGTH))
        assertNull(ExerciseGuides.find("深蹲", ExerciseKind.DURATION))
    }

    @Test fun everyFrameStaysFiniteInsideTheViewportAndLoopsContinuously() {
        GuideMotion.entries.forEach { motion ->
            for (frame in 0..400) guidePose(motion, frame / 400f).points().forEach { point ->
                assertTrue("$motion $frame $point", point.x.isFinite() && point.y.isFinite() && point.x in 8f..385f && point.y in 14f..238f)
            }
            guidePose(motion, .99999f).points().zip(guidePose(motion, 0f).points()).forEach { (a, b) ->
                assertTrue("$motion seam", abs(a.x - b.x) < .1f && abs(a.y - b.y) < .1f)
            }
        }
    }

    @Test fun pushUpMovesTheTorsoAsOneUnitAndKeepsTheHandsFixed() {
        for (frame in 0..20) {
            val pose = guidePose(GuideMotion.PUSH_UP, frame / 20f)
            val foot = pose.rightLeg.last()
            assertEquals(287f, pose.rightArm.last().x)
            assertEquals(234f, pose.rightArm.last().y)
            assertEquals((foot.x + pose.shoulder.x) / 2, pose.hip.x, .001f)
            assertEquals((foot.y + pose.shoulder.y) / 2, pose.hip.y, .001f)
        }
    }

    @Test fun bridgeKeepsShouldersAndFeetOnTheFloor() {
        val start = guidePose(GuideMotion.BRIDGE, 0f)
        val raised = guidePose(GuideMotion.BRIDGE, .5f)
        assertEquals(start.shoulder, raised.shoulder)
        assertEquals(start.rightLeg.last(), raised.rightLeg.last())
        assertTrue(raised.hip.y < start.hip.y - 40)
    }

    @Test fun deadBugAlternatesOppositeLimbsAndKeepsTheTorsoStable() {
        val first = guidePose(GuideMotion.DEAD_BUG, .25f)
        val second = guidePose(GuideMotion.DEAD_BUG, .75f)
        assertEquals(first.shoulder, second.shoulder)
        assertEquals(first.hip, second.hip)
        assertTrue(first.rightArm.last().x < first.shoulder.x - 60)
        assertTrue(first.leftLeg.last().x > first.hip.x + 100)
        assertEquals(first.rightArm, second.leftArm)
        assertEquals(first.leftLeg, second.rightLeg)
    }
}

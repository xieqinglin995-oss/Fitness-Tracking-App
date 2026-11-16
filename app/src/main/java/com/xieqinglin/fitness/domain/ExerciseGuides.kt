package com.xieqinglin.fitness.domain

import kotlin.math.*

enum class GuideMotion { SQUAT, PUSH_UP, BRIDGE, DEAD_BUG, RUN }

data class GuideStep(val title: String, val cue: String)
data class ExerciseGuide(val name: String, val motion: GuideMotion, val subtitle: String,
    val steps: List<GuideStep>, val checks: String, val sourceName: String, val sourceUrl: String,
    val cycleMillis: Long = 6400)

object ExerciseGuides {
    val all = listOf(
        ExerciseGuide("深蹲", GuideMotion.SQUAT, "自重深蹲 · 侧面示意", listOf(
            GuideStep("站稳准备", "双脚约与肩同宽，脚掌踩稳，收紧腹部。"),
            GuideStep("屈髋屈膝", "臀部向后下方移动，膝盖顺着脚尖方向。"),
            GuideStep("控制底部", "保持脚跟着地和背部稳定，在能控制的深度停留。"),
            GuideStep("平稳站起", "脚掌推地，臀部和躯干一起上升。")),
            "避免膝盖内扣、脚跟抬起或弓背；不必强求统一的下蹲深度。", "ACE · Bodyweight Squat",
            "https://www.acefitness.org/resources/everyone/exercise-library/135/bodyweight-squat/"),
        ExerciseGuide("俯卧撑", GuideMotion.PUSH_UP, "标准俯卧撑 · 侧面示意", listOf(
            GuideStep("支撑准备", "双手约与肩同宽，收紧腹部，头、躯干与腿保持连贯。"),
            GuideStep("控制下放", "屈肘缓慢降低身体，身体整体移动。"),
            GuideStep("保持稳定", "下降到能控制的位置，腰部不要下塌。"),
            GuideStep("推地还原", "双手推地回到支撑位，保持躯干稳定。")),
            "避免塌腰或只抬起上半身。需要降低难度时可另设斜板或跪姿项目。", "ACE · Push-up",
            "https://www.acefitness.org/resources/everyone/exercise-library/41/push-up/"),
        ExerciseGuide("臀桥", GuideMotion.BRIDGE, "双脚臀桥 · 侧面示意", listOf(
            GuideStep("仰卧准备", "屈膝，双脚踩地约与髋同宽，腹部保持张力。"),
            GuideStep("收臀抬髋", "脚掌踩稳，收紧臀部，把髋部抬离地面。"),
            GuideStep("稳定顶部", "肩、髋、膝大致连成一线，不靠腰部过度后仰顶高。"),
            GuideStep("慢慢还原", "控制髋部下降回到起点，再进行下一次。")),
            "避免用腰部拱起代替髋部伸展；肩背与双脚保持支撑。", "ACE · Glute Bridge",
            "https://www.acefitness.org/resources/everyone/exercise-library/49/glute-bridge/"),
        ExerciseGuide("死虫式", GuideMotion.DEAD_BUG, "对侧手脚交替 · 蓝色右侧 / 绿色左侧", listOf(
            GuideStep("仰卧准备", "双臂朝上，髋膝约呈直角，腰背保持稳定。"),
            GuideStep("右手配左腿", "右臂向头顶方向、左腿向前伸展，幅度以腰背稳定为限。"),
            GuideStep("回到起点", "缓慢收回手脚，不用惯性，继续自然呼吸。"),
            GuideStep("左手配右腿", "换对侧伸展，再控制收回；两侧交替进行。")),
            "避免腰部明显拱起。若计划写“左右各 10 次”，两侧分别完成 10 次；示意不会修改记录的次数。", "NASM · Dead Bug",
            "https://www.nasm.org/resource-center/exercise-library/dead-bug", 10000),
        ExerciseGuide("跑步", GuideMotion.RUN, "轻松跑 · 步态示意", listOf(
            GuideStep("放松上身", "头部自然抬起，肩部放松，保持舒适姿态。"),
            GuideStep("自然摆臂", "手臂自然前后摆动，避免刻意耸肩。"),
            GuideStep("轻松迈步", "使用自己能控制的步幅和速度，不追赶示意节奏。"),
            GuideStep("保持呼吸", "按舒适节奏呼吸；热身和放松可分别记录。")),
            "示意不规定步频或足部着地方式；跑步的时长、距离与用时仍由你确认。", "NHS · Running plan",
            "https://www.nhs.uk/better-health/get-active/get-running-with-couch-to-5k/couch-to-5k-running-plan/", 2000),
    )

    // Exact, conservative aliases describe illustrations only; they never merge exercise history.
    fun find(name: String, kind: ExerciseKind): ExerciseGuide? {
        val canonical = when (name.trim()) { "自重深蹲", "徒手深蹲" -> "深蹲"; "标准俯卧撑" -> "俯卧撑"; "双腿臀桥" -> "臀桥"; "死虫", "死虫动作" -> "死虫式"; "慢跑" -> "跑步"; else -> name.trim() }
        return all.firstOrNull { it.name == canonical && (if (it.motion == GuideMotion.RUN) kind != ExerciseKind.STRENGTH else kind == ExerciseKind.STRENGTH) }
    }
}

data class GuidePoint(val x: Float, val y: Float) {
    operator fun plus(other: GuidePoint) = GuidePoint(x + other.x, y + other.y)
    operator fun minus(other: GuidePoint) = GuidePoint(x - other.x, y - other.y)
    operator fun times(scale: Float) = GuidePoint(x * scale, y * scale)
}
data class GuidePose(val head: GuidePoint, val shoulder: GuidePoint, val hip: GuidePoint,
    val rightArm: List<GuidePoint>, val leftArm: List<GuidePoint>, val rightLeg: List<GuidePoint>, val leftLeg: List<GuidePoint>) {
    fun points() = listOf(head, shoulder, hip) + rightArm + leftArm + rightLeg + leftLeg
}

private fun point(x: Number, y: Number) = GuidePoint(x.toFloat(), y.toFloat())
private fun blend(a: GuidePoint, b: GuidePoint, t: Float) = a + (b - a) * t
private fun joint(a: GuidePoint, b: GuidePoint, length: Float, bend: Float): GuidePoint {
    val delta = b - a
    val distance = hypot(delta.x, delta.y).coerceAtLeast(.001f)
    val height = sqrt((length * length - distance * distance / 4).coerceAtLeast(0f))
    return (a + b) * .5f + point(-delta.y / distance, delta.x / distance) * (height * bend)
}

/** Original schematic coordinates in a 400 × 260 viewport. Phase is a full, seamless cycle. */
fun guidePose(motion: GuideMotion, phase: Float): GuidePose {
    val cycle = ((phase % 1f) + 1f) % 1f
    val level = ((1 - cos(cycle * 2 * PI)) / 2).toFloat()
    return when (motion) {
        GuideMotion.SQUAT -> {
            val hip = blend(point(177, 123), point(143, 182), level)
            val shoulder = blend(point(177, 65), point(176, 125), level)
            val ankle = point(193, 234)
            val arm = listOf(shoulder, blend(point(201, 100), point(215, 138), level), blend(point(230, 100), point(254, 135), level))
            val leg = listOf(hip, joint(hip, ankle, 61f, -1f), ankle)
            GuidePose(shoulder + blend(point(0, -26), point(10, -26), level), shoulder, hip, arm, arm.map { it + point(-7, 0) }, leg, leg.map { it + point(-7, 0) })
        }
        GuideMotion.PUSH_UP -> {
            val ankle = point(90, 222)
            val angle = .40f * (1 - level) + .08f
            val shoulder = ankle + point(cos(angle) * 200, -sin(angle) * 200)
            val hip = blend(ankle, shoulder, .5f)
            val hand = point(287, 234)
            val arm = listOf(shoulder, joint(shoulder, hand, 54f, 1f), hand)
            val leg = listOf(hip, blend(hip, ankle, .5f), ankle)
            GuidePose(shoulder + point(24, -10), shoulder, hip, arm, arm.map { it + point(0, -5) }, leg, leg.map { it + point(0, -5) })
        }
        GuideMotion.BRIDGE -> {
            val shoulder = point(105, 222)
            val hip = shoulder + point(110 * cos(level * .45), -110 * sin(level * .45))
            val foot = point(308, 232)
            val leg = listOf(hip, joint(hip, foot, 88f, -1f), foot)
            val arm = listOf(shoulder, point(145, 229), point(185, 229))
            GuidePose(point(75, 220), shoulder, hip, arm, arm.map { it + point(0, -5) }, leg, leg.map { it + point(0, -5) })
        }
        GuideMotion.DEAD_BUG -> {
            val extension = ((1 - cos(cycle * 4 * PI)) / 2).toFloat()
            val first = cycle < .5f
            val shoulder = point(110, 220); val hip = point(205, 220)
            val arm = listOf(shoulder, point(110, 172), point(110, 124))
            val extendedArm = listOf(shoulder, blend(point(110, 172), point(64, 208), extension), blend(point(110, 124), point(19, 202), extension))
            val leg = listOf(hip, joint(hip, point(281, 148), 75f, -1f), point(281, 148))
            val foot = blend(point(281, 148), point(346, 208), extension)
            val extendedLeg = listOf(hip, joint(hip, foot, 75f, -1f), foot)
            GuidePose(point(80, 219), shoulder, hip, if (first) extendedArm else arm, if (first) arm else extendedArm,
                if (first) leg else extendedLeg, if (first) extendedLeg else leg)
        }
        GuideMotion.RUN -> {
            val angle = cycle * 2 * PI
            val bob = (3 * sin(angle * 2)).toFloat()
            val hip = point(195, 148 + bob); val shoulder = point(204, 84 + bob)
            fun leg(offset: Double): List<GuidePoint> {
                val foot = point(195 + 50 * cos(angle + offset), 229 - 55 * max(0.0, sin(angle + offset)))
                return listOf(hip, joint(hip, foot, 49f, -1f), foot)
            }
            fun arm(offset: Double): List<GuidePoint> {
                val swing = sin(angle + offset).toFloat()
                return listOf(shoulder, point(203 - 26 * swing, 119 + bob), point(226 - 38 * swing, 104 + bob))
            }
            GuidePose(point(209, 56 + bob), shoulder, hip, arm(PI), arm(0.0), leg(0.0), leg(PI))
        }
    }
}

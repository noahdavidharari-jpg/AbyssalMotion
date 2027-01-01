package app.absentmotion.model

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

class RigJoint(val node: Int, val role: String, val rest: Float = 0f)

enum class RigFamily { Human, Animal, Chain, Other }

enum class RigPose(val family: RigFamily) { Relaxed(RigFamily.Human), Wave(RigFamily.Human), Cheer(RigFamily.Human), Hero(RigFamily.Human), Sit(RigFamily.Human), Run(RigFamily.Human), Think(RigFamily.Human), Zombie(RigFamily.Human),
    Beg(RigFamily.Animal), LookUp(RigFamily.Animal), LieDown(RigFamily.Animal), Curl(RigFamily.Chain), Arch(RigFamily.Chain), Zigzag(RigFamily.Chain) }

enum class RigMotion(val family: RigFamily, val seconds: Float) { Walk(RigFamily.Human, 1.1f), Jog(RigFamily.Human, 0.66f), Hello(RigFamily.Human, 0.8f), Dance(RigFamily.Human, 1.2f), Breathe(RigFamily.Human, 3f), Clap(RigFamily.Human, 0.5f),
    Trot(RigFamily.Animal, 0.9f), Wag(RigFamily.Animal, 0.5f), Nod(RigFamily.Animal, 1.4f), Wriggle(RigFamily.Chain, 1.2f), Sway(RigFamily.Chain, 2.4f), Whip(RigFamily.Chain, 1f) }

private const val RigSteps = 8
private const val MaxRigKeys = 480

fun rigJoint(node: Int, name: String): RigJoint? = name.takeIf { it.startsWith("@") }?.drop(1)?.let { RigJoint(node, it.substringBefore('|'), it.substringAfter('|', "0").toFloatOrNull() ?: 0f) }

fun rigFamily(joints: List<RigJoint>): RigFamily = when {
    joints.any { it.role == "armL" } -> RigFamily.Human
    joints.any { it.role == "frontL" } -> RigFamily.Animal
    joints.isNotEmpty() && joints.all { it.role.toIntOrNull() != null } -> RigFamily.Chain
    else -> RigFamily.Other
}

private class Turns(val joints: List<RigJoint>) {
    val out = LinkedHashMap<String, Float>()
    private val byRole = joints.associateBy { it.role }
    fun turn(role: String, x: Float = 0f, y: Float = 0f, z: Float = 0f) {
        val joint = byRole[role] ?: return
        for ((axis, v) in listOf("x" to x, "y" to y, "z" to z)) out["bone.${joint.node}.$axis"] = v
    }
    fun arm(left: Boolean, down: Float, forward: Float = 0f, elbow: Float = 0f, lift: Float = 0f) {
        val tag = if (left) "L" else "R"; val side = if (left) 1f else -1f
        turn("arm$tag", y = forward * side, z = (down - (byRole["arm$tag"]?.rest ?: 0f)) * side)
        turn("elbow$tag", y = elbow * side, z = lift * side)
    }
    fun leg(left: Boolean, forward: Float, knee: Float, foot: Float = 0f, out: Float = 0f) {
        val tag = if (left) "L" else "R"
        turn("leg$tag", x = -forward, z = -out * (if (left) 1f else -1f)); turn("knee$tag", x = knee); turn("foot$tag", x = foot)
    }
}

fun rigPose(joints: List<RigJoint>, pose: RigPose): Map<String, Float> = Turns(joints).apply {
    val chain = joints.size.coerceAtLeast(2) - 1
    when (pose) {
        RigPose.Relaxed -> { arm(true, 76f, 4f, 10f); arm(false, 76f, 4f, 10f); turn("neck"); leg(true, 0f, 0f, out = 3f); leg(false, 0f, 0f, out = 3f) }
        RigPose.Wave -> { arm(true, 76f, 0f, 12f); arm(false, -18f, 10f, 0f, -72f); turn("head", z = -8f); turn("chest", z = 4f) }
        RigPose.Cheer -> { arm(true, -58f, 0f, 0f, -18f); arm(false, -58f, 0f, 0f, -18f); turn("head", x = 14f); turn("chest", x = 8f); leg(true, 0f, 0f, out = 12f); leg(false, 0f, 0f, out = 12f) }
        RigPose.Hero -> { arm(true, 42f, 0f, 0f, 92f); arm(false, 42f, 0f, 0f, 92f); turn("chest", x = 6f); leg(true, 0f, 0f, out = 14f); leg(false, 0f, 0f, out = 14f) }
        RigPose.Sit -> { arm(true, 62f, 30f, 28f); arm(false, 62f, 30f, 28f); leg(true, 88f, 88f, out = 6f); leg(false, 88f, 88f, out = 6f) }
        RigPose.Run -> { arm(true, 66f, -46f, 92f); arm(false, 66f, 52f, 92f); turn("spine", x = -12f); leg(true, 58f, 72f); leg(false, -34f, 58f) }
        RigPose.Think -> { arm(true, 70f, 24f, 78f); arm(false, 62f, 44f, 138f); turn("head", x = -12f, z = 10f) }
        RigPose.Zombie -> { arm(true, 2f, 84f); arm(false, 2f, 84f); turn("head", z = 22f); turn("spine", x = -8f); leg(true, 14f, 6f); leg(false, -8f, 16f) }
        RigPose.Beg -> { turn("hips", x = -56f); turn("backL", x = 60f); turn("backR", x = 60f); turn("frontL", x = 20f); turn("frontR", x = 20f); turn("lowfrontL", x = 70f); turn("lowfrontR", x = 70f); turn("neck", x = 40f) }
        RigPose.LookUp -> { turn("neck", x = -24f); turn("head", x = -14f); turn("tail1", x = 20f) }
        RigPose.LieDown -> { for (s in listOf("L", "R")) { turn("front$s", x = -82f); turn("lowfront$s", x = 8f); turn("back$s", x = -78f); turn("lowback$s", x = 0f) }; turn("neck", x = -10f) }
        RigPose.Curl -> joints.drop(1).forEach { turn(it.role, z = 300f / chain) }
        RigPose.Arch -> joints.drop(1).forEach { turn(it.role, z = 110f / chain) }
        RigPose.Zigzag -> joints.drop(1).forEachIndexed { i, j -> turn(j.role, z = if (i % 2 == 0) 52f else -52f) }
    }
}.out

private fun swing(phase: Float, shift: Float = 0f): Float = sin((phase + shift) * 2 * PI).toFloat()

fun rigMotion(joints: List<RigJoint>, motion: RigMotion, phase: Float): Map<String, Float> = Turns(joints).apply {
    val s = swing(phase); val c = swing(phase, 0.25f)
    when (motion) {
        RigMotion.Walk -> {
            leg(true, 27f * s, 8f + 30f * max(0f, c), -6f * s); leg(false, -27f * s, 8f + 30f * max(0f, -c), 6f * s)
            arm(true, 74f, -26f * s, 16f); arm(false, 74f, 26f * s, 16f)
            turn("hips", y = 5f * s); turn("chest", y = -9f * s, z = 1.5f * s); turn("spine", x = -2f); turn("head", y = 4f * s)
        }
        RigMotion.Jog -> {
            leg(true, 12f + 42f * s, 24f + 62f * max(0f, c)); leg(false, 12f - 42f * s, 24f + 62f * max(0f, -c))
            arm(true, 68f, -44f * s, 88f); arm(false, 68f, 44f * s, 88f)
            turn("hips", y = 7f * s); turn("chest", y = -14f * s); turn("spine", x = -11f); turn("head", x = 7f)
        }
        RigMotion.Hello -> { arm(true, 76f, 0f, 12f); arm(false, -16f, 8f, 0f, -66f + 26f * s); turn("head", z = -7f + 2f * s); turn("chest", z = 3f) }
        RigMotion.Dance -> {
            arm(true, 18f - 52f * s, 10f, 20f, -46f + 24f * c); arm(false, 18f + 52f * s, 10f, 20f, -46f - 24f * c)
            turn("hips", y = 16f * s, z = 7f * s); turn("spine", z = -9f * s); turn("chest", y = -18f * s, z = -7f * s); turn("head", z = 12f * s, x = 5f * c)
            leg(true, 8f * max(0f, s), 26f * max(0f, s), out = 9f - 6f * s); leg(false, 8f * max(0f, -s), 26f * max(0f, -s), out = 9f + 6f * s)
        }
        RigMotion.Breathe -> { arm(true, 75f - 2.5f * s, 3f, 10f); arm(false, 75f - 2.5f * s, 3f, 10f); turn("chest", x = 2.4f * s); turn("spine", x = -0.8f * s); turn("head", x = -1.6f * s, z = 0f) }
        RigMotion.Clap -> { arm(true, 26f, 62f + 12f * s, 30f + 12f * s); arm(false, 26f, 62f + 12f * s, 30f + 12f * s); turn("head", x = 2f * s); turn("chest", x = 1.5f * s) }
        RigMotion.Trot -> {
            for ((name, sign) in listOf("frontL" to 1f, "backR" to 1f, "frontR" to -1f, "backL" to -1f)) { turn(name, x = -24f * s * sign); turn("low$name", x = 30f * max(0f, c * sign)) }
            turn("spine", y = 3f * s); turn("neck", x = 3f * swing(phase * 2)); turn("tail1", y = 12f * s); turn("tail2", y = 16f * swing(phase, -0.12f))
        }
        RigMotion.Wag -> { turn("tail1", y = 34f * s); turn("tail2", y = 26f * swing(phase, -0.14f)); turn("hips", y = 4f * s) }
        RigMotion.Nod -> { turn("neck", x = 9f * s); turn("head", x = 11f * swing(phase, -0.08f)); turn("tail1", y = 10f * c) }
        RigMotion.Wriggle -> joints.drop(1).forEachIndexed { i, j -> turn(j.role, z = 24f * swing(phase, -i * 0.16f)) }
        RigMotion.Sway -> joints.drop(1).forEachIndexed { i, j -> turn(j.role, z = (6f + 2f * i) * swing(phase, -i * 0.06f)) }
        RigMotion.Whip -> joints.drop(1).forEachIndexed { i, j -> turn(j.role, z = (4f + 5f * i) * swing(phase, -i * 0.1f)) }
    }
}.out

internal val XmlNode.isBoneValue: Boolean get() = name == "property" && this["name"]?.startsWith("bone.") == true

fun loopKeys(lengthMs: Int, seconds: Float, value: (Float) -> Float): List<Keyframe> {
    val turns = (lengthMs / 1000f / seconds).coerceAtLeast(0.05f)
    val steps = ceil(turns * RigSteps).toInt().coerceIn(1, MaxRigKeys)
    return List(steps + 1) { k -> val at = minOf(k / (turns * RigSteps), 1f); Keyframe(at, formatFloats(floatArrayOf(value((at * turns) % 1f)))) }
}

fun Layer.withRigMotion(joints: List<RigJoint>, motion: RigMotion, speed: Float = 1f): Layer {
    val own = copy(node = node.copy(children = node.children.filterNot { it.isBoneValue }))
    val names = rigMotion(joints, motion, 0f).keys
    val seconds = motion.seconds / speed.coerceIn(0.1f, 8f)
    val moving = names.filter { name -> (0 until RigSteps).map { rigMotion(joints, motion, it / RigSteps.toFloat())[name] ?: 0f }.any { it != 0f } }
    return own.copy(node = own.node.copy(children = own.node.children + moving.map { name ->
        XmlNode("property", mapOf("name" to name, "type" to "float")).withKeyframes(loopKeys(endTime - startTime, seconds) { phase -> rigMotion(joints, motion, phase)[name] ?: 0f })
    }))
}

fun Layer.withRigPose(joints: List<RigJoint>, pose: RigPose): Layer {
    val turns = rigPose(joints, pose)
    val touched = joints.flatMap { j -> listOf("x", "y", "z").map { "bone.${j.node}.$it" } }
    return touched.fold(this) { layer, name ->
        val v = turns[name] ?: 0f
        if (v == 0f && layer.element(PropRef.shape(name)) == null) layer else layer.withProp(name, "float", formatFloats(floatArrayOf(v)))
    }
}

fun Layer.withMirroredRig(joints: List<RigJoint>): Layer {
    val byRole = joints.associateBy { it.role }
    fun twin(role: String) = if (role.endsWith("L")) role.dropLast(1) + "R" else if (role.endsWith("R")) role.dropLast(1) + "L" else role
    val now = joints.flatMap { j -> listOf("x", "y", "z").map { axis -> Triple(j, axis, propText("bone.${j.node}.$axis")?.finiteFloat() ?: 0f) } }
    return now.fold(this) { layer, (j, axis, v) ->
        val to = byRole[twin(j.role)] ?: j
        val name = "bone.${to.node}.$axis"
        val value = if (axis == "x") v else -v
        if (value == 0f && layer.element(PropRef.shape(name)) == null) layer else layer.withProp(name, "float", formatFloats(floatArrayOf(value)))
    }
}

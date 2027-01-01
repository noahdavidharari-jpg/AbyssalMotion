package app.absentmotion.model

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

private class KitJoint(val role: String, val x: Float, val y: Float, val parent: Int)

enum class BoneKit { Person, Animal, Face, Chain, Wings, Tree }

enum class BoneMotion(val kit: BoneKit, val seconds: Float) { Walk(BoneKit.Person, 1.1f), Hello(BoneKit.Person, 0.8f), Dance(BoneKit.Person, 1.2f), Breathe(BoneKit.Person, 3f), Trot(BoneKit.Animal, 0.9f), Wag(BoneKit.Animal, 0.5f),
    Nod(BoneKit.Face, 1.6f), Talk(BoneKit.Face, 0.45f), Ripple(BoneKit.Chain, 1.3f), Sway(BoneKit.Chain, 2.4f), Flap(BoneKit.Wings, 0.6f), Glide(BoneKit.Wings, 2.2f), Wind(BoneKit.Tree, 2.6f) }

private fun joints(kit: BoneKit): List<KitJoint> = when (kit) {
    BoneKit.Person -> listOf(
        KitJoint("hips", 0.5f, 0.52f, -1), KitJoint("chest", 0.5f, 0.3f, 0), KitJoint("neck", 0.5f, 0.2f, 1), KitJoint("head", 0.5f, 0.05f, 2),
        KitJoint("shoulderA", 0.64f, 0.25f, 1), KitJoint("elbowA", 0.77f, 0.37f, 4), KitJoint("handA", 0.88f, 0.49f, 5), KitJoint("shoulderB", 0.36f, 0.25f, 1), KitJoint("elbowB", 0.23f, 0.37f, 7), KitJoint("handB", 0.12f, 0.49f, 8),
        KitJoint("hipA", 0.58f, 0.55f, 0), KitJoint("kneeA", 0.6f, 0.76f, 10), KitJoint("footA", 0.61f, 0.97f, 11), KitJoint("hipB", 0.42f, 0.55f, 0), KitJoint("kneeB", 0.4f, 0.76f, 13), KitJoint("footB", 0.39f, 0.97f, 14))
    BoneKit.Animal -> listOf(
        KitJoint("hips", 0.3f, 0.45f, -1), KitJoint("chest", 0.66f, 0.43f, 0), KitJoint("neck", 0.79f, 0.27f, 1), KitJoint("head", 0.96f, 0.26f, 2), KitJoint("tail1", 0.16f, 0.36f, 0), KitJoint("tail2", 0.04f, 0.22f, 4),
        KitJoint("kneeA", 0.7f, 0.7f, 1), KitJoint("footA", 0.71f, 0.96f, 6), KitJoint("kneeB", 0.6f, 0.7f, 1), KitJoint("footB", 0.59f, 0.96f, 8), KitJoint("kneeC", 0.34f, 0.7f, 0), KitJoint("footC", 0.35f, 0.96f, 10), KitJoint("kneeD", 0.24f, 0.7f, 0), KitJoint("footD", 0.22f, 0.96f, 12))
    BoneKit.Face -> listOf(KitJoint("base", 0.5f, 0.97f, -1), KitJoint("neck", 0.5f, 0.72f, 0), KitJoint("face", 0.5f, 0.42f, 1), KitJoint("top", 0.5f, 0.05f, 2), KitJoint("sideA", 0.86f, 0.4f, 2), KitJoint("sideB", 0.14f, 0.4f, 2), KitJoint("jaw", 0.5f, 0.66f, 2))
    BoneKit.Chain -> List(7) { KitJoint("$it", 0.5f, 0.97f - 0.94f * it / 6, it - 1) }
    BoneKit.Wings -> listOf(KitJoint("base", 0.5f, 0.75f, -1), KitJoint("body", 0.5f, 0.25f, 0), KitJoint("wingA", 0.74f, 0.4f, 0), KitJoint("tipA", 0.97f, 0.28f, 2), KitJoint("wingB", 0.26f, 0.4f, 0), KitJoint("tipB", 0.03f, 0.28f, 4))
    BoneKit.Tree -> listOf(KitJoint("base", 0.5f, 0.98f, -1), KitJoint("trunk1", 0.5f, 0.72f, 0), KitJoint("trunk2", 0.5f, 0.46f, 1), KitJoint("top", 0.5f, 0.08f, 2), KitJoint("branchA", 0.84f, 0.28f, 2), KitJoint("branchB", 0.16f, 0.28f, 2))
}

private val XmlNode.isBonePart: Boolean get() = name == "property" && Regex("(joint|parent|turn|stretch|move|loose|order)[0-9]+").matches(this["name"].orEmpty())

fun XmlNode.withBoneKit(kit: BoneKit, left: Float, top: Float, right: Float, bottom: Float): XmlNode {
    val clean = copy(children = children.filterNot { it.isBonePart })
    val flat = kit == BoneKit.Chain && right - left > bottom - top
    return joints(kit).fold(clean) { effect, j ->
        val u = if (flat) 1 - j.y else j.x; val v = if (flat) j.x else j.y
        effect.withJoint(Pt(left + (right - left) * u, top + (bottom - top) * v), if (j.parent < 0) null else j.parent + 1).first
    }.with("kit", kit.name)
}

val XmlNode.boneKit: BoneKit? get() = BoneKit.entries.firstOrNull { it.name == this["kit"] }?.takeIf { kit -> joints(kit).indices.all { effectProperty("joint${it + 1}") != null } }

fun boneMotion(motion: BoneMotion, phase: Float): Map<Int, Float> {
    val kit = joints(motion.kit)
    val out = LinkedHashMap<Int, Float>()
    fun turn(role: String, angle: Float) { kit.indexOfFirst { it.role == role }.takeIf { it >= 0 }?.let { out[it + 1] = angle } }
    fun wave(shift: Float = 0f) = sin((phase + shift) * 2 * PI).toFloat()
    val s = wave(); val c = wave(0.25f)
    when (motion) {
        BoneMotion.Walk -> {
            turn("kneeA", -24f * s); turn("footA", 8f + 26f * max(0f, c)); turn("kneeB", 24f * s); turn("footB", 8f + 26f * max(0f, -c))
            turn("elbowA", 20f + 20f * s); turn("handA", -8f + 8f * s); turn("elbowB", -20f + 20f * s); turn("handB", 8f + 8f * s); turn("chest", 2f * c); turn("neck", -2f * c)
        }
        BoneMotion.Hello -> { turn("elbowB", 78f); turn("handB", 42f + 26f * s); turn("neck", 4f * s); turn("chest", -2f) }
        BoneMotion.Dance -> {
            turn("chest", 9f * s); turn("neck", -7f * s); turn("head", -6f * s); turn("elbowA", -40f - 38f * s); turn("handA", -36f - 22f * c); turn("elbowB", 40f - 38f * s); turn("handB", 36f - 22f * c)
            turn("kneeA", -7f * s); turn("footA", 10f * max(0f, s)); turn("kneeB", -7f * s); turn("footB", -10f * max(0f, -s)); turn("hipA", 4f * s); turn("hipB", 4f * s)
        }
        BoneMotion.Breathe -> { turn("shoulderA", -2.2f * s); turn("shoulderB", 2.2f * s); turn("elbowA", 3f * s); turn("elbowB", -3f * s); turn("neck", 1f * s) }
        BoneMotion.Trot -> { for ((tag, sign) in listOf("A" to 1f, "B" to -1f, "C" to -1f, "D" to 1f)) { turn("knee$tag", -22f * s * sign); turn("foot$tag", 30f * max(0f, c * sign)) }; turn("neck", 3f * wave(0.1f)); turn("tail1", 9f * s); turn("tail2", 12f * wave(-0.12f)) }
        BoneMotion.Wag -> { turn("tail1", 20f * s); turn("tail2", 22f * wave(-0.14f)) }
        BoneMotion.Nod -> { turn("neck", 3f * s); turn("face", 5f * wave(-0.08f)); turn("top", 3f * wave(-0.16f)); turn("sideA", 4f * wave(-0.22f)); turn("sideB", 4f * wave(-0.22f)) }
        BoneMotion.Talk -> { turn("jaw", 5f * s); turn("face", 1.5f * c) }
        BoneMotion.Ripple -> for (i in 1..6) turn("$i", 15f * wave(-i * 0.16f))
        BoneMotion.Sway -> for (i in 1..6) turn("$i", (1.5f + 1.2f * i) * wave(-i * 0.06f))
        BoneMotion.Flap -> { turn("wingA", -34f * s); turn("tipA", -26f * wave(-0.14f)); turn("wingB", 34f * s); turn("tipB", 26f * wave(-0.14f)) }
        BoneMotion.Glide -> { turn("wingA", -7f * s); turn("tipA", -9f * wave(-0.1f)); turn("wingB", 7f * s); turn("tipB", 9f * wave(-0.1f)); turn("body", 2f * c) }
        BoneMotion.Wind -> { turn("trunk1", 1.5f * s); turn("trunk2", 3f * wave(-0.05f)); turn("top", 5f * wave(-0.11f)); turn("branchA", 7f * wave(-0.16f)); turn("branchB", 7f * wave(-0.2f)) }
    }
    return out
}

fun XmlNode.withBoneMotion(motion: BoneMotion, lengthMs: Int): XmlNode {
    val names = boneMotion(motion, 0f).keys
    return copy(children = children.filterNot { p -> Regex("(turn|stretch|move)[0-9]+").matches(p["name"].orEmpty()) } + names.map { n ->
        XmlNode("property", linkedMapOf("name" to "turn$n", "type" to "float")).withKeyframes(loopKeys(lengthMs, motion.seconds) { phase -> boneMotion(motion, phase)[n] ?: 0f })
    })
}

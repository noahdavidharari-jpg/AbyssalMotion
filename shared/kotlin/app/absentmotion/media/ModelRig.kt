package app.absentmotion.media

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal const val HumanRig = "human"
internal const val AnimalRig = "animal"
internal const val ChainRig = "chain"

private const val RigEdge = 0.11f
private const val RigTriangles = 24_000

private class RigBone(val name: String, val at: V3, val end: V3, val parent: Int, val side: Int = 0, val reach: Float = 1f)

internal fun rigged(plain: Mesh, kind: String): Mesh {
    if (plain.skin != null || plain.vertexCount < 3) return plain
    val mesh = dense(plain, RigEdge, max(RigTriangles, plain.triangleCount))
    val points = List(mesh.vertexCount) { V3(mesh.positions[it * 3], -mesh.positions[it * 3 + 1], -mesh.positions[it * 3 + 2]) }
    val upright = when (kind.substringBefore(':')) {
        HumanRig -> human(points)
        AnimalRig -> animal(points)
        else -> chain(points, kind.split(':').getOrNull(1)?.toIntOrNull() ?: 4, kind.split(':').getOrNull(2))
    }
    fun V3.back() = V3(x, -y, -z)
    val bones = upright.map { RigBone(it.name, it.at.back(), it.end.back(), it.parent, it.side, it.reach) }
    return Mesh(mesh.positions, mesh.normals, mesh.uvs, mesh.colors, mesh.triangles, mesh.slots, mesh.textures, mesh.twoSided, mesh.parts, mesh.materials, skinOf(mesh, points.map { it.back() }, bones), mesh.surfaces)
}

private fun List<V3>.middle(): V3 = if (isEmpty()) V3(0f, 0f, 0f) else fold(V3(0f, 0f, 0f)) { a, b -> a + b } * (1f / size)

private fun List<V3>.span(axis: (V3) -> Float): ClosedFloatingPointRange<Float> = minOf(axis)..maxOf(axis)

private val ClosedFloatingPointRange<Float>.size: Float get() = endInclusive - start
private fun ClosedFloatingPointRange<Float>.at(f: Float): Float = start + (endInclusive - start) * f

private fun chain(points: List<V3>, wanted: Int, axis: String?): List<RigBone> {
    val spans = listOf(points.span { it.x }, points.span { it.y }, points.span { it.z })
    val a = when (axis) { "x" -> 0; "y" -> 1; "z" -> 2; else -> spans.indices.maxBy { spans[it].size } }
    fun along(p: V3) = if (a == 0) p.x else if (a == 1) p.y else p.z
    val count = wanted.coerceIn(2, 24)
    val joints = (0..count).map { k ->
        val f = k.toFloat() / count
        val near = points.filter { abs(along(it) - spans[a].at(f)) < spans[a].size / count * 0.6f }.ifEmpty { points }.middle()
        when (a) { 0 -> V3(spans[0].at(f), near.y, near.z); 1 -> V3(near.x, spans[1].at(f), near.z); else -> V3(near.x, near.y, spans[2].at(f)) }
    }
    return List(count) { RigBone("${it + 1}", joints[it], joints[it + 1], it - 1) }
}

private fun human(points: List<V3>): List<RigBone> {
    val tall = points.span { it.y }; val height = tall.size.coerceAtLeast(1e-4f)
    val trunk = points.filter { it.y > tall.at(0.45f) && it.y < tall.at(0.6f) }.ifEmpty { points }
    val center = V3(trunk.span { it.x }.at(0.5f), 0f, trunk.span { it.z }.at(0.5f))
    fun spot(f: Float, x: Float = 0f, z: Float = 0f) = V3(center.x + x * height, tall.at(f), center.z + z * height)
    class Reach(val shoulder: Float, val tip: V3)
    val reaches = listOf(1, -1).map { side ->
        fun out(p: V3) = (p.x - center.x) * side
        val widest = points.maxOf(::out)
        val tip = points.filter { out(it) > widest * 0.92f }.middle()
        val near = points.filter { out(it) > widest * 0.5f && out(it) < widest * 0.66f && kotlin.math.abs(it.y - tip.y) < height * 0.13f }
        if (widest < height * 0.28f || tip.y < tall.at(0.5f) || near.isEmpty()) null else {
            val from = near.middle(); val step = out(tip) - out(from)
            Reach((from.y + (from.y - tip.y) / step.coerceAtLeast(1e-4f) * (out(from) - 0.105f * height)).coerceIn(tall.at(0.55f), tall.at(0.8f)), tip)
        }
    }
    val lift = reaches.filterNotNull().takeIf { it.isNotEmpty() }?.map { (it.shoulder - tall.start) / height }?.average()?.toFloat()
    val slices = (if (lift == null) 60..92 else (lift * 100 + 4).roundToInt()..(lift * 100 + 16).roundToInt()).map { f -> f / 100f to points.filter { kotlin.math.abs(it.y - tall.at(f / 100f)) < height * 0.012f && kotlin.math.abs(it.x - center.x) < height * 0.2f }.let { s -> if (s.isEmpty()) 9f else s.maxOf { kotlin.math.abs(it.x - center.x) } } }
    val thin = slices.minBy { it.second }.first.coerceIn(0.6f, 0.88f)
    val hips = spot(0.5f); val spine = spot(0.5f + (thin - 0.5f) * 0.3f); val chest = spot(0.5f + (thin - 0.5f) * 0.62f); val neck = spot(thin - 0.01f); val head = spot(thin + 0.04f); val top = spot(1f)
    val bones = arrayListOf(RigBone("hips", hips, spine, -1), RigBone("spine", spine, chest, 0), RigBone("chest", chest, neck, 1), RigBone("neck", neck, head, 2), RigBone("head", head, top, 3))
    for (side in intArrayOf(1, -1)) {
        val tag = if (side > 0) "L" else "R"
        val outer = points.filter { (it.x - center.x) * side > 0 && it.y > tall.at(0.36f) }.ifEmpty { points }
        val widest = outer.maxOf { (it.x - center.x) * side }
        val high = outer.filter { (it.x - center.x) * side > widest * 0.3f && (it.x - center.x) * side < widest * 0.45f }.maxOfOrNull { it.y } ?: tall.at(0.8f)
        val found = reaches[if (side > 0) 0 else 1]
        val shoulder = V3(center.x + 0.105f * side * height, found?.shoulder ?: minOf(tall.at(0.8f), tall.at(thin) - 0.05f * height, max(high - 0.035f * height, tall.at(0.62f))), center.z)
        val limb = outer.filter { (it.x - center.x) * side > widest * 0.5f }.ifEmpty { outer }
        val far = limb.maxOf { (it - shoulder).length }
        val tip = found?.tip ?: limb.filter { (it - shoulder).length > far * 0.93f }.middle()
        val angle = Math.toDegrees(atan2((shoulder.y - tip.y).toDouble(), ((tip.x - shoulder.x) * side).toDouble())).roundToInt().coerceIn(-90, 100)
        val elbow = shoulder + (tip - shoulder) * 0.47f; val hand = shoulder + (tip - shoulder) * 0.85f
        bones += RigBone("arm$tag|$angle", shoulder, elbow, 2, side, 0.8f); bones += RigBone("elbow$tag", elbow, hand, bones.size - 1, side, 0.8f); bones += RigBone("hand$tag", hand, tip, bones.size - 1, side, 0.8f)
    }
    for (side in intArrayOf(1, -1)) {
        val tag = if (side > 0) "L" else "R"
        val sole = points.filter { (it.x - center.x) * side > 0 && it.y < tall.at(0.06f) }.ifEmpty { listOf(spot(0f, 0.07f * side)) }.middle()
        val hip = spot(0.47f, 0.055f * side); val foot = V3(sole.x, tall.at(0.045f), center.z)
        val knee = hip + (foot - hip) * 0.5f + V3(0f, 0f, 0.004f * height)
        bones += RigBone("leg$tag", hip, knee, 0, side); bones += RigBone("knee$tag", knee, foot, bones.size - 1, side); bones += RigBone("foot$tag", foot, foot + V3(0f, -0.02f, 0.09f) * height, bones.size - 1, side)
    }
    return bones
}

private fun animal(points: List<V3>): List<RigBone> {
    val tall = points.span { it.y }; val wide = points.span { it.x }; val deep = points.span { it.z }
    val alongX = wide.size >= deep.size
    val span = if (alongX) wide else deep
    fun along(p: V3) = if (alongX) p.x else p.z
    fun across(p: V3) = if (alongX) p.z else p.x
    val cross = (if (alongX) deep else wide).at(0.5f)
    fun end(low: Boolean) = points.filter { if (low) along(it) < span.at(0.25f) else along(it) > span.at(0.75f) }.ifEmpty { points }
    val headHigh = end(false).maxOf { it.y } >= end(true).maxOf { it.y }
    fun spot(f: Float, h: Float, c: Float = cross): V3 { val a = span.at(if (headHigh) f else 1 - f); return if (alongX) V3(a, tall.at(h), c) else V3(c, tall.at(h), a) }
    val body = points.filter { it.y > tall.at(0.35f) }.ifEmpty { points }
    fun back(f: Float): V3 { val a = along(spot(f, 0f)); val near = body.filter { abs(along(it) - a) < span.size * 0.08f }.ifEmpty { body }.middle(); return if (alongX) V3(a, near.y, cross) else V3(cross, near.y, a) }
    val hips = back(0.3f); val spine = back(0.47f); val chest = back(0.63f); val neck = back(0.74f)
    val headEnd = points.filter { val a = (along(it) - along(spot(0.8f, 0f))) * (if (headHigh) 1 else -1); a > 0 }.ifEmpty { end(!headHigh) }.middle()
    val head = (neck + headEnd) * 0.5f
    val bones = arrayListOf(RigBone("hips", hips, spine, -1), RigBone("spine", spine, chest, 0), RigBone("chest", chest, neck, 1), RigBone("neck", neck, head, 2), RigBone("head", head, headEnd + (headEnd - head) * 0.6f, 3))
    val tailEnd = back(0.02f); val tailMid = (back(0.18f) + tailEnd) * 0.5f
    bones += RigBone("tail1", back(0.18f), tailMid, 0, 0, 0.8f); bones += RigBone("tail2", tailMid, tailEnd, 5, 0, 0.8f)
    val low = points.filter { it.y < tall.at(0.12f) }.ifEmpty { points }
    for (front in booleanArrayOf(true, false)) for (side in intArrayOf(1, -1)) {
        val edge = along(spot(0.5f, 0f))
        val sole = low.filter { ((along(it) - edge) * (if (headHigh) 1 else -1) > 0) == front && (across(it) - cross) * side >= 0 }.ifEmpty { listOf(spot(if (front) 0.68f else 0.28f, 0f, cross + 0.1f * side)) }.middle()
        val root = if (front) chest else hips
        val hip = if (alongX) V3(sole.x, tall.at(0.48f), sole.z) else V3(sole.x, tall.at(0.48f), sole.z)
        val foot = V3(sole.x, tall.at(0f), sole.z); val knee = (hip + foot) * 0.5f
        val tag = (if (front) "front" else "back") + if (side > 0) "L" else "R"
        bones += RigBone(tag, V3(hip.x, max(hip.y, root.y - tall.size * 0.2f), hip.z), knee, if (front) 2 else 0, 0); bones += RigBone("low$tag", knee, foot, bones.size - 1, 0)
    }
    return bones
}

private fun gap(p: V3, a: V3, b: V3): Float {
    val d = b - a; val l = d.dot(d)
    val f = if (l > 1e-9f) ((p - a).dot(d) / l).coerceIn(0f, 1f) else 0f
    return (p - (a + d * f)).length
}

private fun skinOf(mesh: Mesh, points: List<V3>, bones: List<RigBone>): MeshSkin {
    fun shift(v: V3) = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, v.x, v.y, v.z, 1f)
    val locals = FloatArray(bones.size * 16); val inverse = FloatArray(bones.size * 16)
    bones.forEachIndexed { i, b ->
        shift(if (b.parent < 0) b.at else b.at - bones[b.parent].at).copyInto(locals, i * 16)
        shift(b.at * -1f).copyInto(inverse, i * 16)
    }
    val joints = IntArray(points.size * 4) { -1 }; val weights = FloatArray(points.size * 4)
    val middle = bones[0].at
    val share = FloatArray(bones.size)
    points.forEachIndexed { v, p ->
        for (i in bones.indices) {
            val b = bones[i]
            val wrong = if (b.side != 0 && (p.x - middle.x) * b.side < -0.01f) 3f else 1f
            val d = gap(p, b.at, b.end) / b.reach * wrong + 0.012f
            share[i] = 1f / (d * d * d * d * d)
        }
        val best = share.indices.sortedByDescending { share[it] }.take(4)
        val sum = best.sumOf { share[it].toDouble() }.toFloat()
        best.forEachIndexed { k, i -> joints[v * 4 + k] = i; weights[v * 4 + k] = share[i] / sum }
    }
    val same = shift(V3(0f, 0f, 0f))
    return MeshSkin(bones.mapIndexed { i, b -> ModelBone(i, "@" + b.name, b.parent) }, locals, IntArray(bones.size) { it }, inverse, same, mesh.positions, mesh.normals, joints, weights)
}

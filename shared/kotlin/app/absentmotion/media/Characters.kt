package app.absentmotion.media

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

private class Limb(val a: V3, val b: V3, val ra: Float, val rb: Float = ra)

private fun Limb.away(p: V3): Float {
    val d = b - a; val l = d.dot(d)
    val f = if (l > 1e-9f) ((p - a).dot(d) / l).coerceIn(0f, 1f) else 0f
    return (p - (a + d * f)).length - (ra + (rb - ra) * f)
}

private fun melted(limbs: List<Limb>, soft: Float): (V3) -> Float = { p ->
    var least = Float.MAX_VALUE
    val d = FloatArray(limbs.size) { limbs[it].away(p).also { v -> if (v < least) least = v } }
    var sum = 0f
    for (v in d) if (v - least < soft * 8) sum += exp(-(v - least) / soft)
    least - soft * ln(sum)
}

private fun skinned(part: SolidPart, low: V3, high: V3, cell: Float, shape: (V3) -> Float) {
    val nx = ceil((high.x - low.x) / cell).toInt() + 1; val ny = ceil((high.y - low.y) / cell).toInt() + 1; val nz = ceil((high.z - low.z) / cell).toInt() + 1
    fun at(x: Int, y: Int, z: Int) = V3(low.x + x * cell, low.y + y * cell, low.z + z * cell)
    val field = FloatArray(nx * ny * nz) { i -> shape(at(i % nx, i / nx % ny, i / (nx * ny))) }
    fun value(x: Int, y: Int, z: Int) = field[x + nx * (y + ny * z)]
    val made = IntArray(field.size) { -1 }
    fun slope(p: V3): V3 { val e = cell * 0.5f; return V3(shape(V3(p.x + e, p.y, p.z)) - shape(V3(p.x - e, p.y, p.z)), shape(V3(p.x, p.y + e, p.z)) - shape(V3(p.x, p.y - e, p.z)), shape(V3(p.x, p.y, p.z + e)) - shape(V3(p.x, p.y, p.z - e))).unit() }
    for (z in 0 until nz - 1) for (y in 0 until ny - 1) for (x in 0 until nx - 1) {
        var sum = V3(0f, 0f, 0f); var cuts = 0
        for (c in 0..7) for (bit in intArrayOf(1, 2, 4)) if (c and bit == 0) {
            val o = c or bit
            val a = value(x + (c and 1), y + (c shr 1 and 1), z + (c shr 2)); val b = value(x + (o and 1), y + (o shr 1 and 1), z + (o shr 2))
            if (a < 0 == b < 0) continue
            val pa = at(x + (c and 1), y + (c shr 1 and 1), z + (c shr 2)); val pb = at(x + (o and 1), y + (o shr 1 and 1), z + (o shr 2))
            sum = sum + pa + (pb - pa) * (a / (a - b)); cuts++
        }
        if (cuts == 0) continue
        var p = sum * (1f / cuts)
        repeat(2) { p = p - slope(p) * shape(p) }
        made[x + nx * (y + ny * z)] = part.vertex(p, slope(p), (p.x - low.x) / (high.x - low.x), 1 - (p.y - low.y) / (high.y - low.y))
    }
    fun own(x: Int, y: Int, z: Int) = made[x + nx * (y + ny * z)]
    fun quad(a: Int, b: Int, c: Int, d: Int, turned: Boolean) {
        if (a < 0 || b < 0 || c < 0 || d < 0) return
        if (turned) { part.face(a, c, b); part.face(a, d, c) } else { part.face(a, b, c); part.face(a, c, d) }
    }
    for (z in 1 until nz - 1) for (y in 1 until ny - 1) for (x in 1 until nx - 1) {
        val inside = value(x, y, z) < 0
        if (inside != value(x + 1, y, z) < 0) quad(own(x, y - 1, z - 1), own(x, y, z - 1), own(x, y, z), own(x, y - 1, z), !inside)
        if (inside != value(x, y + 1, z) < 0) quad(own(x - 1, y, z - 1), own(x - 1, y, z), own(x, y, z), own(x, y, z - 1), !inside)
        if (inside != value(x, y, z + 1) < 0) quad(own(x - 1, y - 1, z), own(x, y - 1, z), own(x, y, z), own(x - 1, y, z), !inside)
    }
}

private fun pairOf(limb: (Float) -> List<Limb>): List<Limb> = limb(1f) + limb(-1f)

internal fun dollPart(part: SolidPart) {
    val limbs = listOf(
        Limb(V3(0f, 0.72f, 0f), V3(0f, 0.76f, 0.015f), 0.2f), Limb(V3(0f, 0.46f, 0f), V3(0f, 0.56f, 0f), 0.07f),
        Limb(V3(0f, 0.3f, 0f), V3(0f, 0.1f, 0f), 0.165f, 0.135f), Limb(V3(0f, 0.08f, 0f), V3(0f, 0.02f, 0f), 0.15f),
    ) + pairOf { s -> listOf(
        Limb(V3(0.16f * s, 0.4f, 0f), V3(0.42f * s, 0.37f, 0f), 0.078f, 0.062f), Limb(V3(0.42f * s, 0.37f, 0f), V3(0.68f * s, 0.34f, 0f), 0.062f, 0.052f), Limb(V3(0.7f * s, 0.335f, 0f), V3(0.78f * s, 0.325f, 0f), 0.072f),
        Limb(V3(0.11f * s, -0.03f, 0f), V3(0.135f * s, -0.42f, 0.01f), 0.1f, 0.075f), Limb(V3(0.135f * s, -0.42f, 0.01f), V3(0.145f * s, -0.8f, 0f), 0.075f, 0.06f), Limb(V3(0.145f * s, -0.865f, -0.01f), V3(0.15f * s, -0.875f, 0.12f), 0.062f),
    ) }
    skinned(part, V3(-0.95f, -1.02f, -0.34f), V3(0.95f, 1.06f, 0.34f), 0.026f, melted(limbs, 0.022f))
}

internal fun petPart(part: SolidPart) {
    val limbs = listOf(
        Limb(V3(0f, 0.02f, 0.28f), V3(0f, 0.0f, -0.34f), 0.21f, 0.19f), Limb(V3(0f, 0.16f, 0.4f), V3(0f, 0.36f, 0.56f), 0.13f, 0.12f), Limb(V3(0f, 0.44f, 0.6f), V3(0f, 0.43f, 0.64f), 0.2f), Limb(V3(0f, 0.39f, 0.78f), V3(0f, 0.385f, 0.86f), 0.095f, 0.08f),
        Limb(V3(0f, 0.1f, -0.5f), V3(0f, 0.3f, -0.72f), 0.055f, 0.05f), Limb(V3(0f, 0.3f, -0.72f), V3(0f, 0.52f, -0.78f), 0.05f, 0.04f),
    ) + pairOf { s -> listOf(
        Limb(V3(0.12f * s, 0.58f, 0.54f), V3(0.17f * s, 0.76f, 0.5f), 0.075f, 0.03f),
        Limb(V3(0.12f * s, -0.1f, 0.3f), V3(0.13f * s, -0.34f, 0.31f), 0.095f, 0.07f), Limb(V3(0.13f * s, -0.34f, 0.31f), V3(0.13f * s, -0.56f, 0.33f), 0.07f, 0.075f),
        Limb(V3(0.12f * s, -0.1f, -0.36f), V3(0.13f * s, -0.34f, -0.38f), 0.1f, 0.07f), Limb(V3(0.13f * s, -0.34f, -0.38f), V3(0.13f * s, -0.56f, -0.36f), 0.07f, 0.075f),
    ) }
    skinned(part, V3(-0.42f, -0.72f, -0.95f), V3(0.42f, 0.9f, 1.05f), 0.027f, melted(limbs, 0.03f))
}

internal fun snakePart(part: SolidPart) {
    fun spot(f: Float) = V3(-0.95f + 1.9f * f, 0f, 0.06f * sin(f * PI.toFloat() * 2))
    fun wide(f: Float): Float = 0.025f + 0.085f * max(0f, cos((1 - f) * PI.toFloat() * 0.5f - 0.35f))
    val limbs = List(20) { k -> Limb(spot(k / 20f), spot((k + 1) / 20f), wide(k / 20f), wide((k + 1) / 20f)) } +
        Limb(V3(0.93f, 0.01f, 0f), V3(1.06f, 0f, 0f), 0.12f, 0.09f)
    skinned(part, V3(-1.1f, -0.25f, -0.3f), V3(1.3f, 0.25f, 0.3f), 0.022f, melted(limbs, 0.018f))
}

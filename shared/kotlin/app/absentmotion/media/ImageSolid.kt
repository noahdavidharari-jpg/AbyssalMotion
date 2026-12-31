package app.absentmotion.media

import app.absentmotion.effects.rgbPng
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal enum class SolidStyle { Extrude, Inflate, Relief }

internal class Pixels(val width: Int, val height: Int, val rgba: ByteArray) {
    fun channel(x: Int, y: Int, c: Int): Int = rgba[(y * width + x) * 4 + c].toInt() and 0xff

    fun opaque(): Boolean = (3 until rgba.size step 4).all { rgba[it].toInt() and 0xff > 250 }

    fun trimmed(): Pixels {
        var left = width; var right = -1; var top = height; var bottom = -1
        for (y in 0 until height) for (x in 0 until width) if (channel(x, y, 3) > 8) { left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y) }
        if (right < left || left == 0 && top == 0 && right == width - 1 && bottom == height - 1) return this
        val w = right - left + 1; val h = bottom - top + 1
        val out = ByteArray(w * h * 4)
        for (y in 0 until h) rgba.copyInto(out, y * w * 4, ((top + y) * width + left) * 4, ((top + y) * width + left + w) * 4)
        return Pixels(w, h, out)
    }

    fun field(across: Int, down: Int, value: (Int, Int) -> Float): Array<FloatArray> = Array(down) { j ->
        val y0 = j * height / down; val y1 = max(y0 + 1, (j + 1) * height / down)
        FloatArray(across) { i ->
            val x0 = i * width / across; val x1 = max(x0 + 1, (i + 1) * width / across)
            var sum = 0f
            for (y in y0 until min(y1, height)) for (x in x0 until min(x1, width)) sum += value(x, y)
            sum / ((min(y1, height) - y0) * (min(x1, width) - x0)).coerceAtLeast(1)
        }
    }

    fun brightness(x: Int, y: Int): Float = channel(x, y, 3).let { a -> if (a == 0) 0f else min(255f, (0.3f * channel(x, y, 0) + 0.59f * channel(x, y, 1) + 0.11f * channel(x, y, 2)) * 255 / a) / 255 }

    fun average(): FloatArray {
        val sum = DoubleArray(4)
        for (i in rgba.indices step 4) for (c in 0..3) sum[c] += (rgba[i + c].toInt() and 0xff).toDouble()
        return FloatArray(3) { if (sum[3] > 0) (sum[it] / sum[3]).toFloat().coerceIn(0f, 1f) else 0.7f }
    }

    fun paint(most: Int = 1024): ByteArray {
        val scale = min(1f, most.toFloat() / max(width, height))
        val w = max(1, (width * scale).roundToInt()); val h = max(1, (height * scale).roundToInt())
        val rgb = ByteArray(w * h * 3)
        val known = BooleanArray(w * h)
        val sums = IntArray(4)
        for (y in 0 until h) for (x in 0 until w) {
            sums.fill(0)
            for (sy in y * height / h until max(y * height / h + 1, (y + 1) * height / h)) for (sx in x * width / w until max(x * width / w + 1, (x + 1) * width / w)) for (c in 0..3) sums[c] += channel(sx, sy, c)
            if (sums[3] == 0) continue
            known[y * w + x] = true
            for (c in 0..2) rgb[(y * w + x) * 3 + c] = min(255, sums[c] * 255 / sums[3]).toByte()
        }
        var edge = known.indices.filter { known[it] }
        while (edge.isNotEmpty()) {
            val next = ArrayList<Int>()
            for (at in edge) {
                val x = at % w; val y = at / w
                fun reach(nx: Int, ny: Int) {
                    if (nx !in 0 until w || ny !in 0 until h || known[ny * w + nx]) return
                    val to = ny * w + nx
                    known[to] = true
                    for (c in 0..2) rgb[to * 3 + c] = rgb[at * 3 + c]
                    next += to
                }
                reach(x - 1, y); reach(x + 1, y); reach(x, y - 1); reach(x, y + 1)
            }
            edge = next
        }
        return rgbPng(w, h, rgb)
    }
}

private fun padded(field: Array<FloatArray>): Array<FloatArray> {
    val w = field[0].size
    return Array(field.size + 2) { j -> FloatArray(w + 2) { i -> field.getOrNull(j - 1)?.getOrNull(i - 1) ?: 0f } }
}

private fun softened(field: Array<FloatArray>, rounds: Int): Array<FloatArray> {
    var now = field
    repeat(rounds) {
        val from = now
        now = Array(from.size) { j -> FloatArray(from[0].size) { i ->
            var sum = 0f; var share = 0f
            for (dy in -1..1) for (dx in -1..1) {
                val v = from.getOrNull(j + dy)?.getOrNull(i + dx) ?: continue
                val k = (2 - abs(dx)) * (2 - abs(dy)).toFloat()
                sum += v * k; share += k
            }
            sum / share
        } }
    }
    return now
}

internal fun traced(field: Array<FloatArray>, level: Float = 0.5f): List<List<P2>> {
    val f = padded(field)
    val w = f[0].size; val h = f.size
    val next = HashMap<Long, Long>()
    val places = HashMap<Long, P2>()
    fun cut(x: Int, y: Int, down: Boolean): Long {
        val key = (y.toLong() * w + x) * 2 + if (down) 1 else 0
        places.getOrPut(key) {
            val a = f[y][x]; val b = if (down) f[y + 1][x] else f[y][x + 1]
            val k = ((level - a) / (b - a)).coerceIn(0.02f, 0.98f)
            if (down) P2(x - 0.5f, y + k - 0.5f) else P2(x + k - 0.5f, y - 0.5f)
        }
        return key
    }
    for (y in 0 until h - 1) for (x in 0 until w - 1) {
        val a = f[y][x] >= level; val b = f[y][x + 1] >= level; val c = f[y + 1][x + 1] >= level; val d = f[y + 1][x] >= level
        val top = { cut(x, y, false) }; val right = { cut(x + 1, y, true) }; val bottom = { cut(x, y + 1, false) }; val left = { cut(x, y, true) }
        fun go(from: Long, to: Long) { next[from] = to }
        when ((if (a) 8 else 0) + (if (b) 4 else 0) + (if (c) 2 else 0) + (if (d) 1 else 0)) {
            1 -> go(left(), bottom()); 2 -> go(bottom(), right()); 3 -> go(left(), right()); 4 -> go(right(), top())
            5 -> { go(left(), top()); go(right(), bottom()) }
            6 -> go(bottom(), top()); 7 -> go(left(), top()); 8 -> go(top(), left()); 9 -> go(top(), bottom())
            10 -> { go(top(), right()); go(bottom(), left()) }
            11 -> go(top(), right()); 12 -> go(right(), left()); 13 -> go(right(), bottom()); 14 -> go(bottom(), left())
        }
    }
    val out = ArrayList<List<P2>>()
    while (next.isNotEmpty()) {
        val start = next.keys.first()
        val loop = ArrayList<P2>()
        var at: Long? = start
        while (at != null) { val to = next.remove(at) ?: break; loop += places.getValue(at); at = to }
        if (loop.size >= 3) out += loop
    }
    return out
}

internal fun simplified(loop: List<P2>, slack: Float): List<P2> {
    if (loop.size < 8) return loop
    val far = loop.indices.maxBy { hypot(loop[it].x - loop[0].x, loop[it].y - loop[0].y) }
    val keep = BooleanArray(loop.size + 1)
    val at = { i: Int -> loop[i % loop.size] }
    keep[0] = true; keep[far] = true; keep[loop.size] = true
    val stack = ArrayDeque(listOf(0 to far, far to loop.size))
    while (stack.isNotEmpty()) {
        val (a, b) = stack.removeLast()
        val p = at(a); val q = at(b)
        val l = hypot(q.x - p.x, q.y - p.y)
        var worst = slack; var split = -1
        for (i in a + 1 until b) {
            val o = at(i)
            val d = if (l < 1e-6f) hypot(o.x - p.x, o.y - p.y) else abs((q.x - p.x) * (p.y - o.y) - (p.x - o.x) * (q.y - p.y)) / l
            if (d > worst) { worst = d; split = i }
        }
        if (split > 0) { keep[split] = true; stack += a to split; stack += split to b }
    }
    return loop.indices.filter { keep[it] }.map { loop[it] }
}

private fun edgeDistance(field: Array<FloatArray>): Array<FloatArray> {
    val f = padded(field)
    val w = f[0].size; val h = f.size
    val rims = ArrayList<P2>()
    for (loop in traced(field)) for (p in loop) rims += P2(p.x + 0.5f, p.y + 0.5f)
    val cells = 4
    val bins = HashMap<Int, ArrayList<P2>>()
    for (p in rims) bins.getOrPut((p.y / cells).toInt() * 4096 + (p.x / cells).toInt()) { ArrayList() } += p
    val out = Array(h) { FloatArray(w) }
    for (y in 0 until h) for (x in 0 until w) {
        if (f[y][x] < 0.5f) continue
        var best = Float.MAX_VALUE
        var ring = 0
        val cx = x / cells; val cy = y / cells
        while (ring <= max(w, h) / cells + 1 && best > (ring - 1) * cells) {
            for (by in cy - ring..cy + ring) for (bx in cx - ring..cx + ring) {
                if (max(abs(bx - cx), abs(by - cy)) != ring) continue
                for (p in bins[by * 4096 + bx] ?: continue) best = min(best, hypot(p.x - x, p.y - y))
            }
            ring++
        }
        out[y][x] = if (best == Float.MAX_VALUE) 0f else best
    }
    return Array(field.size) { j -> FloatArray(field[0].size) { i -> out[j + 1][i + 1] } }
}

private class Sheet(val field: Array<FloatArray>, val front: (Float, Float) -> Float, val back: (Float, Float) -> Float, val span: Float) {
    private val f = padded(field)
    private val w = f[0].size
    private val h = f.size
    private val across = field[0].size.toFloat()
    private val down = field.size.toFloat()
    private val ids = HashMap<Long, Int>()
    val spots = ArrayList<P2>()
    val rim = HashMap<Int, Int>()
    val faces = ArrayList<IntArray>()

    private fun spot(key: Long, x: Float, y: Float): Int = ids.getOrPut(key) { spots += P2(x, y); spots.size - 1 }
    private fun corner(x: Int, y: Int) = spot((y.toLong() * w + x) * 3, x.toFloat(), y.toFloat())
    private fun cut(x: Int, y: Int, vertical: Boolean): Int {
        val a = f[y][x]; val b = if (vertical) f[y + 1][x] else f[y][x + 1]
        val k = ((0.5f - a) / (b - a)).coerceIn(0.02f, 0.98f)
        return spot((y.toLong() * w + x) * 3 + if (vertical) 2 else 1, if (vertical) x.toFloat() else x + k, if (vertical) y + k else y.toFloat())
    }

    init {
        for (y in 0 until h - 1) for (x in 0 until w - 1) {
            val on = booleanArrayOf(f[y][x] >= 0.5f, f[y][x + 1] >= 0.5f, f[y + 1][x + 1] >= 0.5f, f[y + 1][x] >= 0.5f)
            if (on.none { it }) continue
            val cx = intArrayOf(x, x + 1, x + 1, x); val cy = intArrayOf(y, y, y + 1, y + 1)
            val poly = ArrayList<Int>(); val cutHere = ArrayList<Boolean>()
            for (i in 0..3) {
                val j = (i + 1) % 4
                if (on[i]) { poly += corner(cx[i], cy[i]); cutHere += false }
                if (on[i] != on[j]) {
                    poly += when (i) { 0 -> cut(x, y, false); 1 -> cut(x + 1, y, true); 2 -> cut(x, y + 1, false); else -> cut(x, y, true) }
                    cutHere += true
                }
            }
            for (i in 1 until poly.size - 1) faces += intArrayOf(poly[0], poly[i], poly[i + 1])
            for (i in poly.indices) { val j = (i + 1) % poly.size; if (cutHere[i] && cutHere[j] && !on.all { it }) rim[poly[i]] = poly[j] }
        }
    }

    private fun place(p: P2, z: Float) = V3(((p.x - 0.5f) / across - 0.5f) * across / max(across, down) * span, (0.5f - (p.y - 0.5f) / down) * down / max(across, down) * span, z)

    fun lay(front: SolidPart, back: SolidPart, side: SolidPart?, joined: Boolean) {
        fun cover(height: (Float, Float) -> Float) = spots.map { place(it, height(it.x, it.y)) }
        fun closed(at: List<V3>) = if (joined) at.mapIndexed { i, p -> if (i in rim) V3(p.x, p.y, 0f) else p } else at
        val tops = closed(cover(this.front)); val bottoms = closed(cover(this.back))
        fun normals(at: List<V3>, flip: Boolean): Array<V3> {
            val sums = Array(at.size) { V3(0f, 0f, 0f) }
            for (t in faces) { val n = (at[t[1]] - at[t[0]]).cross(at[t[2]] - at[t[0]]) * (if (flip) 1f else -1f); for (i in t) sums[i] = sums[i] + n }
            return sums
        }
        val up = normals(tops, false); val low = normals(bottoms, true)
        val outward = Array(spots.size) { V3(0f, 0f, 0f) }
        for ((a, b) in rim) { val d = tops[b] - tops[a]; val n = V3(-d.y, d.x, 0f).unit(); outward[a] = outward[a] + n; outward[b] = outward[b] + n }
        if (joined) for (i in spots.indices) if (outward[i].length > 0) { up[i] = outward[i]; low[i] = outward[i] }
        for ((part, at, n) in listOf(Triple(front, tops, up), Triple(back, bottoms, low))) {
            val mine = spots.indices.map { i -> part.vertex(at[i], n[i].unit(), ((spots[i].x - 0.5f) / across).coerceIn(0f, 1f), ((spots[i].y - 0.5f) / down).coerceIn(0f, 1f)) }
            for (t in faces) part.face(mine[t[0]], mine[t[1]], mine[t[2]])
        }
        if (side == null) return
        val made = HashMap<Int, Pair<Int, Int>>()
        fun wall(i: Int) = made.getOrPut(i) {
            val n = outward[i].unit()
            val s = ((spots[i].x - 0.5f - n.x) / across).coerceIn(0.002f, 0.998f); val t = ((spots[i].y - 0.5f + n.y) / down).coerceIn(0.002f, 0.998f)
            side.vertex(tops[i], n, s, t) to side.vertex(bottoms[i], n, s, t)
        }
        for ((a, b) in rim) { val p = wall(a); val q = wall(b); side.face(p.first, p.second, q.second); side.face(p.first, q.second, q.first) }
    }
}

private fun sampled(field: Array<FloatArray>, x: Float, y: Float): Float {
    val fx = (x - 1).coerceIn(0f, field[0].size - 1f); val fy = (y - 1).coerceIn(0f, field.size - 1f)
    val x0 = fx.toInt(); val y0 = fy.toInt()
    val x1 = min(x0 + 1, field[0].size - 1); val y1 = min(y0 + 1, field.size - 1)
    val a = field[y0][x0] + (field[y0][x1] - field[y0][x0]) * (fx - x0)
    val b = field[y1][x0] + (field[y1][x1] - field[y1][x0]) * (fx - x0)
    return a + (b - a) * (fy - y0)
}

internal class MadeSolid(val glb: ByteArray, val radius: Float, val x: Float, val y: Float)

internal fun madeSolid(source: Pixels, style: SolidStyle, depth: Float, round: Float, height: Pixels? = null, sideColor: FloatArray? = null): MadeSolid? {
    var left = source.width; var right = -1; var top = source.height; var bottom = -1
    for (y in 0 until source.height) for (x in 0 until source.width) if (source.channel(x, y, 3) > 8) { left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y) }
    if (right - left < 1 || bottom - top < 1) return null
    val parts = solidParts(source.trimmed(), style, depth, round, height, sideColor)
    val points = parts.flatMap { it.points }
    if (points.size < 3) return null
    val low = V3(points.minOf { it.x }, points.minOf { it.y }, points.minOf { it.z }); val high = V3(points.maxOf { it.x }, points.maxOf { it.y }, points.maxOf { it.z })
    val middle = (low + high) * 0.5f
    val unit = max(right - left + 1, bottom - top + 1) / 2f
    return MadeSolid(solidGlb(parts), points.maxOf { (it - middle).length } * unit, (left + right + 1) / 2f + middle.x * unit, (top + bottom + 1) / 2f - middle.y * unit)
}

internal fun imageSolid(source: Pixels, style: SolidStyle, depth: Float, round: Float, height: Pixels? = null, sideColor: FloatArray? = null): ByteArray =
    solidGlb(solidParts(source.trimmed(), style, depth, round, height, sideColor))

private fun solidParts(image: Pixels, style: SolidStyle, depth: Float, round: Float, height: Pixels?, sideColor: FloatArray?): List<SolidPart> {
    val average = image.average()
    fun linear(c: Float) = Math.pow(c.toDouble(), 2.2).toFloat()
    val sides = FloatArray(4) { if (it == 3) 1f else linear((sideColor?.get(it) ?: (average[it] * 0.8f)).coerceIn(0f, 1f)) }
    val white = floatArrayOf(1f, 1f, 1f, 1f)
    val png = image.paint()
    val front = SolidPart("Front", white, 0f, 0.4f, png); val side = SolidPart("Side", if (sideColor == null) white else sides, 0f, 0.4f, if (sideColor == null) png else null); val back = SolidPart("Back", white, 0f, 0.4f, png)
    val large = max(image.width, image.height).toFloat()
    if (style == SolidStyle.Extrude) {
        val k = min(1f, 512f / large)
        val across = max(2, ceil(image.width * k).toInt()); val down = max(2, ceil(image.height * k).toInt())
        val size = max(across, down).toFloat()
        val field = image.field(across, down) { x, y -> image.channel(x, y, 3) / 255f }
        val raw = traced(if (image.opaque()) field else softened(field, if (size > 200) 2 else 1))
        var slack = 0.45f
        var loops = raw.map { simplified(it, slack) }
        while (loops.sumOf { it.size } > 1600 && slack < 6f) { slack *= 1.5f; loops = raw.map { simplified(it, slack) }.filter { it.size >= 3 } }
        val placed = loops.map { loop -> loop.map { P2(((it.x) / across - 0.5f) * 2 * across / size, (0.5f - (it.y) / down) * 2 * down / size) } }
        pushedOut(outlines(placed), depth * 2, min(round * 0.05f, depth * 0.9f), front, side, back, sideColor == null) { p -> (p.x * size / across / 2 + 0.5f).coerceIn(0f, 1f) to (0.5f - p.y * size / down / 2).coerceIn(0f, 1f) }
        return listOf(front, side, back)
    }
    val cells = if (image.opaque()) 9000f else 11000f
    val k = min(1f, sqrt(cells / (image.width.toFloat() * image.height)))
    val across = max(3, (image.width * k).roundToInt()); val down = max(3, (image.height * k).roundToInt())
    val field = image.field(across, down) { x, y -> image.channel(x, y, 3) / 255f }
    val size = max(across, down).toFloat()
    if (style == SolidStyle.Inflate) {
        val far = edgeDistance(field)
        val most = far.maxOf { it.max() }.coerceAtLeast(1f)
        val reach = max(1.5f, most * (0.35f + 0.65f * round.coerceIn(0f, 1f)))
        val swell = softened(Array(down) { j -> FloatArray(across) { i -> min(far[j][i], reach).let { d -> sqrt(max(0f, d * (2 * reach - d))) * 2 / size } } }, 2)
        fun high(x: Float, y: Float): Float = sampled(swell, x, y) * depth / 0.15f
        Sheet(field, ::high, { x, y -> -high(x, y) }, 2f).lay(front, back, side, true)
        return listOf(front, side, back)
    }
    val map = height ?: image
    val heights = softened(map.field(across, down, map::brightness), 1 + (round.coerceIn(0f, 1f) * 4).roundToInt())
    val low = heights.minOf { it.min() }; val high = heights.maxOf { it.max() }
    val base = 0.04f
    Sheet(field, { x, y -> base + (sampled(heights, x, y) - low) / max(high - low, 0.05f) * depth * 1.6f }, { _, _ -> -base }, 2f).lay(front, back, side, false)
    return listOf(front, side, SolidPart("Back", sides, 0f, 0.6f).also { b -> b.points += back.points; b.normals += back.normals; b.u += back.u; b.v += back.v; b.corners += back.corners })
}

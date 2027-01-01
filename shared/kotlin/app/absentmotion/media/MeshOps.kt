package app.absentmotion.media

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val DenseEdge = 0.11f
private const val MaxWires = 6000

private class Sculpt(mesh: Mesh) {
    val at = Floats(); val out = Floats(); val uv = Floats(); val colors = Ints()
    val tris = Ints(); val slots = Ints(); val parts = Ints()
    val count get() = colors.size

    init {
        mesh.positions.forEach(at::add); mesh.normals.forEach(out::add); mesh.uvs.forEach(uv::add); mesh.colors.forEach(colors::add)
        mesh.triangles.forEach(tris::add); mesh.slots.forEach(slots::add); mesh.parts.forEach(parts::add)
    }

    fun point(i: Int) = V3(at.data[i * 3], at.data[i * 3 + 1], at.data[i * 3 + 2])
    fun normal(i: Int) = V3(out.data[i * 3], out.data[i * 3 + 1], out.data[i * 3 + 2])

    fun vertex(p: V3, n: V3, u: Float, v: Float, color: Int): Int {
        at.add(p.x); at.add(p.y); at.add(p.z); out.add(n.x); out.add(n.y); out.add(n.z); uv.add(u); uv.add(v); colors.add(color)
        return colors.size - 1
    }

    fun between(a: Int, b: Int): Int =
        vertex((point(a) + point(b)) * 0.5f, (normal(a) + normal(b)).unit(), (uv.data[a * 2] + uv.data[b * 2]) / 2, (uv.data[a * 2 + 1] + uv.data[b * 2 + 1]) / 2, colors.data[a])

    fun mesh(from: Mesh, skin: MeshSkin? = null) =
        Mesh(at.array(), out.array(), uv.array(), colors.array(), tris.array(), slots.array(), from.textures, from.twoSided, parts.array(), from.materials, skin, from.surfaces)
}

private fun IntArray.each(change: (Int, Int, Int, Int) -> Unit) { for (f in 0 until size / 3) change(f, this[f * 3], this[f * 3 + 1], this[f * 3 + 2]) }

private fun pair(a: Int, b: Int): Long = min(a, b).toLong() shl 32 or max(a, b).toLong()

private fun welded(at: FloatArray, count: Int): IntArray {
    val known = HashMap<Triple<Int, Int, Int>, Int>()
    return IntArray(count) { i -> known.getOrPut(Triple((at[i * 3] * 20000).roundToInt(), (at[i * 3 + 1] * 20000).roundToInt(), (at[i * 3 + 2] * 20000).roundToInt())) { known.size } }
}

/** for each triangle the other half of its square, or -1: two triangles in a row that share their longest side */
internal fun squares(mesh: Mesh): IntArray {
    val mate = IntArray(mesh.triangleCount) { -1 }
    val weld = welded(mesh.positions, mesh.vertexCount)
    fun p(i: Int) = V3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
    fun longest(f: Int): Int = (0..2).maxByOrNull { k -> (p(mesh.triangles[f * 3 + k]) - p(mesh.triangles[f * 3 + (k + 1) % 3])).length } ?: 0
    fun way(f: Int) = (p(mesh.triangles[f * 3 + 1]) - p(mesh.triangles[f * 3])).cross(p(mesh.triangles[f * 3 + 2]) - p(mesh.triangles[f * 3])).unit()
    var f = 0
    while (f + 1 < mate.size) {
        val a = longest(f); val b = longest(f + 1)
        fun side(t: Int, k: Int) = pair(weld[mesh.triangles[t * 3 + k]], weld[mesh.triangles[t * 3 + (k + 1) % 3]])
        if (side(f, a) == side(f + 1, b) && mesh.slots[f] == mesh.slots[f + 1] && way(f).dot(way(f + 1)) > 0.5f && bulging(mesh, f, f + 1, way(f) + way(f + 1))) { mate[f] = f + 1; mate[f + 1] = f; f += 2 } else f++
    }
    return mate
}

private fun mostlySquares(mate: IntArray) = mate.isNotEmpty() && mate.count { it >= 0 } >= mate.size * 0.8f

/** whether two halves make a square with no dent, so that a grid can be laid over it */
private fun bulging(mesh: Mesh, f: Int, g: Int, way: V3): Boolean {
    val c = corners(mesh, f, g).map { V3(mesh.positions[it * 3], mesh.positions[it * 3 + 1], mesh.positions[it * 3 + 2]) }
    val turns = (0..3).map { k -> (c[(k + 1) % 4] - c[k]).unit().cross((c[(k + 2) % 4] - c[(k + 1) % 4]).unit()).dot(way.unit()) }
    return turns.all { it > 0.15f } || turns.all { it < -0.15f }
}

/** the corners of a square in order, starting at one end of its diagonal */
private fun corners(mesh: Mesh, f: Int, g: Int): IntArray {
    val t = IntArray(3) { mesh.triangles[f * 3 + it] }
    fun p(i: Int) = V3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
    val k = (0..2).maxByOrNull { (p(t[it]) - p(t[(it + 1) % 3])).length } ?: 0
    val a = t[k]; val b = t[(k + 1) % 3]; val c = t[(k + 2) % 3]
    val d = (0..2).map { mesh.triangles[g * 3 + it] }.maxByOrNull { min((p(it) - p(a)).length, (p(it) - p(b)).length) } ?: c
    return intArrayOf(a, d, b, c)
}

/** every square becomes [times] x [times] squares, and every loose triangle the same number of rows, so the grid stays even */
internal fun gridded(mesh: Mesh, times: Int, budget: Int, known: IntArray? = null): Mesh {
    if (mesh.skin != null) return mesh
    var n = times.coerceIn(1, 32)
    while (n > 1 && mesh.triangleCount.toLong() * n * n > budget) n--
    if (n < 2) return mesh
    val mate = known ?: squares(mesh)
    val s = Sculpt(mesh)
    s.tris.size = 0; s.slots.size = 0; s.parts.size = 0
    val edges = HashMap<Triple<Int, Int, Int>, Int>()
    fun mix(ids: IntArray, w: FloatArray): Int {
        var p = V3(0f, 0f, 0f); var q = V3(0f, 0f, 0f); var u = 0f; var v = 0f
        for (i in ids.indices) { p += s.point(ids[i]) * w[i]; q += s.normal(ids[i]) * w[i]; u += mesh.uvs[ids[i] * 2] * w[i]; v += mesh.uvs[ids[i] * 2 + 1] * w[i] }
        return s.vertex(p, q.unit(), u, v, mesh.colors[ids[w.indices.maxByOrNull { w[it] } ?: 0]])
    }
    fun along(a: Int, b: Int, step: Int): Int = if (step == 0) a else if (step == n) b else {
        val lo = min(a, b); val hi = max(a, b); val at = if (a == lo) step else n - step
        edges.getOrPut(Triple(lo, hi, at)) { mix(intArrayOf(lo, hi), floatArrayOf(1f - at.toFloat() / n, at.toFloat() / n)) }
    }
    fun face(f: Int, x: Int, y: Int, z: Int) { s.tris.add(x); s.tris.add(y); s.tris.add(z); s.slots.add(mesh.slots[f]); s.parts.add(mesh.parts[f]) }
    for (f in 0 until mesh.triangleCount) {
        val g = mate[f]
        if (g in 0 until f) continue
        if (g > f) {
            val c = corners(mesh, f, g)
            val grid = Array(n + 1) { j -> IntArray(n + 1) { i ->
                when {
                    j == 0 -> along(c[0], c[1], i); j == n -> along(c[3], c[2], i); i == 0 -> along(c[0], c[3], j); i == n -> along(c[1], c[2], j)
                    else -> { val x = i.toFloat() / n; val y = j.toFloat() / n; mix(c, floatArrayOf((1 - x) * (1 - y), x * (1 - y), x * y, (1 - x) * y)) }
                }
            } }
            for (j in 0 until n) for (i in 0 until n) { face(f, grid[j][i], grid[j][i + 1], grid[j + 1][i + 1]); face(f, grid[j][i], grid[j + 1][i + 1], grid[j + 1][i]) }
        } else {
            val a = mesh.triangles[f * 3]; val b = mesh.triangles[f * 3 + 1]; val c = mesh.triangles[f * 3 + 2]
            val rows = Array(n + 1) { j -> IntArray(n + 1 - j) { i ->
                when {
                    j == 0 -> along(a, b, i); i == 0 -> along(a, c, j); i == n - j -> along(b, c, j)
                    else -> mix(intArrayOf(a, b, c), floatArrayOf((n - i - j).toFloat() / n, i.toFloat() / n, j.toFloat() / n))
                }
            } }
            for (j in 0 until n) for (i in 0 until n - j) { face(f, rows[j][i], rows[j][i + 1], rows[j + 1][i]); if (i < n - j - 1) face(f, rows[j][i + 1], rows[j + 1][i + 1], rows[j + 1][i]) }
        }
    }
    return s.mesh(mesh)
}

/** the side of a square sheet made of rows of squares, such as the floor and the terrain, or 0 */
internal fun sheetSide(mesh: Mesh): Int {
    val side = sqrt(mesh.triangleCount / 2f).roundToInt()
    return if (side > 0 && mesh.triangleCount == side * side * 2 && mesh.vertexCount == (side + 1) * (side + 1) && mesh.skin == null) side else 0
}

/** a sheet drawn again with [across] squares on each side */
internal fun resheeted(mesh: Mesh, across: Int, budget: Int): Mesh {
    val side = sheetSide(mesh)
    if (side == 0) return mesh
    val n = across.coerceIn(1, max(1, sqrt(budget / 2f).toInt()))
    val s = Sculpt(mesh)
    val from = s.count
    fun old(i: Int, j: Int): Int {
        val cell = (min(j, side - 1) * side + min(i, side - 1)) * 6
        return mesh.triangles[cell + (if (i < side) (if (j < side) 0 else 5) else if (j < side) 1 else 2)]
    }
    for (j in 0..n) for (i in 0..n) {
        val x = i.toFloat() * side / n; val y = j.toFloat() * side / n
        val a = min(x.toInt(), side - 1); val b = min(y.toInt(), side - 1); val fx = x - a; val fy = y - b
        val ids = intArrayOf(old(a, b), old(a + 1, b), old(a + 1, b + 1), old(a, b + 1)); val w = floatArrayOf((1 - fx) * (1 - fy), fx * (1 - fy), fx * fy, (1 - fx) * fy)
        var p = V3(0f, 0f, 0f); var q = V3(0f, 0f, 0f); var u = 0f; var v = 0f
        for (k in 0..3) { p += s.point(ids[k]) * w[k]; q += s.normal(ids[k]) * w[k]; u += mesh.uvs[ids[k] * 2] * w[k]; v += mesh.uvs[ids[k] * 2 + 1] * w[k] }
        s.vertex(p, q.unit(), u, v, mesh.colors[ids[0]])
    }
    val fresh = Sculpt(s.mesh(mesh)).also { it.at.size = 0; it.out.size = 0; it.uv.size = 0; it.colors.size = 0; it.tris.size = 0; it.slots.size = 0; it.parts.size = 0 }
    for (i in from until s.count) fresh.vertex(s.point(i), s.normal(i), s.uv.data[i * 2], s.uv.data[i * 2 + 1], s.colors.data[i])
    for (j in 0 until n) for (i in 0 until n) {
        val a = j * (n + 1) + i
        for (k in intArrayOf(a, a + 1, a + n + 2, a, a + n + 2, a + n + 1)) fresh.tris.add(k)
        repeat(2) { fresh.slots.add(mesh.slots[0]); fresh.parts.add(mesh.parts[0]) }
    }
    return fresh.mesh(mesh)
}

internal fun dense(mesh: Mesh, edge: Float, budget: Int): Mesh {
    if (mesh.skin != null) return mesh
    val mate = squares(mesh)
    if (mostlySquares(mate)) {
        fun p(i: Int) = V3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
        val side = mate.indices.filter { mate[it] > it }.maxOfOrNull { f -> val c = corners(mesh, f, mate[f]); max((p(c[0]) - p(c[1])).length, (p(c[1]) - p(c[2])).length) } ?: 0f
        return gridded(mesh, ceil(side / edge).toInt(), budget, mate)
    }
    val s = Sculpt(mesh)
    repeat(7) {
        val weld = welded(s.at.data, s.count)
        fun long(a: Int, b: Int) = weld[a] != weld[b] && (s.point(a) - s.point(b)).length > edge
        val tris = s.tris.array(); val slots = s.slots.array(); val parts = s.parts.array()
        var splits = 0
        tris.each { _, a, b, c -> splits += (if (long(a, b)) 1 else 0) + (if (long(b, c)) 1 else 0) + (if (long(c, a)) 1 else 0) }
        if (splits == 0 || tris.size / 3 + splits > budget) return s.mesh(mesh)
        val halves = HashMap<Long, Int>()
        fun half(a: Int, b: Int) = halves.getOrPut(pair(a, b)) { s.between(min(a, b), max(a, b)) }
        s.tris.size = 0; s.slots.size = 0; s.parts.size = 0
        tris.each { f, a, b, c ->
            fun face(x: Int, y: Int, z: Int) { s.tris.add(x); s.tris.add(y); s.tris.add(z); s.slots.add(slots[f]); s.parts.add(parts[f]) }
            val v = intArrayOf(a, b, c)
            val cut = booleanArrayOf(long(a, b), long(b, c), long(c, a))
            when (cut.count { it }) {
                0 -> face(a, b, c)
                1 -> { val k = cut.indexOfFirst { it }; val m = half(v[k], v[(k + 1) % 3]); face(v[k], m, v[(k + 2) % 3]); face(m, v[(k + 1) % 3], v[(k + 2) % 3]) }
                2 -> {
                    val k = cut.indexOfFirst { !it }
                    val p = v[k]; val q = v[(k + 1) % 3]; val r = v[(k + 2) % 3]
                    val m = half(q, r); val n = half(r, p)
                    face(m, r, n)
                    if ((s.point(p) - s.point(m)).length < (s.point(q) - s.point(n)).length) { face(p, q, m); face(p, m, n) } else { face(p, q, n); face(q, m, n) }
                }
                else -> { val m = half(a, b); val n = half(b, c); val o = half(c, a); face(a, m, o); face(m, b, n); face(o, n, c); face(m, n, o) }
            }
        }
    }
    return s.mesh(mesh)
}

internal fun smoothed(mesh: Mesh, levels: Int, budget: Int): Mesh {
    if (mesh.skin != null) return mesh
    var now = mesh
    repeat(levels.coerceIn(0, 4)) {
        if (now.triangles.size / 3 * 4 > budget) return now
        val s = Sculpt(now)
        val old = s.count
        val weld = welded(now.positions, old)
        val points = (weld.maxOrNull() ?: -1) + 1
        val place = arrayOfNulls<V3>(points)
        for (i in 0 until old) if (place[weld[i]] == null) place[weld[i]] = s.point(i)
        class Edge(val a: Int, val b: Int) { var far = V3(0f, 0f, 0f); var faces = 0 }
        val edges = HashMap<Long, Edge>()
        now.triangles.each { _, a, b, c ->
            val v = intArrayOf(weld[a], weld[b], weld[c])
            for (k in 0..2) { val x = v[k]; val y = v[(k + 1) % 3]; if (x != y) edges.getOrPut(pair(x, y)) { Edge(min(x, y), max(x, y)) }.let { it.far = it.far + place[v[(k + 2) % 3]]!!; it.faces++ } }
        }
        val sums = Array(points) { V3(0f, 0f, 0f) }; val degree = IntArray(points); val rims = Array(points) { V3(0f, 0f, 0f) }; val rim = IntArray(points)
        for (e in edges.values) {
            sums[e.a] = sums[e.a] + place[e.b]!!; sums[e.b] = sums[e.b] + place[e.a]!!; degree[e.a]++; degree[e.b]++
            if (e.faces != 2) { rims[e.a] = rims[e.a] + place[e.b]!!; rims[e.b] = rims[e.b] + place[e.a]!!; rim[e.a]++; rim[e.b]++ }
        }
        val moved = Array(points) { i ->
            val p = place[i]!!
            when {
                rim[i] == 2 -> p * 0.75f + rims[i] * 0.125f
                rim[i] > 0 || degree[i] < 3 -> p
                else -> { val n = degree[i]; val w = 0.375f + 0.25f * cos(6.2831855f / n); val b = (0.625f - w * w) / n; p * (1 - n * b) + sums[i] * b }
            }
        }
        val halves = HashMap<Long, Int>()
        fun half(a: Int, b: Int) = halves.getOrPut(pair(a, b)) {
            val made = s.between(min(a, b), max(a, b))
            edges[pair(weld[a], weld[b])]?.takeIf { it.faces == 2 }?.let { e ->
                val p = (place[e.a]!! + place[e.b]!!) * 0.375f + e.far * 0.125f
                s.at.data[made * 3] = p.x; s.at.data[made * 3 + 1] = p.y; s.at.data[made * 3 + 2] = p.z
            }
            made
        }
        s.tris.size = 0; s.slots.size = 0; s.parts.size = 0
        now.triangles.each { f, a, b, c ->
            val m = half(a, b); val n = half(b, c); val o = half(c, a)
            for (t in intArrayOf(a, m, o, m, b, n, o, n, c, m, n, o)) s.tris.add(t)
            repeat(4) { s.slots.add(now.slots[f]); s.parts.add(now.parts[f]) }
        }
        for (i in 0 until old) moved[weld[i]].let { p -> s.at.data[i * 3] = p.x; s.at.data[i * 3 + 1] = p.y; s.at.data[i * 3 + 2] = p.z }
        now = rounded(s.mesh(now))
    }
    return now
}

private fun rounded(mesh: Mesh): Mesh {
    val weld = welded(mesh.positions, mesh.vertexCount)
    val sums = Array((weld.maxOrNull() ?: -1) + 1) { V3(0f, 0f, 0f) }
    fun p(i: Int) = V3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
    mesh.triangles.each { _, a, b, c ->
        var n = (p(b) - p(a)).cross(p(c) - p(a))
        if (n.dot(V3(mesh.normals[a * 3], mesh.normals[a * 3 + 1], mesh.normals[a * 3 + 2])) < 0) n = n * -1f
        for (i in intArrayOf(a, b, c)) sums[weld[i]] = sums[weld[i]] + n
    }
    val normals = FloatArray(mesh.normals.size)
    for (i in 0 until mesh.vertexCount) sums[weld[i]].unit().let { normals[i * 3] = it.x; normals[i * 3 + 1] = it.y; normals[i * 3 + 2] = it.z }
    return Mesh(mesh.positions, normals, mesh.uvs, mesh.colors, mesh.triangles, mesh.slots, mesh.textures, mesh.twoSided, mesh.parts, mesh.materials, mesh.skin, mesh.surfaces)
}

internal fun lowered(mesh: Mesh, cells: Int): Mesh {
    if (mesh.skin != null) return mesh
    val n = cells.coerceIn(2, 64)
    val cell = HashMap<Triple<Int, Int, Int>, Int>()
    val own = IntArray(mesh.vertexCount) { i -> cell.getOrPut(Triple(((mesh.positions[i * 3] + 1) * n / 2).toInt(), ((mesh.positions[i * 3 + 1] + 1) * n / 2).toInt(), ((mesh.positions[i * 3 + 2] + 1) * n / 2).toInt())) { cell.size } }
    val sums = FloatArray(cell.size * 3); val counts = IntArray(cell.size)
    for (i in own.indices) { for (c in 0..2) sums[own[i] * 3 + c] += mesh.positions[i * 3 + c]; counts[own[i]]++ }
    val s = Sculpt(mesh)
    for (i in own.indices) for (c in 0..2) s.at.data[i * 3 + c] = sums[own[i] * 3 + c] / counts[own[i]]
    s.tris.size = 0; s.slots.size = 0; s.parts.size = 0
    val seen = HashSet<Triple<Int, Int, Int>>()
    mesh.triangles.each { f, a, b, c ->
        val key = listOf(own[a], own[b], own[c])
        if (key.toSet().size == 3 && seen.add(key.sorted().let { Triple(it[0], it[1], it[2]) })) { s.tris.add(a); s.tris.add(b); s.tris.add(c); s.slots.add(mesh.slots[f]); s.parts.add(mesh.parts[f]) }
    }
    return if (s.tris.size < 12) mesh else s.mesh(mesh)
}

internal fun faceted(mesh: Mesh): Mesh {
    if (mesh.skin != null) return mesh
    val s = Sculpt(mesh)
    val mate = squares(mesh)
    s.at.size = 0; s.out.size = 0; s.uv.size = 0; s.colors.size = 0; s.tris.size = 0
    fun p(i: Int) = V3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
    fun n(i: Int) = V3(mesh.normals[i * 3], mesh.normals[i * 3 + 1], mesh.normals[i * 3 + 2])
    fun own(f: Int) = (p(mesh.triangles[f * 3 + 1]) - p(mesh.triangles[f * 3])).cross(p(mesh.triangles[f * 3 + 2]) - p(mesh.triangles[f * 3]))
    mesh.triangles.each { f, a, b, c ->
        var way = (if (mate[f] >= 0) own(f) + own(mate[f]) else own(f)).unit()
        if (way.dot(n(a) + n(b) + n(c)) < 0) way = way * -1f
        for (i in intArrayOf(a, b, c)) s.tris.add(s.vertex(p(i), way, mesh.uvs[i * 2], mesh.uvs[i * 2 + 1], mesh.colors[i]))
    }
    return s.mesh(mesh)
}

internal fun wired(mesh: Mesh, thick: Float): Mesh {
    if (mesh.skin != null) return mesh
    val weld = welded(mesh.positions, mesh.vertexCount)
    val mate = squares(mesh)
    fun p(i: Int) = V3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
    class Wire(val a: Int, val b: Int, val face: Int, val way: V3) { var flat = false }
    val wires = LinkedHashMap<Long, Wire>()
    mesh.triangles.each { f, a, b, c ->
        val way = (p(b) - p(a)).cross(p(c) - p(a)).unit()
        for ((x, y) in listOf(a to b, b to c, c to a)) if (weld[x] != weld[y]) {
            val known = wires[pair(weld[x], weld[y])]
            if (known == null) wires[pair(weld[x], weld[y])] = Wire(x, y, f, way) else if (mate[f] >= 0 || mate[known.face] >= 0) { if (mate[f] == known.face) known.flat = true } else if (abs(known.way.dot(way)) > 0.9995f) known.flat = true
        }
    }
    val shown = wires.values.filter { !it.flat }.ifEmpty { wires.values.toList() }
    if (shown.size > MaxWires) return mesh
    val s = Sculpt(mesh)
    s.at.size = 0; s.out.size = 0; s.uv.size = 0; s.colors.size = 0; s.tris.size = 0; s.slots.size = 0; s.parts.size = 0
    val r = thick.coerceIn(0.002f, 0.3f) / 2
    for (w in shown) {
        val from = p(w.a); val to = p(w.b); val along = (to - from).unit()
        val side = along.cross(if (abs(along.y) < 0.9f) V3(0f, 1f, 0f) else V3(1f, 0f, 0f)).unit(); val up = along.cross(side)
        val a = from - along * (r * 0.7f); val b = to + along * (r * 0.7f)
        fun face(c1: V3, c2: V3, c3: V3, c4: V3, n: V3) {
            val v = listOf(c1 to w.a, c2 to w.a, c3 to w.b, c4 to w.b).map { (q, i) -> s.vertex(q, n, mesh.uvs[i * 2], mesh.uvs[i * 2 + 1], mesh.colors[i]) }
            for (k in intArrayOf(0, 1, 2, 0, 2, 3)) s.tris.add(v[k])
            repeat(2) { s.slots.add(mesh.slots[w.face]); s.parts.add(mesh.parts[w.face]) }
        }
        val c = listOf(side * r + up * r, side * r - up * r, side * -r - up * r, side * -r + up * r)
        val n = listOf(side, up * -1f, side * -1f, up)
        for (k in 0..3) face(a + c[k], a + c[(k + 1) % 4], b + c[(k + 1) % 4], b + c[k], n[k])
        face(a + c[0], a + c[3], a + c[2], a + c[1], along * -1f)
        face(b + c[0], b + c[1], b + c[2], b + c[3], along)
    }
    return s.mesh(mesh)
}

internal fun reshaped(mesh: Mesh, kinds: Map<Char, String>, budget: Int): Mesh {
    var now = mesh
    kinds['d']?.let { how ->
        now = when {
            how.startsWith("g") -> how.drop(1).toIntOrNull()?.let { n -> if (sheetSide(now) > 0) resheeted(now, n, budget) else gridded(now, (n / 24).coerceAtLeast(1), budget) } ?: now
            how.startsWith("q") -> gridded(now, how.drop(1).toIntOrNull() ?: 1, budget)
            how.startsWith("s") -> smoothed(now, how.drop(1).toIntOrNull() ?: 1, budget)
            else -> dense(now, DenseEdge / (how.toFloatOrNull() ?: 1f).coerceIn(0.25f, 4f), budget)
        }
    }
    kinds['f']?.let { how ->
        how.toIntOrNull()?.takeIf { it > 1 }?.let { now = lowered(now, it) }
        now = faceted(now)
    }
    kinds['w']?.toFloatOrNull()?.takeIf { it > 0 }?.let { now = wired(now, it) }
    kinds['b']?.takeIf { it.isNotEmpty() }?.let { now = rigged(now, it) }
    return now
}

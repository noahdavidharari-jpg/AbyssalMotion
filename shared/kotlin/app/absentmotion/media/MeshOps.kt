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

internal fun dense(mesh: Mesh, edge: Float, budget: Int): Mesh {
    if (mesh.skin != null) return mesh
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
    s.at.size = 0; s.out.size = 0; s.uv.size = 0; s.colors.size = 0; s.tris.size = 0
    fun p(i: Int) = V3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
    fun n(i: Int) = V3(mesh.normals[i * 3], mesh.normals[i * 3 + 1], mesh.normals[i * 3 + 2])
    mesh.triangles.each { _, a, b, c ->
        var way = (p(b) - p(a)).cross(p(c) - p(a)).unit()
        if (way.dot(n(a) + n(b) + n(c)) < 0) way = way * -1f
        for (i in intArrayOf(a, b, c)) s.tris.add(s.vertex(p(i), way, mesh.uvs[i * 2], mesh.uvs[i * 2 + 1], mesh.colors[i]))
    }
    return s.mesh(mesh)
}

internal fun wired(mesh: Mesh, thick: Float): Mesh {
    if (mesh.skin != null) return mesh
    val weld = welded(mesh.positions, mesh.vertexCount)
    fun p(i: Int) = V3(mesh.positions[i * 3], mesh.positions[i * 3 + 1], mesh.positions[i * 3 + 2])
    class Wire(val a: Int, val b: Int, val face: Int, val way: V3) { var flat = false }
    val wires = LinkedHashMap<Long, Wire>()
    mesh.triangles.each { f, a, b, c ->
        val way = (p(b) - p(a)).cross(p(c) - p(a)).unit()
        for ((x, y) in listOf(a to b, b to c, c to a)) if (weld[x] != weld[y]) {
            val known = wires[pair(weld[x], weld[y])]
            if (known == null) wires[pair(weld[x], weld[y])] = Wire(x, y, f, way) else if (abs(known.way.dot(way)) > 0.9995f) known.flat = true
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

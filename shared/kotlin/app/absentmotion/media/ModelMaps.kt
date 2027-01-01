package app.absentmotion.media

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.sqrt

internal fun dressed(plain: Mesh, maps: Map<Int, Map<Char, String>>, budget: Int, open: (String) -> ByteArray?, pixels: (ByteArray) -> Pixels?): Mesh {
    val kinds = if (plain.film != null) emptyMap() else maps[0].orEmpty()
    return if (kinds.keys.any { it in "dfwb" }) pictured(reshaped(plain, kinds - 'b', budget), maps, budget, open, pixels).let { if ('b' in kinds) reshaped(it, kinds.filterKeys { k -> k == 'b' }, budget) else it }
        else pictured(plain, maps, budget, open, pixels)
}

private fun pictured(mesh: Mesh, maps: Map<Int, Map<Char, String>>, budget: Int, open: (String) -> ByteArray?, pixels: (ByteArray) -> Pixels?): Mesh {
    if (maps.isEmpty() || mesh.surfaces.isEmpty()) return mesh
    val textures = ArrayList(mesh.textures)
    val slots = HashMap<String, Int>()
    fun slot(name: String?): Int = if (name.isNullOrEmpty()) -1 else slots.getOrPut(name) { open(name)?.let { textures += it; textures.size - 1 } ?: -1 }
    val surfaces = mesh.surfaces.copyOf()
    var shaped = mesh
    for ((part, kinds) in maps) {
        val at = part * ModelSurface.VALUES
        if (part < 0 || at + ModelSurface.VALUES > surfaces.size) continue
        slot(kinds['r']).takeIf { it >= 0 }?.let { surfaces[at + 9] = it.toFloat(); surfaces[at + 1] = 1f; surfaces[at + 14] = 1f }
        slot(kinds['g']).takeIf { it >= 0 }?.let { surfaces[at + 11] = it.toFloat(); if ((2..4).all { c -> surfaces[at + c] == 0f }) for (c in 2..4) surfaces[at + c] = 1f }
        slot(kinds['s']).takeIf { it >= 0 }?.let { surfaces[at + 12] = it.toFloat() }
        val height = slot(kinds['h'])
        if (height >= 0) {
            surfaces[at + 10] = height.toFloat(); surfaces[at + 15] = 1f
            val push = (kinds['p']?.toFloatOrNull() ?: 0f).coerceIn(-1f, 1f)
            if (push != 0f && shaped.skin == null && shaped.film == null) pixels(textures[height])?.let { shaped = pushed(shaped, part, it, push, budget) }
        }
        slot(kinds['n']).takeIf { it >= 0 }?.let { surfaces[at + 10] = it.toFloat(); surfaces[at + 15] = 0f }
    }
    return Mesh(shaped.positions, shaped.normals, shaped.uvs, shaped.colors, shaped.triangles, shaped.slots, textures, shaped.twoSided, shaped.parts, mesh.materials, shaped.skin, surfaces, shaped.film)
}

private fun pushed(mesh: Mesh, part: Int, map: Pixels, push: Float, budget: Int): Mesh {
    val mine = (0 until mesh.triangleCount).filter { mesh.parts[it] == part }
    if (mine.isEmpty()) return mesh
    val p = mesh.positions
    fun edge(a: Int, b: Int): Float { val x = p[a * 3] - p[b * 3]; val y = p[a * 3 + 1] - p[b * 3 + 1]; val z = p[a * 3 + 2] - p[b * 3 + 2]; return sqrt(x * x + y * y + z * z) }
    val points = Floats(); val normals = Floats(); val uvs = Floats(); val colors = Ints()
    points.reserve(p.size); for (v in p) points.add(v); for (v in mesh.normals) normals.add(v); for (v in mesh.uvs) uvs.add(v); for (v in mesh.colors) colors.add(v)
    val room = max(budget - (mesh.triangleCount - mine.size), 1000)
    val corners = ArrayList<IntArray>()
    val halves = HashMap<Long, Int>()
    fun half(a: Int, b: Int): Int = halves.getOrPut(minOf(a, b).toLong() shl 32 or maxOf(a, b).toLong()) {
        for (i in 0..2) points.add((points.data[a * 3 + i] + points.data[b * 3 + i]) / 2)
        val n = FloatArray(3) { normals.data[a * 3 + it] + normals.data[b * 3 + it] }
        val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]).coerceAtLeast(1e-6f)
        for (i in 0..2) normals.add(n[i] / l)
        for (i in 0..1) uvs.add((uvs.data[a * 2 + i] + uvs.data[b * 2 + i]) / 2)
        colors.add(colors.data[a])
        colors.size - 1
    }
    var now = mine.map { k -> intArrayOf(mesh.triangles[k * 3], mesh.triangles[k * 3 + 1], mesh.triangles[k * 3 + 2]) }
    val slot = mesh.slots[mine[0]]
    val longest = now.maxOf { max(edge(it[0], it[1]), max(edge(it[1], it[2]), edge(it[0], it[2]))) }
    var levels = ceil(log2(max(longest / 0.028f, 1f))).toInt()
    while (levels > 0 && now.isNotEmpty()) {
        fun long(a: Int, b: Int): Boolean { val x = points.data[a * 3] - points.data[b * 3]; val y = points.data[a * 3 + 1] - points.data[b * 3 + 1]; val z = points.data[a * 3 + 2] - points.data[b * 3 + 2]; return x * x + y * y + z * z > 0.028f * 0.028f }
        if (now.size * 2 > room) break
        val next = ArrayList<IntArray>(now.size * 4)
        for (t in now) {
            val (a, b, c) = t
            val ab = if (long(a, b)) half(a, b) else -1; val bc = if (long(b, c)) half(b, c) else -1; val ca = if (long(c, a)) half(c, a) else -1
            when {
                ab >= 0 && bc >= 0 && ca >= 0 -> { next += intArrayOf(a, ab, ca); next += intArrayOf(ab, b, bc); next += intArrayOf(ca, bc, c); next += intArrayOf(ab, bc, ca) }
                ab >= 0 && bc >= 0 -> { next += intArrayOf(ab, b, bc); next += intArrayOf(a, ab, bc); next += intArrayOf(a, bc, c) }
                bc >= 0 && ca >= 0 -> { next += intArrayOf(bc, c, ca); next += intArrayOf(b, bc, ca); next += intArrayOf(b, ca, a) }
                ca >= 0 && ab >= 0 -> { next += intArrayOf(ca, a, ab); next += intArrayOf(c, ca, ab); next += intArrayOf(c, ab, b) }
                ab >= 0 -> { next += intArrayOf(a, ab, c); next += intArrayOf(ab, b, c) }
                bc >= 0 -> { next += intArrayOf(b, bc, a); next += intArrayOf(bc, c, a) }
                ca >= 0 -> { next += intArrayOf(c, ca, b); next += intArrayOf(ca, a, b) }
                else -> next += t
            }
        }
        if (next.size > room) break
        now = next
        levels--
    }
    corners += now
    val used = now.flatMapTo(LinkedHashSet()) { it.toList() }
    fun spot(v: Int) = (0..2).fold(17L) { h, i -> h * 100003 + kotlin.math.round(points.data[v * 3 + i] * 20000f).toLong() }
    val ways = HashMap<Long, FloatArray>()
    for (v in used) ways.getOrPut(spot(v)) { FloatArray(5) }.let { w ->
        for (i in 0..2) w[i] += normals.data[v * 3 + i]
        fun wrapped(x: Float) = x - floor(x)
        val x = (wrapped(uvs.data[v * 2].let { if (it == 1f) 0.9999f else it }) * map.width).toInt().coerceIn(0, map.width - 1); val y = (wrapped(uvs.data[v * 2 + 1].let { if (it == 1f) 0.9999f else it }) * map.height).toInt().coerceIn(0, map.height - 1)
        var sum = 0f; var count = 0
        for (dy in -1..1) for (dx in -1..1) { sum += map.brightness((x + dx).coerceIn(0, map.width - 1), (y + dy).coerceIn(0, map.height - 1)); count++ }
        w[3] += sum / count; w[4]++
    }
    val moved = HashMap<Int, FloatArray>()
    for (v in used) ways.getValue(spot(v)).let { w ->
        val l = sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]).coerceAtLeast(1e-6f)
        val by = w[3] / w[4] * push * 0.5f
        moved[v] = FloatArray(3) { points.data[v * 3 + it] + w[it] / l * by }
    }
    fun group(v: Int) = spot(v) * 31 + (0..2).fold(0L) { h, i -> h * 7 + kotlin.math.round(normals.data[v * 3 + i] * 1.5f).toLong() }
    val sums = HashMap<Long, FloatArray>()
    val groups = used.associateWith(::group)
    for (t in now) {
        val a = moved.getValue(t[0]); val b = moved.getValue(t[1]); val c = moved.getValue(t[2])
        val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]; val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
        val n = floatArrayOf(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
        for (v in t) {
            val own = (0..2).sumOf { (n[it] * normals.data[v * 3 + it]).toDouble() }
            sums.getOrPut(groups.getValue(v)) { FloatArray(3) }.let { s -> for (i in 0..2) s[i] += if (own < 0) -n[i] else n[i] }
        }
    }
    for (v in used) {
        moved.getValue(v).copyInto(points.data, v * 3)
        val s = sums[groups.getValue(v)] ?: continue
        val l = sqrt(s[0] * s[0] + s[1] * s[1] + s[2] * s[2])
        if (l > 0) for (i in 0..2) normals.data[v * 3 + i] = s[i] / l
    }
    val others = (0 until mesh.triangleCount).filter { mesh.parts[it] != part }
    val count = others.size + now.size
    val triangles = IntArray(count * 3)
    others.forEachIndexed { i, k -> for (c in 0..2) triangles[i * 3 + c] = mesh.triangles[k * 3 + c] }
    now.forEachIndexed { i, t -> for (c in 0..2) triangles[(others.size + i) * 3 + c] = t[c] }
    return Mesh(points.array(), normals.array(), uvs.array(), colors.array(), triangles, IntArray(count) { if (it < others.size) mesh.slots[others[it]] else slot }, mesh.textures, mesh.twoSided,
        IntArray(count) { if (it < others.size) mesh.parts[others[it]] else part }, mesh.materials, null, mesh.surfaces)
}

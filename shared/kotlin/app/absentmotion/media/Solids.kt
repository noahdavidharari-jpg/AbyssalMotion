package app.absentmotion.media

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

internal class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length: Float get() = sqrt(dot(this))
    fun unit(): V3 = length.let { if (it > 1e-9f) this * (1 / it) else V3(0f, 0f, 1f) }
}

internal class SolidPart(
    val name: String, val color: FloatArray = floatArrayOf(0.8f, 0.8f, 0.8f, 1f), val metal: Float = 0f, val rough: Float = 0.45f, val picture: ByteArray? = null,
) {
    val points = ArrayList<V3>()
    val normals = ArrayList<V3>()
    val u = ArrayList<Float>()
    val v = ArrayList<Float>()
    val corners = ArrayList<Int>()

    fun vertex(p: V3, n: V3, s: Float, t: Float): Int {
        points += p; normals += n; u += s; v += t
        return points.size - 1
    }

    fun face(a: Int, b: Int, c: Int) {
        val across = (points[b] - points[a]).cross(points[c] - points[a])
        if (across.length < 1e-12f) return
        corners += a
        if (across.dot(normals[a] + normals[b] + normals[c]) >= 0) { corners += b; corners += c } else { corners += c; corners += b }
    }

    fun flat(ring: List<V3>, uv: List<Pair<Float, Float>>? = null) {
        val n = (ring[1] - ring[0]).cross(ring[2] - ring[0]).unit()
        val side = if (abs(n.y) > 0.9f) V3(1f, 0f, 0f) else V3(0f, 1f, 0f).cross(n).unit()
        val up = n.cross(side).unit()
        val sx = ring.map { it.dot(side) }
        val sy = ring.map { it.dot(up) }
        val span = max(sx.max() - sx.min(), sy.max() - sy.min()).coerceAtLeast(1e-6f)
        val at = ring.mapIndexed { i, p -> vertex(p, n, uv?.get(i)?.first ?: ((sx[i] - sx.min()) / span), uv?.get(i)?.second ?: (1f - (sy[i] - sy.min()) / span)) }
        for (i in 1 until at.size - 1) face(at[0], at[i], at[i + 1])
    }

    fun sheet(across: Int, down: Int, out: Float = 1f, repeatU: Float = 1f, repeatV: Float = 1f, at: (Float, Float) -> V3) {
        val e = 1e-3f
        val first = points.size
        for (j in 0..down) for (i in 0..across) {
            val s = i.toFloat() / across
            val t = j.toFloat() / down
            fun normal(a: Float, b: Float) = (at(min(a + e, 1f), b) - at(max(a - e, 0f), b)).cross(at(a, min(b + e, 1f)) - at(a, max(b - e, 0f)))
            var n = normal(s, t)
            if (n.length < 1e-9f) n = normal(s, if (t < 0.5f) t + 4 * e else t - 4 * e)
            vertex(at(s, t), n.unit() * out, s * repeatU, t * repeatV)
        }
        for (j in 0 until down) for (i in 0 until across) {
            val a = first + j * (across + 1) + i
            face(a, a + 1, a + across + 2)
            face(a, a + across + 2, a + across + 1)
        }
    }
}

internal fun solidGlb(parts: List<SolidPart>): ByteArray {
    val bin = ByteArrayOutputStream()
    val views = JSONArray()
    val accessors = JSONArray()
    val materials = JSONArray()
    val primitives = JSONArray()
    val images = JSONArray()
    val textures = JSONArray()
    fun view(bytes: ByteArray): Int {
        while (bin.size() % 4 != 0) bin.write(0)
        views.put(JSONObject().put("buffer", 0).put("byteOffset", bin.size()).put("byteLength", bytes.size))
        bin.write(bytes)
        return views.length() - 1
    }
    fun floats(values: Sequence<Float>, count: Int, size: Int, type: String): Int {
        val data = ByteBuffer.allocate(count * size * 4).order(ByteOrder.LITTLE_ENDIAN)
        values.forEach(data::putFloat)
        accessors.put(JSONObject().put("bufferView", view(data.array())).put("componentType", 5126).put("count", count).put("type", type))
        return accessors.length() - 1
    }
    for (part in parts) {
        if (part.corners.isEmpty()) continue
        val n = part.points.size
        val base = JSONObject().put("baseColorFactor", JSONArray(part.color.map { it.toDouble() })).put("metallicFactor", part.metal.toDouble()).put("roughnessFactor", part.rough.toDouble())
        part.picture?.let { png ->
            images.put(JSONObject().put("bufferView", view(png)).put("mimeType", "image/png").put("name", part.name))
            textures.put(JSONObject().put("source", images.length() - 1))
            base.put("baseColorTexture", JSONObject().put("index", textures.length() - 1))
        }
        materials.put(JSONObject().put("name", part.name).put("pbrMetallicRoughness", base).also { if (part.color[3] < 1f) it.put("alphaMode", "BLEND") })
        val attributes = JSONObject()
            .put("POSITION", floats(part.points.asSequence().flatMap { sequenceOf(it.x, it.y, it.z) }, n, 3, "VEC3"))
            .put("NORMAL", floats(part.normals.asSequence().flatMap { sequenceOf(it.x, it.y, it.z) }, n, 3, "VEC3"))
            .put("TEXCOORD_0", floats((0 until n).asSequence().flatMap { sequenceOf(part.u[it], part.v[it]) }, n, 2, "VEC2"))
        val index = ByteBuffer.allocate(part.corners.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        part.corners.forEach(index::putInt)
        accessors.put(JSONObject().put("bufferView", view(index.array())).put("componentType", 5125).put("count", part.corners.size).put("type", "SCALAR"))
        primitives.put(JSONObject().put("attributes", attributes).put("indices", accessors.length() - 1).put("material", materials.length() - 1))
    }
    while (bin.size() % 4 != 0) bin.write(0)
    val json = JSONObject().put("asset", JSONObject().put("version", "2.0")).put("scene", 0)
        .put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0)))).put("nodes", JSONArray().put(JSONObject().put("mesh", 0)))
        .put("meshes", JSONArray().put(JSONObject().put("primitives", primitives))).put("materials", materials).put("accessors", accessors).put("bufferViews", views)
        .put("buffers", JSONArray().put(JSONObject().put("byteLength", bin.size())))
    if (images.length() > 0) json.put("images", images).put("textures", textures)
    val head = json.toString().toByteArray(Charsets.UTF_8).let { it + ByteArray((4 - it.size % 4) % 4) { 0x20 } }
    val body = bin.toByteArray()
    return ByteBuffer.allocate(28 + head.size + body.size).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(0x46546C67).putInt(2).putInt(28 + head.size + body.size)
        .putInt(head.size).putInt(0x4E4F534A).put(head).putInt(body.size).putInt(0x004E4942).put(body).array()
}

private const val TURN = 2 * PI.toFloat()
private fun ring(angle: Float, r: Float, y: Float) = V3(r * sin(angle), y, r * cos(angle))

internal class P2(val x: Float, val y: Float)

private fun area(loop: List<P2>): Float = loop.indices.sumOf { i -> val a = loop[i]; val b = loop[(i + 1) % loop.size]; (a.x * b.y - b.x * a.y).toDouble() }.toFloat() / 2

private fun inside(p: P2, loop: List<P2>): Boolean {
    var hit = false
    var j = loop.size - 1
    for (i in loop.indices) {
        val a = loop[i]; val b = loop[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) hit = !hit
        j = i
    }
    return hit
}

internal fun triangulated(outer: List<P2>, holes: List<List<P2>>): Pair<List<P2>, List<Int>> {
    val points = ArrayList(outer)
    var chain = outer.indices.toMutableList()
    fun cross(o: P2, a: P2, b: P2) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
    for (hole in holes.sortedByDescending { h -> h.maxOf { it.x } }) {
        val from = points.size
        points += hole
        val right = hole.indices.maxBy { hole[it].x }
        val p = hole[right]
        var best = -1
        var reach = Float.MAX_VALUE
        for (i in chain.indices) {
            val a = points[chain[i]]; val b = points[chain[(i + 1) % chain.size]]
            if ((a.y > p.y) == (b.y > p.y)) continue
            val x = a.x + (p.y - a.y) / (b.y - a.y) * (b.x - a.x)
            if (x >= p.x - 1e-6f && x - p.x < reach) { reach = x - p.x; best = if (a.x > b.x) i else (i + 1) % chain.size }
        }
        if (best < 0) continue
        val hitX = p.x + reach
        val corner = points[chain[best]]
        val blocked = chain.indices.filter { i ->
            val q = points[chain[i]]
            i != best && q.x >= p.x && !(q.x == corner.x && q.y == corner.y) &&
                listOf(cross(p, P2(hitX, p.y), q), cross(P2(hitX, p.y), corner, q), cross(corner, p, q)).let { s -> s.all { it >= -1e-9f } || s.all { it <= 1e-9f } }
        }
        if (blocked.isNotEmpty()) best = blocked.minBy { i -> val q = points[chain[i]]; abs(q.y - p.y) / max(q.x - p.x, 1e-6f) }
        val loop = List(hole.size + 1) { from + (right + it) % hole.size }
        chain = (chain.subList(0, best + 1) + loop + listOf(chain[best]) + chain.subList(best + 1, chain.size)).toMutableList()
    }
    val out = ArrayList<Int>()
    var at = 0
    var idle = 0
    while (chain.size > 3 && idle <= chain.size) {
        val n = chain.size
        val ia = chain[(at + n - 1) % n]; val ib = chain[at % n]; val ic = chain[(at + 1) % n]
        val a = points[ia]; val b = points[ib]; val c = points[ic]
        val turn = cross(a, b, c)
        val ear = turn > 0 && chain.none { k ->
            val q = points[k]
            !(q.x == a.x && q.y == a.y) && !(q.x == b.x && q.y == b.y) && !(q.x == c.x && q.y == c.y) && cross(a, b, q) >= 0 && cross(b, c, q) >= 0 && cross(c, a, q) >= 0
        }
        if (ear || turn == 0f || idle == n) {
            if (turn > 0) { out += ia; out += ib; out += ic }
            chain.removeAt(at % n)
            idle = 0
            if (at >= chain.size) at = 0
        } else { at = (at + 1) % n; idle++ }
    }
    if (chain.size == 3) out += chain
    return points to out
}

internal class Outline(val outer: List<P2>, val holes: List<List<P2>>)

internal fun outlines(loops: List<List<P2>>): List<Outline> {
    val sized = loops.filter { it.size >= 3 && abs(area(it)) > 1e-7f }.sortedByDescending { abs(area(it)) }
    val depth = sized.map { loop -> sized.count { it !== loop && abs(area(it)) > abs(area(loop)) && inside(loop[0], it) } }
    return sized.indices.filter { depth[it] % 2 == 0 }.map { i ->
        val holes = sized.indices.filter { h -> depth[h] == depth[i] + 1 && inside(sized[h][0], sized[i]) }.map { h -> sized[h].let { if (area(it) > 0) it.reversed() else it } }
        Outline(sized[i].let { if (area(it) < 0) it.reversed() else it }, holes)
    }
}

internal fun pushedOut(shapes: List<Outline>, depth: Float, bevel: Float, front: SolidPart, side: SolidPart, back: SolidPart, wrapped: Boolean = false, uv: (P2) -> Pair<Float, Float>) {
    val half = depth / 2
    val r = min(bevel, half)
    val steps = if (r > 0) 4 else 0
    for (shape in shapes) {
        val loops = listOf(shape.outer) + shape.holes
        val inward = loops.map { loop ->
            loop.indices.map { i ->
                val a = loop[(i + loop.size - 1) % loop.size]; val b = loop[i]; val c = loop[(i + 1) % loop.size]
                fun normal(p: P2, q: P2): P2 { val l = hypot(q.x - p.x, q.y - p.y).coerceAtLeast(1e-9f); return P2(-(q.y - p.y) / l, (q.x - p.x) / l) }
                val m = normal(a, b); val n = normal(b, c)
                val k = 1 / max(1 + m.x * n.x + m.y * n.y, 0.4f)
                P2((m.x + n.x) * k, (m.y + n.y) * k)
            }
        }
        fun moved(l: Int, i: Int, by: Float) = loops[l][i].let { p -> P2(p.x + inward[l][i].x * by, p.y + inward[l][i].y * by) }
        val (flat, faces) = triangulated(shape.outer, shape.holes)
        val order = loops.indices.flatMap { l -> loops[l].indices.map { l to it } }
        val places = IdentityIndex(loops, order)
        val lid = flat.map { p -> places.of(p)?.let { (l, i) -> moved(l, i, r) } ?: p }
        for ((part, z, n) in listOf(Triple(front, half, 1f), Triple(back, -half, -1f))) {
            val at = lid.map { p -> uv(p).let { (s, t) -> part.vertex(V3(p.x, p.y, z), V3(0f, 0f, n), s, t) } }
            for (k in faces.indices step 3) part.face(at[faces[k]], at[faces[k + 1]], at[faces[k + 2]])
        }
        val profile = ArrayList<Triple<Float, Float, Float>>()
        if (r > 0) for (s in 0..steps) { val a = s * PI.toFloat() / 2 / steps; profile += Triple(r * (1 - sin(a)), half - r + r * cos(a), cos(a)) } else profile += Triple(0f, half, 0f)
        if (r > 0) for (s in 0..steps) { val a = s * PI.toFloat() / 2 / steps; profile += Triple(r * (1 - cos(a)), -half + r - r * sin(a), -sin(a)) } else profile += Triple(0f, -half, 0f)
        loops.forEachIndexed { l, loop ->
            val lengths = loop.indices.map { i -> hypot(loop[(i + 1) % loop.size].x - loop[i].x, loop[(i + 1) % loop.size].y - loop[i].y) }
            val total = lengths.sum().coerceAtLeast(1e-6f)
            val rounds = max(1f, kotlin.math.round(total / max(depth, 0.05f)))
            var walked = 0f
            fun outward(i: Int) = loop[i].let { a -> loop[(i + 1) % loop.size].let { b -> V3(b.y - a.y, a.x - b.x, 0f).unit() } }
            for (i in loop.indices) {
                val j = (i + 1) % loop.size
                val own = outward(i)
                val before = outward((i + loop.size - 1) % loop.size)
                val after = outward(j)
                val start = if (own.dot(before) > 0.72f) (own + before).unit() else own
                val end = if (own.dot(after) > 0.72f) (own + after).unit() else own
                val columns = listOf(Triple(i, start, walked / total), Triple(j, end, (walked + lengths[i]) / total)).map { (k, n, s) ->
                    val rim = if (wrapped) uv(moved(l, k, 0.012f)) else null
                    profile.mapIndexed { q, (move, z, lean) ->
                        val p = moved(l, k, move)
                        val flatten = sqrt(max(0f, 1 - lean * lean))
                        side.vertex(V3(p.x, p.y, z), V3(n.x * flatten, n.y * flatten, lean).unit(), rim?.first ?: (s * rounds), rim?.second ?: (q / (profile.size - 1f)))
                    }
                }
                for (q in 0 until profile.size - 1) {
                    side.face(columns[0][q], columns[0][q + 1], columns[1][q + 1])
                    side.face(columns[0][q], columns[1][q + 1], columns[1][q])
                }
                walked += lengths[i]
            }
        }
    }
}

private class IdentityIndex(loops: List<List<P2>>, order: List<Pair<Int, Int>>) {
    private val known = java.util.IdentityHashMap<P2, Pair<Int, Int>>().apply { for ((l, i) in order) put(loops[l][i], l to i) }
    fun of(p: P2) = known[p]
}

internal enum class Solid(val id: String) {
    Cube("cube"), RoundCube("round-cube"), Sphere("sphere"), HalfSphere("half-sphere"), Cylinder("cylinder"), Cone("cone"), Capsule("capsule"), Torus("torus"), Tube("tube"),
    Pyramid("pyramid"), Prism("prism"), HexPrism("hex-prism"), Octahedron("octahedron"), Icosahedron("icosahedron"), Gem("gem"), Star("star"), Heart("heart"),
    Bolt("bolt"), Arrow("arrow"), Cross("cross"), Gear("gear"), Coin("coin"), Knot("knot"), Spring("spring"), Egg("egg"), Vase("vase"), Blob("blob"),
    Stairs("stairs"), Arch("arch"), Column("column"), Room("room"), Floor("floor"), Terrain("terrain"), Card("card"),
    Doll("doll"), Pet("pet"), Snake("snake");

    fun parts(): List<SolidPart> = build(this)
    fun glb(): ByteArray = solidGlb(parts())
}

private fun roundBox(part: SolidPart, w: Float, h: Float, d: Float, r: Float, steps: Int) {
    val half = V3(w / 2, h / 2, d / 2)
    val cuts = if (r <= 0f) listOf(-1f, 1f) else (0..steps).map { -1f + 0.12f * it / steps } + (0..steps).map { 0.88f + 0.12f * it / steps }
    val axes = listOf(Triple(V3(0f, 0f, 1f), V3(1f, 0f, 0f), V3(0f, 1f, 0f)), Triple(V3(0f, 0f, -1f), V3(-1f, 0f, 0f), V3(0f, 1f, 0f)),
        Triple(V3(1f, 0f, 0f), V3(0f, 0f, -1f), V3(0f, 1f, 0f)), Triple(V3(-1f, 0f, 0f), V3(0f, 0f, 1f), V3(0f, 1f, 0f)),
        Triple(V3(0f, 1f, 0f), V3(1f, 0f, 0f), V3(0f, 0f, -1f)), Triple(V3(0f, -1f, 0f), V3(1f, 0f, 0f), V3(0f, 0f, 1f)))
    fun along(c: Float, size: Float): Float {
        if (r <= 0f) return c * size
        val a = abs(c)
        return (if (a <= 0.88f) a / 0.88f * (size - r) else size - r + kotlin.math.tan((a - 0.88f) / 0.12f * PI.toFloat() / 4) * r) * (if (c < 0) -1 else 1)
    }
    for ((n, s, t) in axes) {
        val sizeS = abs(s.x) * half.x + abs(s.y) * half.y + abs(s.z) * half.z
        val sizeT = abs(t.x) * half.x + abs(t.y) * half.y + abs(t.z) * half.z
        val sizeN = abs(n.x) * half.x + abs(n.y) * half.y + abs(n.z) * half.z
        val at = cuts.map { b -> cuts.map { a ->
            val x = along(a, sizeS); val y = along(b, sizeT)
            val q = s * x + t * y + n * sizeN
            val core = V3(q.x.coerceIn(-half.x + r, half.x - r), q.y.coerceIn(-half.y + r, half.y - r), q.z.coerceIn(-half.z + r, half.z - r))
            val normal = if (r > 0f) (q - core).unit() else n
            part.vertex(if (r > 0f) core + normal * r else q, normal, x / sizeS / 2 + 0.5f, 0.5f - y / sizeT / 2)
        } }
        for (j in 0 until cuts.size - 1) for (i in 0 until cuts.size - 1) {
            part.face(at[j][i], at[j][i + 1], at[j + 1][i + 1])
            part.face(at[j][i], at[j + 1][i + 1], at[j + 1][i])
        }
    }
}

private fun disc(part: SolidPart, r: Float, y: Float, up: Float, inner: Float = 0f, sides: Int = 64) {
    val n = V3(0f, up, 0f)
    val rim = (0..sides).map { i -> ring(TURN * i / sides, r, y).let { part.vertex(it, n, it.x / r / 2 + 0.5f, it.z / r / 2 + 0.5f) } }
    val hub = if (inner > 0f) (0..sides).map { i -> ring(TURN * i / sides, inner, y).let { part.vertex(it, n, it.x / r / 2 + 0.5f, it.z / r / 2 + 0.5f) } } else null
    val middle = if (hub == null) part.vertex(V3(0f, y, 0f), n, 0.5f, 0.5f) else -1
    for (i in 0 until sides) {
        if (hub == null) part.face(middle, rim[i], rim[i + 1])
        else { part.face(rim[i], rim[i + 1], hub[i + 1]); part.face(rim[i], hub[i + 1], hub[i]) }
    }
}

private fun turned(part: SolidPart, profile: List<P2>, down: Int, out: Float = -1f, repeatU: Float = 2f, across: Int = 72) {
    fun at(t: Float): P2 {
        val x = t * (profile.size - 1)
        val i = x.toInt().coerceIn(0, profile.size - 2)
        fun p(k: Int) = profile[k.coerceIn(0, profile.size - 1)]
        val f = x - i
        fun spline(a: Float, b: Float, c: Float, d: Float) = 0.5f * (2 * b + (c - a) * f + (2 * a - 5 * b + 4 * c - d) * f * f + (3 * b - a - 3 * c + d) * f * f * f)
        return P2(max(spline(p(i - 1).x, p(i).x, p(i + 1).x, p(i + 2).x), 0f), spline(p(i - 1).y, p(i).y, p(i + 1).y, p(i + 2).y))
    }
    part.sheet(across, down, out, repeatU) { s, t -> at(t).let { ring(TURN * s, it.x, it.y) } }
}

private fun tubeAlong(part: SolidPart, long: Int, r: Float, closed: Boolean, repeat: Float, path: (Float) -> V3) {
    val sides = 18
    val places = (0..long).map { path(it.toFloat() / long) }
    val ways = (0..long).map { (path(min(it.toFloat() / long + 1e-3f, if (closed) 2f else 1f)) - path(max(it.toFloat() / long - 1e-3f, if (closed) -1f else 0f))).unit() }
    var out = V3(0f, 1f, 0f).let { if (abs(it.dot(ways[0])) > 0.9f) V3(1f, 0f, 0f) else it }
    val frames = ways.map { w -> out = (out - w * out.dot(w)).unit(); out }.toMutableList()
    if (closed) {
        val twist = kotlin.math.atan2(frames.last().cross(frames[0]).dot(ways[0]), frames.last().dot(frames[0]))
        for (i in frames.indices) { val a = twist * i / long; frames[i] = frames[i] * cos(a) + ways[i].cross(frames[i]) * sin(a) }
    }
    val rows = places.indices.map { i ->
        (0..sides).map { k ->
            val a = TURN * k / sides
            val n = frames[i] * cos(a) + ways[i].cross(frames[i]) * sin(a)
            part.vertex(places[i] + n * r, n, i * repeat / long, k.toFloat() / sides)
        }
    }
    for (i in 0 until long) for (k in 0 until sides) {
        part.face(rows[i][k], rows[i + 1][k], rows[i + 1][k + 1])
        part.face(rows[i][k], rows[i + 1][k + 1], rows[i][k + 1])
    }
    if (!closed) for ((i, side) in listOf(0 to -1f, long to 1f)) {
        val steps = 5
        var last = rows[i].map { part.vertex(part.points[it], part.normals[it], part.u[it], part.v[it]) }
        for (s in 1..steps) {
            val lift = s * PI.toFloat() / 2 / steps
            val next = (0..sides).map { k ->
                val a = TURN * k / sides
                val n = (frames[i] * cos(a) + ways[i].cross(frames[i]) * sin(a)) * cos(lift) + ways[i] * (side * sin(lift))
                part.vertex(places[i] + n * r, n, 0f, k.toFloat() / sides)
            }
            for (k in 0 until sides) { part.face(last[k], next[k], next[k + 1]); part.face(last[k], next[k + 1], last[k + 1]) }
            last = next
        }
    }
}

private fun rounded(points: List<P2>, r: Float, steps: Int = 5): List<P2> = points.indices.flatMap { i ->
    val a = points[(i + points.size - 1) % points.size]; val b = points[i]; val c = points[(i + 1) % points.size]
    val da = hypot(a.x - b.x, a.y - b.y); val dc = hypot(c.x - b.x, c.y - b.y)
    val k = min(r, min(da, dc) * 0.45f)
    val from = P2(b.x + (a.x - b.x) / da * k, b.y + (a.y - b.y) / da * k); val to = P2(b.x + (c.x - b.x) / dc * k, b.y + (c.y - b.y) / dc * k)
    (0..steps).map { s -> val t = s.toFloat() / steps; P2((1 - t) * (1 - t) * from.x + 2 * t * (1 - t) * b.x + t * t * to.x, (1 - t) * (1 - t) * from.y + 2 * t * (1 - t) * b.y + t * t * to.y) }
}

private fun evenly(loop: List<P2>, count: Int): List<P2> {
    val along = FloatArray(loop.size + 1)
    for (i in loop.indices) { val b = loop[(i + 1) % loop.size]; along[i + 1] = along[i] + hypot(b.x - loop[i].x, b.y - loop[i].y) }
    var k = 0
    return List(count) { n ->
        val at = along.last() * n / count
        while (along[k + 1] < at) k++
        val a = loop[k]; val b = loop[(k + 1) % loop.size]
        val f = (at - along[k]) / max(along[k + 1] - along[k], 1e-9f)
        P2(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)
    }
}

private fun cutOut(loops: List<List<P2>>, depth: Float, bevel: Float, color: FloatArray, metal: Float = 0f, rough: Float = 0.4f): List<SolidPart> {
    val all = loops.flatten()
    val left = all.minOf { it.x }; val top = all.maxOf { it.y }
    val span = max(all.maxOf { it.x } - left, top - all.minOf { it.y })
    val front = SolidPart("Front", color, metal, rough); val side = SolidPart("Side", color, metal, rough); val back = SolidPart("Back", color, metal, rough)
    pushedOut(outlines(loops), depth, bevel, front, side, back) { P2 -> (P2.x - left) / span to (top - P2.y) / span }
    return listOf(front, side, back)
}

private fun wavy(x: Float, y: Float, z: Float): Float = sin(x * 2.1f + 0.7f) * cos(y * 1.7f - 0.4f) + 0.5f * sin(y * 3.3f + z * 2.7f) + 0.35f * cos(z * 3.9f + x * 1.3f)

private fun build(kind: Solid): List<SolidPart> {
    val white = floatArrayOf(1f, 1f, 1f, 1f)
    fun one(color: FloatArray = white, metal: Float = 0f, rough: Float = 0.4f, make: SolidPart.() -> Unit) = listOf(SolidPart("Surface", color, metal, rough).apply(make))
    fun loop(vararg v: Float) = List(v.size / 2) { P2(v[it * 2], v[it * 2 + 1]) }
    fun faced(points: List<V3>, faces: List<List<Int>>) = one { for (f in faces) {
        val r = f.map { points[it] }
        val middle = r.fold(V3(0f, 0f, 0f)) { a, b -> a + b } * (1f / r.size)
        flat(if ((r[1] - r[0]).cross(r[2] - r[0]).dot(middle) < 0) r.reversed() else r)
    } }
    return when (kind) {
        Solid.Cube -> one { roundBox(this, 1f, 1f, 1f, 0.012f, 2) }
        Solid.RoundCube -> one { roundBox(this, 1f, 1f, 1f, 0.17f, 7) }
        Solid.Card -> one { roundBox(this, 1.6f, 1f, 0.04f, 0.018f, 3) }
        Solid.Doll -> one { dollPart(this) }
        Solid.Pet -> one { petPart(this) }
        Solid.Snake -> one { snakePart(this) }
        Solid.Sphere -> one { sheet(80, 48, -1f, 2f) { s, t -> ring(TURN * s, sin(PI.toFloat() * t), cos(PI.toFloat() * t)) } }
        Solid.HalfSphere -> one { sheet(80, 28, -1f, 2f, 0.5f) { s, t -> ring(TURN * s, sin(PI.toFloat() / 2 * t), cos(PI.toFloat() / 2 * t)) }; disc(this, 1f, 0f, -1f) }
        Solid.Egg -> one { sheet(80, 48, -1f, 2f) { s, t -> val a = PI.toFloat() * t; ring(TURN * s, sin(a) * (0.72f - 0.13f * cos(a)), cos(a)) } }
        Solid.Cylinder -> listOf(SolidPart("Side", white).apply { sheet(72, 1, -1f, 3f) { s, t -> ring(TURN * s, 0.7f, 0.9f - 1.8f * t) } }, SolidPart("Ends", white).apply { disc(this, 0.7f, 0.9f, 1f); disc(this, 0.7f, -0.9f, -1f) })
        Solid.Cone -> listOf(SolidPart("Side", white).apply { sheet(72, 24, -1f, 2f) { s, t -> ring(TURN * s, 0.8f * t, 1f - 1.9f * t) } }, SolidPart("Base", white).apply { disc(this, 0.8f, -0.9f, -1f) })
        Solid.Capsule -> one { sheet(72, 48, -1f, 2f) { s, t -> val a = PI.toFloat() * t; ring(TURN * s, 0.5f * sin(a), 0.5f * cos(a) + (if (t < 0.5f) 0.5f else -0.5f)) } }
        Solid.Torus -> one { sheet(96, 32, 1f, 4f) { s, t -> val b = TURN * t; ring(TURN * s, 0.72f + 0.28f * cos(b), 0.28f * sin(b)).let { V3(it.x, it.z, -it.y) } } }
        Solid.Tube -> one { sheet(80, 1, -1f, 3f) { s, t -> ring(TURN * s, 0.8f, 0.6f - 1.2f * t) }; sheet(80, 1, 1f, 3f) { s, t -> ring(TURN * s, 0.6f, 0.6f - 1.2f * t) }; disc(this, 0.8f, 0.6f, 1f, 0.6f, 80); disc(this, 0.8f, -0.6f, -1f, 0.6f, 80) }
        Solid.Pyramid -> faced(listOf(V3(-0.8f, -0.6f, 0.8f), V3(0.8f, -0.6f, 0.8f), V3(0.8f, -0.6f, -0.8f), V3(-0.8f, -0.6f, -0.8f), V3(0f, 0.8f, 0f)), listOf(listOf(0, 1, 4), listOf(1, 2, 4), listOf(2, 3, 4), listOf(3, 0, 4), listOf(3, 2, 1, 0)))
        Solid.Octahedron -> faced(listOf(V3(1f, 0f, 0f), V3(-1f, 0f, 0f), V3(0f, 1f, 0f), V3(0f, -1f, 0f), V3(0f, 0f, 1f), V3(0f, 0f, -1f)), listOf(listOf(0, 2, 4), listOf(2, 1, 4), listOf(1, 3, 4), listOf(3, 0, 4), listOf(2, 0, 5), listOf(1, 2, 5), listOf(3, 1, 5), listOf(0, 3, 5)))
        Solid.Icosahedron -> {
            val g = 1.618034f
            faced(listOf(V3(-1f, g, 0f), V3(1f, g, 0f), V3(-1f, -g, 0f), V3(1f, -g, 0f), V3(0f, -1f, g), V3(0f, 1f, g), V3(0f, -1f, -g), V3(0f, 1f, -g), V3(g, 0f, -1f), V3(g, 0f, 1f), V3(-g, 0f, -1f), V3(-g, 0f, 1f)),
                listOf(0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11, 1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8, 3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9, 4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1).chunked(3))
        }
        Solid.Gem -> one {
            val n = 8
            fun at(i: Float, r: Float, y: Float) = ring(TURN * i / n, r, y)
            fun side(vararg p: V3) { val r = p.toList(); val m = r.fold(V3(0f, 0f, 0f)) { a, b -> a + b } * (1f / r.size); flat(if ((r[1] - r[0]).cross(r[2] - r[0]).dot(m) < 0) r.reversed() else r) }
            side(*Array(n) { at(it + 0.5f, 0.55f, 0.45f) })
            for (i in 0 until n) {
                side(at(i - 0.5f, 0.55f, 0.45f), at(i + 0.5f, 0.55f, 0.45f), at(i.toFloat(), 0.82f, 0.27f))
                side(at(i + 0.5f, 0.55f, 0.45f), at(i.toFloat(), 0.82f, 0.27f), at(i + 0.5f, 1f, 0.05f), at(i + 1f, 0.82f, 0.27f))
                side(at(i.toFloat(), 0.82f, 0.27f), at(i - 0.5f, 1f, 0.05f), at(i.toFloat(), 1f, 0.05f)); side(at(i.toFloat(), 0.82f, 0.27f), at(i.toFloat(), 1f, 0.05f), at(i + 0.5f, 1f, 0.05f))
                side(at(i - 0.5f, 1f, 0.05f), at(i.toFloat(), 1f, 0.05f), at(i.toFloat(), 0.42f, -0.5f)); side(at(i.toFloat(), 1f, 0.05f), at(i + 0.5f, 1f, 0.05f), at(i.toFloat(), 0.42f, -0.5f))
                side(at(i + 0.5f, 1f, 0.05f), at(i.toFloat(), 0.42f, -0.5f), V3(0f, -0.9f, 0f), at(i + 1f, 0.42f, -0.5f))
            }
        }
        Solid.Prism -> cutOut(listOf(loop(-0.87f, -0.5f, 0.87f, -0.5f, 0f, 1f)), 1.1f, 0.03f, white)
        Solid.HexPrism -> cutOut(listOf(List(6) { P2(cos(TURN * it / 6), sin(TURN * it / 6)) }), 0.8f, 0.04f, white)
        Solid.Star -> cutOut(listOf(rounded(List(10) { val r = if (it % 2 == 0) 1f else 0.48f; P2(r * sin(TURN * it / 10), r * cos(TURN * it / 10)) }.reversed(), 0.17f, 8)), 0.42f, 0.06f, white)
        Solid.Heart -> cutOut(listOf(evenly(List(400) { val a = TURN * it / 400; P2(sin(a).let { s -> s * s * s }, (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)) / 16) }.reversed(), 70)), 0.55f, 0.05f, white)
        Solid.Bolt -> cutOut(listOf(rounded(loop(0.15f, 1f, -0.6f, -0.12f, -0.08f, -0.12f, -0.25f, -1f, 0.6f, 0.22f, 0.08f, 0.22f, 0.45f, 1f), 0.07f)), 0.36f, 0.025f, white)
        Solid.Arrow -> cutOut(listOf(rounded(loop(-1f, -0.24f, 0.1f, -0.24f, 0.1f, -0.62f, 1f, 0f, 0.1f, 0.62f, 0.1f, 0.24f, -1f, 0.24f), 0.09f, 6)), 0.4f, 0.05f, white)
        Solid.Cross -> cutOut(listOf(rounded(loop(-0.3f, -0.9f, 0.3f, -0.9f, 0.3f, -0.3f, 0.9f, -0.3f, 0.9f, 0.3f, 0.3f, 0.3f, 0.3f, 0.9f, -0.3f, 0.9f, -0.3f, 0.3f, -0.9f, 0.3f, -0.9f, -0.3f, -0.3f, -0.3f), 0.08f)), 0.6f, 0.06f, white)
        Solid.Gear -> cutOut(listOf(List(12 * 4) { val a = TURN * (it / 4 + floatArrayOf(-0.27f, -0.17f, 0.17f, 0.27f)[it % 4]) / 12; val r = if (it % 4 in 1..2) 1f else 0.78f; P2(r * cos(a), r * sin(a)) }, List(40) { P2(0.34f * cos(TURN * it / 40), 0.34f * sin(TURN * it / 40)) }), 0.34f, 0.03f, white)
        Solid.Coin -> listOf(SolidPart("Rim", white).apply { turned(this, listOf(P2(0.86f, 0.1f), P2(0.9f, 0.13f), P2(0.97f, 0.12f), P2(1f, 0.07f), P2(1f, -0.07f), P2(0.97f, -0.12f), P2(0.9f, -0.13f), P2(0.86f, -0.1f)), 28) },
            SolidPart("Faces", white).apply { disc(this, 0.87f, 0.09f, 1f); disc(this, 0.87f, -0.09f, -1f) }).onEach { part ->
                for (i in part.points.indices) { part.points[i] = part.points[i].let { V3(it.x, -it.z, it.y) }; part.normals[i] = part.normals[i].let { V3(it.x, -it.z, it.y) } }
            }
        Solid.Knot -> one { tubeAlong(this, 300, 0.17f, true, 14f) { t -> val a = TURN * t; val r = 0.62f + 0.26f * cos(3 * a); V3(r * cos(2 * a), r * sin(2 * a), 0.32f * sin(3 * a)) } }
        Solid.Spring -> one { tubeAlong(this, 260, 0.09f, false, 20f) { t -> ring(TURN * 5 * t, 0.55f, 0.95f - 1.9f * t) } }
        Solid.Vase -> one {
            turned(this, listOf(P2(0f, -1f), P2(0.34f, -1f), P2(0.4f, -0.96f), P2(0.66f, -0.45f), P2(0.62f, 0.05f), P2(0.3f, 0.48f), P2(0.27f, 0.72f), P2(0.42f, 0.95f), P2(0.4f, 0.98f), P2(0.22f, 0.72f), P2(0.22f, 0.4f), P2(0f, 0.3f)), 88, 1f)
        }
        Solid.Blob -> one { sheet(88, 56, -1f, 2f) { s, t -> val n = ring(TURN * s, sin(PI.toFloat() * t), cos(PI.toFloat() * t)); n * (0.9f + 0.12f * wavy(n.x, n.y, n.z)) } }
        Solid.Stairs -> one { for (i in 0 until 6) {
            val first = points.size
            roundBox(this, 1.6f, 0.26f * (i + 1), 0.3f, 0.01f, 1)
            for (k in first until points.size) points[k] = points[k] + V3(0f, 0.13f * (i + 1), -0.3f * i)
        } }
        Solid.Arch -> cutOut(listOf(loop(-0.9f, -1f, -0.5f, -1f) + List(25) { P2(-0.5f * cos(PI.toFloat() * it / 24), 0.25f + 0.5f * sin(PI.toFloat() * it / 24)) } + loop(0.5f, -1f, 0.9f, -1f, 0.9f, 1.05f, -0.9f, 1.05f)), 0.55f, 0.03f, white)
        Solid.Column -> one {
            sheet(144, 1, -1f, 6f) { s, t -> ring(TURN * s, 0.3f - 0.022f * abs(sin(TURN * s * 10)) * 1.2f - 0.03f * (1 - t), 0.8f - 1.6f * t) }
            for ((y, w) in listOf(0.94f to 0.9f, -0.94f to 0.9f)) { val from = points.size; roundBox(this, w, 0.12f, w, 0.02f, 2); for (k in from until points.size) points[k] = points[k] + V3(0f, y, 0f) }
            for (y in listOf(0.84f, -0.84f)) sheet(64, 16, 1f, 4f) { s, t -> val b = TURN * t; ring(TURN * s, 0.31f + 0.055f * cos(b), y + 0.055f * sin(b)) }
        }
        Solid.Room -> listOf(
            SolidPart("Floor", white).apply { sheet(8, 8, 1f, 4f, 4f) { s, t -> V3(2f * s - 1, -0.7f, 1 - 2 * t) } },
            SolidPart("Back wall", white).apply { sheet(8, 8, -1f, 2f, 2f) { s, t -> V3(2f * s - 1, 0.7f - 1.4f * t, -1f) } },
            SolidPart("Left wall", white).apply { sheet(8, 8, -1f, 2f, 2f) { s, t -> V3(-1f, 0.7f - 1.4f * t, 1f - 2 * s) } })
        Solid.Floor -> one { sheet(24, 24, 1f, 6f, 6f) { s, t -> V3(2f * s - 1, 0f, 1 - 2 * t) } }
        Solid.Terrain -> one { sheet(90, 90, 1f, 4f, 4f) { s, t -> val x = 2 * s - 1; val z = 1 - 2 * t; V3(x, 0.13f * wavy(x * 1.6f, 0.4f, z * 1.8f) + 0.05f * wavy(x * 5f, 1.3f, z * 4.6f), z) } }
    }
}

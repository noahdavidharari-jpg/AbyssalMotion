package app.absentmotion.media

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The same model with fewer triangles. Solid pieces lose the edges that change their shape the least, so outlines, seams and
 * colours stay put. Crowds of tiny pieces (grass, leaves) are thinned instead: some go, and the ones that stay grow to cover for them.
 */
internal fun simplified(mesh: Mesh, budget: Int): Mesh? {
    if (mesh.film != null || budget < 4) return null
    val work = Simplifier(mesh)
    return work.run(budget)
}

private const val SMALL_PIECE = 32
private const val CROWD = 200
private const val WELD = 65536f
private const val DONE = Int.MIN_VALUE

private class Simplifier(private val mesh: Mesh) {
    private val skinned = mesh.skin != null
    private val total = mesh.triangleCount
    private val weld = IntArray(mesh.vertexCount)
    private var spots = 0
    private val first: IntArray
    private val at: DoubleArray
    private val tri = IntArray(total * 3)
    private val alive = BooleanArray(total) { true }
    private val uv = FloatArray(total * 6)
    private val normal = FloatArray(total * 9)
    private val colour = IntArray(total * 3)

    init {
        val p = mesh.positions
        var size = 16
        while (size < mesh.vertexCount * 2) size *= 2
        val table = IntArray(size) { -1 }
        val firsts = IntArray(mesh.vertexCount)
        val keys = IntArray(mesh.vertexCount * 3)
        for (v in 0 until mesh.vertexCount) {
            val x = (p[v * 3] * WELD).roundToInt(); val y = (p[v * 3 + 1] * WELD).roundToInt(); val z = (p[v * 3 + 2] * WELD).roundToInt()
            var h = (x * 73856093) xor (y * 19349663) xor (z * 83492791)
            h = (h xor (h ushr 15)) and (size - 1)
            while (true) {
                val s = table[h]
                if (s < 0) {
                    table[h] = spots; firsts[spots] = v
                    keys[spots * 3] = x; keys[spots * 3 + 1] = y; keys[spots * 3 + 2] = z
                    weld[v] = spots++
                    break
                }
                if (keys[s * 3] == x && keys[s * 3 + 1] == y && keys[s * 3 + 2] == z) { weld[v] = s; break }
                h = (h + 1) and (size - 1)
            }
        }
        first = firsts.copyOf(spots)
        at = DoubleArray(spots * 3) { p[first[it / 3] * 3 + it % 3].toDouble() }
        for (k in 0 until total) {
            for (i in 0..2) {
                val v = mesh.triangles[k * 3 + i]; val c = k * 3 + i
                tri[c] = weld[v]
                uv[c * 2] = mesh.uvs[v * 2]; uv[c * 2 + 1] = mesh.uvs[v * 2 + 1]
                for (j in 0..2) normal[c * 3 + j] = mesh.normals[v * 3 + j]
                colour[c] = mesh.colors[v]
            }
            if (tri[k * 3] == tri[k * 3 + 1] || tri[k * 3 + 1] == tri[k * 3 + 2] || tri[k * 3] == tri[k * 3 + 2]) alive[k] = false
        }
    }

    private var left = alive.count { it }

    fun run(budget: Int): Mesh? {
        if (left > budget) thin(budget)
        if (left > budget) collapse(budget)
        return if (left > 0) build() else null
    }

    private fun thin(budget: Int) {
        val up = IntArray(spots) { it }
        fun root(v: Int): Int { var r = v; while (up[r] != r) { up[r] = up[up[r]]; r = up[r] }; return r }
        for (k in 0 until total) if (alive[k]) {
            val a = root(tri[k * 3]); val b = root(tri[k * 3 + 1]); if (a != b) up[b] = a
            val c = root(tri[k * 3 + 2]); val d = root(tri[k * 3]); if (c != d) up[c] = d
        }
        val size = IntArray(spots)
        for (k in 0 until total) if (alive[k]) size[root(tri[k * 3])]++
        var small = 0; var crowd = 0
        for (v in 0 until spots) if (size[v] in 1..SMALL_PIECE) { small += size[v]; crowd++ }
        if (crowd < CROWD || small < left / 10) return
        val share = (budget.toDouble() / left).coerceIn(0.02, 1.0)
        // pieces in the order they appear, so every tuft loses the same part of itself
        val keep = ByteArray(spots)
        var due = 0.5
        for (k in 0 until total) if (alive[k]) {
            val r = root(tri[k * 3])
            if (size[r] > SMALL_PIECE || keep[r].toInt() != 0) continue
            due += share
            if (due >= 1) { due -= 1; keep[r] = 1 } else keep[r] = 2
        }
        val members = HashMap<Int, IntArray>()
        val filled = IntArray(spots)
        for (k in 0 until total) if (alive[k]) {
            val r = root(tri[k * 3])
            if (keep[r].toInt() == 2) { alive[k] = false; left-- }
            else if (keep[r].toInt() == 1) members.getOrPut(r) { IntArray(size[r]) }[filled[r]++] = k
        }
        if (!skinned) for (piece in members.values) grow(piece, 1 / share)
    }

    private fun grow(piece: IntArray, wanted: Double) {
        val points = piece.flatMapTo(LinkedHashSet()) { k -> listOf(tri[k * 3], tri[k * 3 + 1], tri[k * 3 + 2]) }.toIntArray()
        val m = DoubleArray(3)
        for (v in points) for (i in 0..2) m[i] += at[v * 3 + i] / points.size
        val c = DoubleArray(9)
        for (v in points) for (i in 0..2) for (j in 0..2) c[i * 3 + j] += (at[v * 3 + i] - m[i]) * (at[v * 3 + j] - m[j])
        var long = doubleArrayOf(0.31, 0.83, 0.47)
        repeat(16) {
            val n = DoubleArray(3) { i -> c[i * 3] * long[0] + c[i * 3 + 1] * long[1] + c[i * 3 + 2] * long[2] }
            val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            if (l > 0) long = doubleArrayOf(n[0] / l, n[1] / l, n[2] / l)
        }
        val face = DoubleArray(3); var whole = 0.0
        val n = DoubleArray(3)
        for (k in piece) {
            cross(tri[k * 3], tri[k * 3 + 1], tri[k * 3 + 2], n)
            val sign = if (n[0] * face[0] + n[1] * face[1] + n[2] * face[2] < 0) -1 else 1
            for (i in 0..2) face[i] += n[i] * sign
            whole += sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        }
        val flat = sqrt(face[0] * face[0] + face[1] * face[1] + face[2] * face[2])
        val along = c[0] + c[4] + c[8]
        val first = DoubleArray(3) { i -> c[i * 3] * long[0] + c[i * 3 + 1] * long[1] + c[i * 3 + 2] * long[2] }
        val spread = sqrt(first[0] * first[0] + first[1] * first[1] + first[2] * first[2])
        val side = doubleArrayOf(face[1] * long[2] - face[2] * long[1], face[2] * long[0] - face[0] * long[2], face[0] * long[1] - face[1] * long[0])
        val l = sqrt(side[0] * side[0] + side[1] * side[1] + side[2] * side[2])
        if (flat > 0.5 * whole && spread > 0.8 * along && l > 0) {
            // a blade only gets wider
            val more = min(wanted.pow(0.8), 2.4) - 1
            for (v in points) {
                val d = ((at[v * 3] - m[0]) * side[0] + (at[v * 3 + 1] - m[1]) * side[1] + (at[v * 3 + 2] - m[2]) * side[2]) / (l * l) * more
                for (i in 0..2) at[v * 3 + i] += side[i] * d
            }
        } else {
            val more = min(sqrt(wanted), 2.0)
            for (v in points) for (i in 0..2) at[v * 3 + i] = m[i] + (at[v * 3 + i] - m[i]) * more
        }
    }

    private fun cross(a: Int, b: Int, c: Int, out: DoubleArray) {
        val ux = at[b * 3] - at[a * 3]; val uy = at[b * 3 + 1] - at[a * 3 + 1]; val uz = at[b * 3 + 2] - at[a * 3 + 2]
        val vx = at[c * 3] - at[a * 3]; val vy = at[c * 3 + 1] - at[a * 3 + 1]; val vz = at[c * 3 + 2] - at[a * 3 + 2]
        out[0] = uy * vz - uz * vy; out[1] = uz * vx - ux * vz; out[2] = ux * vy - uy * vx
    }

    // ten numbers a spot: how far a place is from every plane that met there
    private val quadric = DoubleArray(spots * 10)

    private fun plane(v: Int, a: Double, b: Double, c: Double, d: Double, w: Double) {
        val q = v * 10
        quadric[q] += a * a * w; quadric[q + 1] += a * b * w; quadric[q + 2] += a * c * w; quadric[q + 3] += a * d * w
        quadric[q + 4] += b * b * w; quadric[q + 5] += b * c * w; quadric[q + 6] += b * d * w
        quadric[q + 7] += c * c * w; quadric[q + 8] += c * d * w; quadric[q + 9] += d * d * w
    }

    private fun far(a: Int, b: Int, x: Double, y: Double, z: Double): Double {
        val i = a * 10; val j = b * 10
        val q = quadric
        return (q[i] + q[j]) * x * x + 2 * (q[i + 1] + q[j + 1]) * x * y + 2 * (q[i + 2] + q[j + 2]) * x * z + 2 * (q[i + 3] + q[j + 3]) * x +
            (q[i + 4] + q[j + 4]) * y * y + 2 * (q[i + 5] + q[j + 5]) * y * z + 2 * (q[i + 6] + q[j + 6]) * y +
            (q[i + 7] + q[j + 7]) * z * z + 2 * (q[i + 8] + q[j + 8]) * z + q[i + 9] + q[j + 9]
    }

    private val best = DoubleArray(3)
    private var least = 0.0

    private fun offer(a: Int, b: Int, x: Double, y: Double, z: Double) {
        val e = far(a, b, x, y, z)
        if (e < least) { least = e; best[0] = x; best[1] = y; best[2] = z }
    }

    /** the cheapest place for both ends of an edge; it goes to [best] */
    private fun meet(a: Int, b: Int): Double {
        val ax = at[a * 3]; val ay = at[a * 3 + 1]; val az = at[a * 3 + 2]
        val bx = at[b * 3]; val by = at[b * 3 + 1]; val bz = at[b * 3 + 2]
        val long = (ax - bx) * (ax - bx) + (ay - by) * (ay - by) + (az - bz) * (az - bz)
        least = far(a, b, ax, ay, az); best[0] = ax; best[1] = ay; best[2] = az
        offer(a, b, bx, by, bz)
        if (!skinned) {
            offer(a, b, (ax + bx) / 2, (ay + by) / 2, (az + bz) / 2)
            val i = a * 10; val j = b * 10
            val q0 = quadric[i] + quadric[j]; val q1 = quadric[i + 1] + quadric[j + 1]; val q2 = quadric[i + 2] + quadric[j + 2]; val q3 = quadric[i + 3] + quadric[j + 3]
            val q4 = quadric[i + 4] + quadric[j + 4]; val q5 = quadric[i + 5] + quadric[j + 5]; val q6 = quadric[i + 6] + quadric[j + 6]
            val q7 = quadric[i + 7] + quadric[j + 7]; val q8 = quadric[i + 8] + quadric[j + 8]
            val m0 = q4 * q7 - q5 * q5; val m1 = q2 * q5 - q1 * q7; val m2 = q1 * q5 - q2 * q4
            val det = q0 * m0 + q1 * m1 + q2 * m2
            val large = q0 + q4 + q7
            if (abs(det) > 1e-4 * large * large * large) {
                val x = -(m0 * q3 + m1 * q6 + m2 * q8) / det
                val y = -(m1 * q3 + (q0 * q7 - q2 * q2) * q6 + (q1 * q2 - q0 * q5) * q8) / det
                val z = -(m2 * q3 + (q1 * q2 - q0 * q5) * q6 + (q0 * q4 - q1 * q1) * q8) / det
                val mx = x - (ax + bx) / 2; val my = y - (ay + by) / 2; val mz = z - (az + bz) / 2
                if (mx * mx + my * my + mz * mz < long) offer(a, b, x, y, z)
            }
        }
        // on flat ground every edge is free: the short ones go first, which keeps the triangles even
        return max(least, 0.0) + long * long * 1e-4
    }

    private val starts = IntArray(spots + 1)
    private var star = IntArray(0)

    private fun link() {
        starts.fill(0)
        for (k in 0 until total) if (alive[k]) for (i in 0..2) starts[tri[k * 3 + i] + 1]++
        for (v in 0 until spots) starts[v + 1] += starts[v]
        if (star.size < starts[spots]) star = IntArray(starts[spots])
        val next = starts.copyOf()
        for (k in 0 until total) if (alive[k]) for (i in 0..2) star[next[tri[k * 3 + i]]++] = k
    }

    private fun corner(k: Int, v: Int): Int = if (tri[k * 3] == v) k * 3 else if (tri[k * 3 + 1] == v) k * 3 + 1 else k * 3 + 2
    private fun has(k: Int, v: Int): Boolean = tri[k * 3] == v || tri[k * 3 + 1] == v || tri[k * 3 + 2] == v

    private fun measure() {
        link()
        val n = DoubleArray(3)
        for (k in 0 until total) if (alive[k]) {
            val a = tri[k * 3]
            cross(a, tri[k * 3 + 1], tri[k * 3 + 2], n)
            val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            if (l <= 0) continue
            val x = n[0] / l; val y = n[1] / l; val z = n[2] / l
            val d = -(x * at[a * 3] + y * at[a * 3 + 1] + z * at[a * 3 + 2])
            for (i in 0..2) plane(tri[k * 3 + i], x, y, z, d, l / 2)
            // the rim of a sheet, a seam in the drawing and the line between two materials are held by a wall
            for (i in 0..2) {
                val u = tri[k * 3 + i]; val w = tri[k * 3 + (i + 1) % 3]
                var other = -1; var many = 0
                for (s in starts[u] until starts[u + 1]) { val o = star[s]; if (o != k && has(o, w)) { other = o; many++ } }
                if (many == 1 && mesh.slots[other] == mesh.slots[k] && mesh.parts[other] == mesh.parts[k] && joined(k, other, u) && joined(k, other, w)) continue
                val ex = at[w * 3] - at[u * 3]; val ey = at[w * 3 + 1] - at[u * 3 + 1]; val ez = at[w * 3 + 2] - at[u * 3 + 2]
                var px = ey * z - ez * y; var py = ez * x - ex * z; var pz = ex * y - ey * x
                val pl = sqrt(px * px + py * py + pz * pz)
                if (pl <= 0) continue
                px /= pl; py /= pl; pz /= pl
                val pd = -(px * at[u * 3] + py * at[u * 3 + 1] + pz * at[u * 3 + 2])
                val weight = (ex * ex + ey * ey + ez * ez) * if (many == 0) 8 else 3
                plane(u, px, py, pz, pd, weight); plane(w, px, py, pz, pd, weight)
            }
        }
    }

    private fun joined(k: Int, o: Int, v: Int): Boolean {
        val a = corner(k, v) * 2; val b = corner(o, v) * 2
        return !unlike(colour[a / 2], colour[b / 2]) && abs(uv[a] - uv[b]) < 1e-3f && abs(uv[a + 1] - uv[b + 1]) < 1e-3f
    }

    private val seen = IntArray(spots)
    private var mark = 0

    private fun holds(a: Int, b: Int): Boolean {
        // both ends may only share the corners of the triangles between them
        mark++
        var shared = 0
        for (s in starts[a] until starts[a + 1]) { val k = star[s]; if (alive[k]) { if (has(k, b)) shared++; for (i in 0..2) seen[tri[k * 3 + i]] = mark } }
        val first = mark++
        var common = 0
        for (s in starts[b] until starts[b + 1]) { val k = star[s]; if (alive[k]) for (i in 0..2) { val v = tri[k * 3 + i]; if (v != a && v != b && seen[v] == first) { seen[v] = mark; common++ } } }
        return shared > 0 && common <= shared
    }

    private val before = DoubleArray(3)
    private val after = DoubleArray(3)

    private fun flips(v: Int, other: Int): Boolean {
        val ox = at[v * 3]; val oy = at[v * 3 + 1]; val oz = at[v * 3 + 2]
        for (s in starts[v] until starts[v + 1]) {
            val k = star[s]
            if (!alive[k] || has(k, other)) continue
            val a = tri[k * 3]; val b = tri[k * 3 + 1]; val c = tri[k * 3 + 2]
            cross(a, b, c, before)
            at[v * 3] = best[0]; at[v * 3 + 1] = best[1]; at[v * 3 + 2] = best[2]
            cross(a, b, c, after)
            at[v * 3] = ox; at[v * 3 + 1] = oy; at[v * 3 + 2] = oz
            val l = sqrt(before[0] * before[0] + before[1] * before[1] + before[2] * before[2]); val m = sqrt(after[0] * after[0] + after[1] * after[1] + after[2] * after[2])
            if (l > 0 && (m <= l * 0.01 || before[0] * after[0] + before[1] * after[1] + before[2] * after[2] < 0.25 * l * m)) return true
        }
        return false
    }

    /** what the surface looked like at [best], for the corner of every triangle that moves there */
    private fun dress(v: Int, other: Int) {
        for (s in starts[v] until starts[v + 1]) {
            val k = star[s]
            if (!alive[k] || has(k, other)) continue
            val c = corner(k, v); val d = k * 3 + (c - k * 3 + 1) % 3; val e = k * 3 + (c - k * 3 + 2) % 3
            val p = tri[c] * 3; val q = tri[d] * 3; val r = tri[e] * 3
            val ux = at[q] - at[p]; val uy = at[q + 1] - at[p + 1]; val uz = at[q + 2] - at[p + 2]
            val vx = at[r] - at[p]; val vy = at[r + 1] - at[p + 1]; val vz = at[r + 2] - at[p + 2]
            val wx = best[0] - at[p]; val wy = best[1] - at[p + 1]; val wz = best[2] - at[p + 2]
            val uu = ux * ux + uy * uy + uz * uz; val uv2 = ux * vx + uy * vy + uz * vz; val vv = vx * vx + vy * vy + vz * vz
            val wu = wx * ux + wy * uy + wz * uz; val wv = wx * vx + wy * vy + wz * vz
            val det = uu * vv - uv2 * uv2
            if (!(det > 1e-12 * uu * vv)) continue
            val b = ((vv * wu - uv2 * wv) / det).coerceIn(-8.0, 8.0); val g = ((uu * wv - uv2 * wu) / det).coerceIn(-8.0, 8.0); val a = 1 - b - g
            for (i in 0..1) uv[c * 2 + i] = (a * uv[c * 2 + i] + b * uv[d * 2 + i] + g * uv[e * 2 + i]).toFloat()
            var nx = 0.0; var ny = 0.0; var nz = 0.0
            val sa = a.coerceIn(0.0, 1.0); val sb = b.coerceIn(0.0, 1.0); val sg = g.coerceIn(0.0, 1.0)
            nx += sa * normal[c * 3] + sb * normal[d * 3] + sg * normal[e * 3]
            ny += sa * normal[c * 3 + 1] + sb * normal[d * 3 + 1] + sg * normal[e * 3 + 1]
            nz += sa * normal[c * 3 + 2] + sb * normal[d * 3 + 2] + sg * normal[e * 3 + 2]
            val l = sqrt(nx * nx + ny * ny + nz * nz)
            if (l > 1e-6) { normal[c * 3] = (nx / l).toFloat(); normal[c * 3 + 1] = (ny / l).toFloat(); normal[c * 3 + 2] = (nz / l).toFloat() }
            if (colour[c] != colour[d] || colour[c] != colour[e]) {
                val sum = sa + sb + sg
                var mixed = 0
                for (shift in intArrayOf(24, 16, 8, 0)) {
                    val x = (sa * ((colour[c] ushr shift) and 255) + sb * ((colour[d] ushr shift) and 255) + sg * ((colour[e] ushr shift) and 255)) / sum
                    mixed = mixed or (x.roundToInt().coerceIn(0, 255) shl shift)
                }
                colour[c] = mixed
            }
        }
    }

    private var around = IntArray(64)

    /** neighbours that agree about the new corner share one point again: the surface stays smooth and light */
    private fun settle(a: Int, b: Int) {
        var n = 0
        for (v in intArrayOf(a, b)) for (s in starts[v] until starts[v + 1]) {
            val k = star[s]
            if (!alive[k]) continue
            if (n == around.size) around = around.copyOf(n * 2)
            around[n++] = corner(k, a)
        }
        for (i in 0 until n) {
            val c = around[i]
            if (c < 0) continue
            val k = c / 3; val d = k * 3 + (c - k * 3 + 1) % 3
            val reach = max(0.002f, 0.06f * (abs(uv[d * 2] - uv[c * 2]) + abs(uv[d * 2 + 1] - uv[c * 2 + 1])))
            var u = uv[c * 2]; var w = uv[c * 2 + 1]; var x = normal[c * 3]; var y = normal[c * 3 + 1]; var z = normal[c * 3 + 2]; var many = 1
            for (j in i + 1 until n) {
                val o = around[j]
                if (o < 0 || mesh.slots[o / 3] != mesh.slots[k] || mesh.parts[o / 3] != mesh.parts[k] || abs(uv[o * 2] - uv[c * 2]) > reach || abs(uv[o * 2 + 1] - uv[c * 2 + 1]) > reach ||
                    normal[o * 3] * normal[c * 3] + normal[o * 3 + 1] * normal[c * 3 + 1] + normal[o * 3 + 2] * normal[c * 3 + 2] < 0.9f || unlike(colour[o], colour[c])) continue
                u += uv[o * 2]; w += uv[o * 2 + 1]; x += normal[o * 3]; y += normal[o * 3 + 1]; z += normal[o * 3 + 2]; many++
                around[j] = -1 - o
            }
            if (many > 1) {
                val l = sqrt(x * x + y * y + z * z)
                for (j in i until n) {
                    val o = if (j == i) c else if (around[j] < 0 && around[j] != DONE) -1 - around[j] else continue
                    uv[o * 2] = u / many; uv[o * 2 + 1] = w / many
                    if (l > 0) { normal[o * 3] = x / l; normal[o * 3 + 1] = y / l; normal[o * 3 + 2] = z / l }
                    colour[o] = colour[c]
                }
            }
            for (j in i until n) if (around[j] < 0) around[j] = DONE
        }
    }

    private fun unlike(a: Int, b: Int): Boolean = a != b && (abs((a ushr 24) - (b ushr 24)) > 24 || abs(((a shr 16) and 255) - ((b shr 16) and 255)) > 24 || abs(((a shr 8) and 255) - ((b shr 8) and 255)) > 24 || abs((a and 255) - (b and 255)) > 24)

    private fun collapse(budget: Int) {
        measure()
        val cost = FloatArray(total)
        val edge = ByteArray(total)
        val touched = BooleanArray(spots)
        val bins = IntArray(1024)
        fun bin(e: Float) = ((ln(e + 1e-24f) + 56f) * 14f).toInt().coerceIn(0, 1023)
        var stuck = 0
        for (round in 0 until 90) {
            if (left <= budget || stuck > 4) break
            if (round > 0) link()
            touched.fill(false)
            bins.fill(0)
            for (k in 0 until total) if (alive[k]) {
                var lowest = Double.MAX_VALUE
                for (i in 0..2) { val e = meet(tri[k * 3 + i], tri[k * 3 + (i + 1) % 3]); if (e < lowest) { lowest = e; edge[k] = i.toByte() } }
                cost[k] = lowest.toFloat()
                bins[bin(cost[k])]++
            }
            // only the cheapest part each round, so that what changes the shape waits for its turn
            val wanted = min(left * 0.3, (left - budget) * 1.2 + 16) * (1 + stuck)
            var limit = 0; var count = 0
            while (limit < 1023 && count + bins[limit] < wanted) count += bins[limit++]
            val was = left
            for (k in 0 until total) {
                if (!alive[k] || bin(cost[k]) > limit) continue
                val a = tri[k * 3 + edge[k]]; val b = tri[k * 3 + (edge[k] + 1) % 3]
                if (touched[a] || touched[b] || !holds(a, b)) continue
                meet(a, b)
                if (flips(a, b) || flips(b, a)) continue
                dress(a, b); dress(b, a)
                for (v in intArrayOf(a, b)) for (s in starts[v] until starts[v + 1]) { val o = star[s]; if (alive[o]) for (i in 0..2) touched[tri[o * 3 + i]] = true }
                val x = best[0] != at[a * 3] || best[1] != at[a * 3 + 1] || best[2] != at[a * 3 + 2]
                if (skinned && x) first[a] = first[b]
                at[a * 3] = best[0]; at[a * 3 + 1] = best[1]; at[a * 3 + 2] = best[2]
                for (i in 0..9) quadric[a * 10 + i] += quadric[b * 10 + i]
                for (s in starts[b] until starts[b + 1]) {
                    val o = star[s]
                    if (!alive[o]) continue
                    if (has(o, a)) { alive[o] = false; left-- } else tri[corner(o, b)] = a
                }
                settle(a, b)
                if (left <= budget) break
            }
            stuck = if (was - left < max(1, was / 200)) stuck + 1 else 0
        }
    }

    private fun build(): Mesh {
        var size = 16
        while (size < left * 6) size *= 2
        val table = IntArray(size) { -1 }
        val corners = IntArray(left * 3)
        val keys = LongArray(left * 6)
        val triangles = IntArray(left * 3)
        val slots = IntArray(left); val parts = IntArray(left)
        var n = 0; var out = 0
        for (k in 0 until total) if (alive[k]) {
            slots[out] = mesh.slots[k]; parts[out] = mesh.parts[k]
            for (i in 0..2) {
                val c = k * 3 + i
                fun bits(x: Float, by: Float) = (x * by).roundToInt().toLong()
                val k1 = (tri[c].toLong() shl 32) or (colour[c].toLong() and 0xffffffffL)
                val k2 = ((bits(uv[c * 2], 2048f) and 0x1fffff) shl 42) or ((bits(uv[c * 2 + 1], 2048f) and 0x1fffff) shl 21) or
                    ((bits(normal[c * 3], 60f) + 64) shl 14) or ((bits(normal[c * 3 + 1], 60f) + 64) shl 7) or (bits(normal[c * 3 + 2], 60f) + 64)
                val mixed = (k1 * -7046029254386353131L) xor (k2 * -4417276706812531889L)
                var h = (mixed xor (mixed ushr 32)).toInt() and (size - 1)
                while (true) {
                    val s = table[h]
                    if (s < 0) { table[h] = n; keys[n * 2] = k1; keys[n * 2 + 1] = k2; corners[n] = c; triangles[out * 3 + i] = n++; break }
                    if (keys[s * 2] == k1 && keys[s * 2 + 1] == k2) { triangles[out * 3 + i] = s; break }
                    h = (h + 1) and (size - 1)
                }
            }
            out++
        }
        val positions = FloatArray(n * 3) { at[tri[corners[it / 3]] * 3 + it % 3].toFloat() }
        val skin = mesh.skin?.let { s ->
            fun from(v: Int) = first[tri[corners[v]]]
            MeshSkin(s.bones, s.locals, s.jointBones, s.inverseBinds, s.normalise, FloatArray(n * 3) { s.bind[from(it / 3) * 3 + it % 3] }, FloatArray(n * 3) { s.bindNormals[from(it / 3) * 3 + it % 3] },
                IntArray(n * 4) { s.joints[from(it / 4) * 4 + it % 4] }, FloatArray(n * 4) { s.weights[from(it / 4) * 4 + it % 4] })
        }
        return Mesh(positions, FloatArray(n * 3) { normal[corners[it / 3] * 3 + it % 3] }, FloatArray(n * 2) { uv[corners[it / 2] * 2 + it % 2] }, IntArray(n) { colour[corners[it]] },
            triangles, slots, mesh.textures, mesh.twoSided, parts, mesh.materials, skin, mesh.surfaces)
    }
}

package app.absentmotion.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

const val MESH_WARP_ID = "absent.meshwarp"
const val MAX_MESH_CELLS = 8

class MeshNet(val left: Float, val top: Float, val right: Float, val bottom: Float, val columns: Int, val rows: Int, val curved: Boolean, val moves: List<Pt>) {
    val width get() = right - left
    val height get() = bottom - top
    fun index(row: Int, column: Int) = row * (columns + 1) + column
    fun rest(i: Int) = Pt(left + width * (i % (columns + 1)) / columns, top + height * (i / (columns + 1)) / rows)
    fun name(i: Int) = "node${i / (columns + 1)}_${i % (columns + 1)}"
    val places: List<Pt> get() = moves.indices.map { rest(it) + moves[it] }

    private fun node(x: Int, y: Int): Pt = when {
        x < 0 -> node(0, y) * 2f - node(1, y)
        x > columns -> node(columns, y) * 2f - node(columns - 1, y)
        y < 0 -> node(x, 0) * 2f - node(x, 1)
        y > rows -> node(x, rows) * 2f - node(x, rows - 1)
        else -> moves[index(y, x)]
    }

    fun moveAt(u: Float, v: Float): Pt {
        val x = u.coerceIn(0f, 1f) * columns; val y = v.coerceIn(0f, 1f) * rows
        val i = x.toInt().coerceAtMost(columns - 1); val j = y.toInt().coerceAtMost(rows - 1)
        fun weights(f: Float) = if (!curved) floatArrayOf(0f, 1 - f, f, 0f)
            else floatArrayOf(((-f + 2) * f - 1) * f / 2, ((3 * f - 5) * f * f + 2) / 2, ((-3 * f + 4) * f + 1) * f / 2, (f - 1) * f * f / 2)
        val p = weights(x - i); val q = weights(y - j)
        var sum = Pt(0f, 0f)
        for (k in 0..3) for (m in 0..3) if (p[m] * q[k] != 0f) sum += node(i + m - 1, j + k - 1) * (p[m] * q[k])
        return sum
    }
}

private fun numbers(text: String?): List<Float> = text?.split(',')?.map { it.trim().finiteFloat() ?: 0f }.orEmpty()
private fun property(name: String, type: String, value: String) = XmlNode("property", linkedMapOf("name" to name, "type" to type, "value" to value))
private val XmlNode.isNode: Boolean get() = name == "property" && this["name"]?.startsWith("node") == true
private fun text(p: Pt) = formatFloats(floatArrayOf(p.x, p.y))

fun XmlNode.meshNet(t: Float): MeshNet? {
    val box = numbers(effectProperty("meshBox")?.valueAt(t)).takeIf { it.size == 4 && it[2] - it[0] > 0.5f && it[3] - it[1] > 0.5f } ?: return null
    fun cells(name: String) = (effectProperty(name)?.valueAt(t)?.finiteFloat()?.roundToInt() ?: 3).coerceIn(1, MAX_MESH_CELLS)
    val columns = cells("columns"); val rows = cells("rows")
    val moves = List((columns + 1) * (rows + 1)) { i -> numbers(effectProperty("node${i / (columns + 1)}_${i % (columns + 1)}")?.valueAt(t)).let { Pt(it.getOrElse(0) { 0f }, it.getOrElse(1) { 0f }) } }
    return MeshNet(box[0], box[1], box[2], box[3], columns, rows, (effectProperty("curved")?.valueAt(t)?.finiteFloat() ?: 1f) >= 0.5f, moves)
}

fun XmlNode.withMeshBox(left: Float, top: Float, right: Float, bottom: Float): XmlNode = copy(children = children.filterNot { it["name"] in setOf("meshBox", "columns", "rows") } + listOf(
    property("meshBox", "vec4", formatFloats(floatArrayOf(left, top, right, bottom))), property("columns", "float", "3"), property("rows", "float", "3")))

fun XmlNode.withMeshGrid(columns: Int, rows: Int, t: Float): XmlNode {
    val old = meshNet(t) ?: return this
    val times = children.filter { it.isNode }.flatMap { it.keyframes.map { key -> key.t } }.distinct().sorted()
    val nets = (times.ifEmpty { listOf(t) }).map { at -> at to meshNet(at)!! }
    val next = MeshNet(old.left, old.top, old.right, old.bottom, columns.coerceIn(1, MAX_MESH_CELLS), rows.coerceIn(1, MAX_MESH_CELLS), old.curved, emptyList())
    val made = (0 until (next.columns + 1) * (next.rows + 1)).mapNotNull { i ->
        val u = (i % (next.columns + 1)).toFloat() / next.columns; val v = (i / (next.columns + 1)).toFloat() / next.rows
        val path = nets.map { (at, net) -> at to net.moveAt(u, v) }
        if (path.all { hypot(it.second.x, it.second.y) < 0.01f }) null
        else if (times.isEmpty()) property(next.name(i), "vec2", text(path[0].second))
        else XmlNode("property", linkedMapOf("name" to next.name(i), "type" to "vec2")).withKeyframes(path.map { (at, move) -> Keyframe(at, text(move)) })
    }
    return copy(children = children.filterNot { it.isNode }.map { if (it["name"] == "columns") it.with("value", "${next.columns}") else if (it["name"] == "rows") it.with("value", "${next.rows}") else it } + made)
}

enum class MeshShape { Flat, Arch, Wave, Bulge, Pinch, Twist, Flag, Trapezoid, Fish, Squeeze }

fun MeshNet.shaped(shape: MeshShape): List<Pt> = moves.indices.map { i ->
    val u = (i % (columns + 1)).toFloat() / columns * 2 - 1; val v = (i / (columns + 1)).toFloat() / rows * 2 - 1
    val w = width / 2; val h = height / 2; val inner = ((1 - u * u) * (1 - v * v)).coerceAtLeast(0f)
    val pi = PI.toFloat()
    when (shape) {
        MeshShape.Flat -> Pt(0f, 0f)
        MeshShape.Arch -> Pt(u * (v - 1) * -w * 0.12f, -(1 - u * u) * h * 0.55f + h * 0.2f)
        MeshShape.Wave -> Pt(0f, sin(u * pi) * h * 0.35f)
        MeshShape.Bulge -> Pt(u * w * 0.35f * (1 - v * v * 0.8f), v * h * 0.35f * (1 - u * u * 0.8f))
        MeshShape.Pinch -> Pt(-u * w * 0.4f * (1 - v * v), -v * h * 0.4f * (1 - u * u))
        MeshShape.Twist -> { val a = 0.9f * inner + v * 0.35f; val x = u * w; val y = v * h; Pt(x * cos(a) - y * sin(a) - x, x * sin(a) + y * cos(a) - y) }
        MeshShape.Flag -> ((u + 1) / 2).let { far -> Pt(-far * far * w * 0.1f, sin(u * pi * 1.5f) * h * 0.3f * far) }
        MeshShape.Trapezoid -> Pt(-u * w * 0.35f * (1 - v) / 2, 0f)
        MeshShape.Fish -> Pt(0f, v * h * (0.45f * (1 - u * u) - 0.35f * u))
        MeshShape.Squeeze -> Pt(-u * w * 0.45f * (1 - v * v), 0f)
    }
}

fun XmlNode.withMeshMoves(moves: List<Pt>, t: Float, snap: ClosedFloatingPointRange<Float>): XmlNode {
    val net = meshNet(t) ?: return this
    return moves.indices.fold(this) { effect, i ->
        val name = net.name(i)
        if (effect.effectProperty(name) == null && hypot(moves[i].x, moves[i].y) < 0.01f) effect else effect.withEffectProperty(name, "vec2", text(moves[i]), t, snap)
    }
}

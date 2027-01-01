package app.absentmotion.editor

import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.isKeyframed
import kotlin.math.abs

/** a box of the screen in shares of it: left, top, right, bottom */
internal class CollageBox(val l: Float, val t: Float, val r: Float, val b: Float)

private fun rows(vararg counts: Int): List<CollageBox> = counts.flatMapIndexed { row, n -> List(n) { i -> CollageBox(i / n.toFloat(), row / counts.size.toFloat(), (i + 1) / n.toFloat(), (row + 1) / counts.size.toFloat()) } }
private fun List<CollageBox>.turned() = map { CollageBox(it.t, it.l, it.b, it.r) }
private fun big(side: Int, share: Float = 0.62f): List<CollageBox> = listOf(CollageBox(0f, 0f, 1f, share)) + List(side) { CollageBox(it / side.toFloat(), share, (it + 1) / side.toFloat(), 1f) }
private fun List<CollageBox>.upsideDown() = map { CollageBox(it.l, 1 - it.b, it.r, 1 - it.t) }

/** the ways of sharing the screen among this many pictures */
internal fun collages(count: Int): List<List<CollageBox>> = when (count) {
    0, 1 -> emptyList()
    2 -> listOf(rows(1, 1), rows(1, 1).turned(), big(1, 0.68f), big(1, 0.68f).turned(), listOf(CollageBox(0f, 0f, 1f, 1f), CollageBox(0.6f, 0.66f, 0.95f, 0.95f)))
    3 -> listOf(rows(1, 1, 1), rows(1, 1, 1).turned(), big(2), big(2).upsideDown(), big(2).turned(), rows(1, 2), rows(2, 1))
    4 -> listOf(rows(2, 2), rows(1, 1, 1, 1), rows(1, 1, 1, 1).turned(), big(3), big(3).turned(), rows(1, 2, 1), rows(1, 3))
    5 -> listOf(rows(2, 3), rows(3, 2), rows(2, 1, 2), rows(2, 3).turned(), big(4))
    6 -> listOf(rows(2, 2, 2), rows(3, 3), rows(1, 2, 3), rows(2, 2, 2).turned(), big(5))
    else -> {
        val across = kotlin.math.ceil(kotlin.math.sqrt(count.toDouble())).toInt()
        val down = (count + across - 1) / across
        fun grid(n: Int, high: Int) = rows(*IntArray(high) { row -> if (row < high - 1) n else count - n * (high - 1) })
        listOfNotNull(grid(across, down), grid(down, (count + down - 1) / down).takeIf { down != across }, grid(across, down).turned())
    }
}

/** pictures and videos that can fill a box: what they show is cut by their own frame */
internal fun Scene.collageLayers(ids: Collection<Long>): List<Layer> = layers.filter { it.id in ids && it.kind == "shape" && it.mediaFill != null }

internal fun Scene.withCollage(ids: List<Long>, boxes: List<CollageBox>, gap: Float): Scene {
    val half = gap / 2
    return ids.zip(boxes).fold(this) { scene, (id, box) ->
        scene.update(id) { layer ->
            fun edge(share: Float, size: Int, start: Boolean): Float = share * size + if (share <= 0f || share >= 1f) 0f else if (start) half else -half
            val left = edge(box.l, width, true); val right = edge(box.r, width, false)
            val top = edge(box.t, height, true); val bottom = edge(box.b, height, false)
            val quarter = abs(layer.rotation) % 180f in 45f..135f
            val w = (right - left) / 2; val h = (bottom - top) / 2
            val plain = listOf("location", "scale", "pivot").fold(layer) { l, name ->
                val element = l.node.child("transform")?.child(name)
                if (element?.isKeyframed != true) l else l.copy(node = l.node.withChild("transform", l.node.child("transform")!!.withChild(name, null)))
            }
            plain.withTransform("location", (left + right) / 2, (top + bottom) / 2, 0f).withTransform("scale", 1f, 1f).withTransform("pivot", 0f, 0f)
                .withProp("size", "vec2", if (quarter) h else w, if (quarter) w else h)
        }
    }
}

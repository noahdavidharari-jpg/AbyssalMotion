package app.absentmotion.model

import kotlin.math.ceil

/** a 3D folder: what is in it stands in the space of the scene, and moves with the folder */
const val GROUP_ROOM = "room"

/** the effect that pulls the parts of a folder or a group away from each other */
const val EXPLODE_ID = "absent.explodeparts"

val Layer.isRoom: Boolean get() = kind == "embedScene" && node[GROUP_ROOM] == "true"

/** one object of a model: its file, where its middle is and how far it reaches, and which materials of the whole it took along */
class PlacedPiece(val name: String, val uri: String, val frame: FloatArray, val materials: List<Int>)

private val PieceAttrs = setOf("look", "pose", "noShadow", "noFog", "shadowOnly")
private val WholeAttrs = PieceAttrs + setOf("src", "sprites", "mixPieces", STUDIO_FILE)
private val MaterialName = Regex("^mat\\.(\\d+)\\.(.+)$")

/** this model as a folder with a layer for each of its objects, in the same place and with the same looks */
fun Layer.asModelFolder(frame: FloatArray, pieces: List<PlacedPiece>, fps: Int, newId: () -> Long = Layer::newId): Layer {
    val size = node.children.firstOrNull { it.name == "property" && it["name"] == "size" }?.valueAt(0f)?.finiteFloat()?.takeIf { it > 0f } ?: 200f
    val reach = frame[3].takeIf { it > 0f } ?: 1f
    val side = (ceil(size) * 2).toInt().coerceIn(16, 8192)
    val length = (endTime - startTime).coerceAtLeast(1)
    val looks = node.children.filter { it.name == "property" || it.name == "material" }
    val layers = pieces.map { piece ->
        val place = FloatArray(3) { (if (it < 2) side / 2f else 0f) + (piece.frame[it] - frame[it]) / reach * size }
        val own = looks.mapNotNull { look ->
            val name = look["name"].orEmpty()
            when {
                look.name == "material" -> piece.materials.indexOf(look["index"]?.toIntOrNull() ?: -1).takeIf { it >= 0 }?.let { look.with("index", "$it") }
                name == "size" -> XmlNode("property", mapOf("name" to "size", "type" to "float", "value" to formatFloats(floatArrayOf(size * piece.frame[3] / reach))))
                name == "spin" -> XmlNode("property", mapOf("name" to "spin", "type" to "float", "value" to "0"))
                else -> MaterialName.find(name)?.let { m -> piece.materials.indexOf(m.groupValues[1].toInt()).takeIf { it >= 0 }?.let { look.with("name", "mat.$it.${m.groupValues[2]}") } } ?: look.takeIf { MaterialName.find(name) == null }
            }
        }
        XmlNode("model", linkedMapOf("id" to "${newId()}", "label" to piece.name, "startTime" to "0", "endTime" to "$length", "src" to piece.uri) + node.attrs.filterKeys { it in PieceAttrs },
            listOf(XmlNode("transform", children = listOf(XmlNode("location", mapOf("value" to formatFloats(place)))))) + own)
    }
    val scene = XmlNode("scene", linkedMapOf(
        "title" to "", "width" to "$side", "height" to "$side", "exportWidth" to "$side", "exportHeight" to "$side", "bgcolor" to "#00000000",
        "totalTime" to "$length", "fps" to "$fps", "retime" to "off", "depthOrder" to "true", "depthSort" to "piece",
    ), layers)
    return Layer(XmlNode("embedScene", node.attrs.filterKeys { it !in WholeAttrs && !it.startsWith("studio") } + (GROUP_ROOM to "true"),
        listOfNotNull(node.child("transform")) + node.children.filter { it.name == "effect" } + scene))
}

/** the model of a layer taken apart, without moving anything */
fun Scene.withModelFolder(id: Long, frame: FloatArray, pieces: List<PlacedPiece>): Scene =
    pieces.fold(withDepthOrder(true).withPieceOrder(true).update(id) { it.asModelFolder(frame, pieces, fps, freeLayerIds()) }) { scene, piece ->
        scene.withMedia(MediaDeclaration(XmlNode("media", mapOf("uri" to piece.uri))))
    }

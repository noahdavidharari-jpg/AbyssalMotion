package app.absentmotion.editor

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import app.absentmotion.R
import app.absentmotion.i18n.AppText
import app.absentmotion.library.ProjectStore
import app.absentmotion.media.MODEL_REAL_LOOK
import app.absentmotion.media.Pixels
import app.absentmotion.media.ReadyModel
import app.absentmotion.media.Solid
import app.absentmotion.media.SolidStyle
import app.absentmotion.media.madeSolid
import app.absentmotion.media.pixelsOf
import app.absentmotion.media.solidGlb
import app.absentmotion.model.EVERY_MATERIAL
import app.absentmotion.model.Layer
import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.formatFloats
import app.absentmotion.model.isKeyframed
import app.absentmotion.model.withMaterialMap
import app.absentmotion.model.withMaterialTint
import app.absentmotion.model.withMaterialValue
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class SolidLook(val tint: Int = -1, val metal: Float = 0f, val rough: Float = 0.4f, val clear: Float = 0f, val glow: Float = 0f)

internal val Solid.rig: String? get() = when (this) { Solid.Doll -> "human"; Solid.Pet -> "animal"; Solid.Snake -> "chain:8"; else -> null }

internal val PlainLook = SolidLook(0xFF6FD6CF.toInt())

internal val Solid.look: SolidLook get() = when (this) {
    Solid.Star -> SolidLook(0xFFFFCF45.toInt(), 0f, 0.25f)
    Solid.Heart -> SolidLook(0xFFF2314F.toInt(), 0f, 0.22f)
    Solid.Bolt -> SolidLook(0xFFFFD02E.toInt(), 0f, 0.28f)
    Solid.Arrow -> SolidLook(0xFF2F8CFF.toInt(), 0f, 0.3f)
    Solid.Gear -> SolidLook(0xFFC4C9D0.toInt(), 1f, 0.32f)
    Solid.Coin -> SolidLook(0xFFFFCB57.toInt(), 0.6f, 0.3f)
    Solid.Gem -> SolidLook(0xFF8FE6FF.toInt(), 0.1f, 0.05f, 0.45f)
    Solid.Knot -> SolidLook(0xFFC65BF0.toInt(), 0.2f, 0.22f)
    Solid.Spring -> SolidLook(0xFFD6DBE2.toInt(), 1f, 0.2f)
    Solid.Vase -> SolidLook(0xFF35B7B4.toInt(), 0f, 0.2f)
    Solid.Blob -> SolidLook(0xFFFF6FA8.toInt(), 0f, 0.18f)
    Solid.Terrain -> SolidLook(0xFF86A95A.toInt(), 0f, 0.95f)
    Solid.Room -> SolidLook(-1, 0f, 0.8f)
    Solid.Card -> SolidLook()
    Solid.Doll -> SolidLook(0xFF62B6E6.toInt(), 0f, 0.45f)
    Solid.Pet -> SolidLook(0xFFE9A04B.toInt(), 0f, 0.55f)
    Solid.Snake -> SolidLook(0xFF6CC463.toInt(), 0f, 0.3f)
    Solid.Column, Solid.Arch, Solid.Stairs -> SolidLook(0xFFF1ECE2.toInt(), 0f, 0.7f)
    Solid.Floor -> SolidLook(0xFFB9C4CE.toInt(), 0f, 0.35f)
    else -> PlainLook
}

internal fun Layer.withSolidLook(look: SolidLook, materials: Iterable<Int>): Layer {
    fun Layer.value(name: String, value: Float) = withMaterialValue(EVERY_MATERIAL, name, formatFloats(floatArrayOf(value)))
    return materials.fold(this) { layer, i -> layer.withMaterialTint(i, look.tint) }
        .value("metal", look.metal).value("rough", look.rough).value("clear", look.clear).value("glow", look.glow)
}

internal fun readyTint(argb: Int): Boolean = Solid.entries.any { it.look.tint == argb }

private fun prop(name: String, value: Float) = XmlNode("property", mapOf("name" to name, "type" to "float", "value" to formatFloats(floatArrayOf(value))))

private fun solidNode(attrs: Map<String, String>, uri: String, transform: XmlNode, size: Float): XmlNode = XmlNode(
    "model", LinkedHashMap(attrs) + ("src" to uri) + ("look" to MODEL_REAL_LOOK),
    listOf(transform, prop("size", size), prop("lightAngle", 135f), prop("ambient", 0.35f), prop("intensity", 1f), prop("spin", 0f)),
)

private fun vector(name: String, vararg v: Float) = XmlNode(name, mapOf("value" to formatFloats(v)))

private suspend fun EditorState.stored(context: Context, name: String, bytes: ByteArray): String = withContext(Dispatchers.IO) {
    val folder = File(ProjectStore(context).mediaDir(projectId), "model-${System.currentTimeMillis()}")
    folder.mkdirs()
    File(folder, "$name.glb").apply { writeBytes(bytes) }.toURI().toString()
}

private fun EditorState.solidLayer(label: String, uri: String, solid: Solid, materials: Int, x: Float, y: Float, z: Float, size: Float, tilt: Pair<Float, Float>?): Layer {
    val transform = XmlNode("transform", children = listOfNotNull(vector("location", x, y, z), tilt?.let { vector("tilt", it.first, it.second) }))
    return Layer(solidNode(newLayerAttrs(label), uri, transform, size)).withSolidLook(solid.look, 0 until materials)
}

internal suspend fun EditorState.addSolid(context: Context, solid: Solid, label: String) {
    val (bytes, count) = withContext(Dispatchers.Default) { solid.parts().let { solidGlb(it) to it.size } }
    val uri = stored(context, solid.id, bytes)
    val short = min(scene.width, scene.height).toFloat()
    val layer = when (solid) {
        Solid.Floor, Solid.Terrain -> solidLayer(numbered(label), uri, solid, count, scene.width / 2f, scene.height * 0.78f, 0f, max(scene.width, scene.height) * 1.1f, null)
        Solid.Room -> solidLayer(numbered(label), uri, solid, count, scene.width / 2f, scene.height / 2f, 0f, max(scene.width, scene.height) * 0.85f, null)
        Solid.Doll, Solid.Pet, Solid.Snake -> solidLayer(numbered(label), uri, solid, count, scene.width / 2f, scene.height / 2f, 0f, short * 0.4f, if (solid == Solid.Pet) -10f to 55f else -4f to -14f).withMaterialMap(0, "rig", solid.rig)
        else -> solidLayer(numbered(label), uri, solid, count, scene.width / 2f, scene.height / 2f, 0f, short * 0.3f, -20f to -30f)
    }
    val added = Layer.newId()
    val node = layer.node.with("id", "$added")
    edit { scene -> scene.add(Layer(node)).let { if (inGroup) it else it.withMixing(added, true) } }
    selectedId = added
    panel = EditorPanel.Tools
    addOpen = false
}

internal suspend fun EditorState.addReadyModel(context: Context, model: ReadyModel, label: String) {
    val bytes = withContext(Dispatchers.IO) { context.assets.open("models/${model.id}.glb").use { it.readBytes() } }
    val uri = stored(context, model.id, bytes)
    val short = min(scene.width, scene.height).toFloat()
    val transform = XmlNode("transform", children = listOf(vector("location", scene.width / 2f, scene.height / 2f, 0f), vector("tilt", -model.up, model.turn)))
    val added = Layer.newId()
    val plain = Layer(solidNode(newLayerAttrs(numbered(label)) + ("id" to "$added"), uri, transform, short * model.size))
    val layer = model.rig?.let { plain.withMaterialMap(0, "rig", it) } ?: plain
    edit { scene -> scene.add(layer).let { if (inGroup) it else it.withMixing(added, true) } }
    selectedId = added
    panel = EditorPanel.Tools
    addOpen = false
}

private fun Scene.declared(uri: String): Scene = withMedia(MediaDeclaration(XmlNode("media", mapOf("uri" to uri))))

internal suspend fun EditorState.addStage(context: Context, floorLabel: String) {
    val (bytes, count) = withContext(Dispatchers.Default) { Solid.Floor.parts().let { solidGlb(it) to it.size } }
    val uri = stored(context, Solid.Floor.id, bytes)
    val zoom = scene.cameraZoom
    val wide = max(scene.width, scene.height).toFloat()
    val span = if (scene.totalTime > 0) mapOf("startTime" to "0", "endTime" to "${scene.totalTime}") else emptyMap()
    val floorId = Layer.newId()
    val floor = Layer(solidLayer(floorLabel, uri, Solid.Floor, count, scene.width / 2f, scene.height * 0.8f, 0f, wide * 1.6f, null).node.let { it.copy(attrs = it.attrs + span + ("id" to "$floorId")) })
    val lightId = Layer.newId()
    val light = Layer(XmlNode("light", newLayerAttrs(AppText.get(R.string.light_layer)) + span + ("id" to "$lightId") + ("type" to "point") + ("shadows" to "true"), listOf(
        XmlNode("transform", children = listOf(vector("location", scene.width * 0.2f, scene.height * -0.2f, zoom * -0.7f))),
        XmlNode("property", mapOf("name" to "color", "type" to "color", "value" to "#fffff4e2")), prop("intensity", 1.25f), prop("falloff", 0f), prop("shadowStrength", 0.6f), prop("shadowSoftness", 28f),
    )))
    val room = Layer(XmlNode("light", newLayerAttrs(AppText.get(R.string.light_layer)) + span + ("id" to "${Layer.newId()}") + ("type" to "ambient"), listOf(
        XmlNode("transform", children = listOf(vector("location", scene.width / 2f, scene.height / 2f, -zoom))),
        XmlNode("property", mapOf("name" to "color", "type" to "color", "value" to "#ffd9e8ff")), prop("intensity", 0.55f),
    )))
    val hasLight = scene.layers.any { it.kind == "light" }
    edit { before ->
        val node = before.node
        val at = node.children.indexOfFirst { it.name in Scene.LAYER_TAGS }.let { if (it < 0) node.children.size else it }
        val based = Scene(node.copy(children = node.children.toMutableList().also { it.add(at, floor.node) })).declared(uri).withMixing(floorId, true)
        if (hasLight) based else based.add(room).add(light)
    }
    if (!inGroup && scene.layers.none { it.kind == "camera" }) addCamera()
    panel = EditorPanel.Tools
    addOpen = false
}

private const val SolidPhotoSide = 2048

internal suspend fun EditorState.photographed(layer: Layer): Triple<Pixels, Float, Int>? {
    val wide = scene.width * 2
    val high = scene.height * 2
    val scale = min(1f, SolidPhotoSide.toFloat() / max(wide, high))
    val width = (wide * scale).roundToInt().coerceAtLeast(2)
    val height = (high * scale).roundToInt().coerceAtLeast(2)
    val own = layer.node
    val dropped = setOf("blending", "parent", "clippingMask", "hidden", "pathLayer", "link", "threeD", "genIn", "genOut", "genLoop")
    val node = own.copy(
        attrs = LinkedHashMap(own.attrs.filterKeys { it !in dropped }),
        children = listOf(XmlNode("transform", children = listOf(vector("location", wide / 2f, high / 2f, 0f)))) + own.children.filter { it.name != "transform" && (it.name != "effect" || it["gen"] == null && it["id"] !in SolidEffects) },
    )
    val blank = Scene(Scene.create("solid", wide, high, scene.fps, 0).node.with("totalTime", "${scene.totalTime}"))
    val host = blank.add(Layer(node), scene.media)
    val at = timeMs.coerceIn(layer.startTime, max(layer.startTime, layer.endTime - 1))
    val pixels = engine.exportSession(host) { still(at, width, height) } ?: return null
    return Triple(Pixels(width, height, pixels), scale, at)
}

private val SolidEffects = setOf("absent.rasterextrude", "absent.box", "absent.cube", "absent.flip", "absent.motionblur")

internal suspend fun EditorState.turnIntoSolid(context: Context, layer: Layer, style: SolidStyle, depth: Float, round: Float, map: Uri?): Boolean = try {
    val (photo, scale) = photographed(layer) ?: return false
    val made = withContext(Dispatchers.Default) {
        val heights = map?.let { uri ->
            withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val options = BitmapFactory.Options().apply { inSampleSize = max(1, max(bounds.outWidth, bounds.outHeight) / 1024) }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            }?.let(::pixelsOf)
        }
        madeSolid(photo, style, depth, round, heights)
    }
    if (made == null) false else {
        val uri = stored(context, "solid", made.glb)
        val offX = made.x / scale - scene.width
        val offY = made.y / scale - scene.height
        val old = layer.node.child("transform") ?: XmlNode("transform")
        val pivot = layer.pivot
        val transform = if (old.child("pivot")?.isKeyframed == true) old
            else old.withChild("pivot", vector("pivot", pivot.getOrElse(0) { 0f } - offX, pivot.getOrElse(1) { 0f } - offY, 0f))
        val id = Layer.newId()
        val kept = layer.node.attrs.filterKeys { it in setOf("startTime", "endTime", "label", "parent", "genIn", "genOut", "genLoop") }
        val base = solidNode(kept + ("id" to "$id"), uri, transform, made.radius / scale)
        val solid = Layer(base.copy(children = base.children + layer.node.children.filter { it.name == "effect" && it["gen"] != null }))
        edit { before ->
            val at = before.node.children.indexOfFirst { it["id"] == "${layer.id}" && it.name in Scene.LAYER_TAGS }
            val list = before.node.children.toMutableList()
            if (at < 0) list += solid.node else {
                list[at] = Layer(list[at]).withHidden(true).node
                list.add(at + 1, solid.node)
            }
            Scene(before.node.copy(children = list)).declared(uri).let { if (inGroup) it else it.withMixing(id, true) }
        }
        selectedId = id
        panel = EditorPanel.Tools
        true
    }
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("AMSolid", "cannot make a solid", e)
    false
} catch (_: OutOfMemoryError) {
    false
}

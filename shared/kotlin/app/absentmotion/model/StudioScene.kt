package app.absentmotion.model

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.tan

/** where the scene of the 3D modeller that made a layer is kept */
const val STUDIO_FILE = "studio"

/** how far into its recorded movement a model is, from 0 to 100 */
const val MODEL_FILM = "film"
private const val StudioScene = "studioScene"
private const val StudioPart = "studioPart"
private const val StudioAt = "studioAt"
private const val StudioTint = "studioTint"
private const val StudioPose = "studioPose"

val Layer.studioFile: String? get() = node[STUDIO_FILE]
val Layer.studioScene: String? get() = node[StudioScene]
val Layer.studioPart: String? get() = node[StudioPart]

/** an object of a 3D scene that is no longer where the modeller put it */
val Layer.strayed: Boolean get() = studioScene != null && node[StudioAt]?.studioNumbers() != null && node.studioPlace() != node[StudioAt]

/** every object of this 3D scene back where the modeller put it */
fun Scene.withStudioPlaces(scene: String?): Scene = withLayers(layers.map { layer ->
    val numbers = layer.node[StudioAt]?.studioNumbers()
    if (scene == null || layer.studioScene != scene || numbers == null || !layer.strayed) return@map layer
    var at = 0
    val parts = PlaceNames.map { name -> numbers.copyOfRange(at, at + Plain.getValue(name).size).also { at += it.size } }
    val old = layer.node.child("transform") ?: XmlNode("transform")
    val transform = PlaceNames.foldIndexed(old) { i, t, name ->
        if (t.child(name) == null && parts[i].contentEquals(Plain.getValue(name))) t
        else t.withChild(name, XmlNode(name, mapOf("value" to formatFloats(parts[i]))))
    }
    fun plain(node: XmlNode, v: Float) = node.copy(children = node.children.filterNot { it.name == "kf" }).with("value", formatFloats(floatArrayOf(v)))
    val children = layer.node.withChild("transform", transform).children.map { child ->
        when {
            child.name == "property" && child["name"] == "size" -> plain(child, numbers[8])
            child.name == "fov" || child.name == "property" && child["name"] == "intensity" && layer.kind == "light" -> plain(child, numbers[9])
            else -> child
        }
    }
    layer.copy(node = layer.node.copy(children = children))
})

private val PlaceNames = listOf("location", "rotation", "tilt", "scale")
private val Plain = mapOf("location" to floatArrayOf(0f, 0f, 0f), "rotation" to floatArrayOf(0f), "tilt" to floatArrayOf(0f, 0f), "scale" to floatArrayOf(1f, 1f))

private fun number(name: String, value: Float) = XmlNode(name, mapOf("value" to formatFloats(floatArrayOf(value))))
private fun prop(name: String, value: Float) = XmlNode("property", mapOf("name" to name, "type" to "float", "value" to formatFloats(floatArrayOf(value))))

private fun JSONArray.numbers(from: Int = 0) = FloatArray(length() - from) { optDouble(it + from, 0.0).toFloat().let { v -> if (v.isFinite()) v else 0f } }

/** a value, or moments in milliseconds, as the editor writes them */
private fun track(base: XmlNode, made: JSONObject?, span: Int): XmlNode {
    val keys = made?.optJSONArray("k")
    val value = made?.optJSONArray("v")
    if (keys == null || keys.length() == 0) return if (value == null) base else base.copy(attrs = base.attrs + ("value" to formatFloats(value.numbers())))
    return base.withKeyframes((0 until keys.length()).map { i -> keys.getJSONArray(i).let { Keyframe((it.optDouble(0) / span).toFloat(), formatFloats(it.numbers(1))) } })
}

private val XmlNode.looseKeys: Boolean get() = children.any { it.name == "kf" }

private fun XmlNode.property(name: String): XmlNode? = children.firstOrNull { it.name == "property" && it["name"] == name }

private fun XmlNode.extra(): XmlNode? = when (name) { "camera" -> child("fov"); "light" -> property("intensity"); else -> null }

/** everything that places a layer, in short: ten numbers, or a mark when it moves */
private fun XmlNode.studioPlace(): String {
    val transform = child("transform")
    val parts = PlaceNames.map { transform?.child(it) } + property("size") + extra()
    if (parts.any { it?.looseKeys == true }) return "k" + Integer.toHexString(parts.map { part -> part?.let { it["value"].orEmpty() + it.keyframes.joinToString(";") { k -> "${k.t}:${k.v}:${k.e}" } }.orEmpty() }.hashCode())
    val numbers = PlaceNames.flatMapIndexed { i, name -> Plain.getValue(name).let { plain -> floats(parts[i]?.get("value"), plain).take(plain.size) } } +
        (parts[4]?.get("value")?.finiteFloat() ?: 1f) + (parts[5]?.get("value")?.finiteFloat() ?: 1f)
    return formatFloats(numbers.toFloatArray())
}

private fun String.studioNumbers(): FloatArray? = if (startsWith("k")) null else split(',').map { it.toFloatOrNull() ?: return null }.takeIf { it.size == 10 }?.toFloatArray()

private fun XmlNode.pose(): List<XmlNode> = children.filter { it.name == "property" && it["name"]?.startsWith("bone.") == true }
private fun List<XmlNode>.poseMark(): String = Integer.toHexString(map { it["name"] to (it["value"] to it.keyframes.map { k -> k.t to k.v }) }.hashCode())

private fun argbOf(css: String): String = "#ff" + css.removePrefix("#").padEnd(6, '0').take(6).lowercase()

private fun XmlNode.looks(): List<XmlNode> = children.filter { it.name == "effect" }
private fun List<XmlNode>.lookMark(): String = Integer.toHexString(map { e -> e["id"] to e.children.map { it["name"] to (it["value"] to it.keyframes.size) } }.hashCode())

/** the glow, vignette and grain of the modeller: effects on a layer above the scene */
private fun finish(part: JSONObject, attrs: Map<String, String>, made: JSONObject): XmlNode {
    val middle = floatArrayOf(made.getInt("w") / 2f, made.getInt("h") / 2f)
    fun effect(id: String, values: List<XmlNode>) = XmlNode("effect", mapOf("id" to id, "hidden" to "false"), values)
    val list = part.getJSONArray("effects")
    val looks = listOf(effect("absent.backdrop", listOf(prop("mix", 0f)))) + (0 until list.length()).map { i ->
        val entry = list.getJSONObject(i)
        val values = entry.getJSONObject("values")
        effect(entry.getString("id"), values.keys().asSequence().map { name ->
            when (val value = values.get(name)) { is Number -> prop(name, value.toFloat()); else -> XmlNode("property", mapOf("name" to name, "type" to "text", "value" to "$value")) }
        }.toList())
    }
    return XmlNode("shape", attrs + mapOf("fillType" to "color", "s" to ".rect", StudioPose to looks.lookMark()), listOf(
        XmlNode("transform", children = listOf(XmlNode("location", mapOf("value" to formatFloats(middle + 0f))))),
        XmlNode("fillColor", mapOf("value" to "#ffffffff")),
        XmlNode("property", mapOf("name" to "size", "type" to "vec2", "value" to formatFloats(middle))),
    ) + looks)
}

/** one part of the modeller's scene as a layer */
private fun studioNode(part: JSONObject, files: List<String>, attrs: Map<String, String>, source: String, scene: String, start: Int, span: Int, made: JSONObject): XmlNode {
    val kind = part.getString("kind")
    fun JSONObject.at(name: String) = optJSONObject(name)
    val transform = XmlNode("transform", children = listOf(
        track(XmlNode("location"), part.at("loc"), span), track(XmlNode("rotation"), part.at("rot"), span),
        track(XmlNode("tilt"), part.at("tilt"), span), track(XmlNode("scale", mapOf("value" to "1.000000,1.000000")), part.at("scale"), span),
    ).filterNot { kind != "model" && it.name == "scale" })
    val own = LinkedHashMap(attrs)
    own["startTime"] = "${start + part.optInt("from", 0)}"
    own["endTime"] = "${start + if (part.has("to")) part.getInt("to") else span}"
    own[STUDIO_FILE] = source
    own[StudioScene] = scene
    own[StudioPart] = part.getString("id")
    val file = if (part.has("file")) files[part.getInt("file")] else null
    val children = ArrayList<XmlNode>().apply { add(transform) }
    when (kind) {
        "model" -> {
            own["src"] = file!!
            own["look"] = "real"
            if (!part.optBoolean("cast", true)) own["noShadow"] = "true"
            if (part.optBoolean("clear")) own["noFog"] = "true"
            if (part.optBoolean("catcher")) own["shadowOnly"] = "true"
            part.optString("sprites").takeIf { it.isNotEmpty() }?.let { own["sprites"] = it }
            children += listOf(prop("size", part.getDouble("size").toFloat()), prop("lightAngle", 135f), prop("ambient", 0.35f), prop("intensity", 1f), prop("spin", 0f))
            if (part.optBoolean("film")) children += prop(MODEL_FILM, 0f).withKeyframes(listOf(Keyframe(0f, "0"), Keyframe(1f, "100")))
            part.at("looks")?.let { looks -> looks.keys().asSequence().sorted().forEach { children += track(XmlNode("property", mapOf("name" to "mat.$it", "type" to "float")), looks.getJSONObject(it), span) } }
            part.at("bones")?.let { bones ->
                val pose = bones.keys().asSequence().sorted().map { track(XmlNode("property", mapOf("name" to "bone.$it", "type" to "float")), bones.getJSONObject(it), span) }.toList()
                own["pose"] = "skin"
                own[StudioPose] = pose.poseMark()
                children += pose
            }
        }
        "light" -> {
            val type = part.getString("type")
            own["type"] = type
            if (type == "photo") { own["fillType"] = "media"; own["fillImage"] = file!! }
            if (part.optBoolean("shadows")) own["shadows"] = "true"
            val colour = argbOf(part.optString("color", "#ffffff"))
            own[StudioTint] = colour
            children += XmlNode("property", mapOf("name" to "color", "type" to "color", "value" to colour))
            children += track(XmlNode("property", mapOf("name" to "intensity", "type" to "float")), part.at("intensity"), span)
            if (type == "point" || type == "spot") children += prop("falloff", part.optDouble("falloff", 0.0).toFloat())
            if (type == "spot") children += listOf(prop("cone", part.optDouble("cone", 60.0).toFloat()), prop("coneSoft", part.optDouble("soft", 30.0).toFloat()))
            if (type == "photo") children += prop("photoTurn", part.optDouble("turn", 0.0).toFloat())
            if (type == "directional" || type == "point" || type == "spot") children += listOf(prop("shadowStrength", 0.85f), prop("shadowSoftness", 10f))
        }
        else -> {
            own["type"] = "perspective"
            val far = -floats(track(XmlNode("location"), part.at("loc"), span).let { it["value"] ?: it.keyframes.firstOrNull()?.v }, floatArrayOf(0f, 0f, 0f))[2]
            val reach = abs(far).coerceAtLeast(100f)
            children += track(XmlNode("fov"), part.at("fov"), span)
            children += XmlNode("focus-blur", mapOf("enabled" to "false"), listOf(number("strength", 0.5f), number("depth-of-field", reach / 10), number("distance", reach)))
            val fog = part.at("fog")
            children += XmlNode("fog", mapOf("enabled" to if (fog?.optBoolean("on") == true) "true" else "false"), listOf(
                XmlNode("color", mapOf("value" to argbOf(fog?.optString("color") ?: "#ffffff"))),
                number("near-z", fog?.optDouble("near")?.toFloat() ?: reach), number("far-z", fog?.optDouble("far")?.toFloat() ?: (reach * 2)),
            ))
        }
    }
    if (kind == "look") return finish(part, own, made)
    val node = XmlNode(kind, own, children)
    return node.with(StudioAt, node.studioPlace())
}

/** the layer as it is in the editor, with what the modeller changed since it was sent */
private fun XmlNode.fromStudio(made: XmlNode, synced: Boolean): XmlNode {
    if (made.name == "shape") {
        val kept = with(STUDIO_FILE, made[STUDIO_FILE])
        return if (looks().lookMark() != this[StudioPose]) kept else kept.with(StudioPose, made[StudioPose]).let { it.copy(children = it.children.filter { c -> c.name != "effect" } + made.looks()) }
    }
    val place = studioPlace()
    val sent = this[StudioAt]
    val follow = place == sent || synced && !place.startsWith("k")
    var attrs: Map<String, String> = LinkedHashMap(this.attrs).also { all ->
        for (name in listOf("src", "fillImage", STUDIO_FILE, StudioAt, StudioTint, StudioPose, "noShadow", "noFog", "shadowOnly", "sprites", "pose", "type", "shadows")) {
            val now = made[name]
            if (now != null) all[name] = now else all.remove(name)
        }
    }
    val posed = pose().poseMark() == (this[StudioPose] ?: pose().poseMark())
    val tinted = property("color")?.get("value").let { it == this[StudioTint] || synced }
    val swap = HashMap<String, XmlNode?>()
    fun take(name: String) { swap[name] = made.property(name) }
    if (follow) { take("size"); take("intensity"); take("falloff"); take("cone"); take("coneSoft"); take("photoTurn") }
    else if (name == "model") {
        val was = sent?.studioNumbers()?.get(8)
        val now = made.property("size")?.get("value")?.finiteFloat()
        val own = property("size")
        if (was != null && now != null && was > 0f && own != null && !own.looseKeys) swap["size"] = own.with("value", formatFloats(floatArrayOf((own["value"]?.finiteFloat() ?: was) * now / was)))
    }
    if (tinted) take("color") else attrs = attrs + (StudioTint to this[StudioTint].orEmpty())
    val list = ArrayList<XmlNode>()
    for (c in children) when {
        c.name == "transform" && follow -> {
            val fresh = made.child("transform")!!
            list += c.copy(children = fresh.children + c.children.filter { it.name !in PlaceNames })
        }
        c.name == "fov" && follow -> list += made.child("fov") ?: c
        c.name == "property" && c["name"]?.startsWith("bone.") == true && posed -> Unit
        c.name == "property" && c["name"] in swap -> swap.remove(c["name"])?.let(list::add)
        else -> list += c
    }
    list += swap.values.filterNotNull()
    val film = made.property(MODEL_FILM)
    if (film == null) list.removeAll { it.name == "property" && it["name"] == MODEL_FILM } else if (property(MODEL_FILM) == null) list += film
    for (look in made.children) if (look.name == "property" && look["name"]?.startsWith("mat.") == true && property(look["name"]!!) == null) list += look
    if (posed) list += made.pose()
    return copy(attrs = attrs, children = list)
}

private fun XmlNode.mapLayers(change: (XmlNode) -> XmlNode?): XmlNode {
    val next = children.mapNotNull { child ->
        when {
            child.name in Scene.LAYER_TAGS -> change(child)?.let { if (it.name == "embedScene") it.mapLayers(change) else it }
            name == "embedScene" && child.name == "scene" -> child.mapLayers(change)
            else -> child
        }
    }
    return if (next.size == children.size && next.indices.all { next[it] === children[it] }) this else copy(children = next)
}

fun Scene.studioLayers(scene: String? = null): List<Layer> {
    val found = ArrayList<Layer>()
    node.mapLayers { n -> if (n[StudioPart] != null && n[StudioPart] != STUDIO_MODEL && (scene == null || n[StudioScene] == scene)) found += Layer(n); n }
    return found
}

/** puts a scene of the 3D modeller in the project, or brings its layers up to date */
fun Scene.withStudioScene(made: JSONObject, files: List<String>, source: String, start: Int, length: Int): Scene {
    val id = made.getString("scene")
    val synced = made.optBoolean("synced")
    val parts = made.getJSONArray("parts").let { list -> List(list.length()) { list.getJSONObject(it) } }
    val known = studioLayers(id).associateBy { it.studioPart!! }
    val span = made.optInt("duration", 0).takeIf { it > 0 } ?: length.coerceAtLeast(1)
    val from = known.values.minOfOrNull { it.startTime } ?: start
    val fresh = LinkedHashMap<String, XmlNode>()
    for (part in parts) {
        val name = part.getString("id")
        val old = known[name]
        val (at, wide) = if (old != null && !part.has("from")) old.startTime to (old.endTime - old.startTime).coerceAtLeast(1) else from to (known.values.maxOfOrNull { it.endTime }?.minus(from) ?: span).coerceAtLeast(1)
        fresh[name] = studioNode(part, files, linkedMapOf("id" to "${Layer.newId()}", "label" to part.optString("name").take(60)), source, id, at, if (made.optInt("duration", 0) > 0) span else wide, made)
            .let { if (old != null) it.with("endTime", "${old.endTime}") else it }
    }
    var next = Scene(node.mapLayers { n ->
        val part = n[StudioPart]
        if (part == null || n[StudioScene] != id) n else fresh[part]?.let { n.fromStudio(it, synced) }
    })
    val added = fresh.filterKeys { it !in known }
    if (added.isNotEmpty()) {
        val list = next.node.children.toMutableList()
        fun first() = list.indexOfFirst { it.name in Scene.LAYER_TAGS }.let { if (it < 0) list.size else it }
        val cameras = added.values.filter { it.name == "camera" }
        val rest = added.values.filter { it.name != "camera" }
        list.addAll(first(), rest.filter { it[StudioPart] == "sky" })
        list.addAll(rest.filter { it[StudioPart] != "sky" })
        if (list.any { it.name == "camera" }) list.addAll(first(), cameras) else list.addAll(cameras)
        next = Scene(next.node.copy(children = list))
    }
    for (uri in files + source) next = next.withMedia(MediaDeclaration(XmlNode("media", mapOf("uri" to uri))))
    val used = next.node.mediaUris()
    next = Scene(next.node.copy(children = next.node.children.filterNot { it.name == "media" && (it["uri"] in files || it["uri"] == source) && it["uri"] !in used }))
    for (layer in next.studioLayers(id)) if (layer.kind == "model" && next.layer(layer.id) != null) next = next.withMixing(layer.id, true)
    val end = next.layers.maxOfOrNull { it.endTime } ?: 0
    return Scene(next.node.with("totalTime", "$end"))
}

/** what the editor changed since the scene was sent, for the modeller to take in */
fun Scene.studioChanges(id: String): JSONObject {
    val moves = JSONArray()
    val have = JSONArray()
    for (layer in studioLayers(id)) {
        val part = layer.studioPart!!
        have.put(part)
        val node = layer.node
        val was = node[StudioAt]?.studioNumbers() ?: continue
        val now = node.studioPlace().studioNumbers() ?: continue
        val move = JSONObject().put("part", part)
        fun spot(v: FloatArray) = JSONArray().also { list -> v.take(9).forEach { list.put(it.toDouble()) } }
        var changed = false
        if ((0..8).any { abs(was[it] - now[it]) > if (it < 3 || it == 8) 0.01f else 0.001f }) { move.put("was", spot(was)).put("now", spot(now)); changed = true }
        if (layer.kind == "camera" && abs(was[9] - now[9]) > 0.01f) { move.put("lens", tan(Math.toRadians(now[9] / 2.0)) / tan(Math.toRadians(was[9] / 2.0))); changed = true }
        if (layer.kind == "light") {
            if (was[9] > 0f && abs(was[9] - now[9]) > 0.002f) { move.put("bright", (now[9] / was[9]).toDouble()); changed = true }
            val colour = node.property("color")?.get("value")
            if (colour != null && colour != node[StudioTint] && colour.length == 9) { move.put("color", "#" + colour.takeLast(6)); changed = true }
        }
        if (changed) moves.put(move)
    }
    return JSONObject().put("moves", moves).put("have", have)
}

const val STUDIO_MODEL = "*model"

val Layer.studioModel: Boolean get() = studioPart == STUDIO_MODEL

/** swaps the model of one layer for the one that came back from the modeller, without moving it */
fun Scene.withStudioModel(id: Long, made: JSONObject, file: String, source: String): Scene {
    val ratio = made.optDouble("ratio", 1.0).toFloat().takeIf { it.isFinite() && it > 0f } ?: 1f
    val shift = made.optJSONArray("shift")?.numbers() ?: floatArrayOf(0f, 0f, 0f)
    return update(id) { layer ->
        val node = layer.node
        val transform = node.child("transform") ?: XmlNode("transform")
        val sized = node.property("size")
        val was = sized?.valueAt(0f)?.finiteFloat() ?: 200f
        val placed = transform.child("location")
        val moves = PlaceNames.any { transform.child(it)?.looseKeys == true }
        val location = if (moves || placed == null) placed else {
            val at = floats(placed["value"], floatArrayOf(0f, 0f, 0f))
            val turn = floats(transform.child("rotation")?.get("value"), floatArrayOf(0f))[0]
            val tilt = floats(transform.child("tilt")?.get("value"), floatArrayOf(0f, 0f))
            val scale = floats(transform.child("scale")?.get("value"), floatArrayOf(1f, 1f))
            val step = floatArrayOf(shift[0] * was * scale[0], shift[1] * was * scale[1], shift[2] * was * kotlin.math.sqrt(abs(scale[0] * scale[1]))).turned(-tilt[0], 0).turned(-tilt[1], 1).turned(turn, 2)
            placed.with("value", formatFloats(floatArrayOf(at[0] + step[0], at[1] + step[1], at[2] + step[2]) + at.drop(3)))
        }
        val grown = sized?.let { s ->
            if (s.looseKeys) s.withKeyframes(s.keyframes.map { k -> k.copy(v = formatFloats(floatArrayOf((k.v.finiteFloat() ?: was) * ratio))) }) else s.with("value", formatFloats(floatArrayOf(was * ratio)))
        }
        val painted = setOf("tint")
        val children = node.children.mapNotNull { c ->
            when {
                c.name == "transform" && location != null -> c.copy(children = c.children.map { if (it.name == "location") location else it })
                c === sized -> grown
                c.isMaterialValue -> null
                c.name == "material" -> c.copy(attrs = c.attrs - painted).takeIf { it.attrs.keys.any { key -> key != "index" } }
                else -> c
            }
        }
        layer.copy(node = node.copy(children = children).with("src", file).with("look", "real").with(STUDIO_FILE, source).with(StudioScene, made.getString("scene")).with(StudioPart, STUDIO_MODEL).with(StudioAt, null))
    }.let { next -> listOf(file, source).fold(next) { scene, uri -> scene.withMedia(MediaDeclaration(XmlNode("media", mapOf("uri" to uri)))) } }
}

private fun FloatArray.turned(degrees: Float, axis: Int): FloatArray {
    val a = Math.toRadians(degrees.toDouble())
    val c = kotlin.math.cos(a).toFloat()
    val s = kotlin.math.sin(a).toFloat()
    val (x, y, z) = this
    return when (axis) { 0 -> floatArrayOf(x, y * c - z * s, y * s + z * c); 1 -> floatArrayOf(x * c + z * s, y, z * c - x * s); else -> floatArrayOf(x * c - y * s, x * s + y * c, z) }
}

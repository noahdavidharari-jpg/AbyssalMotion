package app.absentmotion.media

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** one object out of a model with several: a file of its own, and which materials of the whole it uses, in its order */
class ModelPiece(val name: String, val file: String, val bytes: ByteArray, val materials: List<Int>)

/** the objects of a model as files; [rigged] says that bones move them together, [companions] that they still need the other files of the model */
class ModelPieces(val pieces: List<ModelPiece>, val companions: Boolean, val rigged: Boolean)

/** more than this and the small ones stay together */
const val MODEL_PIECES = 40
private const val MODEL_PIECE_BYTES = 256L shl 20

/** takes a model apart into the objects it was made of; null when it is a single one */
fun modelPieces(name: String, bytes: ByteArray, open: (String) -> ByteArray?): ModelPieces? = when (name.substringAfterLast('.').lowercase()) {
    "obj" -> ObjPieces(bytes.toString(Charsets.UTF_8)).split()
    "stl" -> null
    else -> GlbPieces(bytes, open).split()
}

private fun pieceFile(index: Int, name: String, kind: String): String =
    "parte${index + 1}-" + name.map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9') it else '_' }.joinToString("").take(32) + ".$kind"

/** keeps the largest as they are and puts the rest in one */
private fun <T> gatheredPieces(list: List<Pair<String, List<T>>>, weight: (T) -> Int): List<Pair<String, List<T>>> {
    if (list.size <= MODEL_PIECES) return list
    val large = list.indices.sortedByDescending { i -> list[i].second.sumOf(weight) }.take(MODEL_PIECES - 1).toSet()
    return list.filterIndexed { i, _ -> i in large } + ("+" to list.filterIndexed { i, _ -> i !in large }.flatMap { it.second })
}

private class ObjPieces(private val text: String) {
    private class Face(val at: Int, val end: Int, val material: Int)

    private val starts = Array(3) { Ints() }

    fun split(): ModelPieces? {
        val libraries = ArrayList<String>()
        val materials = LinkedHashMap<String, Int>()
        val by = Array(3) { LinkedHashMap<String, ArrayList<Face>>() }
        var thing = ""
        var group = ""
        var material = -1
        var at = if (text.startsWith("\uFEFF")) 1 else 0
        while (at < text.length) {
            val end = text.indexOf('\n', at).let { if (it < 0) text.length else it }
            var from = at
            while (from < end && text[from].isWhitespace()) from++
            val word = (from until end).firstOrNull { text[it].isWhitespace() } ?: end
            fun rest() = text.substring(word, end).substringBefore('#').trim()
            if (word - from <= 6) when (text.substring(from, word).lowercase()) {
                "v" -> starts[0].add(from)
                "vt" -> starts[1].add(from)
                "vn" -> starts[2].add(from)
                "o" -> thing = rest()
                "g" -> group = rest()
                "mtllib" -> libraries += text.substring(from, end).trim()
                "usemtl" -> material = materials.getOrPut(rest()) { materials.size }
                "f" -> {
                    // relative corners point back from where they are
                    if ((word until end).any { text[it] == '-' }) return null
                    val face = Face(word, end, material)
                    for ((i, key) in listOf(thing, group, "$material").withIndex()) by[i].getOrPut(key) { ArrayList() } += face
                }
            }
            at = end + 1
        }
        val names = materials.keys.toList()
        val chosen = by.withIndex().firstOrNull { it.value.size in 2..MODEL_PIECES } ?: by.withIndex().firstOrNull { it.value.size > 1 } ?: return null
        val parts = gatheredPieces(chosen.value.entries.map { (key, faces) -> (if (chosen.index == 2) names.getOrNull(key.toInt()).orEmpty() else key) to faces }) { 1 }
        return ModelPieces(parts.mapIndexed { i, (name, faces) -> piece(i, name, faces, libraries, names) }, true, false)
    }

    private fun piece(index: Int, name: String, faces: List<Face>, libraries: List<String>, names: List<String>): ModelPiece {
        val out = StringBuilder()
        libraries.forEach { out.append(it).append('\n') }
        val body = StringBuilder()
        val maps = Array(3) { HashMap<Int, Int>() }
        val head = Array(3) { StringBuilder() }
        fun move(kind: Int, old: Int): Int = maps[kind].getOrPut(old) {
            val from = starts[kind].data[old - 1]
            val end = text.indexOf('\n', from).let { if (it < 0) text.length else it }
            head[kind].append(text, from, end).append('\n')
            maps[kind].size + 1
        }
        val used = LinkedHashSet<Int>()
        var last = Int.MIN_VALUE
        for (face in faces) {
            if (face.material != last) {
                last = face.material
                if (last >= 0) { used += last; body.append("usemtl ").append(names[last]).append('\n') }
            }
            body.append('f')
            for (corner in text.substring(face.at, face.end).substringBefore('#').split(' ', '\t', '\r')) {
                if (corner.isEmpty()) continue
                body.append(' ')
                corner.split('/').forEachIndexed { k, number ->
                    if (k > 0) body.append('/')
                    val old = number.toIntOrNull() ?: return@forEachIndexed
                    if (k < 3 && old in 1..starts[k].size) body.append(move(k, old))
                }
            }
            body.append('\n')
        }
        head.forEach(out::append)
        out.append(body)
        return ModelPiece(if (name == "+") "" else name.take(60), pieceFile(index, name, "obj"), out.toString().toByteArray(), used.toList())
    }
}

private class GlbPieces(private val source: ByteArray, private val open: (String) -> ByteArray?) {
    private class Use(val node: Int, val primitive: Int)

    private val json: JSONObject
    private var bin: ByteBuffer? = null
    private var film = false

    init {
        fun word(at: Int) = ByteBuffer.wrap(source, at, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (source.size >= 20 && word(0) == 0x46546C67) {
            var at = 12
            var text: JSONObject? = null
            while (at + 8 <= source.size) {
                val length = word(at)
                require(length >= 0 && at + 8 + length <= source.size) { "cut short" }
                when (word(at + 4)) {
                    0x4E4F534A -> if (text == null) text = JSONObject(String(source, at + 8, length, Charsets.UTF_8))
                    0x004E4942 -> if (bin == null) bin = ByteBuffer.wrap(source, at + 8, length).slice()
                    else -> film = true
                }
                at += 8 + ((length + 3) and 3.inv())
            }
            json = requireNotNull(text)
        } else json = JSONObject(source.toString(Charsets.UTF_8))
    }

    private fun list(name: String): List<JSONObject> = json.optJSONArray(name).let { a -> if (a == null) emptyList() else List(a.length()) { a.optJSONObject(it) ?: JSONObject() } }
    private val nodes = list("nodes")
    private val meshes = list("meshes")
    private val materials = list("materials")
    private val accessors = list("accessors")
    private val views = list("bufferViews")
    private val images = list("images")
    private val textures = list("textures")
    private val skins = list("skins")
    private val buffers = HashMap<Int, ByteBuffer?>()

    private fun buffer(index: Int): ByteBuffer? = buffers.getOrPut(index) {
        val uri = list("buffers").getOrNull(index)?.optString("uri").orEmpty()
        when {
            uri.isEmpty() -> bin
            uri.startsWith("data:") -> ByteBuffer.wrap(java.util.Base64.getMimeDecoder().decode(uri.substringAfter(',')))
            else -> (open(uri) ?: open(runCatching { java.net.URLDecoder.decode(uri.replace("+", "%2B"), "UTF-8") }.getOrDefault(uri)))?.let(ByteBuffer::wrap)
        }
    }

    private fun primitives(mesh: Int): List<JSONObject> = meshes.getOrNull(mesh)?.optJSONArray("primitives")?.let { a -> List(a.length()) { a.optJSONObject(it) ?: JSONObject() } }.orEmpty()
    private fun JSONObject.kids(): List<Int> = optJSONArray("children")?.let { c -> List(c.length()) { c.optInt(it, -1) } }.orEmpty().filter { it in nodes.indices }
    private fun faces(use: Use): Int = primitives(nodes[use.node].optInt("mesh", -1)).getOrNull(use.primitive).let { p ->
        p?.optInt("indices", -1)?.let { accessors.getOrNull(it)?.optInt("count") } ?: p?.optJSONObject("attributes")?.optInt("POSITION", -1)?.let { accessors.getOrNull(it)?.optInt("count") } ?: 0
    }

    private fun whole(node: Int): List<Use> = primitives(nodes[node].optInt("mesh", -1)).indices.map { Use(node, it) }
    private fun under(node: Int, seen: HashSet<Int> = HashSet()): List<Use> = if (!seen.add(node)) emptyList() else whole(node) + nodes[node].kids().flatMap { under(it, seen) }

    fun split(): ModelPieces? {
        if (film || nodes.isEmpty()) return null
        val scenes = list("scenes")
        val roots = (scenes.getOrNull(json.optInt("scene", 0)) ?: scenes.firstOrNull())?.optJSONArray("nodes")?.let { a -> List(a.length()) { a.optInt(it, -1) } }?.filter { it in nodes.indices }
            ?: nodes.indices.toSet().minus(nodes.flatMap { it.kids() }.toSet()).sorted()
        // opens the folders of the model, level by level, while there is room for what is inside
        class Branch(val node: Int, val closed: Boolean)
        var level = roots.map { Branch(it, true) }.filter { under(it.node).isNotEmpty() }
        while (true) {
            val next = level.flatMap { b ->
                if (!b.closed) listOf(b)
                else listOfNotNull(Branch(b.node, false).takeIf { whole(b.node).isNotEmpty() }) + nodes[b.node].kids().filter { under(it).isNotEmpty() }.map { Branch(it, true) }
            }
            if (next.size > MODEL_PIECES && level.size > 1 || level.none { it.closed }) break
            level = next
        }
        val rigged = nodes.any { it.has("mesh") && it.optInt("skin", -1) in skins.indices }
        fun title(node: Int) = nodes[node].optString("name").trim().ifEmpty { meshes.getOrNull(nodes[node].optInt("mesh", -1))?.optString("name").orEmpty().trim() }
        var parts: List<Pair<String, List<Use>>> = level.map { b -> title(b.node) to (if (b.closed) under(b.node) else whole(b.node)) }
        if (parts.size == 1) parts = parts[0].second.map { use ->
            val material = primitives(nodes[use.node].optInt("mesh", -1))[use.primitive].optInt("material", -1)
            materials.getOrNull(material)?.optString("name").orEmpty().trim() to listOf(use)
        }
        parts = parts.filter { it.second.sumOf(::faces) > 0 }
        if (parts.size < 2) return null
        return ModelPieces(gatheredPieces(parts, ::faces).mapIndexed { i, (name, uses) -> piece(i, name, uses) }.takeIf { all -> all.sumOf { it.bytes.size.toLong() } < MODEL_PIECE_BYTES } ?: return null, false, rigged)
    }

    private fun picture(index: Int): ByteArray? {
        val image = images.getOrNull(index) ?: return null
        val uri = image.optString("uri")
        if (uri.startsWith("data:")) return java.util.Base64.getMimeDecoder().decode(uri.substringAfter(','))
        if (uri.isNotEmpty()) return open(uri) ?: open(runCatching { java.net.URLDecoder.decode(uri.replace("+", "%2B"), "UTF-8") }.getOrDefault(uri))
        val view = views.getOrNull(image.optInt("bufferView", -1)) ?: return null
        val from = buffer(view.optInt("buffer", -1))?.duplicate() ?: return null
        val offset = view.optInt("byteOffset", 0)
        val length = view.optInt("byteLength", 0)
        if (offset < 0 || length < 0 || offset.toLong() + length > from.capacity()) return null
        return ByteArray(length).also { from.position(offset); from.get(it) }
    }

    private fun kindOf(data: ByteArray) = if (data.size > 2 && data[0] == 0xFF.toByte()) "image/jpeg" else if (data.size > 12 && data[0] == 'R'.code.toByte() && data[8] == 'W'.code.toByte()) "image/webp" else "image/png"

    private fun piece(index: Int, name: String, uses: List<Use>): ModelPiece {
        val out = ByteArrayOutputStream()
        val madeViews = JSONArray()
        val madeAccessors = JSONArray()
        val usedMaterials = LinkedHashMap<Int, Int>()
        val usedTextures = LinkedHashMap<Int, Int>()
        val usedSkins = LinkedHashMap<Int, Int>()
        fun keep(data: ByteArray, like: JSONObject, count: Int, type: Int): Int {
            while (out.size() % 4 != 0) out.write(0)
            madeViews.put(JSONObject().put("buffer", 0).put("byteOffset", out.size()).put("byteLength", data.size))
            out.write(data)
            madeAccessors.put(JSONObject().put("bufferView", madeViews.length() - 1).put("componentType", type).put("count", count).put("type", like.optString("type")).also { if (like.optBoolean("normalized")) it.put("normalized", true) })
            return madeAccessors.length() - 1
        }
        /** the values of an accessor one after the other, only for these places when given */
        fun values(at: Int, places: IntArray?): ByteArray? {
            val a = accessors.getOrNull(at) ?: return null
            val view = views.getOrNull(a.optInt("bufferView", -1)) ?: return null
            val from = buffer(view.optInt("buffer", -1))?.duplicate() ?: return null
            val item = sizeOf(a) ?: return null
            val stride = view.optInt("byteStride", 0).takeIf { it > 0 } ?: item
            val base = view.optInt("byteOffset", 0).toLong() + a.optInt("byteOffset", 0)
            val count = a.optInt("count", 0)
            if (count <= 0 || base < 0 || base + (count - 1L) * stride + item > from.capacity()) return null
            val size = places?.size ?: count
            val made = ByteArray(size * item)
            for (i in 0 until size) { from.position((base + (places?.get(i) ?: i).toLong() * stride).toInt()); from.get(made, i * item, item) }
            return made
        }
        val made = nodes.map { n -> JSONObject().also { to -> for (key in n.keys()) if (key != "mesh" && key != "skin" && key != "camera" && key != "extensions" && key != "extras") to.put(key, n.get(key)) } }
        val madeMeshes = JSONArray()
        for ((node, list) in uses.groupBy { it.node }) {
            val primitives = JSONArray()
            for (use in list) {
                val p = primitives(nodes[node].optInt("mesh", -1))[use.primitive]
                val attributes = p.optJSONObject("attributes") ?: continue
                val count = accessors.getOrNull(attributes.optInt("POSITION", -1))?.optInt("count", 0) ?: continue
                val order = p.optInt("indices", -1).takeIf { it >= 0 }?.let { i -> numbers(accessors.getOrNull(i) ?: return@let null, values(i, null) ?: return@let null) }
                if (p.has("indices") && order == null) continue
                // a big list of points is often shared by many parts: only the ones in use go along
                val places = IntArray(count) { -1 }
                var used = 0
                order?.forEach { v -> if (v in 0 until count && places[v] < 0) places[v] = used++ }
                val picked = if (order == null) null else IntArray(used).also { k -> places.forEachIndexed { v, to -> if (to >= 0) k[to] = v } }
                val to = JSONObject()
                for (key in attributes.keys()) {
                    if (key !in Kept) continue
                    val a = accessors.getOrNull(attributes.optInt(key, -1)) ?: continue
                    if (a.optInt("count", 0) != count) continue
                    to.put(key, keep(values(attributes.optInt(key, -1), picked) ?: continue, a, picked?.size ?: count, a.optInt("componentType")))
                }
                if (!to.has("POSITION")) continue
                val entry = JSONObject().put("attributes", to)
                if (order != null) {
                    val data = ByteBuffer.allocate(order.size * 4).order(ByteOrder.LITTLE_ENDIAN)
                    order.forEach { v -> data.putInt(if (v in 0 until count) places[v] else 0) }
                    entry.put("indices", keep(data.array(), JSONObject().put("type", "SCALAR"), order.size, 5125))
                }
                if (p.has("mode")) entry.put("mode", p.optInt("mode"))
                val material = p.optInt("material", -1)
                if (material in materials.indices) entry.put("material", usedMaterials.getOrPut(material) { usedMaterials.size })
                primitives.put(entry)
            }
            if (primitives.length() == 0) continue
            madeMeshes.put(JSONObject().put("primitives", primitives))
            made[node].put("mesh", madeMeshes.length() - 1)
            val skin = nodes[node].optInt("skin", -1)
            if (skin in skins.indices) made[node].put("skin", usedSkins.getOrPut(skin) { usedSkins.size })
        }
        fun textured(value: Any?): Any? = when (value) {
            is JSONObject -> JSONObject().also { to ->
                for (key in value.keys()) {
                    val v = value.get(key)
                    to.put(key, if (key.endsWith("Texture") && v is JSONObject && v.has("index")) (textured(v) as JSONObject).put("index", usedTextures.getOrPut(v.optInt("index")) { usedTextures.size }) else textured(v))
                }
            }
            is JSONArray -> JSONArray().also { to -> for (i in 0 until value.length()) to.put(textured(value.get(i))) }
            else -> value
        }
        val root = JSONObject().put("asset", JSONObject().put("version", "2.0")).put("meshes", madeMeshes).put("nodes", JSONArray().also { a -> made.forEach { a.put(it) } })
        json.optJSONArray("scenes")?.let { root.put("scenes", it).put("scene", json.optInt("scene", 0)) }
        root.put("materials", JSONArray().also { a -> usedMaterials.keys.forEach { a.put(textured(materials[it])) } })
        val madeImages = JSONArray()
        val imageAt = HashMap<Int, Int>()
        fun image(from: Int): Int = imageAt.getOrPut(from) { 
            val data = picture(from)
            val entry = JSONObject().put("name", images.getOrNull(from)?.optString("name").orEmpty())
            if (data == null) entry.put("uri", images.getOrNull(from)?.optString("uri").orEmpty().takeUnless { it.startsWith("data:") }.orEmpty().ifEmpty { "picture.png" })
            else {
                while (out.size() % 4 != 0) out.write(0)
                madeViews.put(JSONObject().put("buffer", 0).put("byteOffset", out.size()).put("byteLength", data.size))
                out.write(data)
                entry.put("bufferView", madeViews.length() - 1).put("mimeType", kindOf(data))
            }
            madeImages.put(entry)
            madeImages.length() - 1
        }
        root.put("textures", JSONArray().also { a ->
            for (t in usedTextures.keys) {
                val from = textures.getOrNull(t) ?: JSONObject()
                a.put(JSONObject().also { to ->
                    if (from.optInt("source", -1) in images.indices) to.put("source", image(from.optInt("source")))
                    from.optJSONObject("extensions")?.optJSONObject("EXT_texture_webp")?.optInt("source", -1)?.takeIf { it in images.indices }?.let {
                        to.put("extensions", JSONObject().put("EXT_texture_webp", JSONObject().put("source", image(it))))
                    }
                })
            }
        })
        root.put("images", madeImages)
        if (usedSkins.isNotEmpty()) root.put("skins", JSONArray().also { a ->
            for (s in usedSkins.keys) a.put(JSONObject().put("joints", skins[s].optJSONArray("joints") ?: JSONArray()).also { to ->
                val inverse = skins[s].optInt("inverseBindMatrices", -1)
                accessors.getOrNull(inverse)?.let { a2 -> values(inverse, null)?.let { to.put("inverseBindMatrices", keep(it, a2, a2.optInt("count"), a2.optInt("componentType"))) } }
            })
        })
        root.put("accessors", madeAccessors).put("bufferViews", madeViews).put("buffers", JSONArray().put(JSONObject().put("byteLength", out.size())))
        return ModelPiece(if (name == "+") "" else name.take(60), pieceFile(index, name, "glb"), glb(root, out.toByteArray()), usedMaterials.keys.toList())
    }

    private fun sizeOf(a: JSONObject): Int? {
        val each = when (a.optInt("componentType")) { 5120, 5121 -> 1; 5122, 5123 -> 2; 5125, 5126 -> 4; else -> return null }
        return each * when (a.optString("type")) { "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; "MAT4" -> 16; else -> return null }
    }

    private fun numbers(a: JSONObject, data: ByteArray): IntArray? {
        val from = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        return when (a.optInt("componentType")) {
            5121 -> IntArray(data.size) { data[it].toInt() and 255 }
            5123 -> IntArray(data.size / 2) { from.getShort(it * 2).toInt() and 0xffff }
            5125 -> IntArray(data.size / 4) { from.getInt(it * 4) }
            else -> null
        }
    }

    private fun glb(root: JSONObject, data: ByteArray): ByteArray {
        val text = root.toString().toByteArray()
        val textRoom = (text.size + 3) and 3.inv()
        val dataRoom = (data.size + 3) and 3.inv()
        val out = ByteBuffer.allocate(28 + textRoom + dataRoom).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67).putInt(2).putInt(28 + textRoom + dataRoom).putInt(textRoom).putInt(0x4E4F534A).put(text)
        repeat(textRoom - text.size) { out.put(' '.code.toByte()) }
        out.putInt(dataRoom).putInt(0x004E4942).put(data)
        return out.array()
    }

    private companion object { val Kept = setOf("POSITION", "NORMAL", "TEXCOORD_0", "COLOR_0", "JOINTS_0", "WEIGHTS_0") }
}

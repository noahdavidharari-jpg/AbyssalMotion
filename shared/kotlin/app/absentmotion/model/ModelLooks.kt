package app.absentmotion.model

internal val MaterialMaps = listOf("picture" to "", "normal" to ":n", "height" to ":h", "push" to ":p", "rough" to ":r", "glow" to ":g", "shade" to ":s", "rig" to ":b", "smooth" to ":d", "facet" to ":f", "wire" to ":w")

const val EVERY_MATERIAL = -1

fun materialProp(index: Int, name: String): String = if (index < 0) "mat.all.$name" else "mat.$index.$name"

val XmlNode.isMaterialValue: Boolean get() = name == "property" && this["name"]?.startsWith("mat.") == true

fun Layer.materialValue(index: Int, name: String): String? =
    propText(materialProp(index, name)) ?: propText(materialProp(if (index < 0) 0 else EVERY_MATERIAL, name))

fun Layer.withMaterialValue(index: Int, name: String, value: String): Layer {
    val own = materialProp(index, name)
    val base = if (index >= 0) this
        else copy(node = node.copy(children = node.children.filterNot { it.isMaterialValue && it["name"] != own && it["name"]?.substringAfterLast('.') == name }))
    return base.withProp(own, "float", value)
}

fun Layer.withoutMaterialValues(index: Int): Layer =
    copy(node = node.copy(children = node.children.filterNot { it.isMaterialValue && (index < 0 || it["name"]?.startsWith("mat.$index.") == true) }))

fun Layer.material(index: Int): XmlNode? = node.children.lastOrNull { it.name == "material" && it["index"] == "$index" }

fun Layer.withMaterial(index: Int, change: (XmlNode) -> XmlNode): Layer {
    val old = material(index)
    val next = change(old ?: XmlNode("material", linkedMapOf("index" to "$index"))).takeIf { it.attrs.keys.any { key -> key != "index" } }
    val children = when {
        old == null -> if (next == null) node.children else node.children + next
        next == null -> node.children.filterNot { it === old }
        else -> node.children.map { if (it === old) next else it }
    }
    return copy(node = node.copy(children = children))
}

fun Layer.withMaterialPicture(index: Int, picture: String?): Layer = withMaterial(index) { it.with("picture", picture) }

fun Layer.withMaterialMap(index: Int, map: String, value: String?): Layer = withMaterial(index) { it.with(map, value) }

fun Layer.withMaterialTint(index: Int, argb: Int): Layer = withMaterial(index) { it.with("tint", if (argb == -1) null else formatColor(argb)) }

fun Layer.materialTint(index: Int): Int = parseColor(material(index)?.get("tint")) ?: -1

val Layer.posed: Boolean get() = node.children.any { it.isBoneTurn }

fun Layer.withoutPose(): Layer = copy(node = node.copy(children = node.children.filterNot { it.isBoneTurn }))

private val XmlNode.isBoneTurn: Boolean get() = name == "property" && this["name"]?.startsWith("bone.") == true

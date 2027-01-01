package app.absentmotion.library

import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.platform.Context

internal class ReadyPreset(val group: String, val preset: SavedPreset)

private const val ReadyPresetAsset = "presets/ready.xml"

internal fun readyPresets(source: XmlNode, language: String): List<ReadyPreset> = source.children.mapNotNull { node ->
    val id = node["id"] ?: return@mapNotNull null
    val layer = XmlNode("shape", mapOf("id" to "1", "startTime" to "0", "endTime" to "3000", "s" to ".rect", "keepStyle" to "true"), listOf(XmlNode("transform")) + node.children.filter { it.name == "effect" })
    val blank = Scene.create(node[language] ?: node["en"] ?: id, 1080, 1080, 30, 0).node
    ReadyPreset(node["group"].orEmpty(), SavedPreset("ready-$id", Scene(blank.copy(children = blank.children + layer))))
}

internal fun readyPresets(context: Context, language: String): List<ReadyPreset> = runCatching {
    context.assets.open(ReadyPresetAsset).use { readyPresets(XmlNode.parse(it.reader(Charsets.UTF_8)), language) }
}.getOrDefault(emptyList())

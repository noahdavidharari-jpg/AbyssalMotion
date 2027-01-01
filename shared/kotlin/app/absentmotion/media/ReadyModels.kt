package app.absentmotion.media

import org.json.JSONArray

/** A 3D model that comes with the app: assets/models/<id>.glb, drawn by tools/models. */
internal class ReadyModel(
    val id: String, val group: String, private val pt: String, private val en: String, val rig: String?, val turn: Float, val up: Float, val size: Float,
) {
    fun name(language: String): String = if (language == "pt") pt else en
    fun matches(words: String): Boolean = words.isBlank() || plain("$pt $en").contains(plain(words.trim()))

    companion object {
        val Groups = listOf("characters", "animals", "nature", "food", "home", "tech", "vehicles", "city", "space", "things", "signs")
        private val Marks = Regex("\\p{M}+")
        fun plain(text: String): String = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(Marks, "")
    }
}

internal fun readyModels(text: String): List<ReadyModel> {
    val list = JSONArray(text)
    return List(list.length()) { i ->
        val o = list.getJSONObject(i)
        ReadyModel(
            o.getString("id"), o.getString("cat"), o.getString("pt"), o.getString("en"), if (o.has("rig")) o.getString("rig") else null,
            o.optDouble("turn", -25.0).toFloat(), o.optDouble("up", 12.0).toFloat(), o.optDouble("size", 0.3).toFloat(),
        )
    }.sortedBy { ReadyModel.Groups.indexOf(it.group) }
}

package app.absentmotion.editor

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.absentmotion.R
import app.absentmotion.library.ProjectStore
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.material
import app.absentmotion.model.materialTint
import app.absentmotion.model.materialValue
import app.absentmotion.model.parseColor
import app.absentmotion.model.studioChanges
import app.absentmotion.model.studioFile
import app.absentmotion.model.studioModel
import app.absentmotion.model.studioScene
import app.absentmotion.model.withStudioModel
import app.absentmotion.model.withStudioScene
import app.absentmotion.platform.Toast
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** what the 3D modeller hands over, until an editor or the home screen takes it */
object Studio {
    class Made(val folder: File, val scene: JSONObject) {
        val project: String get() = scene.optString("project")
    }

    private val scenes = ArrayDeque<Made>()
    private val media = ArrayDeque<Pair<String, File>>()

    var waiting by mutableIntStateOf(0)
        private set

    fun hand(made: Made) { synchronized(this) { scenes += made }; waiting++ }
    fun hand(project: String, file: File) { synchronized(this) { media += project to file }; waiting++ }

    internal fun scene(project: String?): Made? = synchronized(this) { scenes.firstOrNull { project == null || it.project == project }?.also(scenes::remove) }
    internal fun file(project: String): File? = synchronized(this) { media.firstOrNull { it.first == project }?.also(media::remove)?.second }
}

private const val StudioFolder = "scene3d-"
private const val KeptStudioFolders = 4

private fun ProjectStore.keepStudio(id: String, made: Studio.Made): Pair<List<String>, String> {
    val name = StudioFolder + made.scene.getString("scene").filter { it.isLetterOrDigit() }.take(40) + "-"
    val media = mediaDir(id)
    val folder = File(media, name + System.currentTimeMillis())
    folder.mkdirs()
    fun kept(file: String): String {
        val from = File(made.folder, File(file).name)
        val to = File(folder, from.name)
        if (!from.renameTo(to)) { from.copyTo(to, overwrite = true); from.delete() }
        return to.toURI().toString()
    }
    val files = made.scene.getJSONArray("files").let { list -> List(list.length()) { kept(list.getString(it)) } }
    val source = kept(made.scene.getString("source"))
    made.folder.deleteRecursively()
    val older = media.listFiles { f -> f.isDirectory && f.name.startsWith(name) }.orEmpty().sortedByDescending { it.name }.drop(KeptStudioFolders)
    if (older.isNotEmpty()) {
        val texts = versions.list(id).map { runCatching { it.file.readText() }.getOrDefault("") } + text(id).orEmpty()
        for (old in older) if (texts.none { old.name in it }) old.deleteRecursively()
    }
    return files to source
}

private const val StillSceneMs = 5000

private fun Scene.taking(made: JSONObject, files: List<String>, source: String, start: Int, usual: Int): Scene =
    if (made.optString("mode") == "model") withStudioModel(made.optLong("layer"), made, files[made.optInt("file")], source)
    else withStudioScene(made, files, source, start, (totalTime - start).takeIf { it >= 500 } ?: maxOf(usual, StillSceneMs))

/** puts a handed scene in a project that no editor holds, and answers the project to open */
suspend fun keepStudioScene(made: Studio.Made, store: ProjectStore): String? = withContext(Dispatchers.IO) {
    val scene = made.scene
    try {
        val asked = made.project.ifEmpty { scene.optString("home") }.ifEmpty { store.newId() }
        val old = if (store.exists(asked)) store.load(asked) ?: return@withContext null else null
        val base = old ?: Scene.create(
            scene.optString("name").ifBlank { "3D" }.take(80), scene.optInt("w", 1080).coerceIn(16, 7680), scene.optInt("h", 1920).coerceIn(16, 7680),
            scene.optInt("fps", 30).coerceIn(1, 120), (parseColor("#ff" + scene.optString("bg").removePrefix("#")) ?: 0xFF000000.toInt()),
        )
        if (old != null) runCatching { store.snapshot(asked) }
        val (files, source) = store.keepStudio(asked, made)
        store.save(asked, base.taking(scene, files, source, 0, StillSceneMs))
        asked
    } catch (e: Exception) {
        Log.e("AMStudio", "cannot keep a 3D scene", e)
        null
    }
}

/** brings in everything the modeller left for this project */
internal suspend fun EditorState.takeStudio(context: Context) {
    while (true) {
        val made = Studio.scene(projectId) ?: break
        playing = false
        try {
            val (files, source) = withContext(Dispatchers.IO) { store.keepStudio(projectId, made) }
            if (inGroup && made.scene.optString("mode") != "model") leaveGroups()
            val start = if (scene.layers.isEmpty()) 0 else scene.frameStart(frame)
            edit { it.taking(made.scene, files, source, start, settings.defaultLayerDuration * 1000) }
            panel = EditorPanel.Tools
            addOpen = false
            Toast.makeText(context, context.getString(R.string.studio_taken), Toast.LENGTH_SHORT).show()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AMStudio", "cannot take a 3D scene", e)
            Toast.makeText(context, context.getString(R.string.studio_failed), Toast.LENGTH_LONG).show()
        }
    }
}

private fun Layer.looks(): JSONObject {
    val looks = JSONObject()
    fun look(index: Int): JSONObject = JSONObject().apply {
        val tint = if (index < 0) -1 else materialTint(index)
        if (tint != -1) { put("color", String.format("#%06x", tint and 0xffffff)); if (tint ushr 24 < 255) put("opacity", (tint ushr 24) / 255.0) }
        for ((name, key) in listOf("metal" to "metal", "rough" to "rough", "glow" to "glow")) materialValue(index, name)?.toFloatOrNull()?.let { put(key, it.toDouble()) }
        materialValue(index, "clear")?.toFloatOrNull()?.takeIf { it > 0f }?.let { put("opacity", (1 - 0.85 * it)) }
    }
    look(-1).takeIf { it.length() > 0 }?.let { looks.put("all", it) }
    for (i in 0 until 64) if (material(i) != null) looks.put("$i", look(i))
    return looks
}

/** the scene, or the model of a layer, as the modeller needs it */
internal fun EditorState.studioRequest(layer: Layer?): JSONObject {
    val ask = JSONObject().put("project", projectId).put("title", project.title).put("w", scene.width).put("h", scene.height).put("fps", scene.fps)
    val source = layer?.studioFile
    val made = layer?.studioScene
    if (source != null && made != null) {
        val file = runCatching { File(java.net.URI(source)) }.getOrNull()?.takeIf { it.isFile }
        if (file != null) {
            ask.put("file", file.path).put("scene", made).put("saved", file.lastModified()).put("name", layer.node["label"].orEmpty())
            if (layer.studioModel) ask.put("layer", layer.id)
            else project.studioChanges(made).let { changes -> ask.put("moves", changes.get("moves")).put("have", changes.get("have")).remove("name") }
            return ask
        }
    }
    val model = layer?.takeIf { it.kind == "model" }?.node?.get("src") ?: return ask
    return ask.put("modelUri", model).put("layer", layer.id).put("name", layer.node["label"]?.ifBlank { null } ?: "Modelo").put("looks", layer.looks())
}

internal fun studioFileOf(context: Context, uri: String, into: File): File? = runCatching {
    context.contentResolver.openInputStream(Uri.parse(uri))?.use { input -> into.outputStream().use { input.copyTo(it) } }
    into.takeIf { it.length() > 0 }
}.getOrNull()

internal fun EditorState.openStudio(context: Context, layer: Layer?) {
    playing = false
    addOpen = false
    app.absentmotion.StudioActivity.open(context, studioRequest(layer))
    engine.rest()
}

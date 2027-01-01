package app.absentmotion.ui.editor

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.addReadyModel
import app.absentmotion.editor.addSolid
import app.absentmotion.editor.rig
import app.absentmotion.editor.turnIntoSolid
import app.absentmotion.media.ReadyModel
import app.absentmotion.media.Solid
import app.absentmotion.media.SolidStyle
import app.absentmotion.media.readyModels
import app.absentmotion.model.Layer
import app.absentmotion.model.shownName
import app.absentmotion.platform.asImageBitmap
import app.absentmotion.platform.sheetDialogProperties
import app.absentmotion.ui.adaptive.deskLayout
import app.absentmotion.ui.editor.panels.RampChip
import app.absentmotion.ui.editor.panels.ThinSlider
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.scrimClose
import app.absentmotion.ui.theme.windowFade
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@get:StringRes
internal val Solid.label: Int get() = when (this) {
    Solid.Cube -> R.string.solid_cube
    Solid.RoundCube -> R.string.solid_round_cube
    Solid.Sphere -> R.string.solid_sphere
    Solid.HalfSphere -> R.string.solid_half_sphere
    Solid.Cylinder -> R.string.solid_cylinder
    Solid.Cone -> R.string.solid_cone
    Solid.Capsule -> R.string.solid_capsule
    Solid.Torus -> R.string.solid_torus
    Solid.Tube -> R.string.solid_tube
    Solid.Pyramid -> R.string.solid_pyramid
    Solid.Prism -> R.string.solid_prism
    Solid.HexPrism -> R.string.solid_hex_prism
    Solid.Octahedron -> R.string.solid_octahedron
    Solid.Icosahedron -> R.string.solid_icosahedron
    Solid.Gem -> R.string.solid_gem
    Solid.Star -> R.string.solid_star
    Solid.Heart -> R.string.solid_heart
    Solid.Bolt -> R.string.solid_bolt
    Solid.Arrow -> R.string.solid_arrow
    Solid.Cross -> R.string.solid_cross
    Solid.Gear -> R.string.solid_gear
    Solid.Coin -> R.string.solid_coin
    Solid.Knot -> R.string.solid_knot
    Solid.Spring -> R.string.solid_spring
    Solid.Egg -> R.string.solid_egg
    Solid.Vase -> R.string.solid_vase
    Solid.Blob -> R.string.solid_blob
    Solid.Stairs -> R.string.solid_stairs
    Solid.Arch -> R.string.solid_arch
    Solid.Column -> R.string.solid_column
    Solid.Room -> R.string.solid_room
    Solid.Floor -> R.string.solid_floor
    Solid.Terrain -> R.string.solid_terrain
    Solid.Card -> R.string.solid_card
    Solid.Doll -> R.string.solid_doll
    Solid.Pet -> R.string.solid_pet
    Solid.Snake -> R.string.solid_snake
}

private const val ShapeGroup = "shapes"

@get:StringRes
private val String.groupLabel: Int get() = when (this) {
    "characters" -> R.string.models_characters
    "animals" -> R.string.models_animals
    "nature" -> R.string.models_nature
    "food" -> R.string.models_food
    "home" -> R.string.models_home
    "tech" -> R.string.models_tech
    "vehicles" -> R.string.models_vehicles
    "city" -> R.string.models_city
    "space" -> R.string.models_space
    "things" -> R.string.models_things
    "signs" -> R.string.models_signs
    else -> R.string.solid_shapes
}

private object ModelPictures {
    private val kept = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) = size > 160
    }

    fun known(path: String): ImageBitmap? = synchronized(kept) { kept[path] }

    fun read(context: Context, path: String): ImageBitmap? = known(path) ?: runCatching { context.assets.open(path).use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull()
        ?.also { synchronized(kept) { kept[path] = it } }
}

private class Shelf(val key: String, val picture: String, val solid: Solid? = null, val model: ReadyModel? = null)

@Composable
private fun ShelfPicture(path: String, modifier: Modifier) {
    val context = LocalContext.current
    val picture by produceState(ModelPictures.known(path), path) { if (value == null) value = withContext(Dispatchers.IO) { ModelPictures.read(context, path) } }
    Box(modifier, Alignment.Center) { picture?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

private var lastGroup = "characters"

@Composable
internal fun SolidPicker(state: EditorState, modifier: Modifier, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = LocalEditorScope.current
    val language = LocalConfiguration.current.locales[0].language
    val ready by produceState(emptyList<ReadyModel>()) {
        value = withContext(Dispatchers.IO) { runCatching { readyModels(context.assets.open("models/index.json").use { it.readBytes().toString(Charsets.UTF_8) }) }.getOrDefault(emptyList()) }
    }
    var busy by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf(lastGroup) }
    var words by remember { mutableStateOf("") }
    val shapes = Solid.entries.associateWith { stringResource(it.label) }
    val shown = remember(ready, group, words, language) {
        val solids = { Solid.entries.sortedByDescending { it.rig != null }.map { Shelf("solid-${it.id}", "solids/${it.id}.webp", solid = it) } }
        fun models(list: List<ReadyModel>) = list.map { Shelf(it.id, "models/thumb/${it.id}.webp", model = it) }
        if (words.isNotBlank()) models(ready.filter { it.matches(words) }) + solids().filter { ReadyModel.plain(shapes.getValue(it.solid!!)).contains(ReadyModel.plain(words.trim())) }
        else if (group == ShapeGroup) solids() else models(ready.filter { it.group == group })
    }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(42.dp).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clickable(onClick = onBack), Alignment.Center) { Icon(ChromeIcons.Back, stringResource(R.string.solid_back), Modifier.size(20.dp), tint = Am.OnDark) }
            Row(
                Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(17.dp)).background(Am.Field).padding(horizontal = 12.dp),
                Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Icon(TextIcons.Search, null, Modifier.size(17.dp), tint = Am.OnDarkDim)
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (words.isEmpty()) Text(stringResource(R.string.models_search, "${ready.size + Solid.entries.size}"), color = Am.OnDarkDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicTextField(words, { words = it }, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = Am.OnDark, fontSize = 14.sp), cursorBrush = SolidColor(Am.Accent))
                }
                if (words.isNotEmpty()) Icon(ChromeIcons.Close, stringResource(R.string.action_close), Modifier.size(18.dp).clickable { words = "" }, tint = Am.OnDark)
            }
        }
        if (words.isBlank()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp)) {
            for (name in ReadyModel.Groups + ShapeGroup) {
                val on = name == group
                Box(
                    Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Am.Accent else Am.Button).clickable { group = name; lastGroup = name }.padding(horizontal = 13.dp),
                    Alignment.Center,
                ) { Text(stringResource(name.groupLabel), color = if (on) Am.OnAccent else Am.OnDark, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(74.dp), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.key }) { item ->
                val name = item.solid?.let(shapes::getValue) ?: item.model?.name(language).orEmpty()
                Column(Modifier.height(90.dp).alpha(if (busy) 0.5f else 1f).clip(RoundedCornerShape(16.dp)).background(Am.Button).clickable(enabled = !busy) {
                    busy = true
                    scope.launch {
                        try {
                            item.solid?.let { state.addSolid(context, it, name) }
                            item.model?.let { state.addReadyModel(context, it, name) }
                        } finally { busy = false }
                    }
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    ShelfPicture(item.picture, Modifier.padding(top = 6.dp).size(56.dp))
                    Text(name, Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 3.dp), color = Am.OnDark, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun SolidSheet(state: EditorState, layer: Layer, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = LocalEditorScope.current
    var style by remember { mutableStateOf(SolidStyle.Extrude) }
    var depth by remember { mutableFloatStateOf(0.24f) }
    var round by remember { mutableFloatStateOf(0.5f) }
    var map by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    val failed = stringResource(R.string.solid_failed)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) map = uri }
    val fade = app.absentmotion.ui.theme.rememberWindowFade(onClose)
    Dialog(fade::close, sheetDialogProperties()) {
        PhoneScreen(onDismiss = fade::close, sheet = true) {
            Box(Modifier.fillMaxSize().windowFade(fade).scrimClose(fade::close).systemBarsPadding(), if (deskLayout) Alignment.Center else Alignment.BottomCenter) {
                Column(Modifier.fillMaxWidth().clip(SheetShape).background(Am.Panel).clickable(interactionSource = null, indication = null) {}.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Text(stringResource(R.string.solid_make), color = Am.OnDark, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(layer.shownName(), Modifier.padding(top = 4.dp), color = Am.OnDarkDim, fontSize = 13.sp, maxLines = 1)
                    Text(stringResource(R.string.solid_make_about), Modifier.padding(top = 6.dp), color = Am.Caption, fontSize = 12.sp, lineHeight = 16.sp)
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(36.dp), Arrangement.spacedBy(6.dp)) {
                        for ((kind, label) in listOf(SolidStyle.Extrude to R.string.solid_extrude, SolidStyle.Inflate to R.string.solid_inflate, SolidStyle.Relief to R.string.solid_relief))
                            RampChip(stringResource(label), !busy, kind == style, Modifier.weight(1f)) { style = kind }
                    }
                    val hint = when (style) { SolidStyle.Extrude -> R.string.solid_extrude_hint; SolidStyle.Inflate -> R.string.solid_inflate_hint; SolidStyle.Relief -> R.string.solid_relief_hint }
                    Text(stringResource(hint), Modifier.padding(top = 8.dp), color = Am.Caption, fontSize = 12.sp, lineHeight = 16.sp)
                    SolidSlider(stringResource(R.string.solid_thickness), depth, 0.02f..1f, !busy) { depth = it }
                    if (style != SolidStyle.Relief) SolidSlider(stringResource(R.string.solid_roundness), round, 0f..1f, !busy) { round = it }
                    if (style == SolidStyle.Relief) Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(36.dp), Arrangement.spacedBy(6.dp)) {
                        RampChip(stringResource(R.string.solid_light_relief), !busy, map == null, Modifier.weight(1f)) { map = null }
                        RampChip(stringResource(R.string.solid_depth_map), !busy, map != null, Modifier.weight(1f)) { pick.launch(arrayOf("image/*")) }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(10.dp)) {
                        Action(stringResource(R.string.cancel), Modifier.weight(1f), enabled = !busy, onClick = onClose)
                        Action(stringResource(if (busy) R.string.solid_making else R.string.solid_create), Modifier.weight(1f), primary = true, enabled = !busy) {
                            busy = true
                            state.playing = false
                            scope.launch {
                                val made = try { state.turnIntoSolid(context, layer, style, depth, round, map.takeIf { style == SolidStyle.Relief }) } finally { busy = false }
                                if (!made) Toast.makeText(context, failed, Toast.LENGTH_LONG).show()
                                onClose()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SolidSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(label, Modifier.weight(1f), color = Am.OnDarkDim, fontSize = 12.sp, maxLines = 1)
        Text("${(value * 100).roundToInt()}%", color = Am.OnDark, fontSize = 12.sp, maxLines = 1)
    }
    ThinSlider(value, onChange, Modifier.fillMaxWidth().height(32.dp), enabled = enabled, valueRange = range)
}

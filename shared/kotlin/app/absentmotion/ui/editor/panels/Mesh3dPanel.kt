package app.absentmotion.ui.editor.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import app.absentmotion.ui.theme.Am
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.KeyTarget
import app.absentmotion.editor.LayerPoints
import app.absentmotion.effects.EffectParam
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.Pt
import app.absentmotion.model.finiteFloat
import app.absentmotion.model.formatFloats
import app.absentmotion.model.material
import app.absentmotion.model.withMaterialMap
import app.absentmotion.ui.editor.deskVerticalScroll
import app.absentmotion.ui.home.AccentPill
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

private const val CagePoints = 27
private const val CageFloats = CagePoints * 8

private val Deformers = listOf(
    EffectParam("mesh.twist", "", "angle", "0", -36000f, 36000f, 1f) to R.string.mesh_twist,
    EffectParam("mesh.bend", "", "angle", "0", -720f, 720f, 1f) to R.string.mesh3d_bend,
    EffectParam("mesh.bendTurn", "", "angle", "0", -36000f, 36000f, 1f) to R.string.mesh3d_bend_turn,
    EffectParam("mesh.taper", "", "float", "0", -3f, 3f, 0.01f) to R.string.mesh3d_taper,
    EffectParam("mesh.stretch", "", "float", "1", 0.05f, 10f, 0.01f, percent = true) to R.string.mesh3d_stretch,
    EffectParam("mesh.bulge", "", "float", "0", -1f, 4f, 0.01f) to R.string.mesh_bulge,
    EffectParam("mesh.round", "", "float", "0", -1f, 1f, 0.01f, percent = true) to R.string.mesh3d_round,
    EffectParam("mesh.skew", "", "float", "0", -5f, 5f, 0.01f) to R.string.mesh3d_skew,
    EffectParam("mesh.inflate", "", "float", "0", -1f, 2f, 0.005f) to R.string.mesh3d_inflate,
    EffectParam("mesh.wave", "", "float", "0", -2f, 2f, 0.005f) to R.string.mesh_wave,
    EffectParam("mesh.waveCount", "", "float", "2", 0f, 30f, 0.1f) to R.string.mesh3d_wave_count,
    EffectParam("mesh.waveSpeed", "", "float", "0", -20f, 20f, 0.05f) to R.string.mesh3d_wave_speed,
    EffectParam("mesh.noise", "", "float", "0", -2f, 2f, 0.005f) to R.string.mesh3d_noise,
    EffectParam("mesh.noiseSize", "", "float", "3", 0.1f, 40f, 0.1f) to R.string.mesh3d_noise_size,
    EffectParam("mesh.noiseSpeed", "", "float", "0", -20f, 20f, 0.05f) to R.string.mesh3d_noise_speed,
    EffectParam("mesh.explode", "", "float", "0", 0f, 20f, 0.01f) to R.string.mesh3d_explode,
    EffectParam("mesh.tumble", "", "angle", "0", -3600f, 3600f, 1f) to R.string.mesh3d_tumble,
)

private fun Layer.meshReady(id: String): Layer {
    val look = material(0)
    val fine = if (look?.get("smooth") == null && look?.get("facet") == null) withMaterialMap(0, "smooth", if (id == "mesh.explode") "0.45" else "1") else this
    return if (id == "mesh.explode" && look?.get("facet") == null) fine.withMaterialMap(0, "facet", "1") else fine
}

private fun cageName(i: Int, axis: Int) = "cage.$i." + "xyz"[axis]

internal fun cagePoints(all: FloatArray?, seen: Layer, chosen: Int, pick: (Int) -> Unit, move: (Int, FloatArray) -> Unit): LayerPoints? {
    if (all == null || all.size < CageFloats) return null
    val from = all.size - CageFloats
    fun at(i: Int, k: Int) = all[from + i * 8 + k]
    val lines = (0 until CagePoints).flatMap { i -> listOfNotNull(if (i % 3 < 2) i to i + 1 else null, if (i / 3 % 3 < 2) i to i + 3 else null, if (i / 9 < 2) i to i + 9 else null) }.filter { 13 !in it.toList() }
    return LayerPoints(List(CagePoints) { Pt(at(it, 0), at(it, 1)) }, chosen, lines = lines, pick = pick, scene = true) { i, to ->
        if (i !in 0 until CagePoints) return@LayerPoints
        val x = FloatArray(3) { at(i, 2 + it * 2) }; val y = FloatArray(3) { at(i, 3 + it * 2) }
        val dx = to.x - at(i, 0); val dy = to.y - at(i, 1)
        if ((x + y).any { !it.isFinite() } || !dx.isFinite() || !dy.isFinite()) return@LayerPoints
        val a = x.sumOf { it.toDouble() * it }; val b = (0..2).sumOf { x[it].toDouble() * y[it] }; val d = y.sumOf { it.toDouble() * it }
        val det = a * d - b * b
        if (det < 1e-6) return@LayerPoints
        val p = (d * dx - b * dy) / det; val q = (a * dy - b * dx) / det
        move(i, FloatArray(3) { axis -> (seen.propText(cageName(i, axis))?.finiteFloat() ?: 0f) + (x[axis] * p + y[axis] * q).toFloat() })
    }
}

@Composable
private fun SquaresSlider(now: Int, onPick: (Int) -> Unit) {
    var value by remember(now) { mutableFloatStateOf(now.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.mesh3d_squares_side), Modifier.weight(1f), color = Am.OnDarkDim, fontSize = 12.sp, maxLines = 1)
            Text("${value.roundToInt()} x ${value.roundToInt()}", color = Am.OnDark, fontSize = 12.sp, maxLines = 1)
        }
        ThinSlider(value, { value = it }, Modifier.fillMaxWidth().height(32.dp), valueRange = 2f..200f, onValueChangeFinished = { onPick(value.roundToInt()) })
    }
}

@Composable
internal fun Mesh3dPanel(state: EditorState, layer: Layer, modifier: Modifier = Modifier) {
    var page by remember { mutableIntStateOf(0) }
    var active by remember(layer.id) { mutableStateOf("mesh.twist") }
    var chosen by remember(layer.id) { mutableIntStateOf(-1) }
    var both by remember { mutableStateOf(false) }
    val facts = rememberModelFacts(layer)
    val look = layer.material(0)
    val fixed = facts?.bones?.isNotEmpty() == true && look?.get("rig") == null
    val revision by state.engine.mediaRevision.collectAsState()
    var joints by remember { mutableStateOf<FloatArray?>(null) }
    var seen by remember { mutableStateOf(layer) }
    LaunchedEffect(layer.id, layer.node, revision, page) {
        if (page != 1) { joints = null; return@LaunchedEffect }
        snapshotFlow { state.timeMs.takeUnless { state.playing } to state.spaceView }.collectLatest { (timeMs, space) -> timeMs?.let { state.engine.modelJoints(layer.id, it, space) }.let { joints = it; seen = layer } }
    }
    fun place(l: Layer, i: Int, to: FloatArray): Layer = to.indices.fold(l.meshReady("cage")) { next, axis -> next.withProp(cageName(i, axis), "float", formatFloats(floatArrayOf(to[axis].coerceIn(-20f, 20f)))) }
    fun put(i: Int, to: FloatArray, key: Any?) = state.editSelected(key) { l ->
        val twin = i - i % 3 + (2 - i % 3)
        place(l, i, to).let { if (both && twin != i) place(it, twin, floatArrayOf(-to[0], to[1], to[2])) else it }
    }
    val points = if (page == 1) cagePoints(joints, seen, chosen, { chosen = it }) { i, to -> put(i, to, "cage-$i") } else null
    SideEffect {
        state.layerPoints = points
        state.keyTarget = when {
            page == 0 -> Deformers.first { it.first.id == active }.first.let { KeyTarget(PropRef.shape(it.id), it.default) }
            page == 1 && chosen >= 0 && active.startsWith("cage.") -> KeyTarget(PropRef.shape(active), "0")
            else -> null
        }
    }
    DisposableEffect(Unit) { onDispose { state.layerPoints = null } }
    Column(modifier.deskVerticalScroll().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        ChipRow { listOf(R.string.mesh3d_page_shape, R.string.mesh3d_page_cage, R.string.mesh3d_page_mesh).forEachIndexed { i, label -> RampChip(stringResource(label), true, page == i) { page = i; if (i == 0) active = "mesh.twist" } } }
        when (page) {
            0 -> {
                val axis = layer.propText("mesh.axis")?.finiteFloat()?.toInt() ?: 1
                RigTitle(R.string.mesh3d_axis)
                ChipRow { listOf(R.string.mesh3d_axis_x, R.string.mesh3d_axis_y, R.string.mesh3d_axis_z).forEachIndexed { i, label -> RampChip(stringResource(label), true, axis == i) { state.editSelected { it.withProp("mesh.axis", "float", "$i") } } } }
                for ((plain, label) in Deformers) {
                    if (fixed && (plain.id == "mesh.explode" || plain.id == "mesh.tumble")) continue
                    val param = plain.copy(label = stringResource(label))
                    EffectNumbers(state, param, layer.propText(param.id) ?: param.default, true, active == param.id, { active = param.id }) { text, gesture ->
                        active = param.id
                        state.editSelected(if (gesture) param.id else null) { it.meshReady(param.id).withProp(param.id, "float", text) }
                    }
                }
            }
            1 -> {
                RigHint(R.string.mesh3d_cage_hint)
                SwitchRow(stringResource(R.string.mesh3d_both_sides), both) { both = it }
                if (chosen >= 0) for (a in 0..2) {
                    val id = cageName(chosen, a)
                    val param = EffectParam(id, stringResource(listOf(R.string.mesh_move_x, R.string.mesh_move_y, R.string.mesh3d_move_z)[a]), "float", "0", -20f, 20f, 0.01f)
                    EffectNumbers(state, param, layer.propText(id) ?: "0", true, active == id, { active = id }) { text, gesture ->
                        active = id
                        put(chosen, FloatArray(3) { if (it == a) text.toFloatOrNull() ?: 0f else layer.propText(cageName(chosen, it))?.finiteFloat() ?: 0f }, if (gesture) id else null)
                    }
                }
            }
            else -> if (fixed) RigHint(R.string.mesh3d_own_bones) else {
                fun map(name: String, value: String?) = state.editSelected { it.withMaterialMap(0, name, value) }
                RigTitle(R.string.mesh3d_squares)
                val sheet = layer.node["src"]?.substringAfterLast('/')?.let { name -> if (name.startsWith("floor")) 24 else if (name.startsWith("terrain")) 90 else null }
                val smooth = look?.get("smooth")
                if (sheet != null) SquaresSlider(smooth?.takeIf { it.startsWith("g") }?.drop(1)?.toIntOrNull() ?: sheet) { map("smooth", if (it == sheet) null else "g$it") }
                else ChipRow { for (times in listOf(2, 3, 4, 6, 8)) RampChip(stringResource(R.string.mesh3d_squares_times, times), true, smooth == "q$times") { map("smooth", "q$times") } }
                RigHint(if (sheet != null) R.string.mesh3d_sheet_hint else R.string.mesh3d_squares_hint)
                RigTitle(R.string.mesh3d_detail)
                ChipRow { for ((value, label) in listOf(null to R.string.material_original, "1" to R.string.mesh3d_detail_more, "2" to R.string.mesh3d_detail_most, "s1" to R.string.mesh3d_smooth_1, "s2" to R.string.mesh3d_smooth_2, "s3" to R.string.mesh3d_smooth_3)) RampChip(stringResource(label), true, look?.get("smooth") == value) { map("smooth", value) } }
                RigTitle(R.string.mesh3d_low)
                ChipRow {
                    RampChip(stringResource(R.string.material_push_off), true, look?.get("facet") == null) { map("facet", null) }
                    RampChip(stringResource(R.string.mesh3d_facets), true, look?.get("facet") == "1") { map("facet", "1") }
                    for ((value, label) in listOf("18" to R.string.mesh3d_low_1, "11" to R.string.mesh3d_low_2, "7" to R.string.mesh3d_low_3, "5" to R.string.mesh3d_low_4)) RampChip(stringResource(label), true, look?.get("facet") == value) { map("facet", value) }
                }
                RigTitle(R.string.mesh3d_wire)
                ChipRow { for ((value, label) in listOf(null to R.string.material_push_off, "0.012" to R.string.mesh3d_wire_thin, "0.025" to R.string.mesh3d_wire_medium, "0.05" to R.string.mesh3d_wire_thick)) RampChip(stringResource(label), true, look?.get("wire") == value) { map("wire", value) } }
                RigHint(R.string.mesh3d_mesh_hint)
            }
        }
        AccentPill(stringResource(R.string.mesh3d_reset), Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 8.dp, vertical = 2.dp), primary = false) {
            chosen = -1
            state.editSelected { l -> l.copy(node = l.node.copy(children = l.node.children.filterNot { it.name == "property" && (it["name"]?.startsWith("mesh.") == true || it["name"]?.startsWith("cage.") == true) }))
                .withMaterialMap(0, "smooth", null).withMaterialMap(0, "facet", null).withMaterialMap(0, "wire", null) }
        }
    }
}

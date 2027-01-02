package app.absentmotion.ui.editor.panels

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.GradeDesk
import app.absentmotion.editor.KeyTarget
import app.absentmotion.editor.PointAdjust
import app.absentmotion.editor.addGradeStep
import app.absentmotion.editor.gradeMoves
import app.absentmotion.editor.gradeToClips
import app.absentmotion.editor.isGradeStep
import app.absentmotion.editor.openEasing
import app.absentmotion.editor.openGrade
import app.absentmotion.editor.resetGrade
import app.absentmotion.editor.setGrade
import app.absentmotion.editor.stepBack
import app.absentmotion.editor.toggleKeyframe
import app.absentmotion.effects.EffectDefinition
import app.absentmotion.model.GRADE_ID
import app.absentmotion.model.GradeCurve
import app.absentmotion.model.GradeHues
import app.absentmotion.model.GradeLooks
import app.absentmotion.model.GradeScope
import app.absentmotion.model.GradeStill
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.Pt
import app.absentmotion.model.XmlNode
import app.absentmotion.model.autoGrade
import app.absentmotion.model.curveSteps
import app.absentmotion.model.effectProperty
import app.absentmotion.model.effects
import app.absentmotion.model.finiteFloat
import app.absentmotion.model.formatFloats
import app.absentmotion.model.gradeCurves
import app.absentmotion.model.gradeCurvesText
import app.absentmotion.model.gradeHsl
import app.absentmotion.model.gradeNode
import app.absentmotion.model.gradeType
import app.absentmotion.model.hueValue
import app.absentmotion.model.matchCurves
import app.absentmotion.model.removeEffect
import app.absentmotion.model.valueAt
import app.absentmotion.model.withEffect
import app.absentmotion.model.withEffectProperty
import app.absentmotion.model.withHueValue
import app.absentmotion.ui.HoldName
import app.absentmotion.ui.editor.AboveLeft
import app.absentmotion.ui.editor.ChromeIcons
import app.absentmotion.ui.editor.LocalRail
import app.absentmotion.ui.editor.MenuPopup
import app.absentmotion.ui.editor.MenuRow
import app.absentmotion.ui.editor.PanelIcons
import app.absentmotion.ui.editor.RecordingKeyframeButton
import app.absentmotion.ui.editor.deskVerticalScroll
import app.absentmotion.ui.editor.effects.AddedEffectDialogs
import app.absentmotion.ui.editor.effects.AddedEffectImport
import app.absentmotion.ui.editor.effects.EffectIcons
import app.absentmotion.ui.editor.effects.pickPicture
import app.absentmotion.ui.editor.effects.rememberAddedEffectPicker
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.Presence
import app.absentmotion.ui.theme.Swap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

private enum class GradePage(val title: Int, val ids: List<String>) {
    Basic(R.string.grade_page_basic, listOf("exposure", "temp", "tint", "contrast", "pivot", "highlights", "shadows", "whites", "blacks", "saturation", "vibrance", "fade", "rolloff", "amount")),
    Wheels(R.string.grade_page_wheels, listOf("lift", "gamma", "gain", "offset")),
    Log(R.string.grade_page_log, listOf("low", "mid", "high", "lowRange", "highRange")),
    Curves(R.string.grade_page_curves, listOf("curves", "curved")),
    Colors(R.string.grade_page_colors, listOf("curves")),
    Range(R.string.grade_page_range, listOf("key", "keyHue", "keyWidth", "keySoft", "keySatLow", "keySatHigh", "keyLumLow", "keyLumHigh", "keyEdge", "keyInvert")),
    Mask(R.string.grade_page_mask, listOf("window", "winCenter", "winWidth", "winHeight", "winAngle", "winSoft", "winInvert")),
    Looks(R.string.grade_page_looks, emptyList()),
    Camera(R.string.grade_page_camera, listOf("camera")),
}

private val Placed = GradePage.Range.ids + GradePage.Mask.ids + "camera" + "showMask"
private val StepShape = RoundedCornerShape(8.dp)
private val ScopeBack = Color(0xFF05121A)
private val ScopeLine = Color(0x40BFE9F5)
private const val StillSide = 176

/** the grade being worked on: reads and writes its values */
private class Desk(val state: EditorState, val layer: Layer, val index: Int, val node: XmlNode, val definition: EffectDefinition, val active: String?, val pick: (String?) -> Unit) {
    private fun plain(id: String) = definition.params.first { it.id == id }.default
    fun raw(id: String): String = node.effectProperty(id)?.valueAt(layer.t) ?: plain(id)
    fun number(id: String): Float = raw(id).finiteFloat() ?: 0f
    fun rest(id: String): Float = plain(id).finiteFloat() ?: 0f
    fun on(id: String): Boolean = raw(id) == "true"
    fun wheel(id: String): FloatArray = raw(id).split(',').map { it.trim().finiteFloat() ?: 0f }.let { v -> FloatArray(3) { v.getOrElse(it) { 0f } } }
    fun moves(id: String): Boolean = node.gradeMoves(id)
    private fun same(a: String, b: String): Boolean {
        if (a == b) return true
        val x = a.split(',').map { it.trim().toFloatOrNull() }; val y = b.split(',').map { it.trim().toFloatOrNull() }
        return x == y && null !in x
    }
    fun changed(ids: List<String>): Boolean = ids.any { id -> node.effectProperty(id) != null && (moves(id) || !same(raw(id), plain(id))) }
    fun set(id: String, value: String, gesture: Boolean) { pick(id); state.setGrade(index, mapOf(id to value), if (gesture) "grade-$index-$id" else null) }
    fun set(id: String, value: Float, gesture: Boolean) = set(id, formatFloats(floatArrayOf(value)), gesture)
    fun reset(vararg ids: String) { state.resetGrade(index, ids.toList()) }
    val curves: Map<GradeCurve, List<Pt>> get() = gradeCurves(raw("curves"))
    fun setCurve(curve: GradeCurve, points: List<Pt>, gesture: Boolean) =
        state.setGrade(index, mapOf("curves" to gradeCurvesText(curves + (curve to points)), "curved" to "true"), if (gesture) "grade-$index-${curve.key}" else null)
}

@Composable
internal fun GradePanel(state: EditorState, modifier: Modifier = Modifier) {
    val layer = state.selected ?: return
    val catalog by state.engine.effects.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val steps = layer.effects.indices.filter { isGradeStep(layer.effects[it], catalog.find(layer.effects[it]["id"].orEmpty())) }
    val index = state.effectIndex.takeIf { it in steps } ?: steps.lastOrNull() ?: -1
    LaunchedEffect(index) { if (index >= 0 && state.effectIndex != index) state.effectIndex = index }
    val node = layer.effects.getOrNull(index)
    val definition = node?.let { catalog.find(it["id"].orEmpty()) }
    var page by remember { mutableStateOf(GradePage.Basic) }
    var active by remember(layer.id, index) { mutableStateOf<String?>("exposure") }
    val still = rememberStill(state)
    val desk = if (node != null && definition?.id == GRADE_ID) Desk(state, layer, index, node, definition, active) { active = it } else null
    val target = desk?.let { d -> active?.takeIf { it != "curves" && gradeType(it) != "bool" && it != "camera" && it != "window" }?.let { id -> KeyTarget(PropRef.effect(index, id), d.definition.params.first { it.id == id }.default, gradeType(id)) } }
    val placing = if (desk != null && page == GradePage.Mask && desk.number("window") > 0.5f) PointAdjust(stringResource(R.string.grade_mask_position)) { dx, dy, width, height ->
        active = "winCenter"
        state.editSelected("grade-$index-winCenter") { current ->
            current.withEffect(index) { now ->
                val at = (now.effectProperty("winCenter")?.valueAt(current.t) ?: "0.5,0.5").split(',').map { it.trim().finiteFloat() ?: 0.5f }
                val x = (at.getOrElse(0) { 0.5f } + dx / width).coerceIn(-1f, 2f); val y = (at.getOrElse(1) { 0.5f } + dy / height).coerceIn(-1f, 2f)
                now.withGradeValue("winCenter", formatFloats(floatArrayOf(x, y)), current)
            }
        }
    } else null
    SideEffect { state.keyTarget = target; state.pointAdjust = placing; state.layerPoints = null }
    DisposableEffect(Unit) { onDispose { state.pointAdjust = null } }
    // what the mask covers is only shown while it is being made
    val showing = desk?.on("showMask") == true
    val showingNow by rememberUpdatedState(showing)
    val layerId = layer.id
    fun stopShowing() = state.edit("grade-show") { s -> s.update(layerId) { l -> l.effects.indices.filter { l.effects[it]["id"] == GRADE_ID }.fold(l) { next, at -> next.withEffect(at) { n -> n.copy(children = n.children.filterNot { it["name"] == "showMask" }) } } } }
    LaunchedEffect(page, showing) { if (showing && page != GradePage.Mask && page != GradePage.Range) stopShowing() }
    DisposableEffect(layer.id) { onDispose { if (showingNow) stopShowing() } }
    val importer = remember(state.engine, context) { AddedEffectImport(context) { state.engine } }
    val pickLut = rememberAddedEffectPicker(importer)
    AddedEffectDialogs(importer, pickFile = pickLut)

    Column(modifier.background(Am.Panel)) {
        GradeBar(state, layer, steps, index, target, catalog::find, desk != null)
        if (GradeDesk.scopes) ScopeStrip(state, still, desk) { scope.launch { it() } }
        if (node == null || definition == null) Box(Modifier.fillMaxSize(), Alignment.Center) {
            RampButton(stringResource(R.string.grade_start), Modifier.width(200.dp).height(44.dp), lead = true) { state.openGrade() }
        } else if (desk == null) Column(Modifier.fillMaxSize().deskVerticalScroll().padding(vertical = 6.dp)) {
            Text(definition.name, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = Am.OnDark, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            EffectSettings(state, layer, node, definition, null, {}, scroll = null, effectIndex = index)
        } else {
            Row(Modifier.fillMaxWidth().height(40.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                for (one in GradePage.entries) PageTab(stringResource(one.title), one == page, desk.changed(one.ids)) { page = one; active = one.ids.firstOrNull { it != "curves" && it != "curved" && it != "key" && it != "window" && it != "camera" } }
            }
            Swap(page, Modifier.fillMaxWidth().weight(1f), rise = 0.dp) {
                when (page) {
                    GradePage.Basic -> Scrolled { BasicPage(desk) }
                    GradePage.Wheels -> WheelsPage(desk, listOf("lift" to R.string.grade_lift, "gamma" to R.string.grade_gamma, "gain" to R.string.grade_gain, "offset" to R.string.grade_offset)) {}
                    GradePage.Log -> WheelsPage(desk, listOf("low" to R.string.grade_low, "mid" to R.string.grade_mid, "high" to R.string.grade_high)) {
                        GradeSlider(desk, "lowRange", R.string.grade_low_range, tracks = Grays)
                        GradeSlider(desk, "highRange", R.string.grade_high_range, tracks = Grays)
                    }
                    GradePage.Curves -> CurvesPage(desk, still)
                    GradePage.Colors -> Scrolled { ColorsPage(desk) }
                    GradePage.Range -> Scrolled { RangePage(desk, still) }
                    GradePage.Mask -> Scrolled { MaskPage(desk) }
                    GradePage.Looks -> Scrolled { LooksPage(desk, catalog.definitions.filter { it.fromLut }, pickLut) }
                    GradePage.Camera -> Scrolled { CameraPage(desk) }
                }
            }
        }
    }
}

private fun XmlNode.withGradeValue(id: String, value: String, layer: Layer): XmlNode = withEffectProperty(id, gradeType(id), value, layer.t, layer.snap)

/** a small picture of what is on screen, taken again whenever it changes */
@Composable
private fun rememberStill(state: EditorState): GradeStill? {
    var still by remember { mutableStateOf<GradeStill?>(null) }
    LaunchedEffect(state) {
        snapshotFlow { Triple(state.scene, state.frame, state.playing) }.conflate().collect {
            var tries = 0
            while (!state.playing && tries++ < 30) {
                val scene = state.scene
                val frame = state.frame
                val long = maxOf(scene.width, scene.height, 1)
                val w = (scene.width * StillSide / long).coerceAtLeast(8); val h = (scene.height * StillSide / long).coerceAtLeast(8)
                val rgba = state.engine.capturePreviewFrame(scene, scene.frameStart(frame), w, h, false) { !state.playing && state.frame == frame }
                if (rgba != null && rgba.size >= w * h * 4) {
                    still = withContext(Dispatchers.Default) { GradeStill(w, h, rgba).also { it.count } }
                    break
                }
                delay(60)
            }
            delay(70)
        }
    }
    return still
}

@Composable
private fun Scrolled(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().deskVerticalScroll().padding(vertical = 4.dp), content = content)

@Composable
private fun PageTab(name: String, chosen: Boolean, changed: Boolean, onClick: () -> Unit) {
    Box(Modifier.height(34.dp).clip(StepShape).background(if (chosen) Am.Accent else Color.Transparent).clickable(onClick = onClick).padding(horizontal = 11.dp), Alignment.Center) {
        Text(name, color = if (chosen) Am.OnAccent else Am.OnDark, fontSize = 13.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        if (changed) Box(Modifier.align(Alignment.TopEnd).offset(7.dp, 5.dp).size(5.dp).background(if (chosen) Am.OnAccent else Am.AccentLit, CircleShape))
    }
}

@Composable
private fun BarIcon(icon: ImageVector, name: String, enabled: Boolean = true, active: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.size(36.dp, 42.dp).clip(StepShape).alpha(if (enabled) 1f else 0.35f).clickable(enabled = enabled, onClick = onClick), Alignment.Center) {
        Icon(icon, name, Modifier.size(21.dp), tint = if (active) Am.AccentLit else Am.OnDark)
        HoldName(name)
    }
}

@Composable
internal fun RampButton(name: String, modifier: Modifier, lead: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.clip(StepShape).alpha(if (enabled) 1f else 0.35f).background(if (lead) Am.Accent else Am.Button).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 6.dp), Alignment.Center) {
        Text(name, color = if (lead) Am.OnAccent else Am.OnDark, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GradeBar(state: EditorState, layer: Layer, steps: List<Int>, index: Int, target: KeyTarget?, find: (String) -> EffectDefinition?, usable: Boolean) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val node = layer.effects.getOrNull(index)
    val off = node?.get("hidden") == "true"
    fun remove(gone: List<Int>) {
        state.editSelected { now -> gone.sortedDescending().fold(now) { l, at -> l.removeEffect(at) } }
        if (gone.size >= steps.size) {
            state.stepBack()
            Toast.makeText(context, context.getString(R.string.grade_removed), Toast.LENGTH_SHORT).show()
        }
    }
    Row(Modifier.fillMaxWidth().height(44.dp).background(Am.TopBar).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BarIcon(PanelIcons.Back, stringResource(R.string.topbar_back)) { state.stepBack() }
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            steps.forEachIndexed { i, at ->
                val lut = find(layer.effects[at]["id"].orEmpty())?.fromLut == true
                val chosen = at == index
                if (i > 0) Box(Modifier.width(6.dp).height(1.5.dp).background(Am.OnDarkDim))
                Box(Modifier.height(28.dp).clip(RoundedCornerShape(7.dp)).alpha(if (layer.effects[at]["hidden"] == "true") 0.45f else 1f).background(if (chosen) Am.Accent else Am.Button)
                    .clickable { state.effectIndex = at }.padding(horizontal = 11.dp), Alignment.Center) {
                    Text(if (lut) "LUT" else "${i + 1}", color = if (chosen) Am.OnAccent else Am.OnDark, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            val add = stringResource(R.string.grade_add_step)
            if (index >= 0) Box(Modifier.size(30.dp, 28.dp).clip(RoundedCornerShape(7.dp)).border(1.dp, Am.Field, RoundedCornerShape(7.dp)).clickable { state.addGradeStep(index) }, Alignment.Center) {
                Icon(EffectIcons.Add, add, Modifier.size(15.dp), tint = Am.OnDark)
                HoldName(add)
            }
        }
        BarIcon(PanelIcons.Grade, stringResource(R.string.grade_scopes), active = GradeDesk.scopes) { GradeDesk.scopes = !GradeDesk.scopes }
        BarIcon(if (off) EffectIcons.EyeOff else EffectIcons.Eye, stringResource(if (off) R.string.grade_step_on else R.string.grade_step_off), enabled = node != null) {
            state.editSelected { it.withEffect(index) { n -> n.with("hidden", if (off) "false" else "true") } }
        }
        BarIcon(app.absentmotion.ui.editor.ChromeIcons.Trash, stringResource(if (steps.size > 1) R.string.grade_remove_step else R.string.grade_remove), enabled = node != null) { remove(listOf(index)) }
        val on = target != null && layer.onKeyframe(target.ref)
        RecordingKeyframeButton(state, Modifier.size(36.dp, 42.dp), target != null, { state.toggleKeyframe() }) {
            val name = stringResource(if (on) R.string.a11y_remove_keyframe else R.string.a11y_add_keyframe)
            Icon(if (on) PanelIcons.KeyframeRemove else PanelIcons.Keyframe, name, Modifier.size(21.dp), tint = Am.OnDark)
            HoldName(name)
        }
        BarIcon(PanelIcons.Easing, stringResource(R.string.a11y_easing), enabled = target != null) { target?.let { state.openEasing(layer, it.ref) } }
        Box {
            BarIcon(PanelIcons.More, stringResource(R.string.effects_more)) { menu = true }
            Presence(menu) {
                MenuPopup(AboveLeft, { menu = false }, TransformOrigin(1f, 1f)) {
                    MenuRow(stringResource(R.string.grade_copy), enabled = usable) { GradeDesk.copied = node; menu = false }
                    MenuRow(stringResource(R.string.grade_paste), enabled = usable && GradeDesk.copied != null, divider = true) {
                        GradeDesk.copied?.let { copied -> state.editSelected { it.withEffect(index) { copied } } }
                        menu = false
                    }
                    MenuRow(stringResource(R.string.grade_to_clips), enabled = usable, divider = true) {
                        val count = node?.let(state::gradeToClips) ?: 0
                        Toast.makeText(context, if (count == 0) context.getString(R.string.grade_no_clips) else context.getString(R.string.grade_to_clips_done, count), Toast.LENGTH_SHORT).show()
                        menu = false
                    }
                    MenuRow(stringResource(R.string.grade_save_look), enabled = usable, divider = true) {
                        node?.let { OwnLooks.add(context, it, layer.t) }
                        Toast.makeText(context, context.getString(R.string.grade_look_saved), Toast.LENGTH_SHORT).show()
                        menu = false
                    }
                    MenuRow(stringResource(R.string.grade_reset_all), enabled = usable, divider = true) { state.editSelected { it.withEffect(index) { gradeNode(emptyMap()) } }; menu = false }
                    MenuRow(stringResource(if (steps.size > 1) R.string.grade_remove_all else R.string.grade_remove), enabled = steps.isNotEmpty(), divider = true) {
                        remove(steps)
                        menu = false
                    }
                }
            }
        }
    }
}

private fun EditorState.gradeHidden(index: Int, hidden: Boolean) = editSelected("grade-before") { it.withEffect(index) { n -> n.with("hidden", hidden.toString()) } }

@Composable
private fun ScopeStrip(state: EditorState, still: GradeStill?, desk: Desk?, run: (suspend () -> Unit) -> Unit) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf(GradeScope.Parade) }
    val picture by produceState<ImageBitmap?>(null, still, kind) {
        val now = still ?: return@produceState
        val (w, h) = if (kind == GradeScope.Vector) 132 to 132 else 234 to 120
        value = withContext(Dispatchers.Default) { Bitmap.createBitmap(now.scope(kind, w, h), w, h, Bitmap.Config.ARGB_8888).asImageBitmap() }
    }
    val latest by rememberUpdatedState(still)
    var busy by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    // measures the picture without the values about to be set, then sets them
    fun measured(clear: List<String>, mark: String, make: (GradeStill) -> Map<String, String>) {
        val d = desk ?: return
        run {
            if (busy) return@run
            busy = true
            try {
                val before = latest
                if (d.changed(clear)) {
                    state.resetGrade(d.index, clear, mark)
                    withTimeoutOrNull(2500) { snapshotFlow { latest }.first { it !== before } }
                }
                latest?.let { state.setGrade(d.index, withContext(Dispatchers.Default) { make(it) }, mark) }
                state.endGesture()
            } finally { busy = false }
        }
    }
    fun match(to: GradeStill) = measured(listOf("curves"), "grade-match-${System.nanoTime()}") { from ->
        mapOf("curves" to gradeCurvesText((desk?.curves.orEmpty() - listOf(GradeCurve.Main, GradeCurve.Red, GradeCurve.Green, GradeCurve.Blue).toSet()) + matchCurves(from, to)), "curved" to "true")
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) run {
            val image = pickPicture(context, uri.toString(), 0)
            val made = image?.let { withContext(Dispatchers.Default) { stillOf(it) } }
            if (made == null) Toast.makeText(context, context.getString(R.string.grade_photo_failed), Toast.LENGTH_SHORT).show()
            else { GradeDesk.reference = made; match(made) }
        }
    }
    Row(Modifier.fillMaxWidth().height(104.dp).padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp)) {
        val name = stringResource(when (kind) { GradeScope.Wave -> R.string.grade_scope_wave; GradeScope.Parade -> R.string.grade_scope_parade; GradeScope.Vector -> R.string.grade_scope_vector; GradeScope.Histogram -> R.string.grade_scope_histogram })
        Box(Modifier.weight(1f).fillMaxHeight().clip(StepShape).background(ScopeBack).clickable { kind = GradeScope.entries[(kind.ordinal + 1) % GradeScope.entries.size] }) {
            Canvas(Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 5.dp).semantics { contentDescription = name }) { drawScope(kind, picture) }
            Text(name, Modifier.padding(start = 7.dp, top = 4.dp), color = Am.OnDark.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            val (dark, bright) = still?.clipped ?: (0f to 0f)
            if (dark > 0.01f || bright > 0.01f) Text(
                listOfNotNull(if (bright > 0.01f) stringResource(R.string.grade_burnt, (bright * 100).roundToInt()) else null, if (dark > 0.01f) stringResource(R.string.grade_crushed, (dark * 100).roundToInt()) else null).joinToString("  "),
                Modifier.align(Alignment.TopEnd).padding(end = 7.dp, top = 4.dp), color = Am.Warning, fontSize = 10.sp, maxLines = 1,
            )
        }
        Column(Modifier.width(92.dp).fillMaxHeight(), Arrangement.spacedBy(4.dp)) {
            RampButton(stringResource(R.string.grade_auto), Modifier.fillMaxWidth().weight(1f), lead = true, enabled = desk != null && still != null && !busy) {
                measured(listOf("temp", "tint", "blacks", "whites", "gamma", "exposure"), "grade-auto-${System.nanoTime()}") { from ->
                    autoGrade(from).entries.associate { (id, v) -> id to if (id == "gamma") formatFloats(floatArrayOf(0f, 0f, v)) else formatFloats(floatArrayOf(v)) }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                RampButton(stringResource(R.string.grade_match), Modifier.fillMaxSize(), enabled = desk != null && !busy) { menu = true }
                Presence(menu) {
                    MenuPopup(AboveLeft, { menu = false }, TransformOrigin(1f, 1f)) {
                        MenuRow(stringResource(R.string.grade_match_apply), subText = stringResource(R.string.grade_match_apply_hint), enabled = GradeDesk.reference != null) { menu = false; GradeDesk.reference?.let(::match) }
                        MenuRow(stringResource(R.string.grade_match_keep), subText = stringResource(R.string.grade_match_keep_hint), enabled = still != null, divider = true) {
                            menu = false
                            GradeDesk.reference = still
                            Toast.makeText(context, context.getString(R.string.grade_match_kept), Toast.LENGTH_LONG).show()
                        }
                        MenuRow(stringResource(R.string.grade_match_photo), divider = true) { menu = false; photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    }
                }
            }
            var held by remember { mutableStateOf(false) }
            val compared by rememberUpdatedState(desk?.takeIf { held || it.node["hidden"] != "true" }?.index)
            Box(Modifier.fillMaxWidth().weight(1f).clip(StepShape).background(if (held) Am.Accent else Am.Button).pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    val at = compared ?: return@awaitEachGesture
                    held = true
                    state.gradeHidden(at, true)
                    try { waitForUpOrCancellation() } finally { state.gradeHidden(at, false); state.endGesture(); held = false }
                }
            }, Alignment.Center) { Text(stringResource(R.string.grade_before), color = if (held) Am.OnAccent else Am.OnDark, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}

private fun stillOf(image: ImageBitmap): GradeStill {
    val pixels = IntArray(image.width * image.height)
    image.readPixels(pixels)
    val step = (maxOf(image.width, image.height) / StillSide).coerceAtLeast(1)
    val w = image.width / step; val h = image.height / step
    val rgba = ByteArray(w * h * 4)
    for (y in 0 until h) for (x in 0 until w) {
        val c = pixels[y * step * image.width + x * step]
        val i = (y * w + x) * 4
        rgba[i] = (c shr 16).toByte(); rgba[i + 1] = (c shr 8).toByte(); rgba[i + 2] = c.toByte(); rgba[i + 3] = (c ushr 24).toByte()
    }
    return GradeStill(w, h, rgba)
}

private fun DrawScope.drawScope(kind: GradeScope, picture: ImageBitmap?) {
    val thin = 1.dp.toPx() * 0.7f
    if (kind == GradeScope.Vector) {
        val side = size.minDimension
        val mid = Offset(size.width / 2, size.height / 2)
        for (part in listOf(0.25f, 0.5f)) drawCircle(ScopeLine, side * part * 0.95f, mid, style = Stroke(thin))
        drawLine(ScopeLine, mid - Offset(side / 2, 0f), mid + Offset(side / 2, 0f), thin)
        drawLine(ScopeLine, mid - Offset(0f, side / 2), mid + Offset(0f, side / 2), thin)
        // where skin of every tone falls
        val skin = 123.0 * PI / 180
        drawLine(Color(0xB0FFB48A), mid, mid + Offset(cos(skin).toFloat(), -sin(skin).toFloat()) * (side * 0.475f), thin * 1.6f)
        picture?.let { drawImage(it, dstOffset = IntOffset((mid.x - side / 2).roundToInt(), (mid.y - side / 2).roundToInt()), dstSize = IntSize(side.roundToInt(), side.roundToInt()), filterQuality = FilterQuality.Medium) }
        return
    }
    if (kind != GradeScope.Histogram) for (i in 0..4) (size.height * i / 4f).let { y -> drawLine(ScopeLine, Offset(0f, y), Offset(size.width, y), thin) }
    else for (i in 0..4) (size.width * i / 4f).let { x -> drawLine(ScopeLine, Offset(x, 0f), Offset(x, size.height), thin) }
    picture?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium) }
}

private val Temps = listOf(Color(0xFF3F8CFF), Color(0xFF8A97A0), Color(0xFFFFA43A))
private val Tints = listOf(Color(0xFF46C95A), Color(0xFF8A97A0), Color(0xFFE052C8))
private val Grays = listOf(Color(0xFF0B0B0B), Color(0xFFF2F2F2))
private val Sats = listOf(Color(0xFF8A8A8A), Color(0xFF2FB6A8))
private val Rainbow = List(13) { Color.hsv(it * 30f % 360f, 0.85f, 0.95f) }

/** a name, a track to drag from anywhere, and the number: two taps on the name put it back */
@Composable
private fun DeskSlider(
    name: String, value: Float, rest: Float, from: Float, to: Float, active: Boolean, keyed: Boolean, tracks: List<Color>? = null,
    shown: (Float) -> String, onPick: () -> Unit, onReset: () -> Unit, onType: () -> Unit, onEnd: () -> Unit, onChange: (Float) -> Unit,
) {
    val now by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val end by rememberUpdatedState(onEnd)
    val picked by rememberUpdatedState(onPick)
    val back by rememberUpdatedState(onReset)
    val rail = LocalRail.current
    Row(Modifier.fillMaxWidth().height(if (rail) 42.dp else 36.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.width(96.dp).fillMaxHeight().pointerInput(Unit) { detectTapGestures(onDoubleTap = { back() }) { picked() } }, verticalAlignment = Alignment.CenterVertically) {
            if (keyed) Box(Modifier.padding(end = 5.dp).size(6.dp).background(Am.AccentLit, CircleShape))
            Text(name, color = if (active) Am.AccentLit else Am.OnDark, fontSize = 12.5.sp, lineHeight = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Canvas(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = name }.sliderSemantics(value.coerceIn(from, to), from..to) { change(it); end() }.pointerInput(from, to, rest) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { event, _ -> event.consume() } ?: return@awaitEachGesture
                var at = now
                picked()
                horizontalDrag(start.id) { event ->
                    at = (at + event.positionChange().x / size.width * (to - from)).coerceIn(from, to)
                    event.consume()
                    // it catches on the value that changes nothing
                    change(if (abs(at - rest) < (to - from) * 0.012f) rest else at)
                }
                end()
            }
        }) {
            val y = size.height / 2; val r = 6.5.dp.toPx(); val thick = if (tracks != null) 5.dp.toPx() else 3.dp.toPx()
            fun x(v: Float) = r + ((v - from) / (to - from)).coerceIn(0f, 1f) * (size.width - 2 * r)
            if (tracks != null) drawLine(Brush.horizontalGradient(tracks, r, size.width - r), Offset(r, y), Offset(size.width - r, y), thick, StrokeCap.Round)
            else {
                drawLine(Am.Well, Offset(r, y), Offset(size.width - r, y), thick, StrokeCap.Round)
                drawLine(Am.AccentLit, Offset(x(rest), y), Offset(x(value), y), thick, StrokeCap.Round)
            }
            drawLine(Am.OnDarkDim, Offset(x(rest), y - 7.dp.toPx()), Offset(x(rest), y + 7.dp.toPx()), 1.dp.toPx())
            drawCircle(Color(0x66000000), r + 1.dp.toPx(), Offset(x(value), y))
            drawCircle(if (active) Am.AccentLit else Color.White, r, Offset(x(value), y))
        }
        Box(Modifier.padding(start = 8.dp).size(48.dp, 26.dp).clip(RoundedCornerShape(8.dp)).background(Am.Field).clickable(onClick = onType), Alignment.Center) {
            Text(shown(value), color = Am.OnDark, fontSize = 12.sp, maxLines = 1)
        }
    }
}

private fun signed(v: Float): String = (v * 100).roundToInt().let { if (it > 0) "+$it" else "$it" }

@Composable
private fun GradeSlider(desk: Desk, id: String, label: Int, tracks: List<Color>? = null, by: Float = 100f, unit: String = "") {
    val param = desk.definition.params.first { it.id == id }
    val name = stringResource(label)
    val value = desk.number(id); val rest = desk.rest(id)
    val decimals = if (by == 1f && param.max <= 10f) 2 else 0
    DeskSlider(name, value, rest, param.min, param.max, desk.active == id, desk.moves(id), tracks,
        { v -> (v * by).let { n -> (if (param.min < 0 && rest == 0f && n > 0.004f) "+" else "") + formatFixed(n, decimals) + unit } },
        { desk.pick(id) }, { desk.reset(id) },
        { desk.pick(id); desk.state.askNumber(name, value * by, unit, param.min * by, param.max * by) { desk.set(id, it / by, false) } },
        desk.state::endGesture) { desk.set(id, it, true) }
}

@Composable
private fun BasicPage(desk: Desk) {
    GradeSlider(desk, "exposure", R.string.grade_exposure, by = 1f)
    GradeSlider(desk, "temp", R.string.grade_temp, Temps)
    GradeSlider(desk, "tint", R.string.grade_tint, Tints)
    GradeSlider(desk, "contrast", R.string.grade_contrast)
    if (desk.number("contrast") != 0f || desk.moves("contrast")) GradeSlider(desk, "pivot", R.string.grade_pivot, Grays)
    GradeSlider(desk, "highlights", R.string.grade_highlights)
    GradeSlider(desk, "shadows", R.string.grade_shadows)
    GradeSlider(desk, "whites", R.string.grade_whites)
    GradeSlider(desk, "blacks", R.string.grade_blacks)
    GradeSlider(desk, "saturation", R.string.grade_saturation, Sats)
    GradeSlider(desk, "vibrance", R.string.grade_vibrance, Sats)
    GradeSlider(desk, "fade", R.string.grade_fade)
    GradeSlider(desk, "rolloff", R.string.grade_rolloff)
    GradeSlider(desk, "amount", R.string.grade_amount, unit = "%")
}

@Composable
private fun WheelsPage(desk: Desk, wheels: List<Pair<String, Int>>, below: @Composable ColumnScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val across = if (maxWidth >= 480.dp) wheels.size.toFloat() else if (wheels.size > 3) 3.25f else 3f
    val each = (maxWidth - 16.dp) / across
    val disc = minOf(each - 18.dp, 128.dp)
    Column(Modifier.fillMaxSize().deskVerticalScroll().padding(top = 4.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) { for ((id, label) in wheels) key(id) { GradeWheel(desk, id, stringResource(label), each, disc) } }
        below()
    }
}

@Composable
private fun GradeWheel(desk: Desk, id: String, name: String, width: Dp, disc: Dp) {
    val value = desk.wheel(id)
    val latest by rememberUpdatedState(value)
    val deskNow by rememberUpdatedState(desk)
    val chosen = desk.active == id
    val changed = value[1] > 0.002f || abs(value[2]) > 0.002f
    val half = with(LocalDensity.current) { disc.toPx() } / 2f
    fun store(hue: Float, amount: Float, level: Float) = deskNow.set(id, wheelText(hue, amount, level), true)
    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.height(24.dp).pointerInput(id) { detectTapGestures(onDoubleTap = { deskNow.reset(id) }) { deskNow.pick(id) } }, Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
            if (desk.moves(id)) Box(Modifier.size(6.dp).background(Am.AccentLit, CircleShape))
            Text(name, color = if (chosen) Am.AccentLit else Am.OnDark, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (changed) Icon(ChromeIcons.Undo, stringResource(R.string.grade_reset), Modifier.size(15.dp).clickable { deskNow.reset(id) }, tint = Am.OnDarkDim)
        }
        Box(Modifier.size(disc)) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = name }) {
                val mid = Offset(size.width / 2, size.height / 2); val ring = 5.dp.toPx(); val radius = size.minDimension / 2
                drawCircle(Brush.sweepGradient(Rainbow, mid), radius - ring / 2, mid, style = Stroke(ring))
                drawCircle(Color(0xFF10242E), radius - ring, mid)
                drawCircle(Brush.sweepGradient(Rainbow.map { it.copy(alpha = 0.34f) }, mid), radius - ring, mid)
                drawCircle(Brush.radialGradient(listOf(Color(0xFF10242E), Color(0x0010242E)), mid, radius - ring), radius - ring, mid)
                drawLine(ScopeLine, mid - Offset(radius - ring, 0f), mid + Offset(radius - ring, 0f), 0.7.dp.toPx())
                drawLine(ScopeLine, mid - Offset(0f, radius - ring), mid + Offset(0f, radius - ring), 0.7.dp.toPx())
                val angle = value[0] * PI / 180
                val dot = mid + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * (value[1].coerceIn(0f, 1f) * (radius - ring))
                if (value[1] > 0.01f) drawLine(Color(0x99FFFFFF), mid, dot, 1.dp.toPx())
                drawCircle(Color.Black, 7.dp.toPx(), dot)
                drawCircle(if (chosen) Am.AccentLit else Color.White, 5.5.dp.toPx(), dot)
            }
            RelativeDiscDrag(Modifier.fillMaxSize(), half, { latest[0] to latest[1] }, desk.state::endGesture) { hue, amount -> store(hue, amount, latest[2]) }
        }
        // how bright that range of tones is
        Canvas(Modifier.padding(top = 4.dp).width(disc).height(28.dp).pointerInput(id) {
            detectTapGestures(onDoubleTap = { store(latest[0], latest[1], 0f); deskNow.state.endGesture() }) { deskNow.pick(id) }
        }.pointerInput(id) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = awaitHorizontalTouchSlopOrCancellation(down.id) { event, _ -> event.consume() } ?: return@awaitEachGesture
                var at = latest[2]
                horizontalDrag(start.id) { event ->
                    at = (at + event.positionChange().x / size.width * 1.4f).coerceIn(-1f, 1f)
                    event.consume()
                    store(latest[0], latest[1], if (abs(at) < 0.015f) 0f else at)
                }
                deskNow.state.endGesture()
            }
        }) {
            val y = size.height / 2
            // notches that move like the edge of a dial
            val gap = 7.dp.toPx(); val shift = value[2] * size.width / 1.4f
            var x = size.width / 2 + shift % gap - gap * (size.width / gap / 2).toInt()
            while (x < size.width) {
                val fade = 1f - abs(x / size.width * 2 - 1).coerceIn(0f, 1f)
                if (x >= 0) drawLine(Am.OnDarkDim.copy(alpha = 0.15f + 0.6f * fade), Offset(x, y - 5.dp.toPx()), Offset(x, y + 5.dp.toPx()), 1.2.dp.toPx())
                x += gap
            }
            drawLine(if (chosen) Am.AccentLit else Color.White, Offset(size.width / 2, y - 8.dp.toPx()), Offset(size.width / 2, y + 8.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
        }
        Text("${(value[1] * 100).roundToInt()}  ${signed(value[2])}", Modifier.clickable {
            desk.pick(id)
            desk.state.askNumber(name, value[2] * 100, "", -100f, 100f) { desk.set(id, wheelText(value[0], value[1], it / 100f), false) }
        }.padding(horizontal = 8.dp, vertical = 2.dp), color = Am.OnDarkDim, fontSize = 11.sp, maxLines = 1)
    }
}

private val GradeCurveNames = listOf(
    GradeCurve.Main to R.string.grade_curve_main, GradeCurve.Red to R.string.grade_curve_red, GradeCurve.Green to R.string.grade_curve_green, GradeCurve.Blue to R.string.grade_curve_blue,
    GradeCurve.HueHue to R.string.grade_curve_hh, GradeCurve.HueSat to R.string.grade_curve_hs, GradeCurve.HueLight to R.string.grade_curve_hl,
    GradeCurve.LightSat to R.string.grade_curve_ls, GradeCurve.SatSat to R.string.grade_curve_ss, GradeCurve.SatLight to R.string.grade_curve_sl,
)
private val CurveInk = mapOf(GradeCurve.Red to Color(0xFFFF6B6B), GradeCurve.Green to Color(0xFF5FE08A), GradeCurve.Blue to Color(0xFF6EA8FF))
private val SoftS = listOf(Pt(0f, 0f), Pt(0.25f, 0.19f), Pt(0.75f, 0.82f), Pt(1f, 1f))

@Composable
private fun CurvesPage(desk: Desk, still: GradeStill?) {
    var curve by remember { mutableStateOf(GradeCurve.Main) }
    var spot by remember(curve) { mutableIntStateOf(-1) }
    val all = desk.curves
    val points = all[curve] ?: curve.rest
    Column(Modifier.fillMaxSize()) {
        ChipRow { for ((one, label) in GradeCurveNames) RampChip(stringResource(label), true, curve == one) { curve = one } }
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 10.dp)) {
            CurveEditor(desk, curve, points, all, still, spot) { spot = it }
        }
        Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 10.dp, vertical = 5.dp), Arrangement.spacedBy(6.dp)) {
            RampButton(stringResource(R.string.grade_curve_remove), Modifier.weight(1f).fillMaxHeight(), enabled = spot in points.indices && (curve.flat || points.size > 2)) {
                desk.setCurve(curve, points.filterIndexed { i, _ -> i != spot }, false); spot = -1
            }
            if (!curve.flat) RampButton(stringResource(R.string.grade_curve_s), Modifier.weight(1f).fillMaxHeight()) { desk.setCurve(curve, SoftS, false); spot = -1 }
            RampButton(stringResource(R.string.grade_reset), Modifier.weight(1f).fillMaxHeight(), enabled = points != curve.rest) { desk.setCurve(curve, curve.rest, false); spot = -1 }
        }
    }
}

@Composable
private fun CurveEditor(desk: Desk, curve: GradeCurve, points: List<Pt>, all: Map<GradeCurve, List<Pt>>, still: GradeStill?, spot: Int, onSpot: (Int) -> Unit) {
    val latest by rememberUpdatedState(points)
    val deskNow by rememberUpdatedState(desk)
    val touch by rememberUpdatedState(onSpot)
    val inset = with(LocalDensity.current) { 9.dp.toPx() }
    Canvas(Modifier.fillMaxSize().clip(StepShape).background(ScopeBack).pointerInput(curve) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            val w = size.width - 2 * inset; val h = size.height - 2 * inset
            fun place(p: Pt) = Offset(inset + p.x * w, inset + (1 - p.y) * h)
            fun read(o: Offset) = Pt(((o.x - inset) / w).coerceIn(0f, 1f), (1 - (o.y - inset) / h).coerceIn(0f, 1f))
            var now = latest
            var at = now.indices.minByOrNull { (place(now[it]) - down.position).getDistance() }?.takeIf { (place(now[it]) - down.position).getDistance() < 26.dp.toPx() } ?: -1
            val fresh = at < 0
            if (fresh) {
                val p = read(down.position)
                // a new point starts on the curve, so that touching it changes nothing yet
                val made = Pt(p.x, if (curve.flat && now.isEmpty()) 0.5f else curveSteps(now, curve, 256)[(p.x * 255).roundToInt()])
                now = (now + made).sortedBy { it.x }
                at = now.indexOf(made)
            }
            touch(at)
            var hand = place(now[at])
            var away = false
            var moved = false
            val done = drag(down.id) { event ->
                val step = event.positionChange()
                event.consume()
                if (step != Offset.Zero) {
                    moved = true
                    hand += step
                    val p = read(hand)
                    val low = if (at > 0) now[at - 1].x + 0.012f else 0f; val high = if (at < now.lastIndex) now[at + 1].x - 0.012f else 1f
                    // pulled far out of the frame, the point goes away
                    away = (curve.flat || now.size > 2) && (hand.y < -34.dp.toPx() || hand.y > size.height + 34.dp.toPx())
                    val y = if (curve.flat && abs(p.y - 0.5f) < 0.018f) 0.5f else p.y
                    now = now.mapIndexed { i, q -> if (i == at) Pt(p.x.coerceIn(low, high.coerceAtLeast(low)), y) else q }
                    deskNow.setCurve(curve, if (away) now.filterIndexed { i, _ -> i != at } else now, true)
                }
            }
            if (away) touch(-1)
            if (fresh && !moved && done) deskNow.setCurve(curve, now, true)
            deskNow.state.endGesture()
        }
    }) {
        val w = size.width - 2 * inset; val h = size.height - 2 * inset
        fun place(x: Float, y: Float) = Offset(inset + x * w, inset + (1 - y) * h)
        val thin = 0.7.dp.toPx()
        if (!curve.flat) still?.let { s ->
            val level = s.levels[when (curve) { GradeCurve.Red -> 0; GradeCurve.Green -> 1; GradeCurve.Blue -> 2; else -> 3 }]
            val top = (2..253).maxOf { level[it] }.coerceAtLeast(1)
            val shape = Path().apply { moveTo(inset, inset + h); for (i in 0..255 step 3) place(i / 255f, (level[i].toFloat() / top).coerceAtMost(1f) * 0.9f).let { lineTo(it.x, it.y) }; lineTo(inset + w, inset + h); close() }
            drawPath(shape, (CurveInk[curve] ?: Am.OnDark).copy(alpha = 0.13f))
        } else {
            val track = when (curve) { GradeCurve.LightSat -> Grays; GradeCurve.SatSat, GradeCurve.SatLight -> listOf(Color(0xFF8A8A8A), Color(0xFF12C7B4)); else -> Rainbow }
            drawRect(Brush.horizontalGradient(track.map { it.copy(alpha = 0.3f) }, inset, inset + w), Offset(inset, inset), Size(w, h))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, ScopeBack.copy(alpha = 0.85f)), inset, inset + h), Offset(inset, inset), Size(w, h))
            drawRect(Brush.horizontalGradient(track, inset, inset + w), Offset(inset, inset + h - 4.dp.toPx()), Size(w, 4.dp.toPx()))
        }
        for (i in 0..4) { drawLine(ScopeLine, place(i / 4f, 0f), place(i / 4f, 1f), thin); drawLine(ScopeLine, place(0f, i / 4f), place(1f, i / 4f), thin) }
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
        if (curve.flat) drawLine(Am.OnDarkDim, place(0f, 0.5f), place(1f, 0.5f), 1.dp.toPx(), pathEffect = dash) else drawLine(Am.OnDarkDim, place(0f, 0f), place(1f, 1f), 1.dp.toPx(), pathEffect = dash)
        fun line(list: List<Pt>, of: GradeCurve, ink: Color, thick: Dp) {
            val steps = curveSteps(list, of)
            drawPath(Path().apply { steps.forEachIndexed { i, y -> place(i / (steps.size - 1f), y).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }, ink, style = Stroke(thick.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (!curve.flat) for ((other, ink) in CurveInk) if (other != curve) all[other]?.let { line(it, other, ink.copy(alpha = 0.45f), 1.2.dp) }
        line(points, curve, CurveInk[curve] ?: Color.White, 2.2.dp)
        points.forEachIndexed { i, p ->
            drawCircle(Color.Black, 7.dp.toPx(), place(p.x, p.y))
            drawCircle(if (i == spot) Am.AccentLit else CurveInk[curve] ?: Color.White, 5.5.dp.toPx(), place(p.x, p.y))
        }
    }
}

private val HueNames = listOf(R.string.grade_red, R.string.grade_orange, R.string.grade_yellow, R.string.grade_green, R.string.grade_cyan, R.string.grade_blue, R.string.grade_purple, R.string.grade_pink)

@Composable
private fun ColumnScope.ColorsPage(desk: Desk) {
    var hue by remember { mutableIntStateOf(1) }
    val curves = desk.curves
    Row(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        for (i in GradeHues.indices) {
            val changed = listOf(GradeCurve.HueHue, GradeCurve.HueSat, GradeCurve.HueLight).any { abs(hueValue(curves[it].orEmpty(), i) - 0.5f) > 0.004f }
            val name = stringResource(HueNames[i])
            Box(Modifier.size(38.dp).clip(CircleShape).clickable { hue = i }.semantics { contentDescription = name }, Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val ink = Color.hsv(GradeHues[i], 0.8f, 0.95f)
                    drawCircle(ink, if (i == hue) 12.dp.toPx() else 14.dp.toPx())
                    if (i == hue) drawCircle(Color.White, 16.5.dp.toPx(), style = Stroke(2.dp.toPx()))
                    if (changed) drawCircle(Color.Black.copy(alpha = 0.7f), 3.5.dp.toPx())
                }
            }
        }
    }
    Text(stringResource(HueNames[hue]), Modifier.padding(horizontal = 10.dp, vertical = 2.dp), color = Am.OnDark, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    val own = GradeHues[hue]
    fun ink(turn: Float, s: Float, v: Float) = Color.hsv(((own + turn) % 360f + 360f) % 360f, s, v)
    @Composable fun row(curve: GradeCurve, label: Int, tracks: List<Color>) {
        val name = stringResource(label)
        val value = (hueValue(curves[curve].orEmpty(), hue) - 0.5f) * 2f
        fun put(v: Float, gesture: Boolean) { desk.pick("curves"); desk.setCurve(curve, withHueValue(desk.curves[curve].orEmpty(), hue, (v / 2f + 0.5f).coerceIn(0f, 1f)), gesture) }
        DeskSlider(name, value, 0f, -1f, 1f, false, false, tracks, ::signed, {}, { put(0f, false) }, { desk.state.askNumber(name, value * 100, "", -100f, 100f) { put(it / 100f, false) } }, desk.state::endGesture) { put(it, true) }
    }
    key(hue) {
        row(GradeCurve.HueHue, R.string.grade_hue, listOf(ink(-90f, 0.8f, 0.9f), ink(0f, 0.8f, 0.9f), ink(90f, 0.8f, 0.9f)))
        row(GradeCurve.HueSat, R.string.grade_saturation, listOf(ink(0f, 0.05f, 0.55f), ink(0f, 0.9f, 0.9f)))
        row(GradeCurve.HueLight, R.string.grade_light, listOf(ink(0f, 0.9f, 0.15f), ink(0f, 0.8f, 0.8f), ink(0f, 0.25f, 1f)))
    }
    RampButton(stringResource(R.string.grade_reset), Modifier.padding(horizontal = 10.dp, vertical = 8.dp).fillMaxWidth().height(34.dp), enabled = listOf(GradeCurve.HueHue, GradeCurve.HueSat, GradeCurve.HueLight).any { !curves[it].isNullOrEmpty() }) {
        desk.state.setGrade(desk.index, mapOf("curves" to gradeCurvesText(curves - setOf(GradeCurve.HueHue, GradeCurve.HueSat, GradeCurve.HueLight))), null)
    }
}

@Composable
private fun ColumnScope.RangePage(desk: Desk, still: GradeStill?) {
    val on = desk.on("key")
    fun put(vararg values: Pair<String, Float>) = desk.state.setGrade(desk.index, mapOf("key" to "true") + values.associate { (id, v) -> id to formatFloats(floatArrayOf(v)) }, null)
    SwitchRow(stringResource(R.string.grade_range_on), on) { desk.set("key", it.toString(), false) }
    val showing = desk.on("showMask")
    // the picture to pick from is kept from before the mask was shown on it
    var plain by remember { mutableStateOf<GradeStill?>(null) }
    LaunchedEffect(still, showing) { if (!showing) plain = still }
    Row(Modifier.fillMaxWidth().height(112.dp).padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
        val shown = plain
        val picture = remember(shown) { shown?.let { app.absentmotion.platform.rawFrameImage(it.bytes, it.width, it.height) } }
        if (shown != null && picture != null) Box(Modifier.fillMaxHeight().aspectRatio((shown.width.toFloat() / shown.height).coerceIn(0.4f, 1.9f)).clip(StepShape).background(ScopeBack).pointerInput(shown) {
            detectTapGestures { at ->
                // the average of a few pixels around the finger
                val x = (at.x / size.width * shown.width).toInt(); val y = (at.y / size.height * shown.height).toInt()
                val near = (-2..2).flatMap { dy -> (-2..2).mapNotNull { dx -> shown.colour(x + dx, y + dy) } }.ifEmpty { return@detectTapGestures }
                fun mean(shift: Int) = near.sumOf { it shr shift and 255 } / near.size
                val (h, s, l) = gradeHsl((mean(16) shl 16) or (mean(8) shl 8) or mean(0))
                put("keyHue" to h, "keyWidth" to if (s < 0.12f) 360f else 44f, "keySoft" to 18f, "keySatLow" to (s - 0.35f).coerceAtLeast(0f), "keySatHigh" to (s + 0.4f).coerceAtMost(1f),
                    "keyLumLow" to (l - 0.35f).coerceAtLeast(0f), "keyLumHigh" to (l + 0.35f).coerceAtMost(1f))
            }
        }) { Image(picture, stringResource(R.string.grade_range_pick), Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(5.dp)) {
            Text(stringResource(R.string.grade_range_pick), color = Am.Caption, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 3)
            Spacer(Modifier.weight(1f))
            Row(Modifier.height(34.dp), Arrangement.spacedBy(6.dp)) {
                RampButton(stringResource(R.string.grade_skin), Modifier.weight(1f).fillMaxHeight()) { put("keyHue" to 21f, "keyWidth" to 38f, "keySoft" to 14f, "keySatLow" to 0.14f, "keySatHigh" to 0.72f, "keyLumLow" to 0.1f, "keyLumHigh" to 0.95f) }
                RampButton(stringResource(R.string.grade_sky), Modifier.weight(1f).fillMaxHeight()) { put("keyHue" to 208f, "keyWidth" to 62f, "keySoft" to 18f, "keySatLow" to 0.14f, "keySatHigh" to 1f, "keyLumLow" to 0.25f, "keyLumHigh" to 1f) }
                RampButton(stringResource(R.string.grade_plants), Modifier.weight(1f).fillMaxHeight()) { put("keyHue" to 100f, "keyWidth" to 84f, "keySoft" to 20f, "keySatLow" to 0.14f, "keySatHigh" to 1f, "keyLumLow" to 0f, "keyLumHigh" to 1f) }
            }
        }
    }
    if (!on) return
    SwitchRow(stringResource(R.string.grade_show_mask), showing) { desk.set("showMask", it.toString(), false) }
    GradeSlider(desk, "keyHue", R.string.grade_hue, Rainbow, by = 1f, unit = "º")
    GradeSlider(desk, "keyWidth", R.string.grade_range_width, by = 1f, unit = "º")
    GradeSlider(desk, "keySoft", R.string.grade_range_soft, by = 1f, unit = "º")
    GradeSlider(desk, "keySatLow", R.string.grade_range_sat_low, Sats)
    GradeSlider(desk, "keySatHigh", R.string.grade_range_sat_high, Sats)
    GradeSlider(desk, "keyLumLow", R.string.grade_range_lum_low, Grays)
    GradeSlider(desk, "keyLumHigh", R.string.grade_range_lum_high, Grays)
    GradeSlider(desk, "keyEdge", R.string.grade_range_edge)
    SwitchRow(stringResource(R.string.grade_invert), desk.on("keyInvert")) { desk.set("keyInvert", it.toString(), false) }
}

@Composable
private fun ColumnScope.MaskPage(desk: Desk) {
    val shape = desk.number("window").roundToInt()
    ChipRow { listOf(R.string.grade_mask_none, R.string.grade_mask_circle, R.string.grade_mask_rectangle, R.string.grade_mask_gradient).forEachIndexed { i, label -> RampChip(stringResource(label), true, shape == i) { desk.set("window", i.toFloat(), false); desk.pick("winCenter") } } }
    RigHint(if (shape == 0) R.string.grade_mask_hint else R.string.grade_mask_drag)
    if (shape == 0) return
    SwitchRow(stringResource(R.string.grade_show_mask), desk.on("showMask")) { desk.set("showMask", it.toString(), false) }
    if (shape < 3) GradeSlider(desk, "winWidth", R.string.grade_mask_width)
    GradeSlider(desk, "winHeight", if (shape < 3) R.string.grade_mask_height else R.string.grade_mask_length)
    DeskAngle(desk)
    GradeSlider(desk, "winSoft", R.string.grade_mask_soft)
    SwitchRow(stringResource(R.string.grade_invert), desk.on("winInvert")) { desk.set("winInvert", it.toString(), false) }
}

@Composable
private fun DeskAngle(desk: Desk) {
    val name = stringResource(R.string.grade_mask_angle)
    val value = desk.number("winAngle")
    DeskSlider(name, value, 0f, -180f, 180f, desk.active == "winAngle", desk.moves("winAngle"), null, { formatFixed(it, 0) + "º" }, { desk.pick("winAngle") }, { desk.reset("winAngle") },
        { desk.pick("winAngle"); desk.state.askNumber(name, value, "º", -3600f, 3600f) { desk.set("winAngle", it, false) } }, desk.state::endGesture) { desk.set("winAngle", it, true) }
}

private val LookNames = mapOf(
    "teal-orange" to R.string.grade_look_teal_orange, "blockbuster" to R.string.grade_look_blockbuster, "film-warm" to R.string.grade_look_film_warm, "film-cool" to R.string.grade_look_film_cool,
    "kodak" to R.string.grade_look_gold_film, "fuji" to R.string.grade_look_green_film, "golden-hour" to R.string.grade_look_golden_hour, "blue-hour" to R.string.grade_look_blue_hour,
    "night" to R.string.grade_look_night, "moody" to R.string.grade_look_moody, "clean" to R.string.grade_look_clean, "bright" to R.string.grade_look_bright, "bleach" to R.string.grade_look_bleach,
    "matte" to R.string.grade_look_matte, "vintage" to R.string.grade_look_vintage, "polaroid" to R.string.grade_look_instant, "cyberpunk" to R.string.grade_look_cyberpunk, "matrix" to R.string.grade_look_green_code,
    "desert" to R.string.grade_look_desert, "arctic" to R.string.grade_look_arctic, "anime" to R.string.grade_look_anime, "pastel" to R.string.grade_look_pastel, "black-white" to R.string.grade_look_black_white,
    "noir" to R.string.grade_look_noir, "sepia" to R.string.grade_look_sepia, "red-only" to R.string.grade_look_red_only, "sea" to R.string.grade_look_sea, "horror" to R.string.grade_look_horror,
)

private fun Desk.wear(values: Map<String, String>) = state.editSelected { current ->
    current.withEffect(index) { now -> gradeNode(values).let { fresh -> now.copy(children = now.children.filter { it["name"] in Placed } + fresh.children) } }
}

@Composable
private fun ColumnScope.LooksPage(desk: Desk, luts: List<EffectDefinition>, importLut: () -> Unit) {
    val context = LocalContext.current
    var own by remember { mutableStateOf(OwnLooks.read(context)) }
    GradeSlider(desk, "amount", R.string.grade_amount, unit = "%")
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        val across = (maxWidth / 84.dp).toInt().coerceIn(3, 10)
        Column {
            TileGrid(GradeLooks.size + 1, across) { i, place ->
                val look = GradeLooks.getOrNull(i - 1)
                LookTile(stringResource(look?.let { LookNames.getValue(it.slug) } ?: R.string.grade_look_none), "grade/${look?.slug ?: "none"}.webp", place) { desk.wear(look?.values.orEmpty()) }
            }
            GridTitle(R.string.grade_own_looks)
            if (own.isEmpty()) RigHint(R.string.grade_own_looks_hint)
            else TileGrid(own.size, across) { i, place -> TextTile(stringResource(R.string.grade_own_look, i + 1), place, { OwnLooks.remove(context, i); own = OwnLooks.read(context) }) { desk.wear(own[i]) } }
            GridTitle(R.string.grade_luts)
            TileGrid(luts.size + 1, across) { i, place ->
                val lut = luts.getOrNull(i - 1)
                TextTile(lut?.name ?: stringResource(R.string.grade_lut_import), place, null) { if (lut == null) importLut() else desk.state.addGradeStep(desk.index, lut.instance()) }
            }
            RigHint(R.string.grade_luts_hint)
        }
    }
}

@Composable
private fun GridTitle(label: Int) = Text(stringResource(label), Modifier.padding(start = 2.dp, top = 12.dp, bottom = 4.dp), color = Am.OnDark, fontSize = 13.sp, fontWeight = FontWeight.Bold)

@Composable
private fun TileGrid(count: Int, across: Int, tile: @Composable (Int, Modifier) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    for (row in (0 until count).chunked(across)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        for (i in row) tile(i, Modifier.weight(1f))
        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

private object LookPictures {
    private val kept = HashMap<String, ImageBitmap>()
    fun known(path: String): ImageBitmap? = synchronized(kept) { kept[path] }
    fun read(context: Context, path: String): ImageBitmap? = known(path) ?: runCatching { context.assets.open(path).use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull()?.also { synchronized(kept) { kept[path] = it } }
}

@Composable
private fun LookTile(name: String, path: String, modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val picture by produceState(LookPictures.known(path), path) { if (value == null) value = withContext(Dispatchers.IO) { LookPictures.read(context, path) } }
    Column(modifier.clip(StepShape).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(StepShape).background(Am.Button)) { picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
        Text(name, Modifier.padding(top = 3.dp, bottom = 2.dp), color = Am.OnDark, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TextTile(name: String, modifier: Modifier, onHold: (() -> Unit)?, onClick: () -> Unit) {
    Box(modifier.height(48.dp).clip(StepShape).background(Am.Button).combinedClickable(onLongClick = onHold, onClick = onClick).padding(5.dp), Alignment.Center) {
        Text(name, color = Am.OnDark, fontSize = 11.5.sp, lineHeight = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** grades the user kept, on this phone */
private object OwnLooks {
    private fun store(context: Context) = context.getSharedPreferences("grade", Context.MODE_PRIVATE)

    fun read(context: Context): List<Map<String, String>> = runCatching {
        val list = JSONArray(store(context).getString("looks", "[]"))
        List(list.length()) { i -> list.getJSONObject(i).let { o -> o.keys().asSequence().associateWith { o.getString(it) } } }
    }.getOrDefault(emptyList())

    private fun write(context: Context, looks: List<Map<String, String>>) =
        store(context).edit().putString("looks", JSONArray().also { list -> looks.forEach { look -> list.put(JSONObject().also { o -> look.forEach { (k, v) -> o.put(k, v) } }) } }.toString()).apply()

    fun add(context: Context, node: XmlNode, t: Float) = write(context, read(context) + node.children.mapNotNull { p -> p["name"]?.takeIf { it !in Placed }?.let { name -> p.valueAt(t)?.let { name to it } } }.toMap())

    fun remove(context: Context, index: Int) = write(context, read(context).filterIndexed { i, _ -> i != index })
}

private val Cameras = listOf("Rec.709", "S-Log3", "S-Log2", "C-Log", "C-Log3", "V-Log", "LogC3", "D-Log", "F-Log", "F-Log2", "N-Log", "Apple Log", "HLG")
private val CameraMakers = listOf("", "Sony", "Sony", "Canon", "Canon", "Panasonic", "ARRI", "DJI", "Fujifilm", "Fujifilm", "Nikon", "iPhone", "HDR")

@Composable
private fun ColumnScope.CameraPage(desk: Desk) {
    val chosen = desk.number("camera").roundToInt()
    RigHint(R.string.grade_camera_hint)
    for (row in Cameras.indices.chunked(3)) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp), Arrangement.spacedBy(6.dp)) {
        for (i in row) Column(Modifier.weight(1f).height(46.dp).clip(StepShape).background(if (i == chosen) Am.Accent else Am.Button).clickable { desk.set("camera", i.toFloat(), false) }, Arrangement.Center, Alignment.CenterHorizontally) {
            Text(if (i == 0) stringResource(R.string.grade_camera_none) else Cameras[i], color = if (i == chosen) Am.OnAccent else Am.OnDark, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            if (i > 0) Text(CameraMakers[i], color = if (i == chosen) Am.OnAccent.copy(alpha = 0.75f) else Am.OnDarkDim, fontSize = 10.5.sp, maxLines = 1)
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

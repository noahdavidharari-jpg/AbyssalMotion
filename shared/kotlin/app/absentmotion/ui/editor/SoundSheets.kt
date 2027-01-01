package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.absentmotion.R
import app.absentmotion.audio.soundUri
import app.absentmotion.editor.CollageBox
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.SoundLevels
import app.absentmotion.editor.collageLayers
import app.absentmotion.editor.collages
import app.absentmotion.editor.pauses
import app.absentmotion.editor.soundLevels
import app.absentmotion.editor.talks
import app.absentmotion.editor.withCollage
import app.absentmotion.editor.withDucking
import app.absentmotion.editor.withoutPauses
import app.absentmotion.model.Layer
import app.absentmotion.model.shownName
import app.absentmotion.platform.sheetDialogProperties
import app.absentmotion.ui.adaptive.deskLayout
import app.absentmotion.ui.editor.panels.RampChip
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.scrimClose
import app.absentmotion.ui.theme.windowFade
import java.util.Locale

@Composable
private fun ToolSheet(title: String, about: String, onClose: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val fade = app.absentmotion.ui.theme.rememberWindowFade(onClose)
    Dialog(fade::close, sheetDialogProperties()) {
        PhoneScreen(onDismiss = fade::close, sheet = true) {
            Box(Modifier.fillMaxSize().windowFade(fade).scrimClose(fade::close).systemBarsPadding(), if (deskLayout) Alignment.Center else Alignment.BottomCenter) {
                Column(Modifier.fillMaxWidth().clip(SheetShape).background(Am.Panel).clickable(interactionSource = null, indication = null) {}.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Am.FieldHi))
                    Text(title, color = Am.OnDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(about, Modifier.padding(top = 4.dp, bottom = 12.dp), color = Am.OnDarkDim, fontSize = 13.sp, lineHeight = 17.sp)
                    content(fade::close)
                }
            }
        }
    }
}

@Composable
private fun Caption(text: String) = Text(text, Modifier.padding(top = 12.dp, bottom = 6.dp), color = Am.OnDarkDim, fontSize = 12.sp, maxLines = 1)

@Composable
private fun Chips(content: @Composable () -> Unit) = Row(Modifier.fillMaxWidth().height(34.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) { content() }

/** the wave of the clip with what will go in another colour */
@Composable
private fun LevelsView(levels: SoundLevels?, marked: List<IntRange>, markGoes: Boolean) {
    Canvas(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(12.dp)).background(Am.TimelineBg)) {
        val db = levels?.db ?: return@Canvas
        if (db.isEmpty()) return@Canvas
        val column = 2.5.dp.toPx()
        val count = (size.width / column).toInt().coerceAtLeast(1)
        val step = SoundLevels.STEP_MS
        for (c in 0 until count) {
            val from = (c.toLong() * db.size / count).toInt()
            val to = ((c + 1).toLong() * db.size / count).toInt().coerceAtLeast(from + 1).coerceAtMost(db.size)
            var top = -100f
            for (i in from until to) top = maxOf(top, db[i])
            val ms = from * step
            val hit = marked.any { ms in it }
            val high = (((top + 60f) / 60f).coerceIn(0.03f, 1f)) * (size.height - 10.dp.toPx())
            drawRoundRect(if (hit == markGoes) Am.OnDarkDim.copy(alpha = 0.35f) else Am.Accent, Offset(c * column + column * 0.2f, (size.height - high) / 2), Size(column * 0.6f, high), androidx.compose.ui.geometry.CornerRadius(column * 0.3f))
        }
    }
}

private fun seconds(ms: Int) = String.format(Locale.getDefault(), "%.1f", ms / 1000f)

@Composable
internal fun SilenceSheet(state: EditorState, layer: Layer, onClose: () -> Unit) {
    val context = LocalContext.current
    var levels by remember(layer.id) { mutableStateOf<SoundLevels?>(null) }
    var failed by remember(layer.id) { mutableStateOf(false) }
    var done by remember(layer.id) { mutableFloatStateOf(0f) }
    var sense by remember { mutableIntStateOf(1) }
    var pause by remember { mutableIntStateOf(400) }
    var room by remember { mutableIntStateOf(100) }
    var punch by remember { mutableStateOf(false) }
    LaunchedEffect(layer.id) {
        levels = soundLevels(context, state.scene, layer) { done = it }
        failed = levels == null
    }
    val found = remember(levels, sense, pause, room) { levels?.pauses(listOf(0.1f, 0.4f, 0.75f)[sense], pause, room).orEmpty() }
    ToolSheet(stringResource(R.string.silence_title), stringResource(R.string.silence_about), onClose) { close ->
        LevelsView(levels, found, true)
        Text(
            when {
                failed -> stringResource(R.string.edit_beats_no_sound)
                levels == null -> stringResource(R.string.silence_listening, "${(done * 100).toInt()}%")
                found.isEmpty() -> stringResource(R.string.silence_none)
                else -> stringResource(R.string.silence_found, "${found.size}", seconds(found.sumOf { it.last - it.first + 1 }))
            },
            Modifier.padding(top = 8.dp), color = if (found.isEmpty()) Am.OnDarkDim else Am.AccentLit, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        )
        Caption(stringResource(R.string.silence_sense))
        Chips { for ((i, name) in listOf(R.string.silence_sense_low, R.string.silence_sense_mid, R.string.silence_sense_high).withIndex()) RampChip(stringResource(name), true, sense == i) { sense = i } }
        Caption(stringResource(R.string.silence_least))
        Chips { for (ms in listOf(250, 400, 600, 1000)) RampChip(seconds2(ms), true, pause == ms) { pause = ms } }
        Caption(stringResource(R.string.silence_room))
        Chips { for (ms in listOf(0, 50, 100, 200)) RampChip("$ms ms", true, room == ms) { room = ms } }
        if (layer.kind != "audio") {
            Caption(stringResource(R.string.silence_punch))
            Chips { RampChip(stringResource(R.string.audio_choice_off), true, !punch) { punch = false }; RampChip(stringResource(R.string.silence_punch_on), true, punch) { punch = true } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(10.dp)) {
            Action(stringResource(R.string.cancel), Modifier.weight(1f), onClick = close)
            Action(stringResource(R.string.silence_cut), Modifier.weight(1f), primary = true, enabled = found.isNotEmpty()) {
                state.edit { it.withoutPauses(layer.id, found, punch) }
                close()
            }
        }
    }
}

private fun seconds2(ms: Int) = String.format(Locale.getDefault(), if (ms % 100 == 0) "%.1f s" else "%.2f s", ms / 1000f)

@Composable
internal fun DuckSheet(state: EditorState, music: Layer, onClose: () -> Unit) {
    val context = LocalContext.current
    val voices = remember(music.id) { state.scene.layers.filter { it.id != music.id && !it.hidden && it.soundUri != null && it.startTime < music.endTime && it.endTime > music.startTime } }
    var chosen by remember(music.id) { mutableStateOf(voices.map { it.id }.toSet()) }
    var heard by remember(music.id) { mutableStateOf<Map<Long, SoundLevels>>(emptyMap()) }
    var ready by remember(music.id) { mutableStateOf(voices.isEmpty()) }
    var share by remember { mutableFloatStateOf(0.25f) }
    LaunchedEffect(music.id) {
        for (voice in voices) soundLevels(context, state.scene, voice)?.let { heard = heard + (voice.id to it) }
        ready = true
    }
    val talks = remember(heard, chosen) { voices.filter { it.id in chosen }.flatMap { heard[it.id]?.talks(it, 0.4f).orEmpty() } }
    ToolSheet(stringResource(R.string.duck_title), stringResource(R.string.duck_about), onClose) { close ->
        if (voices.isEmpty()) Text(stringResource(R.string.duck_no_voice), color = Am.Warning, fontSize = 13.sp, lineHeight = 17.sp)
        else {
            Caption(stringResource(R.string.duck_who))
            Chips { for (voice in voices) RampChip(voice.shownName(), true, voice.id in chosen) { chosen = if (voice.id in chosen) chosen - voice.id else chosen + voice.id } }
            Caption(stringResource(R.string.duck_how_much))
            Chips { for (v in listOf(0.5f, 0.35f, 0.25f, 0.12f, 0f)) RampChip("${(v * 100).toInt()}%", true, share == v) { share = v } }
            Text(
                if (!ready) stringResource(R.string.silence_listening, "${heard.size}/${voices.size}") else stringResource(R.string.duck_found, "${talks.size}"),
                Modifier.padding(top = 12.dp), color = if (ready && talks.isNotEmpty()) Am.AccentLit else Am.OnDarkDim, fontSize = 13.sp, fontWeight = FontWeight.Medium,
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(10.dp)) {
            Action(stringResource(R.string.cancel), Modifier.weight(1f), onClick = close)
            Action(stringResource(R.string.apply), Modifier.weight(1f), primary = true, enabled = ready && talks.isNotEmpty()) {
                state.edit { it.update(music.id) { layer -> layer.withDucking(talks, share) } }
                close()
            }
        }
    }
}

@Composable
internal fun CollageSheet(state: EditorState, ids: List<Long>, onClose: () -> Unit) {
    val before = remember { state.scene }
    val layers = remember { before.collageLayers(ids).map { it.id } }
    val options = remember { collages(layers.size) }
    var pick by remember { mutableIntStateOf(-1) }
    var gap by remember { mutableIntStateOf(0) }
    val wide = before.width.toFloat() / before.height.coerceAtLeast(1)
    fun show() { options.getOrNull(pick)?.let { boxes -> state.edit("collage") { it.withCollage(layers, boxes, gap * minOf(it.width, it.height) / 1080f) } } }
    ToolSheet(stringResource(R.string.collage_title), stringResource(R.string.collage_about), { state.endGesture(); onClose() }) { close ->
        if (options.isEmpty()) Text(stringResource(R.string.collage_few), color = Am.Warning, fontSize = 13.sp, lineHeight = 17.sp)
        else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                options.forEachIndexed { i, boxes -> CollageThumb(boxes, wide, i == pick) { pick = i; show() } }
            }
            Caption(stringResource(R.string.collage_gap))
            Chips { for (px in listOf(0, 8, 16, 28, 48)) RampChip("$px", true, gap == px) { gap = px; show() } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(10.dp)) {
            Action(stringResource(R.string.cancel), Modifier.weight(1f)) {
                if (pick >= 0) state.edit("collage") { scene -> layers.fold(scene) { s, id -> before.layer(id)?.let { old -> s.update(id) { old } } ?: s } }
                close()
            }
            Action(stringResource(R.string.ok), Modifier.weight(1f), primary = true, enabled = pick >= 0, onClick = close)
        }
    }
}

@Composable
private fun CollageThumb(boxes: List<CollageBox>, wide: Float, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.size(78.dp, 96.dp).clip(shape).background(if (on) Am.AccentDeep else Am.Button).border(if (on) 2.dp else 1.dp, if (on) Am.Accent else Am.Line, shape).clickable(onClick = onClick), Alignment.Center) {
        val w = if (wide < 0.8f) 76f * wide else 62f
        Canvas(Modifier.size(w.dp, (w / wide).coerceAtMost(80f).dp)) {
            val pad = 1.5.dp.toPx()
            boxes.forEachIndexed { i, box ->
                drawRoundRect(
                    if (i == 0) Am.AccentLit else if (i % 2 == 1) Am.Cool else Am.OnDarkDim, Offset(box.l * size.width + pad / 2, box.t * size.height + pad / 2),
                    Size((box.r - box.l) * size.width - pad, (box.b - box.t) * size.height - pad), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                )
            }
        }
    }
}

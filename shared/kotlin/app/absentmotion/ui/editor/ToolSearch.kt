package app.absentmotion.ui.editor

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.addAdjustmentBlock
import app.absentmotion.editor.addCamera
import app.absentmotion.editor.addEmptyGroup
import app.absentmotion.editor.addLight
import app.absentmotion.editor.addNull
import app.absentmotion.editor.addText
import app.absentmotion.effects.EffectDefinition
import app.absentmotion.editor.gradeEverything
import app.absentmotion.editor.split
import app.absentmotion.editor.startFreehand
import app.absentmotion.editor.startVectorDrawing
import app.absentmotion.editor.trimEnd
import app.absentmotion.editor.trimStart
import app.absentmotion.model.speedable
import app.absentmotion.ui.editor.panels.dimmed
import app.absentmotion.ui.adaptive.deskLayout
import app.absentmotion.platform.sheetDialogProperties
import app.absentmotion.ui.editor.effects.blockedCategory
import app.absentmotion.ui.editor.effects.usable
import app.absentmotion.ui.home.projectTools
import app.absentmotion.ui.home.toolInfo
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.TilePress
import app.absentmotion.ui.theme.pressScale
import app.absentmotion.ui.theme.scrimClose
import app.absentmotion.ui.theme.windowFade

/** something the search can find and do */
internal class FoundTool(val name: String, val icon: ImageVector, val words: String = "", val enabled: Boolean = true, val run: () -> Unit)

private val TileShape = RoundedCornerShape(14.dp)

@Composable
private fun addTools(state: EditorState): List<FoundTool> = listOf(
    FoundTool(stringResource(R.string.add_quick_text), ChromeIcons.TextTool) { state.addText() },
    FoundTool(stringResource(R.string.add_quick_freehand_brush), ChromeIcons.Freehand) { state.startFreehand() },
    FoundTool(stringResource(R.string.add_quick_pen_tool), ChromeIcons.VectorDrawing) { state.startVectorDrawing() },
    FoundTool(stringResource(R.string.add_quick_captions), ChromeIcons.Captions) { state.captionsOpen = true },
    FoundTool(stringResource(R.string.camera), PanelIcons.Camera, "3d", !state.inGroup) { state.addCamera() },
    FoundTool(stringResource(R.string.light_layer), PanelIcons.Brightness, "3d") { state.addLight() },
    FoundTool(stringResource(R.string.structure_null), ChromeIcons.NullObject) { state.addNull() },
    FoundTool(stringResource(R.string.structure_empty_group), SelectionIcons.Group) { state.addEmptyGroup() },
    FoundTool(stringResource(R.string.adjustment_block), PanelIcons.Effects) { state.addAdjustmentBlock() },
)

@Composable
private fun projectActions(state: EditorState): List<FoundTool> = listOf(
    FoundTool(stringResource(R.string.grade_title), PanelIcons.Grade, stringResource(R.string.grade_whole_video)) { state.gradeEverything() },
    FoundTool(stringResource(R.string.export_title), app.absentmotion.ui.export.ExportIcons.Share) { state.exportOpen = true },
) + projectTools(state.settings, false).map { id ->
    val tool = toolInfo(id)
    FoundTool(stringResource(tool.title), tool.icon, stringResource(tool.about)) { state.openTool(id, null) }
}

@Composable
private fun layerTools(state: EditorState, tiles: List<Tile>): List<FoundTool> {
    val layer = state.selectedLayer
    val sound = layer?.let { it.kind == "audio" || it.mediaFill?.video == true } == true
    return tiles.map { FoundTool(it.tool.text ?: stringResource(it.tool.label), it.tool.icon, if (it.tool.about != 0) stringResource(it.tool.about) else "", it.enabled, it.onClick) } + listOf(
        FoundTool(stringResource(R.string.a11y_speed), PanelIcons.Speed, enabled = layer?.speedable == true) { state.panel = app.absentmotion.editor.EditorPanel.Speed },
        FoundTool(stringResource(R.string.a11y_split), PanelIcons.Split) { state.split() },
        FoundTool(stringResource(R.string.a11y_trim_start), PanelIcons.TrimLeft) { state.trimStart() },
        FoundTool(stringResource(R.string.a11y_trim_end), PanelIcons.TrimRight) { state.trimEnd() },
        FoundTool(stringResource(R.string.volume_volume), AudioIcons.Speaker, enabled = sound) { state.volumeOpen = true },
    )
}

/** every tool of the layer, of the project and every effect, found by name */
@Composable
internal fun ToolSearchSheet(state: EditorState, tiles: List<Tile>, onEffect: (String) -> Unit, onClose: () -> Unit) {
    var next by remember { mutableStateOf<(() -> Unit)?>(null) }
    val fade = app.absentmotion.ui.theme.rememberWindowFade { onClose(); next?.invoke() }
    var query by remember { mutableStateOf("") }
    val settled = debounced(query, 120)
    val catalog by state.engine.effects.collectAsState()
    val layer = state.selectedLayer
    val blocked = blockedCategory(layer)
    val effects = remember(catalog, settled, blocked, layer?.kind) {
        if (settled.isBlank() || layer == null || layer.kind == "audio") emptyList() else catalog.search(settled).filter { it.shortcut == null && it.usable(blocked, layer.kind) }.distinctBy { it.id }.take(32)
    }
    val own = layerTools(state, tiles)
    val add = addTools(state)
    val project = projectActions(state)
    fun List<FoundTool>.found() = filter { matchesSearch(settled, it.name, it.words) }
    val sections = listOf(R.string.tool_search_layer to own.found(), R.string.tool_search_add to add.found(), R.string.tool_search_project to project.found())
    fun act(run: () -> Unit) { next = run; fade.close() }
    Dialog(fade::close, sheetDialogProperties()) {
        PhoneScreen(onDismiss = fade::close, sheet = true) {
            Box(Modifier.fillMaxSize().windowFade(fade).scrimClose(fade::close).systemBarsPadding().imePadding(), if (deskLayout) Alignment.Center else Alignment.BottomCenter) {
                Column(Modifier.fillMaxWidth().fillMaxHeight(0.86f).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Am.Panel).clickable(interactionSource = null, indication = null) {}.padding(top = 10.dp)) {
                    Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp).size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Am.FieldHi))
                    SearchField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(44.dp), hint = stringResource(R.string.tool_search_hint))
                    if (settled.isNotBlank() && effects.isEmpty() && sections.all { it.second.isEmpty() }) NoMatches(settled, R.string.tool_search_none, Modifier.fillMaxWidth().weight(1f))
                    else LazyVerticalGrid(GridCells.Adaptive(82.dp), Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        for ((title, tools) in sections) if (tools.isNotEmpty()) {
                            heading(title)
                            items(tools) { tool -> FoundTile(tool) { act(tool.run) } }
                        }
                        if (effects.isNotEmpty()) {
                            heading(R.string.tool_search_effects)
                            items(effects, key = { it.id }) { effect -> EffectCell(catalog, effect) { act { onEffect(effect.id) } } }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.heading(title: Int) = item(span = { GridItemSpan(maxLineSpan) }) {
    Text(stringResource(title), Modifier.padding(top = 8.dp, start = 4.dp), color = Am.OnDarkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun FoundTile(tool: FoundTool, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Column(
        Modifier.fillMaxWidth().height(70.dp).pressScale(press, TilePress).then(if (tool.enabled) Modifier else Modifier.dimmed()).clip(TileShape).background(Am.Button)
            .then(if (tool.enabled) Modifier.clickable(press, LocalIndication.current, onClick = onClick) else Modifier).padding(horizontal = 4.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Icon(tool.icon, null, Modifier.size(24.dp), tint = Am.AccentLit)
        Text(tool.name, Modifier.fillMaxWidth().padding(top = 4.dp).height(26.dp), color = Am.OnDark, fontSize = 10.5.sp, lineHeight = 12.5.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EffectCell(catalog: app.absentmotion.effects.EffectCatalog, effect: EffectDefinition, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxWidth().pressScale(press, TilePress).clip(TileShape).clickable(press, LocalIndication.current, onClick = onClick).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        app.absentmotion.ui.editor.effects.Thumbnail(catalog, effect.thumbnail, Modifier.size(70.dp).clip(RoundedCornerShape(12.dp)))
        Text(effect.name, Modifier.fillMaxWidth().padding(top = 4.dp).height(26.dp), color = Am.OnDark, fontSize = 10.5.sp, lineHeight = 12.5.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.skipBack
import app.absentmotion.editor.skipForward
import app.absentmotion.editor.skipToEnd
import app.absentmotion.editor.skipToStart
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.Presence
import app.absentmotion.ui.tutorial.tutorialTarget

@Composable
fun PlayBar(state: EditorState, modifier: Modifier = Modifier, transportOnly: Boolean = false) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(modifier.background(Am.TimelineBg)) {
        val cell = Modifier.weight(1f).fillMaxHeight()
        if (!transportOnly) {
            BarButton(ChromeIcons.Undo, stringResource(R.string.play_undo), cell.tutorialTarget("undo"), enabled = state.canUndo) { state.undo() }
            BarButton(ChromeIcons.Redo, stringResource(R.string.play_redo), cell.tutorialTarget("redo"), enabled = state.canRedo) { state.redo() }
        }
        BarButton(ChromeIcons.SkipBack, stringResource(R.string.play_skip_back), cell.tutorialTarget("skip_back"), onLongClick = { state.skipToStart() }) { state.skipBack() }
        PlaybackControl(state, cell.tutorialTarget("play"))
        BarButton(ChromeIcons.SkipForward, stringResource(R.string.play_skip_forward), cell.tutorialTarget("skip_forward"), onLongClick = { state.skipToEnd() }) { state.skipForward() }
        BarButton(ChromeIcons.CopyPaste, stringResource(R.string.play_copy_paste), cell) { menuOpen = true }
        if (!transportOnly) Box(cell) {
            BarButton(
                if (state.previewPanelOpen) ChromeIcons.PreviewModeOpen else ChromeIcons.PreviewMode, stringResource(R.string.play_preview_mode), Modifier.fillMaxSize(),
                iconSize = DpSize(24.dp, 36.dp),
            ) { state.previewPanelOpen = !state.previewPanelOpen }
            if (state.cameraMode && !state.previewPanelOpen) Icon(ChromeIcons.PreviewCamera, null, Modifier.align(Alignment.Center).size(20.dp, 37.dp), tint = Am.Accent)
        }
        Presence(menuOpen) { CopyPasteMenu(state) { menuOpen = false } }
    }
}

/** The phone's transport: play in the middle, view and clipboard on the left, undo and redo on the right. */
@Composable
internal fun TransportBar(state: EditorState, modifier: Modifier = Modifier) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier.background(Am.TimelineBg).padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val group = Modifier.fillMaxHeight().clip(TransportShape).background(Am.Button)
        val cell = Modifier.weight(1f).fillMaxHeight()
        Row(group.weight(2f)) {
            Box(cell) {
                BarButton(
                    if (state.previewPanelOpen) ChromeIcons.PreviewModeOpen else ChromeIcons.PreviewMode, stringResource(R.string.play_preview_mode), Modifier.fillMaxSize(),
                    iconSize = DpSize(23.dp, 34.dp),
                ) { state.previewPanelOpen = !state.previewPanelOpen }
                if (state.cameraMode && !state.previewPanelOpen) Icon(ChromeIcons.PreviewCamera, null, Modifier.align(Alignment.Center).size(19.dp, 35.dp), tint = Am.Accent)
            }
            BarButton(ChromeIcons.CopyPaste, stringResource(R.string.play_copy_paste), cell) { menuOpen = true }
        }
        Row(group.weight(3.3f)) {
            BarButton(ChromeIcons.SkipBack, stringResource(R.string.play_skip_back), cell.tutorialTarget("skip_back"), onLongClick = { state.skipToStart() }) { state.skipBack() }
            PlaybackControl(state, Modifier.weight(1.3f).fillMaxHeight().background(Brush.horizontalGradient(listOf(Am.AccentDeep, Am.Accent, Am.AccentDeep)), TransportShape).tutorialTarget("play"), ink = Am.OnAccent)
            BarButton(ChromeIcons.SkipForward, stringResource(R.string.play_skip_forward), cell.tutorialTarget("skip_forward"), onLongClick = { state.skipToEnd() }) { state.skipForward() }
        }
        Row(group.weight(2f)) {
            BarButton(ChromeIcons.Undo, stringResource(R.string.play_undo), cell.tutorialTarget("undo"), enabled = state.canUndo) { state.undo() }
            BarButton(ChromeIcons.Redo, stringResource(R.string.play_redo), cell.tutorialTarget("redo"), enabled = state.canRedo) { state.redo() }
        }
        Presence(menuOpen) { CopyPasteMenu(state) { menuOpen = false } }
    }
}

private val TransportShape = RoundedCornerShape(18.dp)

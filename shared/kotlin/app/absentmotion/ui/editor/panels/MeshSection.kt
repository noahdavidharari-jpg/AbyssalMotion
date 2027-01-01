package app.absentmotion.ui.editor.panels

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.LayerPoints
import app.absentmotion.effects.EffectParam
import app.absentmotion.model.Layer
import app.absentmotion.model.MAX_MESH_CELLS
import app.absentmotion.model.MeshShape
import app.absentmotion.model.Pt
import app.absentmotion.model.XmlNode
import app.absentmotion.model.formatFloats
import app.absentmotion.model.meshNet
import app.absentmotion.model.shaped
import app.absentmotion.model.withEffectProperty
import app.absentmotion.model.withMeshBox
import app.absentmotion.model.withMeshGrid
import app.absentmotion.model.withMeshMoves
import app.absentmotion.ui.theme.Am

internal suspend fun EditorState.placeMesh(layer: Layer, index: Int) {
    val matrix = engine.layerMatrix(layer.id, sampleMs) ?: return
    val box = pivotFrame(matrix, engine.layerQuad(layer.id, sampleMs)).box ?: return
    editBones(index) { l, e -> if (e.meshNet(l.t) == null) e.withMeshBox(box[0], box[1], box[2], box[3]) else e }
}

private fun EditorState.moveNode(index: Int, name: String, move: Pt, key: Any?) =
    editBones(index, key) { l, e -> e.withEffectProperty(name, "vec2", formatFloats(floatArrayOf(move.x, move.y)), l.t, l.snap) }

internal fun meshPoints(state: EditorState, layer: Layer, index: Int, instance: XmlNode, chosen: String?, onNode: (String?) -> Unit): LayerPoints? {
    val net = instance.meshNet(layer.t) ?: return null
    val across = net.columns + 1
    val lines = net.moves.indices.flatMap { i -> listOfNotNull(if (i % across < net.columns) i to i + 1 else null, if (i / across < net.rows) i to i + across else null) }
    return LayerPoints(net.places, net.moves.indices.firstOrNull { net.name(it) == chosen } ?: -1, lines = lines, pick = { onNode(net.name(it)) }) { i, to ->
        if (i in net.moves.indices) state.moveNode(index, net.name(i), to - net.rest(i), "mesh-$index-$i")
    }
}

@Composable
internal fun ChipRow(content: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(40.dp).padding(horizontal = 8.dp, vertical = 3.dp), Arrangement.spacedBy(6.dp)) { content() }

@Composable
internal fun RigTitle(label: Int) = Text(stringResource(label), Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp), color = Am.Caption, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)

@Composable
internal fun RigHint(label: Int) = Text(stringResource(label), Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = Am.Caption, fontSize = 12.sp, lineHeight = 15.sp)

private val MeshShapes = listOf(MeshShape.Flat to R.string.mesh_flat, MeshShape.Arch to R.string.mesh_arch, MeshShape.Wave to R.string.mesh_wave, MeshShape.Flag to R.string.mesh_flag, MeshShape.Bulge to R.string.mesh_bulge,
    MeshShape.Pinch to R.string.mesh_pinch, MeshShape.Twist to R.string.mesh_twist, MeshShape.Fish to R.string.mesh_fish, MeshShape.Squeeze to R.string.mesh_squeeze, MeshShape.Trapezoid to R.string.mesh_trapezoid)

@Composable
internal fun MeshSection(state: EditorState, layer: Layer, index: Int, instance: XmlNode, chosen: String?, onNode: (String?) -> Unit) {
    val net = instance.meshNet(layer.t)
    LaunchedEffect(net == null, layer.id, index) { if (net == null) state.placeMesh(layer, index) }
    RigHint(R.string.mesh_hint)
    if (net == null) return
    RigTitle(R.string.mesh_points)
    ChipRow { for (n in listOf(1, 2, 3, 4, 5, 6, MAX_MESH_CELLS)) RampChip("${n + 1} x ${n + 1}", true, net.columns == n && net.rows == n) { onNode(null); state.editBones(index) { l, e -> e.withMeshGrid(n, n, l.t) } } }
    RigTitle(R.string.mesh_shapes)
    ChipRow { for ((shape, label) in MeshShapes) RampChip(stringResource(label), true) { state.editBones(index) { l, e -> e.meshNet(l.t)?.let { e.withMeshMoves(it.shaped(shape), l.t, l.snap) } ?: e } } }
    val at = net.moves.indices.firstOrNull { net.name(it) == chosen } ?: return
    val move = net.moves[at]
    for (axis in 0..1) {
        val param = EffectParam("mesh-$axis", stringResource(if (axis == 0) R.string.mesh_move_x else R.string.mesh_move_y), "float", "0", -5000f, 5000f, 0.5f)
        EffectNumbers(state, param, "${if (axis == 0) move.x else move.y}", true, false, {}) { text, gesture ->
            val v = text.toFloatOrNull() ?: 0f
            state.moveNode(index, net.name(at), if (axis == 0) Pt(v, move.y) else Pt(move.x, v), if (gesture) "mesh-$index-$at-$axis" else null)
        }
    }
    ChipRow { RampChip(stringResource(R.string.mesh_reset_point), true) { state.moveNode(index, net.name(at), Pt(0f, 0f), null) } }
}

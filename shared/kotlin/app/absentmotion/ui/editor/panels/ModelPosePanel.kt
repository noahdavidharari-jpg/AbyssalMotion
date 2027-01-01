package app.absentmotion.ui.editor.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.KeyTarget
import app.absentmotion.editor.LayerPoints
import app.absentmotion.editor.liveBoneDynamicsSettings
import app.absentmotion.effects.EffectParam
import app.absentmotion.media.ModelBone
import app.absentmotion.media.boneProperty
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.Pt
import app.absentmotion.model.RigFamily
import app.absentmotion.model.RigMotion
import app.absentmotion.model.RigPose
import app.absentmotion.model.finiteFloat
import app.absentmotion.model.formatFloats
import app.absentmotion.model.material
import app.absentmotion.model.posed
import app.absentmotion.model.rigFamily
import app.absentmotion.model.rigJoint
import app.absentmotion.model.withMaterialMap
import app.absentmotion.model.withMirroredRig
import app.absentmotion.model.withRigMotion
import app.absentmotion.model.withRigPose
import app.absentmotion.model.withoutPose
import app.absentmotion.ui.adaptive.deskLayout
import app.absentmotion.ui.editor.PanelIcons
import app.absentmotion.ui.editor.deskVerticalScroll
import app.absentmotion.ui.home.AccentPill
import app.absentmotion.ui.theme.Am

private val RigKinds = listOf("human" to R.string.kit_person, "animal" to R.string.kit_animal, "chain:6" to R.string.kit_chain)

private val RigMotions = listOf(RigMotion.Walk to R.string.rigmove_walk, RigMotion.Jog to R.string.rigmove_run, RigMotion.Hello to R.string.rigmove_hello, RigMotion.Dance to R.string.rigmove_dance, RigMotion.Breathe to R.string.rigmove_breathe,
    RigMotion.Trot to R.string.rigmove_walk, RigMotion.Wag to R.string.rigmove_wag, RigMotion.Nod to R.string.rigmove_nod, RigMotion.Wriggle to R.string.rigmove_ripple, RigMotion.Sway to R.string.rigmove_sway, RigMotion.Whip to R.string.rigmove_whip)

private val RigPoses = listOf(RigPose.Relaxed to R.string.pose_relaxed, RigPose.Wave to R.string.rigmove_hello, RigPose.Cheer to R.string.pose_cheer, RigPose.Hero to R.string.pose_hero, RigPose.Sit to R.string.pose_sit, RigPose.Run to R.string.rigmove_run,
    RigPose.Think to R.string.pose_think, RigPose.Zombie to R.string.pose_zombie, RigPose.Beg to R.string.pose_beg, RigPose.LookUp to R.string.pose_look_up, RigPose.LieDown to R.string.pose_lie_down, RigPose.Curl to R.string.pose_curl,
    RigPose.Arch to R.string.mesh_arch, RigPose.Zigzag to R.string.pose_zigzag)

private val BoneParts = mapOf("hips" to R.string.bone_hips, "spine" to R.string.bone_spine, "chest" to R.string.bone_chest, "neck" to R.string.bone_neck, "head" to R.string.bone_head, "arm" to R.string.bone_arm, "elbow" to R.string.bone_elbow, "hand" to R.string.bone_hand,
    "leg" to R.string.bone_leg, "knee" to R.string.bone_knee, "foot" to R.string.bone_foot, "tail1" to R.string.bone_tail, "tail2" to R.string.bone_tail_tip, "front" to R.string.bone_front_leg, "lowfront" to R.string.bone_front_paw, "back" to R.string.bone_back_leg, "lowback" to R.string.bone_back_paw)

@Composable
internal fun boneLabel(bone: ModelBone, index: Int): String {
    if (!bone.name.startsWith("@")) return bone.name.ifEmpty { stringResource(R.string.model_bone_number, "${index + 1}") }
    val role = bone.name.drop(1).substringBefore('|')
    val whole = BoneParts[role]
    if (whole != null) return stringResource(whole)
    val part = BoneParts[role.dropLast(1)] ?: return stringResource(R.string.model_bone_number, "${index + 1}")
    return stringResource(if (role.endsWith("L")) R.string.bone_left else R.string.bone_right, stringResource(part))
}

private val TurnLabels = listOf(R.string.model_turn_x, R.string.model_turn_y, R.string.model_turn_z)

internal val chosenBone = HashMap<Long, Int>()
internal val chosenAxis = HashMap<Long, Int>()

private const val WAYS = 18

internal fun pulledTurns(xy: FloatArray, bones: List<ModelBone>, joint: Int, to: Pt, reach: Int): Map<Pair<Int, Int>, Float> {
    if (xy.size < bones.size * (2 + WAYS)) return emptyMap()
    val at = Pt(xy[joint * 2], xy[joint * 2 + 1])
    val base = bones.size * 2 + joint * WAYS
    val cells = ArrayList<Pair<Int, Int>>()
    var up = bones[joint].parent
    for (far in 0 until reach.coerceIn(1, 3)) { if (up < 0) break; for (axis in 0..2) cells += up to far * 3 + axis; up = bones[up].parent }
    val x = cells.map { xy[base + it.second * 2] }; val y = cells.map { xy[base + it.second * 2 + 1] }
    val dx = to.x - at.x; val dy = to.y - at.y
    if (cells.isEmpty() || (x + y).any { !it.isFinite() } || !dx.isFinite() || !dy.isFinite()) return emptyMap()
    val a = x.sumOf { it.toDouble() * it }; val b = x.indices.sumOf { x[it].toDouble() * y[it] }; val d = y.sumOf { it.toDouble() * it }
    val soft = (a + d) * 0.02 + 1e-6
    val det = (a + soft) * (d + soft) - b * b
    if (det <= 1e-9) return emptyMap()
    val p = ((d + soft) * dx - b * dy) / det; val q = ((a + soft) * dy - b * dx) / det
    return cells.indices.associate { i -> (cells[i].first to cells[i].second % 3) to (x[i] * p + y[i] * q).toFloat().coerceIn(-30f, 30f) }
}

internal fun jointPoints(xy: FloatArray?, bones: List<ModelBone>, chosen: Int, move: (Int, Pt) -> Unit = { _, _ -> }, pick: (Int) -> Unit): LayerPoints? {
    if (xy == null || bones.isEmpty() || xy.size < bones.size * 2) return null
    return LayerPoints(List(bones.size) { Pt(xy[it * 2], xy[it * 2 + 1]) }, chosen, lines = bones.mapIndexedNotNull { i, b -> if (b.parent >= 0) b.parent to i else null },
        pick = pick, scene = true, move = move)
}

@Composable
internal fun PosePanel(state: EditorState, layer: Layer, modifier: Modifier = Modifier) {
    val bones = rememberModelFacts(layer)?.bones.orEmpty()
    var chosen by remember(layer.id) { mutableIntStateOf(chosenBone[layer.id] ?: 0) }
    var axis by remember(layer.id) { mutableIntStateOf(chosenAxis[layer.id] ?: 2) }
    SideEffect {
        if (chosenBone.size > 256) chosenBone.clear()
        if (chosenAxis.size > 256) chosenAxis.clear()
        chosenBone[layer.id] = chosen
        chosenAxis[layer.id] = axis
    }
    val bone = bones.getOrNull(chosen)
    val keyRef = bone?.let { PropRef.shape(boneProperty(it.node, axis)) }
    var dynamics by remember(layer.id) { mutableStateOf(false) }
    SideEffect { state.keyTarget = bone?.let { KeyTarget(PropRef.shape(boneProperty(it.node, axis)), "0") } }
    val revision by state.engine.mediaRevision.collectAsState()
    var joints by remember { mutableStateOf<FloatArray?>(null) }
    var seen by remember { mutableStateOf(layer) }
    var reach by remember { mutableIntStateOf(2) }
    LaunchedEffect(layer.id, layer.node, revision) {
        snapshotFlow { state.timeMs.takeUnless { state.playing } to state.spaceView }.collectLatest { (timeMs, space) -> timeMs?.let { state.engine.modelJoints(layer.id, it, space) }.let { joints = it; seen = layer } }
    }
    val points = jointPoints(joints, bones, chosen, move = { i, to ->
        val now = joints
        if (now != null && i in bones.indices) pulledTurns(now, bones, i, to, reach).let { turns ->
            val from = seen
            if (turns.isNotEmpty()) state.editSelected("model-pull-$i") { l -> turns.entries.fold(l) { next, (cell, change) ->
                val id = boneProperty(bones[cell.first].node, cell.second)
                next.withProp(id, "float", formatFloats(floatArrayOf((from.propText(id)?.finiteFloat() ?: 0f) + change)))
            } }
        }
    }) { chosen = it }
    val roles = remember(bones) { bones.mapNotNull { rigJoint(it.node, it.name) } }
    val family = remember(roles) { rigFamily(roles) }
    SideEffect { state.layerPoints = points }
    DisposableEffect(Unit) { onDispose { state.layerPoints = null } }
    Column(modifier.deskVerticalScroll().padding(horizontal = if (deskLayout) 8.dp else 6.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val rig = layer.material(0)?.get("rig")
        if (bones.isEmpty() || rig != null) {
            if (bones.isEmpty()) RigHint(R.string.rig3d_hint)
            RigTitle(R.string.rig3d_choose)
            ChipRow {
                for ((kind, label) in RigKinds) RampChip(stringResource(label), true, rig == kind) { chosen = 0; state.editSelected { it.withoutPose().withMaterialMap(0, "rig", kind) } }
                if (rig != null) RampChip(stringResource(R.string.rig3d_remove), true) { chosen = 0; state.editSelected { it.withoutPose().withMaterialMap(0, "rig", null) } }
            }
            if (rig?.startsWith("chain") == true) ChipRow { for (n in listOf(2, 3, 4, 6, 8, 12, 16)) RampChip("$n", true, rig == "chain:$n") { chosen = 0; state.editSelected { it.withoutPose().withMaterialMap(0, "rig", "chain:$n") } } }
        }
        if (bones.isNotEmpty()) {
            if (family != RigFamily.Other) {
                RigTitle(R.string.bones_motions)
                ChipRow { for ((motion, label) in RigMotions) if (motion.family == family) RampChip(stringResource(label), true) { state.editSelected { it.withRigMotion(roles, motion) } } }
                RigTitle(R.string.rig3d_poses)
                ChipRow {
                    for ((pose, label) in RigPoses) if (pose.family == family) RampChip(stringResource(label), true) { state.editSelected { it.withRigPose(roles, pose) } }
                    if (family == RigFamily.Human) RampChip(stringResource(R.string.rig3d_mirror), true) { state.editSelected { it.withMirroredRig(roles) } }
                }
            }
            RigTitle(R.string.rig3d_drag)
            ChipRow { for ((n, label) in listOf(1 to R.string.bones_drag_one, 2 to R.string.bones_drag_two, 3 to R.string.rig3d_drag_three)) RampChip(stringResource(label), true, reach == n) { reach = n } }
        }
        if (deskLayout) {
            Text(stringResource(R.string.model_bones), color = Am.Caption, fontSize = 12.sp)
            val depth = remember(bones) { IntArray(bones.size).also { d -> bones.forEachIndexed { i, b -> if (b.parent in 0 until i) d[i] = d[b.parent] + 1 } } }
            bones.forEachIndexed { i, b ->
                val on = i == chosen
                Row(Modifier.fillMaxWidth().height(30.dp).clip(PanelShape).background(if (on) PanelDark else Am.Panel).clickable { chosen = i }
                    .padding(start = (8 + 16 * depth[i].coerceAtMost(12)).dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PanelIcon(PanelIcons.Bone, if (on) Am.Accent else Am.Caption, size = 14.dp)
                    Text(boneLabel(b, i), Modifier.padding(start = 7.dp), color = if (on) Am.Accent else Am.OnDark,
                        fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            bones.forEachIndexed { i, b ->
                val on = i == chosen
                Box(Modifier.height(28.dp).clip(CircleShape).background(if (on) Am.Field else Am.Button).then(if (on) Modifier.border(1.dp, Am.Accent, CircleShape) else Modifier)
                    .clickable { chosen = i }.padding(horizontal = 10.dp), Alignment.Center) {
                    Text(boneLabel(b, i), color = if (on) Am.Accent else Am.OnDark, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
        if (bone != null) for (a in 0..2) {
            val id = boneProperty(bone.node, a)
            val param = EffectParam(id, stringResource(TurnLabels[a]), "angle", "0", -3600f, 3600f, 1f)
            EffectNumbers(state, param, layer.propText(id) ?: "0", true, axis == a, { axis = a }) { text, gesture ->
                axis = a
                state.editSelected(if (gesture) "model-$id" else null) { it.withProp(id, "float", text) }
            }
        }
        if (keyRef != null) AccentPill(stringResource(R.string.bone_dynamics), Modifier.fillMaxWidth().height(36.dp).padding(top = 4.dp),
            primary = layer.liveBoneDynamicsSettings() != null) { dynamics = true }
        AccentPill(stringResource(R.string.model_reset_pose), Modifier.fillMaxWidth().height(40.dp).padding(top = 4.dp), enabled = layer.posed, primary = false) {
            state.editSelected { it.withoutPose() }
        }
    }
    if (dynamics && keyRef != null) {
        val label = boneLabel(bone, chosen)
        BoneDynamicsSheet(state, layer, keyRef, bone.node, label) { dynamics = false }
    }
}

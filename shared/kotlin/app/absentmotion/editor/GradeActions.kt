package app.absentmotion.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.absentmotion.R
import app.absentmotion.effects.EffectDefinition
import app.absentmotion.globalState
import app.absentmotion.model.GRADE_ID
import app.absentmotion.model.GradeStill
import app.absentmotion.model.Layer
import app.absentmotion.model.XmlNode
import app.absentmotion.model.addEffect
import app.absentmotion.model.effectProperty
import app.absentmotion.model.effects
import app.absentmotion.model.gradeNode
import app.absentmotion.model.gradeType
import app.absentmotion.model.moveEffect
import app.absentmotion.model.takesEffects
import app.absentmotion.model.withEffect
import app.absentmotion.model.withEffectProperty

/** what is carried from one clip to another while grading */
object GradeDesk {
    var copied by globalState { mutableStateOf<XmlNode?>(null) }
    var reference by globalState { mutableStateOf<GradeStill?>(null) }
    var scopes by globalState { mutableStateOf(true) }
}

val Layer.takesGrade: Boolean get() = takesEffects && kind != "camera" && kind != "nullobj"

/** one step of a grade: the grading desk itself, or a LUT */
internal fun isGradeStep(effect: XmlNode, definition: EffectDefinition?): Boolean = effect["id"] == GRADE_ID || definition?.fromLut == true

/** opens the grading desk on the chosen layer, with its last grade or a new one */
fun EditorState.openGrade() {
    val layer = selected ?: return
    if (!layer.takesGrade) return
    val known = layer.effects.indexOfLast { it["id"] == GRADE_ID }
    val at = if (known >= 0) known else {
        editSelected { it.addEffect(gradeNode(emptyMap())) }
        (selected?.effects?.size ?: 0) - 1
    }
    playing = false
    volumeOpen = false
    effectIndex = at
    panel = EditorPanel.Grade
}

/** a layer over the whole video whose grade changes everything beneath it */
fun EditorState.gradeEverything() {
    if (scene.totalTime <= 0) return hint(R.string.grade_needs_video)
    addAdjustmentBlock(0, scene.totalTime)
    openGrade()
}

fun EditorState.addGradeStep(after: Int, effect: XmlNode = gradeNode(emptyMap())) {
    val count = selected?.effects?.size ?: return
    val to = (after + 1).coerceIn(0, count)
    editSelected { it.addEffect(effect).moveEffect(count, to) }
    effectIndex = to
}

internal fun EditorState.setGrade(index: Int, values: Map<String, String>, gesture: Any?) = editSelected(gesture) { current ->
    current.withEffect(index) { node -> values.entries.fold(node) { next, (id, value) -> next.withEffectProperty(id, gradeType(id), value, current.t, current.snap) } }
}

internal fun EditorState.resetGrade(index: Int, ids: Collection<String>, gesture: Any? = null) = editSelected(gesture) { current ->
    current.withEffect(index) { node -> node.copy(children = node.children.filterNot { it.name == "property" && it["name"] in ids }) }
}

/** puts a grade on every picture and video of the project, in place of the one each has */
fun EditorState.gradeToClips(grade: XmlNode): Int {
    val targets = scene.layers.filter { it.mediaFill != null && it.takesGrade && it.id != selectedId }
    if (targets.isNotEmpty()) edit { s ->
        targets.fold(s) { next, target ->
            next.update(target.id) { layer ->
                val at = layer.effects.indexOfLast { it["id"] == GRADE_ID }
                if (at >= 0) layer.withEffect(at) { grade } else layer.addEffect(grade)
            }
        }
    }
    return targets.size
}

internal fun XmlNode.gradeMoves(id: String): Boolean = effectProperty(id)?.children?.any { it.name == "kf" } == true

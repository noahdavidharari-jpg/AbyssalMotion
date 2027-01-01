package app.absentmotion.editor

import androidx.annotation.StringRes
import app.absentmotion.R
import app.absentmotion.audio.AudioFx
import app.absentmotion.audio.FxKind
import app.absentmotion.audio.GainRef
import app.absentmotion.audio.MAX_GAIN
import app.absentmotion.audio.OfflineMix
import app.absentmotion.audio.Resampler
import app.absentmotion.audio.audioEffects
import app.absentmotion.audio.soundUri
import app.absentmotion.audio.withAudioEffects
import app.absentmotion.export.FloatMix
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.MotionSlot
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.finiteFloat
import app.absentmotion.model.formatFloats
import app.absentmotion.model.isKeyframed
import app.absentmotion.model.keyframes
import app.absentmotion.model.trimmedTo
import app.absentmotion.model.valueAt
import app.absentmotion.model.withKeyframes
import app.absentmotion.model.withoutMotionMarks
import app.absentmotion.platform.Context
import java.io.Closeable
import kotlin.coroutines.coroutineContext
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** how loud a clip is, in decibels, every [STEP_MS] of the project from where it starts */
internal class SoundLevels(val db: FloatArray) {
    val lengthMs: Int get() = db.size * STEP_MS

    companion object { const val STEP_MS = 10 }
}

internal suspend fun soundLevels(context: Context, scene: Scene, layer: Layer, progress: (Float) -> Unit = {}): SoundLevels? {
    val length = layer.endTime - layer.startTime
    if (layer.soundUri == null || length <= 0) return null
    val own = layer.node.with("hidden", null).let { node -> node.copy(children = node.children.filterNot { it.name == "gain" }) }
    val alone = Scene(scene.node.copy(children = scene.node.children.filter { it.name !in Scene.LAYER_TAGS } + own))
    return withContext(Dispatchers.IO) {
        val rate = 16_000
        val mix = OfflineMix.of(context, alone, Resampler.HIGH, rate = rate) ?: return@withContext null
        try {
            val loud = mix as? FloatMix
            val out = FloatArray(length / SoundLevels.STEP_MS + 1) { SILENT_DB }
            val hop = rate * SoundLevels.STEP_MS / 1000
            var cursor = 0
            while (cursor < length) {
                coroutineContext.ensureActive()
                val from = (layer.startTime + cursor) * 1000L
                val to = (layer.startTime + cursor + 1000) * 1000L
                val sound = loud?.floats(from, to) ?: mix(from, to).let { pcm -> FloatArray(pcm.size) { pcm[it] / 32768f } }
                for (k in 0 until 1000 / SoundLevels.STEP_MS) {
                    val at = cursor / SoundLevels.STEP_MS + k
                    if (at >= out.size) break
                    var sum = 0.0
                    for (i in 2 * k * hop until min(2 * (k + 1) * hop, sound.size)) sum += sound[i] * sound[i]
                    out[at] = (20 * log10(max(sqrt(sum / (2 * hop)), 1e-5))).toFloat()
                }
                cursor += 1000
                progress((cursor.toFloat() / length).coerceAtMost(1f))
            }
            SoundLevels(out)
        } finally { (mix as? Closeable)?.close() }
    }
}

private const val SILENT_DB = -100f

/** where the voice rests: stretches of at least [pauseMs], leaving [roomMs] of air at both sides; times count from the start of the clip */
internal fun SoundLevels.pauses(sensitivity: Float, pauseMs: Int, roomMs: Int): List<IntRange> {
    val heard = db.filter { it > -80f }.sorted()
    if (heard.isEmpty()) return emptyList()
    val floor = heard[heard.size / 10]
    val voice = heard[heard.size * 9 / 10]
    // between the quietest and the loudest of the clip itself, so that it works with any microphone
    val limit = max(floor + 2f, voice - 34f + 26f * sensitivity.coerceIn(0f, 1f)).coerceAtMost(voice - 4f)
    val step = SoundLevels.STEP_MS
    val talks = BooleanArray(db.size) { i -> (max(0, i - 2)..min(db.lastIndex, i + 2)).maxOf { db[it] } > limit }
    // a click or a breath alone is not speech
    var i = 0
    while (i < talks.size) {
        if (!talks[i]) { i++; continue }
        var end = i
        while (end < talks.size && talks[end]) end++
        if ((end - i) * step < 90) talks.fill(false, i, end)
        i = end
    }
    val out = ArrayList<IntRange>()
    i = 0
    while (i < talks.size) {
        if (talks[i]) { i++; continue }
        var end = i
        while (end < talks.size && !talks[end]) end++
        val from = i * step + if (i == 0) 0 else roomMs
        val to = end * step - if (end == talks.size) 0 else roomMs
        if ((end - i) * step >= pauseMs && to - from >= 60) out += from until to
        i = end
    }
    return out
}

/** the clip without its [pauses], the pieces one after the other; with [punch] every other piece comes a little closer */
internal fun Scene.withoutPauses(id: Long, pauses: List<IntRange>, punch: Boolean, nextId: () -> Long = Layer::newId): Scene {
    val layer = layer(id) ?: return this
    val first = frameAt(layer.startTime)
    val last = frameAt(layer.endTime)
    val kept = ArrayList<IntRange>()
    var from = first
    for (pause in pauses) {
        val a = frameAt(layer.startTime + pause.first).coerceIn(first, last + 1)
        val b = frameAt(layer.startTime + pause.last + 1).coerceIn(first, last + 1)
        if (b <= a) continue
        if (a > from) kept += from until a
        from = max(from, b)
    }
    if (from <= last) kept += from..last
    if (kept.isEmpty() || kept.size == 1 && kept[0] == first..last) return this
    var at = first
    val scales = punch && layer.soundOnly.not() && layer.node.child("transform")?.child("scale")?.isKeyframed != true
    val pieces = kept.mapIndexed { i, part ->
        val start = frameStart(part.first)
        val end = if (part.last == last) layer.endTime else frameStart(part.last + 1) - 1
        var piece = layer.trimmedTo(start, end).movedTo(frameStart(at))
        at += part.last - part.first + 1
        if (i > 0) piece = piece.withoutMotionMarks(MotionSlot.In).withId(nextId()).let { it.copy(node = it.node.copy(children = it.node.children.filterNot { c -> c.name == "beatLink" })) }
        if (i < kept.lastIndex) piece = piece.withoutMotionMarks(MotionSlot.Out)
        if (scales && i % 2 == 1) piece = piece.scale.let { s -> piece.withTransform("scale", s[0] * PUNCH, s[1] * PUNCH) }
        piece
    }
    return withLayers(layers.flatMap { if (it.id == id) pieces else listOf(it) })
}

private val Layer.soundOnly: Boolean get() = kind == "audio"
private const val PUNCH = 1.14f

private fun Layer.gainAtMs(ms: Float, length: Float): Float {
    val gain = node.child("gain") ?: return 1f
    return (if (gain.isKeyframed) gain.valueAt(ms / length) else gain["value"])?.finiteFloat() ?: 1f
}

/** the volume of the layer times a line of (moment, share) points, kept as keyframes */
internal fun Layer.withGainShape(shape: List<Pair<Int, Float>>): Layer {
    val length = (endTime - startTime).coerceAtLeast(1)
    if (shape.isEmpty()) return this
    fun share(ms: Float): Float {
        val next = shape.indexOfFirst { it.first > ms }
        if (next < 0) return shape.last().second
        if (next == 0) return shape.first().second
        val (a, x) = shape[next - 1]; val (b, y) = shape[next]
        return x + (y - x) * (ms - a) / (b - a).coerceAtLeast(1)
    }
    val own = node.child("gain")?.takeIf { it.isKeyframed }?.keyframes.orEmpty().map { it.t * length }
    val moments = (shape.map { it.first.toFloat() } + own).filter { it in 0f..length.toFloat() }.distinctBy { it.toInt() }.sorted()
    val keys = moments.map { ms -> Keyframe(ms / length, formatFloats(floatArrayOf((gainAtMs(ms, length.toFloat()) * share(ms)).coerceIn(0f, MAX_GAIN)))) }
    if (keys.size < 2) return this
    return withElement(GainRef, (node.child("gain") ?: XmlNode("gain")).with("value", null).withKeyframes(keys))
}

/** the sound comes in or goes out little by little */
internal fun Layer.withSoundFade(start: Boolean, ms: Int = 1000): Layer {
    val length = endTime - startTime
    val long = ms.coerceAtMost(length / 2).coerceAtLeast(1)
    return withGainShape(if (start) listOf(0 to 0f, long to 1f) else listOf(length - long to 1f, length to 0f))
}

/** the music steps back to [share] of its volume while somebody talks; [talks] are moments of the project */
internal fun Layer.withDucking(talks: List<IntRange>, share: Float, downMs: Int = 180, upMs: Int = 450): Layer {
    val length = endTime - startTime
    val joined = ArrayList<IntRange>()
    for (talk in talks.map { it.first - startTime..it.last - startTime }.filter { it.last > 0 && it.first < length }.sortedBy { it.first }) {
        val before = joined.lastOrNull()
        if (before != null && talk.first - downMs <= before.last + upMs) joined[joined.lastIndex] = before.first..max(before.last, talk.last) else joined += talk
    }
    if (joined.isEmpty()) return this
    val shape = ArrayList<Pair<Int, Float>>()
    for (talk in joined) { shape += talk.first - downMs to 1f; shape += talk.first to share; shape += talk.last to share; shape += talk.last + upMs to 1f }
    val inside = shape.filter { it.first in 0..length }.toMutableList()
    fun at(ms: Int): Float = shape.zipWithNext().firstOrNull { ms in it.first.first..it.second.first }?.let { (a, b) -> a.second + (b.second - a.second) * (ms - a.first) / (b.first - a.first).coerceAtLeast(1) } ?: 1f
    if (inside.firstOrNull()?.first != 0) inside.add(0, 0 to at(0))
    if (inside.last().first != length) inside += length to at(length)
    return withGainShape(inside)
}

internal fun SoundLevels.talks(layer: Layer, sensitivity: Float): List<IntRange> {
    val quiet = pauses(sensitivity, 350, 0)
    val out = ArrayList<IntRange>()
    var from = 0
    for (pause in quiet) { if (pause.first > from) out += from until pause.first; from = pause.last + 1 }
    if (from < lengthMs) out += from until lengthMs
    return out.map { it.first + layer.startTime..it.last + layer.startTime }
}

/** two ways people rework a song: slower and deep with an echoing room, or quick and high */
enum class SongStyle(@StringRes val label: Int, val speed: Float) { Slowed(R.string.song_slowed, 0.85f), SpedUp(R.string.song_sped_up, 1.2f) }

fun EditorState.applySongStyle(style: SongStyle) {
    val layer = selected ?: return
    setVideoSpeed(style.speed, layer)
    editSelected { next ->
        val rest = next.audioEffects.filter { it.node["style"] == null }
        val own = if (style == SongStyle.Slowed) AudioFx.of(FxKind.Reverb, "room" to 0.82f, "damping" to 0.4f, "wet" to 0.34f, "dry" to 0.9f, "preDelay" to 20f) else AudioFx.of(FxKind.Exciter, "amount" to 0.25f)
        next.copy(node = next.node.with("keepPitch", null)).withAudioEffects(rest + AudioFx(own.node.with("style", style.name)))
    }
    endGesture()
}

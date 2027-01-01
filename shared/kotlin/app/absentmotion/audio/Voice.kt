package app.absentmotion.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

internal class Voice {
    var ready = false
    private var lastEnd = Double.NaN
    private var lastStep = 0.0
    private var lastGain = 0f
    var win = FloatArray(0)
        private set
    private var ghost = FloatArray(0)
    private val sample = FloatArray(2)
    private val sinc = SincBank()

    // sound that plays backwards is turned around as it is read: from there on, everything works as if it went forwards
    private var spot = 0L
    private var backward = false
    val base: Long get() = if (backward) 1 - spot - size else spot
    var size = 0
        private set
    val last: Long get() = base + size - 1

    var jump = false
        private set
    private var ghostSpot = 0L
    private var ghostBackward = false
    val ghostBase: Long get() = if (ghostBackward) 1 - ghostSpot - ghostSize else ghostSpot
    var ghostSize = 0
        private set
    var ghostOk = false

    private var rate = 0.0
    private var played = 0L
    private var aStart = 0L
    private var aQ = 0.0
    private var aOn = false
    private var bStart = 0L
    private var bQ = 0.0
    private var bOn = false
    private val template = FloatArray(MATCH)
    private var shift: Shift? = null
    private var method = 0
    private var wet: PitchVocoder? = null
    private var dry: PitchVocoder? = null
    private var natural = 0.0
    private val plain = FloatArray(2)
    private val tail = FloatArray(2 * XFADE)
    private var turned = false
    private var lastQuality = 0

    private fun turnAround(frames: FloatArray, count: Int) {
        var a = 0
        var b = 2 * (count - 1)
        while (a < b) {
            val l = frames[a]; val r = frames[a + 1]
            frames[a] = frames[b]; frames[a + 1] = frames[b + 1]
            frames[b] = l; frames[b + 1] = r
            a += 2; b -= 2
        }
    }

    fun begin(from: Double, by: Double, count: Int, pitch: Double = 0.0, shift: Shift? = null) {
        val turns = by < 0.0
        val pos0 = if (turns) -from else from
        val step = abs(by)
        val same = turns == backward
        val wanted = shift?.takeIf { step > 0.0 }
        val next = wanted?.method ?: 0
        turned = ready && same && next != method && (method != 0 || rate > 0.0) && abs(pos0 - lastEnd) <= 2.5
        if (turned) for (k in 0 until XFADE) {
            one(k, lastEnd + lastStep * k, lastStep, lastQuality)
            sample.copyInto(tail, 2 * k)
        }
        this.shift = wanted
        jump = ready && (!same || abs(pos0 - lastEnd) > 2.5 || next != method)
        if (next != method) { wet = null; dry = null; method = next }
        if (!ready || jump) { wet?.reset(); dry?.reset() }
        natural = if (pitch > 0.0) pitch else step
        rate = if (pitch > 0.0 && step > 0.0) pitch else 0.0
        if (rate == 0.0 || !ready || jump) { aOn = false; bOn = false }
        val active = this.shift
        if (active != null) {
            val margin = min(max(natural * max(active.ratio, 1.0), step) * MARGIN, MARGIN * 6.0) + Resampler.TAPS + 2
            spot = floor(pos0 - margin).toLong()
            size = (ceil(pos0 + step * count + margin).toLong() - spot).toInt()
        } else if (rate > 0.0) {
            val behind = min(pos0, min(if (aOn) aQ + rate * (played - aStart) else pos0, if (bOn) bQ + rate * (played - bStart) else pos0))
            val ahead = max(pos0 + max(step, rate) * (count - 1 + GRAIN), if (bOn) bQ + rate * GRAIN else pos0)
            spot = floor(behind - rate * HOP - SEARCH).toLong() - Resampler.TAPS - 2
            size = (ceil(ahead + rate * GRAIN + SEARCH + MATCH).toLong() + Resampler.TAPS + 2 - spot).toInt()
        } else {
            val end = pos0 + step * (count - 1)
            spot = floor(min(pos0, end)).toLong() - Resampler.TAPS
            size = (ceil(max(pos0, end)).toLong() + Resampler.TAPS - spot + 1).toInt()
        }
        if (win.size < 2 * size) win = FloatArray(2 * size)
        ghostBackward = backward
        ghostSpot = if (jump) floor(lastEnd).toLong() - Resampler.TAPS else 0L
        ghostSize = if (jump) ceil(lastStep * XFADE).toInt() + 2 * Resampler.TAPS + 2 else 0
        ghostOk = false
        backward = turns
    }

    fun ghostWindow(): FloatArray {
        if (ghost.size < 2 * ghostSize) ghost = FloatArray(2 * ghostSize)
        return ghost
    }

    fun render(
        dst: FloatArray, from: Int, count: Int, at0: Double, by: Double, g0: Float, g1: Float, quality: Int,
        clipMs0: Double, dtMs: Double, clipLenMs: Double, gains: FloatArray? = null,
    ) {
        val pos0 = if (backward) -at0 else at0
        val step = abs(by)
        if (backward) turnAround(win, size)
        if (ghostOk && ghostBackward) turnAround(ghost, ghostSize)
        val fade = if (!ready || jump) min(XFADE, count) else 0
        val smoothGain = ready && !jump && abs((gains?.get(0) ?: g0) - lastGain) > 1e-4f
        val smoothLen = if (smoothGain) min(XFADE, count) else 0
        val inv = 1f / count
        val active = shift
        if (active != null) {
            (wet ?: PitchVocoder(active.method).also { wet = it }).ratio = active.ratio
            if (active.mix >= 1f) dry = null else if (dry == null) dry = PitchVocoder(active.method)
        }
        lastQuality = quality
        if (rate > 0.0 && !bOn) { bStart = played - HOP; bQ = pos0 - rate * HOP; bOn = true }
        for (k in 0 until count) {
            one(k, pos0 + step * k, step, quality)
            val t = clipMs0 + k * dtMs
            val aim = if (gains == null) g0 + (g1 - g0) * k * inv else {
                val i = k / AudioClip.GAIN_STEP
                val k0 = i * AudioClip.GAIN_STEP
                gains[i] + (gains[i + 1] - gains[i]) * (k - k0) / (minOf(k0 + AudioClip.GAIN_STEP, count) - k0).toFloat()
            }
            val level = if (k < smoothLen) lastGain + (aim - lastGain) * (k + 1) / smoothLen else aim
            var gain = level * (minOf(t, clipLenMs - t) / RAMP_MS).coerceIn(0.0, 1.0).toFloat()
            if (k < fade) gain *= k / fade.toFloat()
            val at = 2 * (from + k)
            dst[at] += sample[0] * gain
            dst[at + 1] += sample[1] * gain
        }
        if (turned) for (k in 0 until fade) {
            val gain = lastGain * (1f - k / fade.toFloat())
            val at = 2 * (from + k)
            dst[at] += tail[2 * k] * gain
            dst[at + 1] += tail[2 * k + 1] * gain
        } else if (ghostOk) for (k in 0 until fade) {
            val p = lastEnd + lastStep * k - ghostSpot
            val j = p.toInt()
            Resampler.sample(ghost, j, (p - j).toFloat(), quality, lastStep, sample, sinc)
            val gain = lastGain * (1f - k / fade.toFloat())
            val at = 2 * (from + k)
            dst[at] += sample[0] * gain
            dst[at + 1] += sample[1] * gain
        }
        lastEnd = pos0 + step * count
        lastStep = step
        lastGain = gains?.get((count + AudioClip.GAIN_STEP - 1) / AudioClip.GAIN_STEP) ?: g1
        played += count
        ready = true
    }

    private fun one(k: Int, pos: Double, step: Double, quality: Int) {
        val n = played + k
        val active = shift
        val vocoder = wet
        if (active != null && vocoder != null) {
            val straight = dry
            straight?.render(n, pos, step, natural, quality, win, spot, size, plain)
            vocoder.render(n, pos, step, natural * active.ratio, quality, win, spot, size, sample)
            if (straight != null) {
                sample[0] = plain[0] + (sample[0] - plain[0]) * active.mix
                sample[1] = plain[1] + (sample[1] - plain[1]) * active.mix
            }
        } else if (rate > 0.0) stretched(n, pos + step * HOP - rate * HOP, quality)
        else {
            val p = pos - spot
            val j = p.toInt()
            Resampler.sample(win, j, (p - j).toFloat(), quality, step, sample, sinc)
        }
    }

    private fun stretched(n: Long, wanted: Double, quality: Int) {
        if (n >= bStart + HOP) {
            val start = bStart + HOP
            val q = matched(bQ + rate * HOP, wanted)
            aStart = bStart; aQ = bQ; aOn = true
            bStart = start; bQ = q
        }
        var l = 0f
        var r = 0f
        if (aOn) { val x = (n - aStart).toInt(); if (x in 0 until GRAIN) { grainSample(aQ + rate * x, quality); l += sample[0] * HANN[x]; r += sample[1] * HANN[x] } }
        val x = (n - bStart).toInt()
        if (x in 0 until GRAIN) { grainSample(bQ + rate * x, quality); l += sample[0] * HANN[x]; r += sample[1] * HANN[x] }
        sample[0] = l
        sample[1] = r
    }

    private fun grainSample(at: Double, quality: Int) {
        val p = (at - spot).coerceIn(Resampler.TAPS.toDouble(), (size - Resampler.TAPS - 2).toDouble())
        val j = p.toInt()
        Resampler.sample(win, j, (p - j).toFloat(), quality, rate, sample, sinc)
    }

    private fun mono(i: Long): Float {
        val at = (i - spot).coerceIn(0L, size - 1L).toInt()
        return win[2 * at] + win[2 * at + 1]
    }

    private fun matched(natural: Double, wanted: Double): Double {
        val from = natural.roundToLong()
        for (i in 0 until MATCH) template[i] = mono(from + i)
        val centre = wanted.roundToLong()
        fun score(d: Long, stride: Int): Double {
            var dot = 0.0
            var energy = 1e-9
            var i = 0
            while (i < MATCH) {
                val c = mono(centre + d + i)
                dot += c * template[i]
                energy += c * c
                i += stride
            }
            return dot / sqrt(energy)
        }
        var best = 0L
        var top = score(0, 2)
        var d = -SEARCH.toLong()
        while (d <= SEARCH) { val v = score(d, 2); if (v > top) { top = v; best = d }; d += 2 }
        val coarse = best
        top = score(coarse, 1)
        for (e in coarse - 2..coarse + 2) { if (e == coarse || abs(e) > SEARCH) continue; val v = score(e, 1); if (v > top) { top = v; best = e } }
        return centre + best + (natural - from)
    }

    companion object {
        private const val XFADE = 128
        private const val RAMP_MS = 2.0
        private const val GRAIN = 2048
        private const val HOP = GRAIN / 2
        private const val SEARCH = 384
        private const val MATCH = 768
        private const val MARGIN = 12288
        private val HANN = FloatArray(GRAIN) { (0.5 - 0.5 * cos(2 * PI * it / GRAIN)).toFloat() }
    }
}

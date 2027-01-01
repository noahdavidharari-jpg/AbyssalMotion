package app.absentmotion.model

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** the color grading desk: one effect with everything a grade needs */
const val GRADE_ID = "absent.grade"

/** the curves of a grade, written as "y:0,0;1,1|hs:0.1,0.7" */
enum class GradeCurve(val key: String, val round: Boolean, val flat: Boolean) {
    Main("y", false, false), Red("r", false, false), Green("g", false, false), Blue("b", false, false),
    HueHue("hh", true, true), HueSat("hs", true, true), HueLight("hl", true, true),
    LightSat("ls", false, true), SatSat("ss", false, true), SatLight("sl", false, true);

    val rest: List<Pt> get() = if (flat) emptyList() else listOf(Pt(0f, 0f), Pt(1f, 1f))
}

fun gradeCurves(text: String?): Map<GradeCurve, List<Pt>> = text.orEmpty().split('|').mapNotNull { part ->
    val curve = GradeCurve.entries.firstOrNull { it.key == part.substringBefore(':') } ?: return@mapNotNull null
    curve to part.substringAfter(':', "").split(';').mapNotNull { point ->
        val x = point.substringBefore(',').finiteFloat() ?: return@mapNotNull null
        val y = point.substringAfter(',', "").finiteFloat() ?: return@mapNotNull null
        Pt(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
    }.sortedBy { it.x }
}.toMap()

fun gradeCurvesText(curves: Map<GradeCurve, List<Pt>>): String =
    GradeCurve.entries.mapNotNull { curve -> curves[curve]?.takeIf { it.isNotEmpty() && it != curve.rest }?.let { points -> curve.key + ":" + points.joinToString(";") { short(it.x) + "," + short(it.y) } } }.joinToString("|")

private fun short(v: Float): String = ((v * 10000f).roundToInt() / 10000f).toString()

/** the same cubic the engine draws: it never passes above or below its points */
fun curveSteps(points: List<Pt>, curve: GradeCurve, steps: Int = 128): FloatArray {
    val own = points.sortedBy { it.x }.fold(emptyList<Pt>()) { all, p -> if (all.isNotEmpty() && p.x - all.last().x < 1e-4f) all else all + p }
    if (own.isEmpty() || !curve.flat && own.size < 2) return FloatArray(steps) { if (curve.flat) 0.5f else it / (steps - 1f) }
    val p = if (curve.round) own.map { Pt(it.x - 1, it.y) } + own + own.map { Pt(it.x + 1, it.y) } else own
    val n = p.size
    val rise = FloatArray(n) { if (it + 1 < n) (p[it + 1].y - p[it].y) / max(p[it + 1].x - p[it].x, 1e-4f) else 0f }
    val slope = FloatArray(n) { i ->
        when {
            n == 1 -> 0f
            i == 0 -> rise[0]
            i == n - 1 -> rise[n - 2]
            rise[i - 1] * rise[i] <= 0 -> 0f
            else -> { val wa = p[i + 1].x - p[i].x; val wb = p[i].x - p[i - 1].x; 3 * (wa + wb) / ((2 * wa + wb) / rise[i - 1] + (wa + 2 * wb) / rise[i]) }
        }
    }
    var k = 0
    return FloatArray(steps) {
        val x = it / (steps - 1f)
        while (k + 2 < n && x > p[k + 1].x) k++
        when {
            n == 1 || x <= p[0].x -> p[0].y
            x >= p[n - 1].x -> p[n - 1].y
            else -> {
                val w = p[k + 1].x - p[k].x; val u = (x - p[k].x) / w; val v = 1 - u
                (1 + 2 * u) * v * v * p[k].y + u * v * v * w * slope[k] + u * u * (3 - 2 * u) * p[k + 1].y - u * u * v * w * slope[k + 1]
            }
        }.coerceIn(0f, 1f)
    }
}

/** the eight colors a hue curve is set at by name */
val GradeHues = floatArrayOf(0f, 30f, 60f, 120f, 180f, 220f, 270f, 320f)

fun hueValue(points: List<Pt>, hue: Int): Float = points.firstOrNull { abs(it.x - GradeHues[hue] / 360f) < 0.004f }?.y ?: curveSteps(points, GradeCurve.HueHue, 361)[GradeHues[hue].toInt()]

/** moves one named color and holds the others where they are */
fun withHueValue(points: List<Pt>, hue: Int, value: Float): List<Pt> {
    val now = GradeHues.indices.map { if (it == hue) value else hueValue(points, it) }
    return if (now.all { abs(it - 0.5f) < 0.002f }) emptyList() else GradeHues.indices.map { Pt(GradeHues[it] / 360f, now[it]) }
}

enum class GradeScope { Wave, Parade, Vector, Histogram }

/** a small picture of the frame, to measure its colors */
class GradeStill(val width: Int, val height: Int, private val rgba: ByteArray) {
    private fun at(i: Int) = rgba[i].toInt() and 0xff
    val bytes: ByteArray get() = rgba

    fun colour(x: Int, y: Int): Int? = ((y * width + x) * 4).takeIf { x in 0 until width && y in 0 until height && at(it + 3) > 8 }?.let { (0xff shl 24) or (at(it) shl 16) or (at(it + 1) shl 8) or at(it + 2) }

    /** how many pixels have each level of red, green, blue and light */
    val levels: Array<IntArray> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val out = Array(4) { IntArray(256) }
        for (i in rgba.indices step 4) if (at(i + 3) > 8) {
            out[0][at(i)]++; out[1][at(i + 1)]++; out[2][at(i + 2)]++; out[3][light(i)]++
        }
        out
    }
    val count: Int by lazy(LazyThreadSafetyMode.PUBLICATION) { levels[3].sum() }

    private fun light(i: Int) = (0.2126f * at(i) + 0.7152f * at(i + 1) + 0.0722f * at(i + 2)).roundToInt().coerceIn(0, 255)

    /** the level that this share of the pixels stays under, from 0 to 1 */
    fun level(channel: Int, share: Float): Float {
        val want = share * count
        var sum = 0f
        for (v in 0..255) {
            val n = levels[channel][v]
            if (n > 0 && sum + n >= want) return ((v + ((want - sum) / n).coerceIn(0f, 1f) - 0.5f) / 255f).coerceIn(0f, 1f)
            sum += n
        }
        return 1f
    }

    /** the share of the picture that is fully black and fully white */
    val clipped: Pair<Float, Float> get() = max(count, 1).let { n -> (0..2).maxOf { levels[it][0] } / n.toFloat() to (0..2).maxOf { levels[it][255] } / n.toFloat() }

    fun scope(kind: GradeScope, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        if (count == 0) return out
        when (kind) {
            GradeScope.Wave, GradeScope.Parade -> {
                val parts = if (kind == GradeScope.Wave) 1 else 3
                val part = w / parts
                val bins = Array(3) { IntArray(w * h) }
                for (y in 0 until height) for (x in 0 until width) {
                    val i = (y * width + x) * 4
                    if (at(i + 3) <= 8) continue
                    val column = x * part / width
                    for (c in 0..2) bins[c][(h - 1 - at(i + c) * (h - 1) / 255) * w + column + if (parts == 3) c * part else 0]++
                }
                val reach = 2.4f * width / (height.toFloat() * part) * h / 60f
                for (i in out.indices) {
                    val r = glow(bins[0][i] * reach); val g = glow(bins[1][i] * reach); val b = glow(bins[2][i] * reach)
                    out[i] = if (parts == 1) argb(r, g, b) else argb(max(r, 0.35f * max(g, b)), max(g, 0.35f * max(r, b)), max(b, 0.45f * max(r, g)))
                }
            }
            GradeScope.Vector -> {
                val bins = IntArray(w * h)
                val side = min(w, h)
                for (i in rgba.indices step 4) if (at(i + 3) > 8) {
                    val y = light(i)
                    val u = (at(i + 2) - y) / 1.8556f / 255f; val v = (at(i) - y) / 1.5748f / 255f
                    val px = (w / 2f + u * side * 1.3f).roundToInt(); val py = (h / 2f - v * side * 1.3f).roundToInt()
                    if (px in 0 until w && py in 0 until h) bins[py * w + px]++
                }
                val reach = 900f / count
                for (py in 0 until h) for (px in 0 until w) {
                    val n = bins[py * w + px]
                    if (n == 0) continue
                    val u = (px - w / 2f) / (side * 1.3f); val v = -(py - h / 2f) / (side * 1.3f)
                    val a = glow(0.35f + n * reach)
                    val r = 0.62f + 1.5748f * v; val b = 0.62f + 1.8556f * u; val g = (0.62f - 0.2126f * r - 0.0722f * b) / 0.7152f
                    out[py * w + px] = argb(r.coerceIn(0f, 1f) * a, g.coerceIn(0f, 1f) * a, b.coerceIn(0f, 1f) * a)
                }
            }
            GradeScope.Histogram -> {
                val top = Array(3) { c -> (2..253).maxOf { levels[c][it] }.coerceAtLeast(1) }.max().toFloat()
                for (x in 0 until w) {
                    val from = x * 256 / w; val to = max((x + 1) * 256 / w, from + 1)
                    val high = IntArray(3) { c -> (((from until to).maxOf { levels[c][it] } / top).coerceAtMost(1f).pow(0.6f) * (h - 1)).roundToInt() }
                    for (y in 0 until h) { val up = h - 1 - y; out[y * w + x] = argb(if (up < high[0]) 0.85f else 0f, if (up < high[1]) 0.8f else 0f, if (up < high[2]) 0.95f else 0f) }
                }
            }
        }
        return out
    }

    private fun glow(n: Float) = if (n <= 0f) 0f else 1f - exp(-n)
}

private fun argb(r: Float, g: Float, b: Float): Int {
    val top = max(r, max(g, b))
    if (top <= 0.004f) return 0
    fun c(v: Float) = (v / top * 255f).roundToInt().coerceIn(0, 255)
    return ((top * 255f).roundToInt().coerceIn(0, 255) shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
}

/** exposure, white balance and contrast that even out a picture, as values of the grade */
fun autoGrade(still: GradeStill, balance: Boolean = true, tone: Boolean = true): Map<String, Float> {
    val out = LinkedHashMap<String, Float>()
    if (still.count == 0) return out
    if (balance) {
        // what should be gray: pixels with little color, neither dark nor burnt
        val sums = DoubleArray(3)
        var n = 0
        for (i in still.bytes.indices step 4) {
            if ((still.bytes[i + 3].toInt() and 0xff) <= 8) continue
            val c = FloatArray(3) { (still.bytes[i + it].toInt() and 0xff) / 255f }
            val high = c.max(); val low = c.min()
            if (high > 0.96f || high < 0.12f || (high - low) / high > 0.38f) continue
            for (k in 0..2) sums[k] += c[k].toDouble().pow(2.2)
            n++
        }
        if (n > still.count / 200) {
            fun log2(v: Double) = (ln(v) / ln(2.0)).toFloat()
            val (r, g, b) = sums.map { max(it / n, 1e-5) }
            out["temp"] = (log2(b / r) / 0.9f * 0.7f).coerceIn(-0.5f, 0.5f)
            out["tint"] = (log2(g / kotlin.math.sqrt(r * b)) / 0.36f * 0.5f).coerceIn(-0.3f, 0.3f)
        }
    }
    if (tone) {
        val low = still.level(3, 0.004f); val high = still.level(3, 0.996f)
        out["blacks"] = (-low * 0.85f / 0.18f).coerceIn(-1f, 0.2f)
        out["whites"] = ((1f - high) * 0.85f / 0.3f).coerceIn(0f, 1f)
        val from = -0.18f * out.getValue("blacks"); val to = 1f - 0.3f * out.getValue("whites")
        val mid = ((still.level(3, 0.5f) - from) / max(to - from, 0.05f)).coerceIn(0.04f, 0.96f)
        val want = 0.44f
        // the gamma wheel raises to 2^(-1.3 x level)
        out["gamma"] = (-(ln(ln(want) / ln(mid)) / ln(2f)) / 1.3f * 0.55f).coerceIn(-0.5f, 0.5f)
    }
    return out
}

/** curves that give a picture the tones of another: for each channel, equal shares end at equal levels */
fun matchCurves(from: GradeStill, to: GradeStill, strength: Float = 0.9f): Map<GradeCurve, List<Pt>> {
    val shares = floatArrayOf(0.01f, 0.06f, 0.2f, 0.4f, 0.6f, 0.8f, 0.94f, 0.99f)
    return listOf(GradeCurve.Red, GradeCurve.Green, GradeCurve.Blue).withIndex().associate { (c, curve) ->
        val points = ArrayList<Pt>()
        for (share in shares) {
            val x = from.level(c, share)
            val y = (x + (to.level(c, share) - x) * strength).coerceIn(0f, 1f)
            val last = points.lastOrNull()
            if (last != null && x - last.x < 0.035f) continue
            // no step may turn a narrow band of tones into a cliff
            points += Pt(x, if (last == null) y else y.coerceIn(last.y + (x - last.x) * 0.15f, last.y + (x - last.x) * 4f).coerceAtMost(1f))
        }
        val first = points.first(); val last = points.last()
        if (first.x > 0.03f) points.add(0, Pt(0f, (first.y - first.x).coerceAtLeast(0f) * 0.6f))
        if (last.x < 0.97f) points += Pt(1f, (last.y + (1f - last.x)).coerceIn(last.y, 1f))
        curve to points
    }
}

/** hue from 0 to 360, saturation and light of a color, as the range of a grade reads them */
fun gradeHsl(argb: Int): FloatArray {
    val r = (argb shr 16 and 255) / 255f; val g = (argb shr 8 and 255) / 255f; val b = (argb and 255) / 255f
    val top = max(r, max(g, b)); val d = top - min(r, min(g, b))
    val h = when { d < 1e-5f -> 0f; top == r -> (g - b) / d; top == g -> (b - r) / d + 2f; else -> (r - g) / d + 4f }
    return floatArrayOf(((h / 6f) % 1f + 1f) % 1f * 360f, if (top < 1e-5f) 0f else d / top, 0.2126f * r + 0.7152f * g + 0.0722f * b)
}

private val GradeWheels = setOf("lift", "gamma", "gain", "offset", "low", "mid", "high")
private val GradeSwitches = setOf("curved", "key", "keyInvert", "winInvert", "showMask")

fun gradeType(id: String): String = when (id) { in GradeWheels -> "vec3"; in GradeSwitches -> "bool"; "curves" -> "string"; "winCenter" -> "vec2"; else -> "float" }

/** a grade with these values and nothing else */
fun gradeNode(values: Map<String, String>): XmlNode =
    XmlNode("effect", mapOf("id" to GRADE_ID, "hidden" to "false"), values.map { (id, value) -> XmlNode("property", mapOf("name" to id, "type" to gradeType(id), "value" to value)) })

class GradeLook(val slug: String, val values: Map<String, String>)

private fun look(slug: String, vararg values: Pair<String, String>) = GradeLook(slug, mapOf(*values))

/** ready grades; each starts from the picture as it is */
val GradeLooks: List<GradeLook> = listOf(
    look("teal-orange", "contrast" to "0.18", "low" to "195,0.55,-0.02", "high" to "32,0.45,0", "curves" to "hh:0.04,0.5;0.12,0.47;0.33,0.56;0.5,0.52;0.62,0.44;0.8,0.5|hs:0.07,0.58;0.33,0.4;0.53,0.6;0.83,0.45", "vibrance" to "0.25"),
    look("blockbuster", "contrast" to "0.32", "low" to "205,0.7,-0.06", "high" to "38,0.55,0.02", "saturation" to "0.92", "rolloff" to "0.35"),
    look("film-warm", "temp" to "0.16", "fade" to "0.35", "rolloff" to "0.5", "lift" to "25,0.12,0.02", "curves" to "y:0,0.03;0.25,0.22;0.75,0.79;1,0.97|hs:0.1,0.55;0.33,0.38;0.6,0.42;0.9,0.5"),
    look("film-cool", "temp" to "-0.14", "fade" to "0.3", "rolloff" to "0.5", "lift" to "215,0.2,0.02", "gain" to "45,0.12,0", "contrast" to "0.1", "saturation" to "0.88"),
    look("kodak", "curves" to "r:0,0.02;0.3,0.29;0.7,0.77;1,1|g:0,0.015;0.5,0.5;1,0.98|b:0,0.05;0.35,0.31;0.75,0.7;1,0.9|hs:0.08,0.62;0.33,0.44;0.6,0.52", "contrast" to "0.12", "rolloff" to "0.3"),
    look("fuji", "curves" to "r:0,0;0.5,0.485;1,0.98|g:0,0.02;0.35,0.36;1,1|b:0,0.04;0.5,0.5;1,0.96|hh:0.25,0.5;0.33,0.57;0.45,0.52|hs:0.33,0.56;0.58,0.44;0.95,0.48", "contrast" to "0.08", "fade" to "0.18"),
    look("golden-hour", "temp" to "0.42", "tint" to "0.08", "gain" to "35,0.22,0.03", "low" to "18,0.3,0", "highlights" to "-0.15", "vibrance" to "0.3"),
    look("blue-hour", "temp" to "-0.45", "tint" to "0.1", "exposure" to "-0.35", "low" to "225,0.5,0", "gain" to "30,0.1,0", "saturation" to "0.9"),
    look("night", "exposure" to "-1.1", "temp" to "-0.5", "contrast" to "0.25", "saturation" to "0.62", "low" to "220,0.6,0", "curves" to "hs:0.08,0.62;0.16,0.6;0.35,0.4;0.6,0.5;0.9,0.45"),
    look("moody", "contrast" to "0.2", "gamma" to "0,0,-0.18", "saturation" to "0.7", "curves" to "hs:0.05,0.66;0.14,0.55;0.33,0.25;0.55,0.38;0.8,0.3|hh:0.25,0.5;0.33,0.4;0.45,0.5", "fade" to "0.2", "low" to "180,0.25,0"),
    look("clean", "contrast" to "0.1", "shadows" to "0.18", "highlights" to "-0.12", "whites" to "0.12", "vibrance" to "0.3"),
    look("bright", "exposure" to "0.45", "shadows" to "0.3", "rolloff" to "0.45", "saturation" to "0.94", "temp" to "0.06", "lift" to "0,0,0.05"),
    look("bleach", "saturation" to "0.38", "contrast" to "0.55", "whites" to "0.1", "blacks" to "-0.1"),
    look("matte", "fade" to "0.8", "contrast" to "0.12", "saturation" to "0.86", "rolloff" to "0.3"),
    look("vintage", "fade" to "0.55", "temp" to "0.22", "curves" to "r:0,0.06;0.5,0.54;1,0.96|g:0,0.03;0.5,0.5;1,0.93|b:0,0.13;0.5,0.46;1,0.78", "saturation" to "0.82"),
    look("polaroid", "fade" to "0.5", "curves" to "r:0,0.02;0.5,0.55;1,1|g:0,0.06;0.5,0.53;1,0.95|b:0,0.12;0.5,0.5;1,0.84", "contrast" to "0.06", "tint" to "-0.08"),
    look("cyberpunk", "low" to "265,0.85,0", "high" to "185,0.55,0", "mid" to "315,0.3,0", "contrast" to "0.25", "curves" to "hs:0.1,0.42;0.33,0.25;0.5,0.68;0.8,0.75|hh:0.55,0.5;0.66,0.58;0.8,0.5"),
    look("matrix", "tint" to "-0.7", "low" to "130,0.6,0", "high" to "90,0.3,0", "saturation" to "0.7", "contrast" to "0.25"),
    look("desert", "temp" to "0.5", "gain" to "42,0.35,0", "saturation" to "0.75", "contrast" to "0.28", "curves" to "hh:0.45,0.5;0.58,0.4;0.7,0.5|hs:0.1,0.6;0.55,0.3"),
    look("arctic", "temp" to "-0.35", "exposure" to "0.25", "saturation" to "0.6", "high" to "205,0.35,0", "contrast" to "0.15"),
    look("anime", "saturation" to "1.28", "vibrance" to "0.4", "shadows" to "0.25", "contrast" to "0.16", "low" to "245,0.35,0.02", "high" to "40,0.15,0"),
    look("pastel", "exposure" to "0.3", "contrast" to "-0.3", "saturation" to "0.85", "lift" to "330,0.12,0.1", "fade" to "0.3"),
    look("black-white", "saturation" to "0", "contrast" to "0.22"),
    look("noir", "saturation" to "0", "contrast" to "0.7", "gamma" to "0,0,-0.14", "fade" to "0.12"),
    look("sepia", "saturation" to "0", "contrast" to "0.1", "mid" to "34,0.55,0", "low" to "25,0.45,0", "high" to "44,0.3,0", "fade" to "0.3"),
    look("red-only", "curves" to "hs:0,0.58;0.05,0.5;0.09,0;0.5,0;0.9,0;0.95,0.5", "contrast" to "0.2"),
    look("sea", "temp" to "-0.2", "low" to "190,0.6,0", "curves" to "hh:0.5,0.5;0.6,0.42;0.7,0.5|hs:0.5,0.64;0.62,0.62;0.1,0.5", "contrast" to "0.16"),
    look("horror", "exposure" to "-0.5", "tint" to "-0.25", "saturation" to "0.45", "contrast" to "0.45", "low" to "160,0.35,-0.03"),
)

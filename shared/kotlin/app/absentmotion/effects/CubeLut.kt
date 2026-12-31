package app.absentmotion.effects

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.Base64
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal const val CubeFileMaxBytes = 24 * 1024 * 1024
private const val CubeAuthor = "LUT"
private const val LargestCube = 40
private const val KeptCube = 33

internal fun isCubeFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase(Locale.ROOT) == "cube"

internal class CubeLut(val title: String?, val size: Int, val values: FloatArray) {
    private fun entry(r: Int, g: Int, b: Int, channel: Int): Float = values[((b * size + g) * size + r) * 3 + channel]

    fun at(r: Float, g: Float, b: Float): FloatArray {
        val top = (size - 1).toFloat()
        val at = floatArrayOf(r.coerceIn(0f, 1f) * top, g.coerceIn(0f, 1f) * top, b.coerceIn(0f, 1f) * top)
        val low = IntArray(3) { floor(at[it]).toInt().coerceIn(0, size - 1) }
        val high = IntArray(3) { (low[it] + 1).coerceAtMost(size - 1) }
        val part = FloatArray(3) { at[it] - low[it] }
        return FloatArray(3) { channel ->
            var sum = 0f
            for (corner in 0 until 8) {
                val x = corner and 1
                val y = corner shr 1 and 1
                val z = corner shr 2
                val weight = (if (x == 1) part[0] else 1f - part[0]) * (if (y == 1) part[1] else 1f - part[1]) * (if (z == 1) part[2] else 1f - part[2])
                if (weight > 0f) sum += weight * entry(if (x == 1) high[0] else low[0], if (y == 1) high[1] else low[1], if (z == 1) high[2] else low[2], channel)
            }
            sum
        }
    }

    fun resized(to: Int): CubeLut {
        if (to == size) return this
        val out = FloatArray(to * to * to * 3)
        val top = (to - 1).toFloat()
        var i = 0
        for (b in 0 until to) for (g in 0 until to) for (r in 0 until to) for (v in at(r / top, g / top, b / top)) out[i++] = v
        return CubeLut(title, to, out)
    }

    companion object {
        fun parse(text: String): CubeLut {
            var title: String? = null
            var cube = 0
            var line = 0
            val low = floatArrayOf(0f, 0f, 0f)
            val high = floatArrayOf(1f, 1f, 1f)
            var values = FloatArray(0)
            var count = 0
            fun numbers(words: List<String>): FloatArray = FloatArray(3) { requireNotNull(words.getOrNull(it)?.toFloatOrNull()?.takeIf(Float::isFinite)) }
            for (raw in text.lineSequence()) {
                val row = raw.trim().removePrefix("\uFEFF")
                if (row.isEmpty() || row.startsWith("#")) continue
                val words = row.split(' ', '\t', ',').filter { it.isNotEmpty() }
                when (words[0].uppercase(Locale.ROOT)) {
                    "TITLE" -> title = row.drop(5).trim().trim('"').trim().ifEmpty { null }
                    "LUT_3D_SIZE" -> cube = requireNotNull(words.getOrNull(1)?.toIntOrNull()?.takeIf { it in 2..129 }).also { values = FloatArray(it * it * it * 3) }
                    "LUT_1D_SIZE" -> line = requireNotNull(words.getOrNull(1)?.toIntOrNull()?.takeIf { it in 2..65536 }).also { values = FloatArray(it * 3) }
                    "DOMAIN_MIN" -> numbers(words.drop(1)).copyInto(low)
                    "DOMAIN_MAX" -> numbers(words.drop(1)).copyInto(high)
                    "LUT_3D_INPUT_RANGE", "LUT_1D_INPUT_RANGE" -> {
                        low.fill(requireNotNull(words.getOrNull(1)?.toFloatOrNull()))
                        high.fill(requireNotNull(words.getOrNull(2)?.toFloatOrNull()))
                    }
                    else -> if (words[0][0].isLetter()) continue else {
                        require(count + 3 <= values.size)
                        for (v in numbers(words)) values[count++] = v
                    }
                }
            }
            require((cube > 0) != (line > 0) && count == values.size)
            require((0..2).all { high[it] > low[it] })
            val plain = low.all { it == 0f } && high.all { it == 1f }
            if (cube > 0) {
                val made = CubeLut(title, cube, values)
                if (plain) return made
                val top = (cube - 1).toFloat()
                val out = FloatArray(values.size)
                var i = 0
                fun placed(v: Int, channel: Int) = (v / top - low[channel]) / (high[channel] - low[channel])
                for (b in 0 until cube) for (g in 0 until cube) for (r in 0 until cube) for (v in made.at(placed(r, 0), placed(g, 1), placed(b, 2))) out[i++] = v
                return CubeLut(title, cube, out)
            }
            fun curve(x: Float, channel: Int): Float {
                val at = ((x - low[channel]) / (high[channel] - low[channel])).coerceIn(0f, 1f) * (line - 1)
                val i = floor(at).toInt().coerceIn(0, line - 2)
                val a = values[i * 3 + channel]
                return a + (values[(i + 1) * 3 + channel] - a) * (at - i)
            }
            val top = (KeptCube - 1).toFloat()
            val out = FloatArray(KeptCube * KeptCube * KeptCube * 3)
            var i = 0
            for (b in 0 until KeptCube) for (g in 0 until KeptCube) for (r in 0 until KeptCube) {
                out[i++] = curve(r / top, 0)
                out[i++] = curve(g / top, 1)
                out[i++] = curve(b / top, 2)
            }
            return CubeLut(title, KeptCube, out)
        }
    }
}

internal fun rgbPng(width: Int, height: Int, rgb: ByteArray): ByteArray {
    val rows = ByteArray((width * 3 + 1) * height)
    for (y in 0 until height) rgb.copyInto(rows, y * (width * 3 + 1) + 1, y * width * 3, (y + 1) * width * 3)
    val deflater = Deflater(9)
    val packed = ByteArrayOutputStream()
    try {
        deflater.setInput(rows)
        deflater.finish()
        val buffer = ByteArray(16384)
        while (!deflater.finished()) packed.write(buffer, 0, deflater.deflate(buffer))
    } finally {
        deflater.end()
    }
    val out = ByteArrayOutputStream()
    val data = DataOutputStream(out)
    data.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
    fun chunk(type: String, body: ByteArray) {
        val named = type.toByteArray(Charsets.US_ASCII) + body
        data.writeInt(body.size)
        data.write(named)
        data.writeInt(CRC32().apply { update(named) }.value.toInt())
    }
    val head = ByteArrayOutputStream().also { DataOutputStream(it).apply { writeInt(width); writeInt(height); write(byteArrayOf(8, 2, 0, 0, 0)) } }
    chunk("IHDR", head.toByteArray())
    chunk("IDAT", packed.toByteArray())
    chunk("IEND", ByteArray(0))
    return out.toByteArray()
}

private fun cubeShader(size: Int, columns: Int): String = """
uniform shader image;
uniform shader lut;
uniform float strength;
uniform float exposure;
uniform float saturation;
float3 cell(float3 g) {
    float2 tile = float2(mod(g.z, $columns.0), floor(g.z / $columns.0 + 0.0001));
    return float3(lut.eval(tile * $size.0 + g.xy + 0.5).rgb);
}
float3 look(float3 c) {
    float3 g = clamp(c, 0.0, 1.0) * ${size - 1}.0;
    float3 a = min(floor(g), ${size - 2}.0);
    float3 f = g - a;
    float3 low = mix(mix(cell(a), cell(a + float3(1.0, 0.0, 0.0)), f.x), mix(cell(a + float3(0.0, 1.0, 0.0)), cell(a + float3(1.0, 1.0, 0.0)), f.x), f.y);
    float3 b = a + float3(0.0, 0.0, 1.0);
    float3 high = mix(mix(cell(b), cell(b + float3(1.0, 0.0, 0.0)), f.x), mix(cell(b + float3(0.0, 1.0, 0.0)), cell(b + float3(1.0, 1.0, 0.0)), f.x), f.y);
    return mix(low, high, f.z);
}
half4 main(float2 coord) {
    half4 src = image.eval(coord);
    if (src.a <= 0.0) return src;
    float3 own = float3(src.rgb) / float(src.a);
    float3 c = look(own * exp2(exposure));
    c = mix(float3(dot(c, float3(0.2126, 0.7152, 0.0722))), c, saturation);
    c = clamp(mix(own, c, strength), 0.0, 1.0);
    return half4(half3(c) * src.a, src.a);
}
""".trim()

internal fun cubeEffect(fileName: String, bytes: ByteArray): ByteArray {
    val read = CubeLut.parse(bytes.toString(Charsets.UTF_8))
    val lut = if (read.size > LargestCube) read.resized(KeptCube) else read
    val size = lut.size
    val columns = ceil(sqrt(size.toFloat())).toInt()
    val rows = (size + columns - 1) / columns
    val width = columns * size
    val rgb = ByteArray(width * rows * size * 3)
    for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
        val x = b % columns * size + r
        val y = b / columns * size + g
        for (channel in 0 until 3) {
            rgb[(y * width + x) * 3 + channel] = (lut.values[((b * size + g) * size + r) * 3 + channel].coerceIn(0f, 1f) * 255f).roundToInt().toByte()
        }
    }
    val base = fileName.substringAfterLast('/').substringBeforeLast('.').trim()
    val name = base.replace('_', ' ').trim().ifEmpty { lut.title ?: CubeAuthor }.take(60)
    val slug = base.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30).trim('-').ifEmpty { Integer.toHexString(name.hashCode()) }
    fun number(id: String, label: String, default: Double, min: Double, max: Double, percent: Boolean = false) = JSONObject()
        .put("id", id).put("label", label).put("type", "float").put("default", default).put("min", min).put("max", max).put("step", 0.01)
        .also { if (percent) it.put("percent", true) }
    return JSONObject()
        .put("id", "lut-$slug").put("name", name).put("category", "color").put("author", CubeAuthor)
        .put("description", lut.title?.takeIf { it != name }.orEmpty())
        .put("params", JSONArray()
            .put(number("strength", "Strength", 1.0, 0.0, 1.0, percent = true))
            .put(number("exposure", "Exposure Before", 0.0, -3.0, 3.0))
            .put(number("saturation", "Saturation", 1.0, 0.0, 2.0)))
        .put("images", JSONObject().put("lut", Base64.getEncoder().encodeToString(rgbPng(width, rows * size, rgb))))
        .put("sksl", cubeShader(size, columns))
        .toString().toByteArray(Charsets.UTF_8)
}

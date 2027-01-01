package app.absentmotion.effects

import app.absentmotion.model.XmlNode
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal const val GoldCreator = "Gold Motion"
private const val GoldPrefix = "gm.custom."
private const val BuiltInPrefix = "com.alightcreative."
private const val MostSettings = 32

private fun refuse(why: String, trouble: ShaderTrouble): Nothing = throw ShaderProblem(why, trouble)

internal fun effectSlug(text: String): String = text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).trim('-').ifEmpty { "fx-" + Integer.toHexString(text.hashCode()) }

internal fun goldEffectId(id: String): String? =
    if (id.startsWith(GoldPrefix)) AddedEffectPrefix + creatorSlug(GoldCreator) + "." + effectSlug(id.removePrefix(GoldPrefix)) else null

internal fun isForeignEffectFile(name: String): Boolean = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("xml", "fs", "frag", "glsl", "fsh", "isf", "shader", "txt")

private val EffectRoot = Regex("^\\s*(?:<\\?xml.*?\\?>)?\\s*(?:<!--.*?-->\\s*)*<effect[\\s>]", RegexOption.DOT_MATCHES_ALL)

internal fun looksForeignEffect(text: String): Boolean = text.removePrefix("\uFEFF").let { t ->
    EffectRoot.find(t) != null || Regex("\\bvoid\\s+main(Image)?\\s*\\(").containsMatchIn(t) || Regex("\\bvec4\\s+transition\\s*\\(").containsMatchIn(t)
}

internal fun foreignEffect(fileName: String, source: String): JSONObject {
    val text = source.removePrefix("\uFEFF")
    val base = fileName.substringAfterLast('/').substringBeforeLast('.').trim().ifEmpty { "Effect" }
    return when {
        EffectRoot.find(text) != null -> alightEffect(base, text)
        Regex("^\\s*/\\*\\s*\\{").containsMatchIn(text) && "\"INPUTS\"" in text || Regex("^\\s*/\\*\\s*\\{").containsMatchIn(text) && "ISFVSN" in text -> isfEffect(base, text)
        Regex("\\bvoid\\s+mainImage\\s*\\(").containsMatchIn(text) -> toyEffect(base, text)
        Regex("\\bvec4\\s+transition\\s*\\(").containsMatchIn(text) -> transitionEffect(base, text)
        Regex("\\bvoid\\s+main\\s*\\(").containsMatchIn(text) -> plainEffect(base, text)
        else -> refuse("there is no shader in the file", ShaderTrouble.NoShader)
    }
}

private class Settings {
    val params = JSONArray()
    val uniforms = ArrayList<String>()
    val swaps = LinkedHashMap<String, List<String>>()
    val setup = ArrayList<String>()
    val bounds = HashMap<String, Double>()
    var section: String? = null
    val loose = HashSet<String>()
    private val full: Boolean get() = params.length() >= MostSettings

    private fun tidy(v: Double): Number = if (v % 1.0 == 0.0 && abs(v) < 1e9) v.toInt() else (v * 1e6).roundToInt().let { if (abs(v) < 2000) it / 1e6 else v }
    private fun put(json: JSONObject) { section?.let { json.put("section", it.take(60)) }; params.put(json) }
    private fun name(id: String): String = ShaderTranslator.safeName(id).also { if (it != id) swaps[id] = listOf(it) }
    private fun plain(v: Double): String = v.toBigDecimal().toPlainString().let { if ('.' in it) it else "$it.0" }.let { if (v < 0) "($it)" else it }

    fun number(id: String, label: String, default: Double, min: Double?, max: Double?, step: Double = 0.01, angle: Boolean = false, percent: Boolean = false, slider: Boolean = true) {
        val low = minOf(min ?: -1e6, max ?: -1e6, default).let { if (min == null) -1e6 else it }
        val high = maxOf(min ?: 1e6, max ?: 1e6, default).let { if (max == null) 1e6 else it }
        if (full) { swaps[id] = tokensOf(plain(default)); return }
        val own = name(id)
        bounds[own] = high; bounds[id] = high
        uniforms += "uniform float $own;"
        put(JSONObject().put("id", own).put("label", label.take(60)).put("type", if (angle) "angle" else "float").put("default", tidy(default)).put("min", tidy(low)).put("max", tidy(high)).put("step", tidy(abs(step).coerceAtLeast(0.001)))
            .also { if (percent) it.put("percent", true); if (slider && !angle && min != null && max != null && high > low) it.put("slider", true) })
    }

    fun whole(id: String, label: String, default: Double, min: Double?, max: Double?) {
        number(id, label, default, min, max, 1.0)
        if (id !in swaps || swaps[id]?.size == 1 && uniforms.lastOrNull() == "uniform float ${swaps[id]?.first()};") swaps[id] = listOf("int", "(", "floor", "(", swaps[id]?.first() ?: id, "+", "0.5", ")", ")")
        else swaps[id] = listOf("int", "(") + swaps.getValue(id) + ")"
    }

    fun switch(id: String, label: String, default: Boolean) {
        if (full) { swaps[id] = listOf("$default"); return }
        val own = ShaderTranslator.safeName(id)
        uniforms += "uniform float $own;"
        swaps[id] = listOf("(", own, ">", "0.5", ")")
        put(JSONObject().put("id", own).put("label", label.take(60)).put("type", "switch").put("default", default))
    }

    fun choice(id: String, label: String, options: List<Pair<Int, String>>, default: Int) {
        if (options.isEmpty()) return
        val at = options.indexOfFirst { it.first == default }.coerceAtLeast(0)
        if (full) { swaps[id] = listOf("${options[at].first}"); return }
        val own = ShaderTranslator.safeName(id)
        uniforms += "uniform int $own;"
        if (options.indices.all { options[it].first == it }) { if (own != id) swaps[id] = listOf(own) } else {
            uniforms += "int ${own}_v;"
            uniforms += "int _ac_pick_$own(int k) { ${options.dropLast(1).withIndex().joinToString(" ") { (k, o) -> "if (k == $k) return ${o.first};" }} return ${options.last().first}; }"
            setup += "${own}_v = _ac_pick_$own($own);"
            swaps[id] = listOf("${own}_v")
        }
        put(JSONObject().put("id", own).put("label", label.take(60)).put("type", "choice").put("default", at).put("options", JSONArray(options.map { it.second.ifBlank { "${it.first}" }.take(40) })))
    }

    fun color(id: String, label: String, default: String) {
        val hex = default.trim().lowercase(Locale.ROOT).let { if (Regex("#[0-9a-f]{8}").matches(it)) it else if (Regex("#[0-9a-f]{6}").matches(it)) "#ff" + it.drop(1) else "#ffffffff" }
        if (full) {
            val c = listOf(3, 5, 7, 1).map { hex.substring(it, it + 2).toInt(16) / 255.0 }
            swaps[id] = tokensOf("vec4(${c.joinToString(",") { plain(it) }})")
            return
        }
        val own = name(id)
        uniforms += "layout(color) uniform float4 $own;"
        put(JSONObject().put("id", own).put("label", label.take(60)).put("type", "color").put("default", hex))
    }

    fun point(id: String, label: String, x: Double, y: Double, step: Double) {
        if (full) { swaps[id] = tokensOf("vec2(${plain(x)},${plain(y)})"); return }
        val own = name(id)
        uniforms += "uniform float2 $own;"
        put(JSONObject().put("id", own).put("label", label.take(60)).put("type", "point").put("default", JSONArray(listOf(tidy(x), tidy(y)))).put("step", tidy(step)))
    }

    fun vector(id: String, label: String, default: List<Double>, low: List<Double>, high: List<Double>, angle: Boolean = false, scale: String = "") {
        val parts = default.indices.map { k ->
            val one = "${id}_" + "xyzw"[k]
            number(one, "$label ${"XYZW"[k]}", default[k], low[k], high[k], angle = angle)
            swaps.remove(one) ?: listOf(one)
        }
        swaps[id] = (if (scale.isEmpty()) emptyList() else listOf("(")) + listOf("vec${default.size}", "(") + parts.flatMapIndexed { k, p -> if (k == 0) p else listOf(",") + p } + ")" + (if (scale.isEmpty()) emptyList() else listOf("*", scale, ")"))
    }

    private fun tokensOf(text: String): List<String> = Regex("[A-Za-z_]\\w*|\\d+\\.?\\d*(?:[eE][+-]?\\d+)?|[^\\s]").findAll(text).map { it.value }.toList()
}

private fun effectOf(key: String, name: String, author: String, category: String, description: String, settings: Settings, source: String, pictures: Set<String>, behind: Set<String> = emptySet()): JSONObject {
    val sksl = ShaderTranslator.translate(ShaderInput(source, settings.uniforms, settings.swaps, settings.setup, pictures, behind, settings.bounds))
    return JSONObject().put("id", effectSlug(key)).put("name", name.trim().take(80).ifEmpty { key }).put("author", author).put("category", category)
        .put("description", description.trim().take(400)).put("version", 1).put("params", settings.params).put("sksl", sksl)
}

private fun readable(id: String): String = id.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").replace('_', ' ').trim().replaceFirstChar { it.uppercase(Locale.ROOT) }

private fun category(tags: Iterable<String>): String {
    val words = tags.flatMap { it.lowercase(Locale.ROOT).split(Regex("[^\\p{L}0-9]+")) }.toSet()
    val sorts = listOf(
        "blur" to "blur desfoque focus foco bokeh", "3d" to "3d depth", "key" to "key matte wipe mask chroma transition", "color" to "color colour cor grade glow brilho light luz tint hue adjustment",
        "distort" to "distort warp glitch distortion wave onda liquid geometry", "procedural" to "procedural particles generator noise fire fogo smoke clouds", "drawing" to "stylize art drawing sketch halftone retro film analog pattern",
    )
    return sorts.firstOrNull { (_, names) -> names.split(' ').any { it in words } }?.first ?: "other"
}

private fun String?.real(): Double? = this?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }

private fun alightEffect(base: String, text: String): JSONObject {
    val root = XmlNode.parse(text.replace(Regex("&(?!(?:[A-Za-z]\\w*|#\\d+|#x[0-9A-Fa-f]+);)"), "&amp;"), 50_000)
    val id = (root["id"] ?: base).let { raw ->
        if (raw.length >= 8 && raw.length % 2 == 0 && raw.all { it in "0123456789abcdefABCDEF" }) String(raw.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), Charsets.UTF_8) else raw
    }
    if (id.startsWith(BuiltInPrefix)) refuse("it is one of Alight Motion's own effects, and the app already has its version of it", ShaderTrouble.BuiltIn)
    fun all(node: XmlNode): Sequence<XmlNode> = sequenceOf(node) + node.children.asSequence().flatMap { all(it) }
    val every = all(root).toList()
    val strings = every.filter { it.name == "locale" && (it["lang"] == null || it["lang"]?.startsWith("en") == true || it["lang"]?.startsWith("pt") == true) }
        .flatMap { it.children }.mapNotNull { s -> s["name"]?.let { it to s.text.trim() } }.toMap()
    fun said(ref: String?, fallback: String): String = when {
        ref == null -> fallback
        ref.startsWith("@string/") -> strings[ref.removePrefix("@string/")] ?: fallback
        ref.startsWith("@") -> fallback
        else -> ref
    }
    if (every.any { it.name == "passes" || it.name == "iterations" }) refuse("it needs several passes", ShaderTrouble.Passes)
    if (every.any { it.name == "script" }) refuse("it needs a script", ShaderTrouble.Script)
    val shaders = every.filter { it.name == "shader" }
    if (shaders.any { it["type"] == "vertex" }) refuse("it needs a vertex shader", ShaderTrouble.Vertex)
    val shader = shaders.singleOrNull() ?: refuse(if (shaders.isEmpty()) "there is no shader in the file" else "it has several shaders", if (shaders.isEmpty()) ShaderTrouble.NoShader else ShaderTrouble.Passes)
    val pictures = HashSet<String>()
    val behind = HashSet<String>()
    for (t in every.filter { it.name == "texture" }) when (t["srcType"]) {
        "comp" -> t["id"]?.let { behind += it }
        "buffer" -> refuse("it needs an extra buffer", ShaderTrouble.Passes)
        "image" -> refuse("it needs a picture that is not in the file", ShaderTrouble.Picture)
        else -> t["id"]?.let { pictures += it }
    }
    val settings = Settings()
    val holder = root.children.firstOrNull { it.name == "params" } ?: root
    for (node in holder.children.flatMap { if (it.name == "section") listOf(it) + it.children else listOf(it) }) {
        if (node.name == "section") { settings.section = said(node["text"] ?: node["label"], "").ifBlank { null }?.takeIf { !it.contains("CUSTOM FX", ignoreCase = true) }; continue }
        val own = node["id"] ?: continue
        val label = said(node["label"] ?: node["name"], readable(own)).ifBlank { readable(own) }
        val numbers = node["default"].orEmpty().split(',').map { it.real() ?: 0.0 }
        when (if (node.name == "param") node["type"] ?: "slider" else node.name) {
            "slider", "spinner", "float" -> {
                val whole = node["type"] == "integer"
                val low = node["min"].real(); val high = node["max"].real()
                settings.number(own, label, node["default"].real() ?: node["value"].real() ?: low ?: 0.0, low, high, max(node["step"].real() ?: 0.01, if (whole) 1.0 else 0.001), angle = node["type"] == "angle", percent = node["type"] == "percent", slider = node.name == "slider")
            }
            "switch" -> settings.switch(own, label, node["default"]?.trim().equals("true", ignoreCase = true))
            "selector", "menu" -> settings.choice(own, label, node.children.filter { it.name == "choice" || it.name == "menu" }.mapIndexed { k, c -> (c["value"].real()?.toInt() ?: k) to said(c["label"], "$k") }, node["default"].real()?.toInt() ?: 0)
            "color" -> settings.color(own, label, node["default"].orEmpty())
            "point" -> settings.point(own, label, numbers.getOrElse(0) { 0.0 }, numbers.getOrElse(1) { 0.0 }, node["step"].real() ?: 1.0)
            "xyz" -> settings.vector(own, label, List(3) { numbers.getOrElse(it) { 0.0 } }, List(3) { -1e6 }, List(3) { 1e6 }, angle = node["type"] == "rotate")
            "texture", "tip", "shader", "locale" -> Unit
            else -> refuse("the setting <${node.name}> is not supported", ShaderTrouble.Setting)
        }
    }
    settings.section = null
    val name = said(root["name"], readable(id.substringAfterLast('.')))
    val gold = id.startsWith("gm.")
    return effectOf(if (id.startsWith(GoldPrefix)) id.removePrefix(GoldPrefix) else id.substringAfterLast('.').ifBlank { base }, name, root["author"]?.takeIf { it.isNotBlank() && !gold } ?: GoldCreator,
        category(listOf(root["tags"].orEmpty(), root["category"].orEmpty(), name)), said(root["desc"], ""), settings, shader.text, pictures, behind)
}

private const val MixSetting = "fxMix"

private fun Settings.common(moving: Boolean) {
    section = null
    if (moving) number("fxSpeed", "Speed", 1.0, 0.0, 4.0)
    number(MixSetting, "Strength", 1.0, 0.0, 1.0, percent = true)
}

private fun words(source: String) = Regex("\\w+").findAll(withoutComments(source)).map { it.value }.toSet()

private fun Settings.tuned(source: String) {
    val lines = source.lines()
    val found = lines.mapNotNull { Regex("^\\s*#define\\s+(\\w+)\\s+\\(?(-?(?:\\d+\\.\\d*|\\.\\d+))f?\\)?\\s*(?://.*|/\\*.*)?$").matchEntire(it)?.destructured?.let { (n, v) -> n to v.toDouble() } }
    for ((name, value) in found.take(12)) {
        val word = Regex("\\b$name\\b")
        val fixed = lines.count { line -> word.containsMatchIn(line) && (Regex("\\b(const|for|while)\\b|\\[[^]]*\\b$name\\b|^\\s*#").containsMatchIn(line)) }
        if (fixed != 1 || lines.count { word.containsMatchIn(it) } < 2) continue
        val reach = if (value == 0.0) 1.0 else abs(value) * 3
        number(name, readable(name.lowercase(Locale.ROOT)), value, if (value < 0) -reach else 0.0, reach, if (reach > 20) 0.1 else 0.01)
        loose += name
    }
}

private fun withoutDefines(source: String, names: Set<String>): String =
    if (names.isEmpty()) source else source.lines().filterNot { line -> Regex("^\\s*#define\\s+(\\w+)\\b").find(line)?.groupValues?.get(1) in names }.joinToString("\n")

private fun toyEffect(base: String, source: String): JSONObject {
    val used = words(source)
    if ("mainSound" in used && "mainImage" !in used) refuse("it only makes sound", ShaderTrouble.Sound)
    val settings = Settings()
    settings.tuned(source)
    val mouse = "iMouse" in used
    if (mouse) settings.vector("fxPoint", "Point", listOf(0.5, 0.5), listOf(0.0, 0.0), listOf(1.0, 1.0))
    settings.common("iTime" in used || "iGlobalTime" in used || "iFrame" in used)
    val reads = (0..3).any { "iChannel$it" in used }
    if (!reads) settings.switch("fxCut", "Keep the layer's shape", true)
    val body = withoutDefines(source, settings.loose).replace(Regex("iChannelResolution\\s*\\[\\s*\\d\\s*]"), "vec3(acScreenSize, 1.0)").replace(Regex("iChannelTime\\s*\\[\\s*\\d\\s*]"), "acTime")
    val code = """
        #define iResolution vec3(acScreenSize, 1.0)
        #define iTime (acTime * fxSpeed)
        #define iGlobalTime (acTime * fxSpeed)
        #define iTimeDelta 0.0333
        #define iFrameRate 30.0
        #define iFrame int(acTime * fxSpeed * 30.0)
        #define iDate vec4(2026.0, 1.0, 1.0, acTime)
        #define iSampleRate 44100.0
        #define iMouse vec4(fxPoint * acScreenSize, fxPoint * acScreenSize)
    """.trimIndent() + "\n" + body + """

        void main() {
            vec4 _ac_own = texture2DCv(iChannel0, acScreenNorm);
            vec4 _ac_made = vec4(0.0, 0.0, 0.0, 1.0);
            mainImage(_ac_made, acScreenNorm * acScreenSize);
            float _ac_solid = ${if (reads) "_ac_own.a" else "fxCut ? _ac_own.a : 1.0"};
            gl_FragColor = mix(_ac_own, vec4(clamp(_ac_made.rgb, 0.0, 1.0) * _ac_solid, _ac_solid), fxMix);
        }
    """.trimIndent()
    return effectOf(base, readable(base), "Shadertoy", if (reads) category(listOf(base)) else "procedural", "", settings, code, (0..3).map { "iChannel$it" }.toSet())
}

private class Declared(val type: String, val name: String, val default: List<Double>, val note: String)

private fun declaredUniforms(source: String): List<Declared> = Regex("^\\s*uniform\\s+(?:(?:highp|mediump|lowp)\\s+)?(\\w+)\\s+(\\w+)\\s*(?:/\\*)?\\s*(?:=\\s*([^;*]+))?\\s*(?:\\*/)?\\s*;[ \\t]*(.*)$", RegexOption.MULTILINE).findAll(source).map { m ->
    val note = m.groupValues[4].trim().removePrefix("//").removePrefix("/*").removeSuffix("*/").trim()
    val value = m.groupValues[3].ifBlank { Regex("^=\\s*([^;/]+)").find(note)?.groupValues?.get(1).orEmpty() }
    val bare = value.replace(Regex("\\b[ib]?vec[234]\\b"), "")
    val numbers = if (value.trim() == "true") listOf(1.0) else if (value.trim() == "false") listOf(0.0) else Regex("-?\\d*\\.?\\d+(?:[eE][+-]?\\d+)?").findAll(bare).mapNotNull { it.value.toDoubleOrNull() }.toList()
    Declared(m.groupValues[1], m.groupValues[2], numbers, note)
}.toList()

private fun Settings.add(one: Declared) {
    val label = readable(one.name)
    fun high(v: Double) = if (v == 0.0) 1.0 else max(1.0, abs(v) * 3)
    when (one.type) {
        "float" -> (one.default.firstOrNull() ?: 0.5).let { number(one.name, label, it, if (it < 0) -high(it) else 0.0, high(it)) }
        "int" -> (one.default.firstOrNull() ?: 1.0).let { whole(one.name, label, it, if (it < 0) -high(it) else 0.0, max(10.0, high(it))) }
        "bool" -> switch(one.name, label, one.default.firstOrNull() == 1.0)
        "vec2", "vec3", "vec4", "ivec2" -> {
            val size = one.type.last().digitToInt()
            val own = List(size) { k -> one.default.getOrNull(k) ?: one.default.singleOrNull() ?: if (size > 2) 1.0 else 0.5 }
            if (size > 2 && own.all { it in 0.0..1.0 } && Regex("colou?r|tint|^bg|shadow", RegexOption.IGNORE_CASE).containsMatchIn(one.name)) {
                color(one.name, label, "#" + listOf(own.getOrElse(3) { 1.0 }, own[0], own[1], own[2]).joinToString("") { "%02x".format((it * 255).roundToInt()) })
                if (size == 3) swaps[one.name] = (swaps[one.name] ?: listOf(one.name)) + listOf(".", "rgb")
            } else {
                vector(one.name, label, own, own.map { if (it < 0) -high(it) else 0.0 }, own.map { high(it) })
                if (one.type == "ivec2") swaps[one.name] = listOf("ivec2", "(") + swaps.getValue(one.name) + ")"
            }
        }
        else -> refuse("the setting \"${one.name}\" (${one.type}) is not supported", ShaderTrouble.Setting)
    }
}

private fun transitionEffect(base: String, source: String): JSONObject {
    val settings = Settings()
    settings.number("progress", "Progress", 0.5, 0.0, 1.0, percent = true)
    for (one in declaredUniforms(source)) {
        if (one.type in setOf("sampler2D")) refuse("it needs the picture \"${one.name}\"", ShaderTrouble.Picture)
        if (one.name !in setOf("progress", "ratio")) settings.add(one)
    }
    settings.swaps["ratio"] = listOf("(", "acScreenSize", ".", "x", "/", "acScreenSize", ".", "y", ")")
    val code = "#define getFromColor(p) texture2DCv(_ac_from, (p))\n#define getToColor(p) texture2DCv(_ac_to, (p))\n" + source +
        "\nvoid main() { gl_FragColor = transition(acScreenNorm); }\n"
    val author = Regex("//\\s*Author\\s*:\\s*(.+)", RegexOption.IGNORE_CASE).find(source)?.groupValues?.get(1)?.trim()
    val told = Regex("//\\s*Description\\s*:\\s*(.+)", RegexOption.IGNORE_CASE).find(source)?.groupValues?.get(1)?.trim()
    return effectOf(base, readable(base), "GL Transitions", "key", listOfNotNull(told, author?.let { "By $it" }).joinToString(". "), settings, code, setOf("_ac_from"), setOf("_ac_to"))
}

private val TimeNames = setOf("time", "u_time", "uTime", "iTime", "iGlobalTime", "TIME")
private val SizeNames = setOf("resolution", "u_resolution", "uResolution", "iResolution", "viewportSize", "u_size", "texSize", "screenSize")

private fun plainEffect(base: String, source: String): JSONObject {
    val settings = Settings()
    val pictures = HashSet<String>()
    val defines = StringBuilder()
    val used = words(source)
    for (one in declaredUniforms(source)) when {
        one.type == "sampler2D" -> pictures += one.name
        one.name in TimeNames && one.type == "float" -> defines.append("#define ${one.name} (acTime * fxSpeed)\n")
        one.name in SizeNames -> defines.append("#define ${one.name} ${if (one.type == "vec3") "vec3(acScreenSize, 1.0)" else if (one.type == "vec4") "vec4(acScreenSize, 1.0, 1.0)" else "acScreenSize"}\n")
        one.name in setOf("mouse", "u_mouse", "uMouse", "iMouse") -> {
            settings.vector("fxPoint", "Point", listOf(0.5, 0.5), listOf(0.0, 0.0), listOf(1.0, 1.0))
            defines.append("#define ${one.name} ${if (one.type == "vec4") "vec4(fxPoint * acScreenSize, fxPoint * acScreenSize)" else "(fxPoint * acScreenSize)"}\n")
        }
        else -> settings.add(one)
    }
    settings.tuned(source)
    settings.common(TimeNames.any { it in used })
    val body = withoutDefines(source, settings.loose).replace(Regex("\\bvoid\\s+main\\s*\\(\\s*(void)?\\s*\\)"), "void _ac_inner()").replace(Regex("^\\s*uniform\\s+(?!.*sampler)[^;]+;", RegexOption.MULTILINE), "")
    val out = Regex("^\\s*(?:layout\\s*\\([^)]*\\)\\s*)?out\\s+(?:\\w+\\s+)?vec4\\s+(\\w+)\\s*;", RegexOption.MULTILINE).find(source)?.groupValues?.get(1) ?: "gl_FragColor"
    val from = pictures.firstOrNull() ?: "_ac_from".also { pictures += it }
    val code = defines.toString() + body + "\nvoid main() { _ac_inner(); vec4 _ac_own = texture2DCv($from, acScreenNorm); $out = mix(_ac_own, vec4(clamp($out.rgb, 0.0, 1.0) * ${if (pictures.contains("_ac_from")) "_ac_own.a" else "1.0"}, ${if (pictures.contains("_ac_from")) "_ac_own.a" else "clamp($out.a, 0.0, 1.0)"}), fxMix); }\n"
    return effectOf(base, readable(base), "GLSL", if ("_ac_from" in pictures) "procedural" else category(listOf(base)), "", settings, code, pictures)
}

private fun isfEffect(base: String, source: String): JSONObject {
    val start = source.indexOf("/*")
    val end = source.indexOf("*/", start)
    if (end < 0) refuse("its settings cannot be read", ShaderTrouble.Setting)
    val head = JSONObject(source.substring(start + 2, end))
    val body = source.substring(end + 2)
    if ((head.optJSONArray("PASSES")?.length() ?: 0) > 1 || (head.optJSONArray("PASSES")?.optJSONObject(0)?.length() ?: 0) > 0) refuse("it needs several passes", ShaderTrouble.Passes)
    if (head.has("IMPORTED")) refuse("it needs pictures that are not in the file", ShaderTrouble.Picture)
    if (Regex("^\\s*(varying|in)\\s+", RegexOption.MULTILINE).containsMatchIn(withoutComments(body))) refuse("it needs a vertex shader", ShaderTrouble.Vertex)
    val settings = Settings()
    val pictures = HashSet<String>()
    val behind = HashSet<String>()
    val inputs = head.optJSONArray("INPUTS") ?: JSONArray()
    for (i in 0 until inputs.length()) {
        val one = inputs.getJSONObject(i)
        val id = one.optString("NAME").ifBlank { null } ?: continue
        val label = one.optString("LABEL").ifBlank { readable(id) }
        fun real(key: String): Double? = one.opt(key)?.let { (it as? Number)?.toDouble() ?: (it as? Boolean)?.let { b -> if (b) 1.0 else 0.0 } }
        fun list(key: String): List<Double>? = one.optJSONArray(key)?.let { a -> List(a.length()) { a.optDouble(it, 0.0) } }
        when (one.optString("TYPE")) {
            "image" -> if (id == "endImage") behind += id else pictures += id
            "float" -> settings.number(id, label, real("DEFAULT") ?: real("MIN") ?: 0.0, real("MIN") ?: 0.0, real("MAX") ?: 1.0)
            "bool", "event" -> settings.switch(id, label, real("DEFAULT") == 1.0)
            "long" -> {
                val values = list("VALUES")?.map { it.toInt() }
                val names = one.optJSONArray("LABELS")
                if (values.isNullOrEmpty()) settings.whole(id, label, real("DEFAULT") ?: 0.0, real("MIN") ?: 0.0, real("MAX") ?: 10.0)
                else settings.choice(id, label, values.mapIndexed { k, v -> v to (names?.optString(k)?.ifBlank { null } ?: "$v") }, real("DEFAULT")?.toInt() ?: values[0])
            }
            "color" -> (list("DEFAULT") ?: listOf(1.0, 1.0, 1.0, 1.0)).let { c ->
                settings.color(id, label, "#" + listOf(c.getOrElse(3) { 1.0 }, c.getOrElse(0) { 1.0 }, c.getOrElse(1) { 1.0 }, c.getOrElse(2) { 1.0 }).joinToString("") { "%02x".format((it.coerceIn(0.0, 1.0) * 255).roundToInt()) })
            }
            "point2D" -> {
                val high = list("MAX"); val low = list("MIN") ?: listOf(0.0, 0.0)
                val d = list("DEFAULT") ?: listOf(0.5, 0.5)
                if (high != null) settings.vector(id, label, d, low, high)
                else settings.vector(id, label, d.map { it.coerceIn(0.0, 1.0) }, listOf(0.0, 0.0), listOf(1.0, 1.0), scale = "acScreenSize")
            }
            "audio", "audioFFT" -> refuse("it listens to sound", ShaderTrouble.Sound)
            else -> refuse("the setting \"$id\" is not supported", ShaderTrouble.Setting)
        }
    }
    val used = words(body)
    val reads = pictures.isNotEmpty()
    settings.common("TIME" in used || "FRAMEINDEX" in used)
    if (!reads) { settings.switch("fxCut", "Keep the layer's shape", true); pictures += "inputImage" }
    val from = if ("inputImage" in pictures) "inputImage" else pictures.first()
    val code = """
        #define IMG_THIS_PIXEL(a) texture2DCv(a, acScreenNorm)
        #define IMG_THIS_NORM_PIXEL(a) texture2DCv(a, acScreenNorm)
        #define IMG_NORM_PIXEL(a, b) texture2DCv(a, b)
        #define IMG_PIXEL(a, b) texture2DCv(a, (b) / acScreenSize)
        #define IMG_SIZE(a) acScreenSize
        #define _inputImage_imgRect vec4(0.0, 0.0, acScreenSize)
        #define isf_FragNormCoord acScreenNorm
        #define vv_FragNormCoord acScreenNorm
        #define isf_FragCoord gl_FragCoord
        #define RENDERSIZE acScreenSize
        #define TIME (acTime * fxSpeed)
        #define TIMEDELTA 0.0333
        #define FRAMEINDEX int(acTime * fxSpeed * 30.0)
        #define PASSINDEX 0
        #define DATE vec4(2026.0, 1.0, 1.0, acTime)
    """.trimIndent() + "\n" + body.replace(Regex("\\bvoid\\s+main\\s*\\(\\s*(void)?\\s*\\)"), "void _ac_inner()") + """

        void main() {
            _ac_inner();
            vec4 _ac_own = texture2DCv($from, acScreenNorm);
            vec4 _ac_made = clamp(gl_FragColor, 0.0, 1.0);
            _ac_made.rgb = min(_ac_made.rgb, vec3(1.0)) * ${if (reads) "1.0" else "_ac_made.a"};
            gl_FragColor = mix(_ac_own, _ac_made * ${if (reads) "1.0" else "(fxCut ? _ac_own.a : 1.0)"}, fxMix);
        }
    """.trimIndent()
    val tags = head.optJSONArray("CATEGORIES")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
    return effectOf(base, readable(base), "ISF", if (reads) category(tags + base) else "procedural", listOf(head.optString("DESCRIPTION"), head.optString("CREDIT").let { if (it.isBlank()) "" else "Credit: $it" }).filter { it.isNotBlank() }.joinToString(". "), settings, code, pictures, behind)
}

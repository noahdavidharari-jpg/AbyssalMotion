package app.absentmotion.effects

import kotlin.math.ceil

internal enum class ShaderTrouble { Unreadable, NoShader, Passes, Vertex, Script, Picture, Sound, BuiltIn, Setting }

internal class ShaderProblem(message: String, val trouble: ShaderTrouble = ShaderTrouble.Unreadable) : Exception(message)

private fun fail(why: String): Nothing = throw ShaderProblem(why)

private fun words(text: String): Set<String> = text.trim().split(Regex("\\s+")).toSet()

private val SkslReserved = words("""saturate unpremul toLinearSrgb fromLinearSrgb half half2 half3 half4 half2x2 half3x3 half4x4 float2 float3 float4
float2x2 float3x3 float4x4 int2 int3 int4 bool2 bool3 bool4 short short2 short3 short4 shader colorFilter blender sample eval inline
noinline pure readonly writeonly buffer workgroup es3 layout input output filter sampler ushort byte ubyte long double fixed interface
namespace union class typedef template this packed goto external superp extern cast sizeof static enum hvec dvec fvec round roundEven
trunc inverse transpose determinant sinh cosh tanh asinh acosh atanh isinf isnan modf outerProduct floatBitsToInt floatBitsToUint
intBitsToFloat uintBitsToFloat uint uint2 uint3 uint4 image coord screen layer fromLayer toLayer time duration orient main switch case default lerp""")
private val EngineNames = words("""image size time layer fromLayer toLayer imported content screen duration cycles orient paletteSize paletteSpread swatches
glyphCount glyphColumns glyphCell visible pixel sourceInset beat beatTime beatIndex coord cropped backdrop""")
private val Builtins = words("""radians degrees sin cos tan asin acos atan pow exp log exp2 log2 sqrt inversesqrt abs sign floor ceil fract mod min max
clamp mix step smoothstep length distance dot cross normalize faceforward reflect refract matrixCompMult lessThan lessThanEqual
greaterThan greaterThanEqual equal notEqual any all not dFdx dFdy fwidth""")
private val Types = words("""void bool int float vec2 vec3 vec4 bvec2 bvec3 bvec4 ivec2 ivec3 ivec4 mat2 mat3 mat4 float2 float3 float4 half half2 half3 half4
float2x2 float3x3 float4x4 int2 int3 int4 bool2 bool3 bool4""")
private val Qualifiers = words("highp mediump lowp precise invariant flat smooth noperspective")
private val Unsigned = mapOf("uint" to "int", "uvec2" to "ivec2", "uvec3" to "ivec3", "uvec4" to "ivec4")
private val Reads = setOf("texture2DCv", "texture2D", "texture", "texture2DLod", "textureLod", "texture2DLodEXT")
private val Samplers = setOf("sampler2D", "samplerExternalOES", "AC_ImageInfo")
private val Modern = mapOf(
    "round" to "floor((%s) + 0.5)", "trunc" to "(sign(%s) * floor(abs(%s)))", "sinh" to "((exp(%s) - exp(-(%s))) * 0.5)", "cosh" to "((exp(%s) + exp(-(%s))) * 0.5)",
    "tanh" to "(1.0 - 2.0 / (exp(2.0 * clamp(%s, -20.0, 20.0)) + 1.0))",
)

private val Token = Regex("""(\s+)|((?:\d+\.\d*|\.\d+|\d+)(?:[eE][+-]?\d+)?[fFuU]?)|([A-Za-z_]\w*)|(\+\+|--|\+=|-=|\*=|/=|%=|==|!=|<=|>=|&&|\|\||\^\^|<<=|>>=|<<|>>|&=|\|=|\^=|[-+*/%<>=!&|^~?:;,.(){}\[\]#])""")

private fun tokens(text: String): List<String> {
    val out = ArrayList<String>()
    var at = 0
    while (at < text.length) {
        val m = Token.matchAt(text, at) ?: fail("cannot read \"${text.substring(at, minOf(text.length, at + 20))}\"")
        at = m.range.last + 1
        if (m.groups[1] != null) continue
        out += if (m.groups[2] == null) m.value else {
            if (m.value.startsWith("0") && m.value.length > 1 && m.value[1] in "xX") fail("hexadecimal number")
            m.value.trimEnd('f', 'F', 'u', 'U').let { if (it.endsWith(".")) it + "0" else it }.let { if (it.startsWith(".")) "0$it" else it }
        }
    }
    return out
}

internal fun withoutComments(text: String): String = Regex("//[^\n]*|/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL).replace(text) { m ->
    "\n".repeat(m.value.count { it == '\n' }).ifEmpty { " " }
}

private val Name = Regex("[A-Za-z_]\\w*")
private val Digits = Regex("(?:\\d+\\.\\d*|\\.\\d+|\\d+)(?:[eE][+-]?\\d+)?")
private fun named(t: String) = Name.matches(t)
private fun number(t: String) = Digits.matches(t)

private class Macro(val params: List<String>?, val body: List<String>)

private class Sum(val toks: List<String>, val known: (String) -> Double?) {
    private var at = 0
    private fun peek() = toks.getOrNull(at)
    fun value(): Double? = runCatching { or().also { if (at != toks.size) return null } }.getOrNull()
    private fun or(): Double { var a = and(); while (peek() == "||") { at++; val b = and(); a = if (a != 0.0 || b != 0.0) 1.0 else 0.0 }; return a }
    private fun and(): Double { var a = compare(); while (peek() == "&&") { at++; val b = compare(); a = if (a != 0.0 && b != 0.0) 1.0 else 0.0 }; return a }
    private fun compare(): Double {
        var a = add()
        while (peek() in setOf("<", ">", "<=", ">=", "==", "!=")) {
            val op = toks[at++]; val b = add()
            a = if (when (op) { "<" -> a < b; ">" -> a > b; "<=" -> a <= b; ">=" -> a >= b; "==" -> a == b; else -> a != b }) 1.0 else 0.0
        }
        return a
    }
    private fun add(): Double { var a = times(); while (peek() == "+" || peek() == "-") a = if (toks[at++] == "+") a + times() else a - times(); return a }
    private fun times(): Double { var a = one(); while (peek() == "*" || peek() == "/") a = if (toks[at++] == "*") a * one() else a / one(); return a }
    private fun one(): Double {
        val t = toks[at++]
        return when {
            t == "(" -> or().also { check(toks[at++] == ")") }
            t == "-" -> -one()
            t == "+" -> one()
            t == "!" -> if (one() == 0.0) 1.0 else 0.0
            t == "float" || t == "int" -> one()
            number(t) -> t.toDouble()
            else -> known(t) ?: error(t)
        }
    }
}

private fun closing(toks: List<String>, at: Int): Int {
    val open = toks[at]
    val close = when (open) { "(" -> ")"; "[" -> "]"; else -> "}" }
    var depth = 0
    for (j in at until toks.size) {
        if (toks[j] == open) depth++ else if (toks[j] == close && --depth == 0) return j
    }
    fail("a $open is never closed")
}

private fun split(toks: List<String>, sep: String): List<List<String>> {
    val out = ArrayList<List<String>>()
    var cur = ArrayList<String>()
    var depth = 0
    for (t in toks) {
        if (t == "(" || t == "[" || t == "{") depth++ else if (t == ")" || t == "]" || t == "}") depth--
        if (t == sep && depth == 0) { out += cur; cur = ArrayList() } else cur += t
    }
    return out.apply { add(cur) }
}

private fun joined(parts: List<List<String>>): List<String> = parts.flatMapIndexed { i, p -> if (i == 0) p else listOf(",") + p }

private fun expand(toks: List<String>, macros: Map<String, Macro>, hide: Set<String> = emptySet()): List<String> {
    val out = ArrayList<String>()
    var i = 0
    while (i < toks.size) {
        val t = toks[i]
        val macro = if (t in hide) null else macros[t]
        if (macro == null) { out += t; i++; continue }
        if (out.size > 200_000) fail("it is too long")
        if (macro.params == null) { out += expand(macro.body, macros, hide + t); i++; continue }
        if (toks.getOrNull(i + 1) != "(") { out += t; i++; continue }
        val close = closing(toks, i + 1)
        val inside = toks.subList(i + 2, close)
        val args = (if (inside.isEmpty() && macro.params.size != 1) emptyList() else split(inside, ",")).map { expand(it, macros, hide) }
        if (args.size != macro.params.size) fail("the macro $t is called with ${args.size} values")
        val put = macro.body.flatMap { b -> macro.params.indexOf(b).let { k -> if (k < 0) listOf(b) else if (args[k].size == 1) args[k] else listOf("(") + args[k] + ")" } }
        out += expand(put, macros, hide + t)
        i = close + 1
    }
    return out
}

private fun preprocessed(source: String): List<String> {
    val macros = LinkedHashMap<String, Macro>()
    val out = ArrayList<String>()
    val part = StringBuilder()
    val stack = ArrayList<BooleanArray>()
    fun active() = stack.all { it[0] }
    fun flush() { if (part.isNotBlank()) out += expand(tokens(part.toString()), macros); part.setLength(0) }
    fun holds(text: String): Boolean {
        val toks = tokens(text)
        val ready = ArrayList<String>()
        var i = 0
        while (i < toks.size) {
            if (toks[i] != "defined") { ready += toks[i++]; continue }
            val name = if (toks.getOrNull(i + 1) == "(") toks[i + 2].also { i += 4 } else toks[i + 1].also { i += 2 }
            ready += if (name in macros) "1" else "0"
        }
        return (Sum(expand(ready, macros)) { 0.0 }.value() ?: fail("#if $text")) != 0.0
    }
    for (line in withoutComments(source.replace("\r\n", "\n").replace('\r', '\n').replace("\\\n", " ")).split('\n')) {
        val s = line.trim()
        if (!s.startsWith("#")) { if (active()) part.append(line).append('\n'); continue }
        val text = s.drop(1).trim()
        val word = text.takeWhile { it.isLetter() }
        val rest = text.drop(word.length).trim()
        when (word) {
            "ifdef", "ifndef" -> { flush(); val on = (rest.substringBefore(' ') in macros) == (word == "ifdef"); stack += booleanArrayOf(on, on) }
            "if" -> { flush(); val on = active() && holds(rest); stack += booleanArrayOf(on, on) }
            "elif" -> { flush(); val top = stack.removeLastOrNull() ?: fail("#elif"); val on = !top[1] && active() && holds(rest); stack += booleanArrayOf(on, top[1] || on) }
            "else" -> { flush(); val top = stack.removeLastOrNull() ?: fail("#else"); stack += booleanArrayOf(!top[1], true) }
            "endif" -> { flush(); stack.removeLastOrNull() }
            "define" -> if (active()) {
                flush()
                val m = Regex("([A-Za-z_]\\w*)(\\(([^)]*)\\))?\\s*(.*)").matchEntire(rest) ?: fail("#define $rest")
                macros[m.groupValues[1]] = Macro(if (m.groups[2] == null) null else m.groupValues[3].split(',').map { it.trim() }.filter { it.isNotEmpty() }, tokens(m.groupValues[4]))
            }
            "undef" -> if (active()) { flush(); macros.remove(rest.substringBefore(' ')) }
        }
    }
    flush()
    return out
}

private fun statementEnd(toks: List<String>, at: Int): Int {
    val t = toks.getOrNull(at) ?: fail("a statement is cut off")
    if (t == "{") return closing(toks, at) + 1
    if (t == "for" || t == "while") return statementEnd(toks, closing(toks, at + 1) + 1)
    if (t == "if") {
        val end = statementEnd(toks, closing(toks, at + 1) + 1)
        return if (toks.getOrNull(end) == "else") statementEnd(toks, end + 1) else end
    }
    if (t == "do") return closing(toks, statementEnd(toks, at + 1) + 1) + 2
    var depth = 0
    for (j in at until toks.size) {
        if (toks[j] == "(" || toks[j] == "[" || toks[j] == "{") depth++ else if (toks[j] == ")" || toks[j] == "]" || toks[j] == "}") depth--
        else if (toks[j] == ";" && depth == 0) return j + 1
    }
    fail("a statement has no end")
}

private class Loops(val consts: Map<String, Double?>, val bounds: Map<String, Double>) {
    private var count = 0

    private fun constant(toks: List<String>) = toks.isNotEmpty() && toks.all { number(it) || it in setOf("(", ")", "+", "-", "*", "/", "float", "int") || it in consts }
    private fun value(toks: List<String>): Double? = Sum(toks) { bounds[it] ?: consts[it] }.value()

    private fun plain(init: List<String>, cond: List<String>, inc: List<String>, body: List<String>): Boolean {
        if (init.size < 4 || init[0] !in setOf("int", "float") || init[2] != "=" || !constant(init.drop(3))) return false
        val name = init[1]
        if (cond.size < 3 || cond[0] != name || cond[1] !in setOf("<", "<=", ">", ">=", "==", "!=") || !constant(cond.drop(2))) return false
        val single = inc == listOf(name, "++") || inc == listOf("++", name) || inc == listOf(name, "--") || inc == listOf("--", name)
        if (!single && !(inc.size >= 3 && inc[0] == name && (inc[1] == "+=" || inc[1] == "-=") && constant(inc.drop(2)))) return false
        val changes = setOf("=", "+=", "-=", "*=", "/=", "++", "--")
        return body.indices.none { k -> body[k] == name && body.getOrNull(k - 1) != "." && (body.getOrNull(k + 1) in changes || body.getOrNull(k - 1) in setOf("++", "--")) }
    }

    private fun most(init: List<String>, cond: List<String>, inc: List<String>): Int {
        if (init.size >= 4 && init[2] == "=" && cond.size >= 3 && cond[0] == init[1] && (cond[1] == "<" || cond[1] == "<=")) {
            val start = value(init.drop(3)); val end = value(cond.drop(2).let { c -> split(c, "&&").first() })
            val step = if (inc == listOf(init[1], "++") || inc == listOf("++", init[1])) 1.0 else if (inc.size >= 3 && inc[1] == "+=") value(inc.drop(2)) else null
            if (start != null && end != null && step != null && step > 0) return (ceil((end - start) / step).coerceIn(-1.0, 4000.0).toInt() + 2).coerceAtLeast(1)
        }
        return 256
    }

    fun rewritten(toks: List<String>): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t == "do") {
                val end = statementEnd(toks, i + 1)
                val body = rewritten(toks.subList(i + 1, end))
                val close = closing(toks, end + 1)
                val k = "_ac_l${++count}"
                out += listOf("for", "(", "int", k, "=", "0", ";", k, "<", "256", ";", k, "++", ")", "{") + body + listOf("if", "(", "!", "(") + toks.subList(end + 2, close) + listOf(")", ")", "break", ";", "}")
                i = close + 2
            } else if (t == "while" || t == "for") {
                val close = closing(toks, i + 1)
                val head = if (t == "while") listOf(emptyList(), toks.subList(i + 2, close), emptyList()) else split(toks.subList(i + 2, close), ";")
                if (head.size != 3) fail("a for loop")
                val end = statementEnd(toks, close + 1)
                val body = rewritten(toks.subList(close + 1, end))
                val (init, cond, inc) = head
                out += if (t == "for" && plain(init, cond, inc, body)) listOf("for", "(") + init + ";" + cond + ";" + inc + ")" + body else bounded(init, cond, inc, body)
                i = end
            } else { out += t; i++ }
        }
        return out
    }

    private fun bounded(init: List<String>, cond: List<String>, inc: List<String>, body: List<String>): List<String> {
        val k = "_ac_l${++count}"
        return buildList {
            add("{")
            if (init.isNotEmpty()) { addAll(init); add(";") }
            addAll(listOf("for", "(", "int", k, "=", "0", ";", k, "<", "${most(init, cond, inc)}", ";", k, "++", ")", "{"))
            if (inc.isNotEmpty()) { addAll(listOf("if", "(", k, ">", "0", ")", "{")); for (part in split(inc, ",")) { addAll(part); add(";") }; add("}") }
            if (cond.isNotEmpty()) addAll(listOf("if", "(", "!", "(") + cond + listOf(")", ")", "break", ";"))
            addAll(if (body.firstOrNull() == "{") body else listOf("{") + body + "}")
            add("}"); add("}")
        }
    }
}

private fun plainArrays(toks: List<String>): List<String> {
    val out = ArrayList<String>()
    var i = 0
    while (i < toks.size) {
        val typed = toks[i] in Types && i + 8 < toks.size
        val size = if (typed && named(toks[i + 1]) && toks[i + 2] == "[") closing(toks, i + 2) else -1
        if (size > 0 && toks.getOrNull(size + 1) == "=" && toks.getOrNull(size + 2) == toks[i] && toks.getOrNull(size + 3) == "[") {
            if (out.lastOrNull() == "const") out.removeAt(out.size - 1)
            val bracket = closing(toks, size + 3)
            if (toks.getOrNull(bracket + 1) != "(") fail("an array")
            val end = closing(toks, bracket + 1)
            val items = split(toks.subList(bracket + 2, end), ",")
            val long = if (size == i + 3) listOf("${items.size}") else toks.subList(i + 3, size)
            out += listOf(toks[i], toks[i + 1], "[") + long + listOf("]", ";")
            items.forEachIndexed { n, item -> out += listOf(toks[i + 1], "[", "$n", "]", "=") + item + ";" }
            i = end + 2
            continue
        }
        out += toks[i++]
    }
    return out
}

private fun declared(toks: List<String>): Set<String> {
    val names = HashSet<String>()
    val before = Types + setOf("const", "in", "out", "inout")
    for (i in 1 until toks.size - 1) if (named(toks[i]) && toks[i] !in Types && toks[i - 1] in before && toks[i + 1] in setOf("(", "=", ";", ",", "[", ")")) names += toks[i]
    var depth = 0
    for (i in 0 until toks.size - 2) {
        if (toks[i] == "(" || toks[i] == "[") depth++ else if (toks[i] == ")" || toks[i] == "]") depth--
        if (depth == 0 && toks[i] == "," && named(toks[i + 1]) && toks[i + 2] in setOf("=", ";", ",", "[")) names += toks[i + 1]
    }
    return names
}

private fun constants(toks: List<String>): Map<String, Double?> {
    val out = HashMap<String, Double?>()
    for (i in 0 until toks.size - 4) if (toks[i] == "const" && (toks[i + 1] == "int" || toks[i + 1] == "float")) {
        for (one in split(toks.subList(i + 2, toks.subList(i, toks.size).indexOf(";") + i), ",")) if (one.size > 2 && one[1] == "=") out[one[0]] = Sum(one.drop(2)) { out[it] }.value()
    }
    return out
}

private class Spot(val start: Int, val close: Int, val end: Int)

private fun functions(toks: List<String>): Map<String, List<Spot>> {
    val found = LinkedHashMap<String, ArrayList<Spot>>()
    var i = 0
    var depth = 0
    while (i < toks.size) {
        if (depth == 0 && i + 2 < toks.size && named(toks[i]) && named(toks[i + 1]) && toks[i + 2] == "(") {
            val close = closing(toks, i + 2)
            if (toks.getOrNull(close + 1) == "{") {
                val end = closing(toks, close + 1) + 1
                found.getOrPut(toks[i + 1]) { ArrayList() } += Spot(i, close, end)
                i = end
                continue
            }
        }
        if (toks[i] == "{" || toks[i] == "(") depth++ else if (toks[i] == "}" || toks[i] == ")") depth--
        i++
    }
    return found
}

private fun picture(arg: List<String>, names: Set<String>): String? =
    arg.firstOrNull()?.takeIf { it in names && (arg.size == 1 || arg.size == 3 && arg[1] == "." && arg[2] == "texture") }

private fun withoutPictureArguments(toks: List<String>, pictures: Set<String>): List<String> {
    val all = functions(toks)
    class Taker(val spot: Spot, val at: List<Int>, val names: List<String>)
    val takers = all.mapNotNull { (name, spots) ->
        val spot = spots.first()
        val params = split(toks.subList(spot.start + 3, spot.close), ",")
        val at = params.indices.filter { k -> params[k].any { it in Samplers } }
        if (at.isEmpty()) null else name to Taker(spot, at, params.map { it.lastOrNull().orEmpty() })
    }.toMap()
    if (takers.isEmpty()) return toks
    val wanted = ArrayList<Pair<String, List<String>>>()
    fun calls(part: List<String>): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < part.size) {
            val taker = takers[part[i]]
            if (taker != null && part.getOrNull(i + 1) == "(" && out.lastOrNull() !in Types) {
                val close = closing(part, i + 1)
                val args = split(part.subList(i + 2, close), ",")
                val picked = if (args.size == taker.names.size) taker.at.map { picture(args[it], pictures) } else listOf(null)
                if (picked.all { it != null }) {
                    out += part[i] + "__" + picked.joinToString("__")
                    out += listOf("(") + joined(args.filterIndexed { k, _ -> k !in taker.at }.map { calls(it) }) + ")"
                    wanted += part[i] to picked.filterNotNull()
                    i = close + 1
                    continue
                }
            }
            out += part[i++]
        }
        return out
    }
    calls(toks)
    val made = LinkedHashMap<Pair<String, List<String>>, List<String>>()
    while (wanted.isNotEmpty()) {
        val one = wanted.removeAt(wanted.size - 1)
        if (one in made) continue
        val taker = takers.getValue(one.first)
        val params = split(toks.subList(taker.spot.start + 3, taker.spot.close), ",").filterIndexed { k, _ -> k !in taker.at }
        val swap = taker.at.map { taker.names[it] }.zip(one.second).toMap()
        made[one] = emptyList()
        made[one] = listOf(toks[taker.spot.start], one.first + "__" + one.second.joinToString("__"), "(") + joined(params) + calls(toks.subList(taker.spot.close, taker.spot.end).map { swap[it] ?: it })
    }
    val out = ArrayList<String>()
    var i = 0
    val starts = takers.entries.associate { it.value.spot.start to it.key }
    while (i < toks.size) {
        val name = starts[i]
        if (name == null) { out += toks[i++]; continue }
        made.filterKeys { it.first == name }.values.forEach { out += it }
        i = takers.getValue(name).spot.end
    }
    return calls(out).also { wanted.clear() }
}

internal class ShaderInput(
    val source: String, val uniforms: List<String>, val swaps: Map<String, List<String>>, val setup: List<String>,
    val pictures: Set<String>, val behind: Set<String> = emptySet(), val bounds: Map<String, Double> = emptyMap(), val flipped: Boolean = true,
)

internal object ShaderTranslator {
    fun safeName(raw: String): String = if (raw in SkslReserved || raw in EngineNames || raw in Builtins || raw in Types || raw.length > 2 && raw.startsWith("ac") && raw[2].isUpperCase()) raw + "_" else raw

    fun uses(source: String): Set<String> = preprocessed(source).toSet()

    fun translate(input: ShaderInput): String {
        val pictures = input.pictures.toMutableSet()
        val inputs = HashSet<String>()
        val outputs = HashSet<String>()
        var toks = preprocessed(input.source)
        toks = buildList {
            var i = 0
            while (i < toks.size) {
                if (toks[i] in Unsigned) { add(Unsigned.getValue(toks[i++])); continue }
                if (toks[i] == "precision") { while (toks[i] != ";") i++; i++ } else if (toks[i] in Qualifiers) i++ else add(toks[i++])
            }
        }
        toks = buildList {
            var i = 0
            var depth = 0
            while (i < toks.size) {
                val t = toks[i]
                if (t == "{" || t == "(") depth++ else if (t == "}" || t == ")") depth--
                if (depth == 0 && t == "layout" && toks.getOrNull(i + 1) == "(") { i = closing(toks, i + 1) + 1; continue }
                if (depth == 0 && t in setOf("in", "out", "varying", "attribute", "uniform") && i + 2 < toks.size) {
                    val end = toks.subList(i, toks.size).indexOf(";") + i
                    if (end < i) fail("$t has no end")
                    val names = toks.subList(i + 2, end).filter { named(it) }
                    if (t == "in" || t == "varying") inputs += names else if (t == "out") outputs += names
                    else if (toks[i + 1] in Samplers) pictures += names.filter { it !in input.behind }
                    i = end + 1
                    continue
                }
                add(t); i++
            }
        }
        val every = pictures + input.behind
        toks = withoutPictureArguments(toks, every)
        var reads = false
        var behind = false
        fun lookups(part: List<String>): List<String> = buildList {
            var i = 0
            while (i < part.size) {
                val t = part[i]
                if ((t in Reads || t == "texelFetch") && part.getOrNull(i + 1) == "(") {
                    val close = closing(part, i + 1)
                    val args = split(part.subList(i + 2, close), ",")
                    val from = picture(args[0], every) ?: fail("it reads the picture \"${args[0].joinToString("")}\"")
                    if (args.size < 2) fail("$t has no position")
                    val back = from in input.behind
                    if (back) behind = true else reads = true
                    add(if (back) "_ac_back" else "_ac_tex"); add("(")
                    if (t == "texelFetch") { addAll(listOf("(", "float2", "(") + lookups(args[1]) + listOf(")", "+", "0.5", ")", "/", "acScreenSize")) } else addAll(lookups(args[1]))
                    add(")")
                    i = close + 1
                } else if (t in every && part.getOrNull(i + 1) == "." && part.getOrNull(i + 2) == "size") { add("acScreenSize"); i += 3 }
                else if ((t == "getTexSize" || t == "textureSize") && part.getOrNull(i + 1) == "(") {
                    val close = closing(part, i + 1)
                    add("acScreenSize")
                    i = close + 1
                } else if (t in every && part.getOrNull(i - 1) != ".") fail("it uses the picture \"$t\" in a way that is not supported")
                else { add(t); i++ }
            }
        }
        toks = lookups(toks)
        if (toks.any { it in Samplers }) fail("it passes pictures around")
        val own = declared(toks)
        val made = functions(toks).keys
        val renames = own.filter { (it in SkslReserved || it in EngineNames) && it != "main" || it in Builtins && it in made }.associateWith { it + "_" }
        fun modern(part: List<String>): List<String> = buildList {
            var i = 0
            while (i < part.size) {
                val shape = if (part[i] in own) null else Modern[part[i]]
                if (shape != null && part.getOrNull(i + 1) == "(") {
                    val close = closing(part, i + 1)
                    val arg = modern(part.subList(i + 2, close))
                    for (bit in shape.replace("%s", " \u0001 ").split(' ')) if (bit == "\u0001") { add("("); addAll(arg); add(")") } else if (bit.isNotEmpty()) addAll(tokens(bit.replace("\u0001", "")))
                    i = close + 1
                } else add(part[i++])
            }
        }
        toks = modern(toks)
        val spots = functions(toks).values.flatten().sortedBy { it.start }
        val local = spots.map { declared(toks.subList(it.start + 1, it.end)) - toks[it.start + 1] }
        val outer = declared(buildList { var i = 0; for (spot in spots) { addAll(toks.subList(i, spot.start)); i = spot.end }; addAll(toks.subList(i, toks.size)) })
        toks = buildList {
            var at = 0
            for ((k, t) in toks.withIndex()) {
                if (k > 0 && toks[k - 1] == ".") { add(t); continue }
                while (at < spots.size && k >= spots[at].end) at++
                val hidden = t in outer || t in made || at < spots.size && k >= spots[at].start && t in local[at]
                val swap = input.swaps[t]
                when {
                    swap != null && !hidden && !(t in Builtins && toks.getOrNull(k + 1) == "(" && t !in made) -> addAll(swap)
                    t in renames -> add(renames.getValue(t))
                    t in outputs || t == "gl_FragColor" -> add("_ac_out")
                    t in inputs -> add("acScreenNorm")
                    t == "gl_FragCoord" -> add("_ac_fc")
                    t == "main" -> add("_ac_main")
                    t == "acShowGuides" && t !in own -> add("false")
                    t == "acProjectSize" && t !in own -> add("acScreenSize")
                    t == "iTime" && t !in own -> add("acTime")
                    t == "dFdx" || t == "dFdy" || t == "fwidth" -> add(if (t in own) t else "_ac_$t")
                    else -> add(t)
                }
            }
        }
        if ("_ac_main" !in toks) fail("it has no main function")
        toks = looked(lateGlobals(plainArrays(toks)))
        toks = Loops(constants(toks), input.bounds).rewritten(finished(toks))
        toks = wholeRemainders(toks)
        return built(input, toks, reads, behind)
    }

    private fun lateGlobals(toks: List<String>): List<String> {
        val out = ArrayList<String>()
        val later = ArrayList<String>()
        val steady = HashSet<String>()
        val rest = Builtins + Types + setOf("true", "false")
        var i = 0
        while (i < toks.size) {
            if (toks[i] == "{") { val end = closing(toks, i); out += toks.subList(i, end + 1); i = end + 1; continue }
            val at = if (toks[i] == "const") i + 1 else i
            if (toks.getOrNull(at) in Types && toks.getOrNull(at + 2) in setOf("=", ",", ";") && (i == 0 || toks[i - 1] == ";" || toks[i - 1] == "}")) {
                val end = at + toks.subList(at, toks.size).indexOf(";")
                for (one in split(toks.subList(at + 1, end), ",")) {
                    val loose = one.size > 2 && one.drop(2).withIndex().any { (k, t) -> named(t) && t !in rest && t !in steady && one[k + 1] != "." }
                    if (one.size > 2 && loose) { out += listOf(toks[at], one[0], ";"); later += one + ";" }
                    else { if (at > i) { out += "const"; steady += one[0] }; out += toks[at]; if (one.size > 2 && at == i) { out += listOf(one[0], ";"); later += one + ";" } else { out += one; out += ";" } }
                }
                i = end + 1
                continue
            }
            if (named(toks[i]) && toks[i] !in Types && toks.getOrNull(i + 1) == "[" && (i == 0 || toks[i - 1] == ";" || toks[i - 1] == "}")) {
                val end = i + toks.subList(i, toks.size).indexOf(";")
                later += toks.subList(i, end + 1)
                i = end + 1
                continue
            }
            out += toks[i++]
        }
        if (later.isEmpty()) return toks
        val main = out.indexOf("_ac_main")
        out.addAll(out.subList(main, out.size).indexOf("{") + main + 1, later)
        return out
    }

    private fun looked(toks: List<String>): List<String> {
        val arrays = LinkedHashMap<String, Pair<String, String>>()
        val steady = constants(toks)
        var i = 0
        while (i < toks.size) {
            if (toks[i] == "{") { i = closing(toks, i) + 1; continue }
            if (toks[i] in Types && toks.getOrNull(i + 2) == "[" && toks.getOrNull(i + 4) == "]" && toks.getOrNull(i + 5) == ";") arrays[toks[i + 1]] = toks[i] to toks[i + 3]
            i++
        }
        if (arrays.isEmpty()) return toks
        val needed = LinkedHashSet<String>()
        fun walk(part: List<String>): List<String> = buildList {
            var k = 0
            while (k < part.size) {
                if (part[k] in arrays && part.getOrNull(k + 1) == "[" && part.getOrNull(k - 1) !in Types) {
                    val close = closing(part, k + 1)
                    val index = part.subList(k + 2, close)
                    if (part.getOrNull(close + 1) != "=" && index.any { named(it) && it !in steady && it != "int" }) {
                        needed += part[k]
                        add("_ac_at_" + part[k]); add("("); addAll(walk(index)); add(")")
                        k = close + 1
                        continue
                    }
                }
                add(part[k++])
            }
        }
        val out = walk(toks).toMutableList()
        for (name in needed) {
            val (type, size) = arrays.getValue(name)
            val at = (0 until out.size - 1).first { out[it] == type && out[it + 1] == name } + 6
            out.addAll(at, listOf(type, "_ac_at_$name", "(", "int", "i", ")", "{", "for", "(", "int", "k", "=", "0", ";", "k", "<", size, ";", "k", "++", ")", "{", "if", "(", "k", "==", "i", ")", "return", name, "[", "k", "]", ";", "}", "return", name, "[", "0", "]", ";", "}"))
        }
        return out
    }

    private fun finished(toks: List<String>): List<String> {
        val out = ArrayList<String>()
        var i = 0
        for (spot in functions(toks).values.flatten().sortedBy { it.start }) {
            out += toks.subList(i, spot.end - 1)
            val type = toks[spot.start]
            var last = spot.close + 2
            var at = last
            while (at < spot.end - 1) { last = at; at = statementEnd(toks, at) }
            if (type != "void" && type in Types && toks[last] != "return") out += if (type == "bool") listOf("return", "false", ";") else listOf("return", type, "(", if (type == "int") "0" else "0.0", ")", ";")
            out += "}"
            i = spot.end
        }
        out += toks.subList(i, toks.size)
        return out
    }

    private fun wholeRemainders(toks: List<String>): List<String> {
        if ("%" !in toks && "%=" !in toks) return toks
        val out = ArrayList<String>(toks)
        while (true) {
            val at = out.indexOf("%")
            if (at < 0) break
            fun back(from: Int): Int {
                var i = from
                if (out[i] == ")" || out[i] == "]") { var d = 0; while (true) { if (out[i] == ")" || out[i] == "]") d++ else if (out[i] == "(" || out[i] == "[") d--; if (d == 0) break; if (--i < 0) fail("%") } ; if (i > 0 && (named(out[i - 1])) && out[i - 1] !in setOf("return", "if")) i-- }
                return if (i > 1 && out[i - 1] == ".") back(i - 2) else i
            }
            var start = back(at - 1)
            while (start > 1 && (out[start - 1] == "*" || out[start - 1] == "/")) start = back(start - 2)
            var end = at + 1
            if (out[end] == "-") end++
            if (named(out[end]) && out.getOrNull(end + 1) in setOf("(", "[")) end = closing(out, end + 1) else if (out[end] == "(") end = closing(out, end)
            while (out.getOrNull(end + 1) == ".") end += 2
            val a = out.subList(start, at).toList(); val b = out.subList(at + 1, end + 1).toList()
            val put = listOf("_ac_rest", "(") + a + "," + b + ")"
            repeat(end - start + 1) { out.removeAt(start) }
            out.addAll(start, put)
        }
        if ("%=" in out) fail("%=")
        return out
    }

    private val Globals = linkedMapOf(
        "acScreenSize" to "float2", "acScreenNorm" to "float2", "acPreviewSize" to "float2", "acTime" to "float", "acLayerSize" to "float2", "acLayerCenter" to "float2",
        "acLayerCenterNorm" to "float2", "acLayerNorm" to "float2", "acLayerPivot" to "float2", "acLayerToScreen" to "float4x4", "_ac_fc" to "float4",
    )

    private fun built(input: ShaderInput, toks: List<String>, reads: Boolean, behind: Boolean): String {
        val word = Regex("\\w+")
        val used = toks.toSet() + input.setup.flatMap { line -> word.findAll(line).map { it.value } }
        val layered = used.any { it.startsWith("acLayer") }
        val up = input.flipped
        val fy = if (up) "1.0 - " else ""
        val head = arrayListOf("uniform shader image;")
        if (behind) head += "uniform shader backdrop;"
        head += "uniform float4 screen;"
        if ("acTime" in used) head += "uniform float time;"
        if (layered) head += listOf("uniform float2 layer;", "uniform float3x3 fromLayer;", "uniform float3x3 toLayer;")
        head += input.uniforms
        head += "float4 _ac_out;"
        val globals = head.size
        if ("transpose4" in used) head += "float4x4 transpose4(float4x4 m) { return float4x4(m[0][0], m[1][0], m[2][0], m[3][0], m[0][1], m[1][1], m[2][1], m[3][1], m[0][2], m[1][2], m[2][2], m[3][2], m[0][3], m[1][3], m[2][3], m[3][3]); }"
        head += "float2 _ac_norm(float2 p) { return float2(p.x / screen.z, $fy(p.y / screen.w)); }"
        head += "float2 _ac_pixel(float2 uv) { return float2(uv.x, ${fy}uv.y) * screen.zw; }"
        if (reads) head += "float4 _ac_tex(float2 uv) { return float4(image.eval(screen.xy + clamp(_ac_pixel(uv), float2(0.5), screen.zw - 0.5))); }"
        if (behind) head += "float4 _ac_back(float2 uv) { return float4(backdrop.eval(screen.xy + clamp(_ac_pixel(uv), float2(0.5), screen.zw - 0.5))); }"
        if ("_ac_rest" in used) head += "int _ac_rest(int a, int b) { return a - a / b * b; }"
        for (name in listOf("dFdx", "dFdy", "fwidth")) if ("_ac_$name" in used) for (type in listOf("float", "float2", "float3")) head += "$type _ac_$name($type v) { return $type(${if (name == "fwidth") "1.5" else "1.0"} / min(screen.z, screen.w)); }"
        val main = arrayListOf("half4 main(float2 coord) {", "    float2 _ac_p = coord - screen.xy;", "    acScreenSize = screen.zw;")
        if ("acScreenNorm" in used) main += "    acScreenNorm = _ac_norm(_ac_p);"
        if ("acPreviewSize" in used) main += "    acPreviewSize = screen.zw;"
        if ("_ac_fc" in used) main += "    _ac_fc = float4(_ac_p.x, ${if (up) "screen.w - _ac_p.y" else "_ac_p.y"}, 0.5, 1.0);"
        if ("acTime" in used) main += "    acTime = time;"
        if (layered) {
            main += listOf("    float3 _ac_c = fromLayer * float3(layer * 0.5, 1.0);", "    float2 _ac_scale = float2(length(fromLayer[0].xy), length(fromLayer[1].xy));", "    acLayerSize = layer * _ac_scale;",
                "    acLayerCenter = _ac_c.xy / _ac_c.z - screen.xy;", "    acLayerPivot = acLayerCenter;", "    acLayerCenterNorm = _ac_norm(acLayerCenter);",
                "    float3 _ac_w = toLayer * float3(coord, 1.0);", "    acLayerNorm = (_ac_w.xy / _ac_w.z) / max(layer, float2(1.0));")
            if (up) main += "    acLayerNorm.y = 1.0 - acLayerNorm.y;"
            if ("acLayerToScreen" in used) {
                head += "float2 _ac_layerToNorm(float2 uv) { float3 a = fromLayer * float3(float2(uv.x, ${fy}uv.y) * layer, 1.0); return _ac_norm(a.xy / a.z - screen.xy); }"
                main += listOf("    float2 _ac_o = _ac_layerToNorm(float2(0.0));", "    float2 _ac_ex = _ac_layerToNorm(float2(1.0, 0.0)) - _ac_o;", "    float2 _ac_ey = _ac_layerToNorm(float2(0.0, 1.0)) - _ac_o;",
                    "    acLayerToScreen = float4x4(_ac_ex.x, _ac_ey.x, 0.0, _ac_o.x, _ac_ex.y, _ac_ey.y, 0.0, _ac_o.y, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0);")
            }
        }
        input.setup.mapTo(main) { "    $it" }
        main += listOf("    _ac_out = float4(0.0);", "    _ac_main();", "    return half4(clamp(_ac_out, 0.0, 1.0));", "}")
        val assigned = main.flatMap { line -> word.findAll(line).map { it.value } }.toSet()
        head.addAll(globals, Globals.filterKeys { it in used || it in assigned }.map { (name, type) -> "$type $name;" })
        return head.joinToString("\n") + "\n" + written(toks) + "\n" + main.joinToString("\n") + "\n"
    }

    private fun written(toks: List<String>): String {
        val out = StringBuilder()
        var prev = ""
        var inside = 0
        for (t in toks) {
            if (prev.isNotEmpty() && (named(prev) || number(prev)) && (named(t) || number(t))) out.append(' ')
            else if (prev == "-" && t == "-" || prev == "+" && t == "+" || prev == "-" && t == "--" || prev == "+" && t == "++") out.append(' ')
            out.append(t)
            if (t == "(") inside++ else if (t == ")") inside--
            if (inside == 0 && (t == ";" || t == "{" || t == "}")) out.append('\n')
            prev = t
        }
        return out.toString().trim()
    }
}

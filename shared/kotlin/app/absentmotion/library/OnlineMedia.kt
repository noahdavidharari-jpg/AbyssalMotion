package app.absentmotion.library

import app.absentmotion.ui.home.TrustedHttp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.text.Normalizer

enum class OnlineKind { Photo, Png, Drawing, Video, Sound, Texture }

/** one picture, clip or sound of a free library; [links] are tried in order, [lookup] asks the library for the file first */
class OnlineItem(
    val id: String, val title: String, val author: String, val licence: String, val thumb: String?, val links: List<String>,
    val page: String? = null, val kind: OnlineKind = OnlineKind.Photo, val width: Int = 0, val height: Int = 0, val seconds: Int = 0, val lookup: String? = null,
) {
    val needsCredit: Boolean get() = licence.isNotBlank() && FreeLicence.none { licence.contains(it, ignoreCase = true) }
    val credit: String get() = listOfNotNull(title.ifBlank { null }, author.ifBlank { null }, licence.ifBlank { null }, page).joinToString(" - ")

    private companion object { val FreeLicence = listOf("cc0", "public domain", "pdm", "nasa") }
}

class OnlinePage(val items: List<OnlineItem>, val more: Boolean)

internal class OnlineBusy : IOException()

private val OnlineHosts = setOf("api.openverse.org", "commons.wikimedia.org", "images-api.nasa.gov", "images-assets.nasa.gov", "api.polyhaven.com")
private const val MaxAnswer = 12 shl 20
private const val PageSize = 20
private const val TextureAge = 7L * 24 * 60 * 60 * 1000

internal fun enc(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

private fun plain(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

/** the free libraries are described in English, so common Portuguese words are searched in both */
internal fun englishWords(query: String, names: Map<String, String>): String? {
    val whole = plain(query)
    (names[whole] ?: OnlineWords[whole])?.let { return it }
    val words = whole.split(Regex("\\s+"))
    val made = words.filterNot { it in SmallWords }.map { w -> names[w] ?: OnlineWords[w] ?: w.removeSuffix("s").let { one -> names[one] ?: OnlineWords[one] } ?: w }
    return made.joinToString(" ").takeIf { it.isNotBlank() && it != whole }
}

private val SmallWords = setOf("de", "do", "da", "dos", "das", "com", "em", "no", "na", "um", "uma", "o", "a", "os", "as", "e", "para")

internal val OnlineWords: Map<String, String> = ("gato=cat;cachorro=dog;passaro=bird;cavalo=horse;peixe=fish;leao=lion;lobo=wolf;cobra=snake;borboleta=butterfly;coruja=owl;tigre=tiger;urso=bear;" +
    "flor=flower;rosa=rose;arvore=tree;folha=leaf;floresta=forest;montanha=mountain;praia=beach;mar=sea;oceano=ocean;rio=river;cachoeira=waterfall;lago=lake;deserto=desert;ilha=island;campo=field;jardim=garden;" +
    "ceu=sky;nuvem=cloud;sol=sun;lua=moon;estrela=star;espaco=space;galaxia=galaxy;planeta=planet;terra=earth;foguete=rocket;astronauta=astronaut;eclipse=eclipse;aurora=aurora;" +
    "chuva=rain;neve=snow;raio=lightning;trovao=thunder;vento=wind;tempestade=storm;nevoa=fog;neblina=fog;fogo=fire;fumaca=smoke;agua=water;gelo=ice;onda=wave;explosao=explosion;faisca=spark;" +
    "cidade=city;rua=street;estrada=road;predio=building;casa=house;castelo=castle;ponte=bridge;igreja=church;escola=school;quarto=bedroom;cozinha=kitchen;janela=window;porta=door;noite=night;dia=day;" +
    "carro=car;moto=motorcycle;bicicleta=bicycle;trem=train;aviao=airplane;barco=boat;navio=ship;caminhao=truck;onibus=bus;" +
    "homem=man;mulher=woman;menino=boy;menina=girl;crianca=child;pessoa=person;pessoas=people;mao=hand;olho=eye;rosto=face;cabelo=hair;coracao=heart;esqueleto=skeleton;caveira=skull;" +
    "comida=food;fruta=fruit;maca=apple;bolo=cake;cafe=coffee;pao=bread;pizza=pizza;sorvete=ice cream;" +
    "madeira=wood;metal=metal;pedra=rock;tijolo=brick;tecido=fabric;papel=paper;couro=leather;areia=sand;grama=grass;concreto=concrete;marmore=marble;ferrugem=rust;parede=wall;chao=floor;telhado=roof;ouro=gold;vidro=glass;plastico=plastic;asfalto=asphalt;musgo=moss;" +
    "musica=music;violao=guitar;piano=piano;bateria=drums;tambor=drum;passos=footsteps;palmas=applause;risada=laugh;grito=scream;sino=bell;buzina=horn;tiro=gunshot;vidro quebrando=glass breaking;multidao=crowd;batida=beat;susto=jump scare;" +
    "livro=book;relogio=clock;espelho=mirror;chave=key;dinheiro=money;telefone=phone;computador=computer;camera=camera;bola=ball;espada=sword;coroa=crown;anjo=angel;asa=wing;asas=wings;dragao=dragon;robo=robot;fantasma=ghost;" +
    "moldura=frame;textura=texture;fundo=background;seta=arrow;mancha=stain;tinta=paint;pincel=brush;adesivo=sticker;balao=balloon;" +
    "pôr do sol=sunset;por do sol=sunset;nascer do sol=sunrise;arco iris=rainbow;arco-iris=rainbow;papel velho=old paper;cachorro quente=hot dog").split(';').associate { it.substringBefore('=') to it.substringAfter('=') }

internal class OnlineMedia(private val cacheDir: File, private val http: () -> TrustedHttp = { linkHttp(timeout = 15_000) { standardHttps(it) && it.host?.lowercase() in OnlineHosts } }) {
    private fun ask(url: String): String = http().get(url, mapOf("Accept" to "application/json")) { response ->
        when (val code = response.responseCode) {
            HttpURLConnection.HTTP_OK -> response.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    if (out.size() > MaxAnswer) throw IOException("too large")
                }
                out.toString("UTF-8")
            }
            429 -> throw OnlineBusy()
            else -> throw IOException("$code")
        }
    }

    fun search(kind: OnlineKind, query: String, page: Int, names: Map<String, String> = emptyMap()): OnlinePage {
        val typed = query.trim()
        val english = englishWords(typed, names) ?: typed
        val both = if (english.equals(typed, true)) typed else "($typed OR $english)"
        return when (kind) {
            OnlineKind.Photo -> mixed({ openverse("images", english, page, "&category=photograph", kind) }, { commons("filetype:bitmap -filemime:png $both", page, kind) })
            OnlineKind.Png -> mixed({ commons("filemime:png $both", page, kind) }, { openverse("images", english, page, "&extension=png", kind) })
            OnlineKind.Drawing -> mixed({ openverse("images", english, page, "&category=illustration,digitized_artwork", kind) }, { commons("filetype:drawing $both", page, kind) })
            OnlineKind.Video -> mixed({ commons("filetype:video $both", page, kind) }, { nasa(english, page) })
            OnlineKind.Sound -> mixed({ openverse("audio", english, page, "", kind) }, { commons("filetype:audio $both", page, kind) })
            OnlineKind.Texture -> textures(english, page)
        }
    }

    private fun mixed(vararg sources: () -> OnlinePage): OnlinePage {
        val answers = arrayOfNulls<Result<OnlinePage>>(sources.size)
        sources.mapIndexed { i, source -> kotlin.concurrent.thread { answers[i] = runCatching(source) } }.forEach { it.join() }
        val good = answers.mapNotNull { it?.getOrNull() }
        if (good.isEmpty()) throw answers.mapNotNull { it?.exceptionOrNull() }.let { all -> all.firstOrNull { it is OnlineBusy } ?: all.firstOrNull() ?: IOException() }
        val items = ArrayList<OnlineItem>()
        for (i in 0 until good.maxOf { it.items.size }) good.forEach { page -> page.items.getOrNull(i)?.let(items::add) }
        return OnlinePage(items.distinctBy { it.links.firstOrNull() ?: it.id }, good.any { it.more })
    }

    private fun openverse(what: String, query: String, page: Int, more: String, kind: OnlineKind) =
        parseOpenverse(ask("https://api.openverse.org/v1/$what/?q=${enc(query)}&page=$page&page_size=$PageSize&license_type=commercial,modification$more"), page, kind)

    private fun commons(query: String, page: Int, kind: OnlineKind): OnlinePage {
        val info = if (kind == OnlineKind.Video || kind == OnlineKind.Sound) "&prop=videoinfo&viprop=url%7Cmime%7Csize%7Cextmetadata%7Cderivatives&viurlwidth=330&viextmetadatafilter=Artist%7CLicenseShortName"
            else "&prop=imageinfo&iiprop=url%7Cmime%7Csize%7Cextmetadata&iiurlwidth=330&iiextmetadatafilter=Artist%7CLicenseShortName"
        return parseCommons(ask("https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6&gsrlimit=$PageSize&gsroffset=${(page - 1) * PageSize}&gsrsearch=${enc(query)}$info"), kind)
    }

    private fun nasa(query: String, page: Int) = parseNasa(ask("https://images-api.nasa.gov/search?q=${enc(query)}&media_type=video&page=$page&page_size=$PageSize"))

    private fun textures(query: String, page: Int): OnlinePage {
        val kept = File(cacheDir, "online-textures.json")
        val text = kept.takeIf { it.isFile && System.currentTimeMillis() - it.lastModified() < TextureAge }?.let { runCatching { it.readText() }.getOrNull() }
            ?: runCatching { ask("https://api.polyhaven.com/assets?t=textures").also { answer -> JSONObject(answer); runCatching { kept.writeText(answer) } } }
                .getOrElse { problem -> kept.takeIf { it.isFile }?.readText() ?: throw problem }
        val all = parseTextures(text, query)
        return OnlinePage(all.drop((page - 1) * PageSize * 2).take(PageSize * 2), all.size > page * PageSize * 2)
    }

    /** the addresses to try for an item, asking its library first where the search does not say them */
    fun links(item: OnlineItem): List<String> = item.lookup?.let { address ->
        val answer = ask(address)
        if (item.kind == OnlineKind.Texture) textureFile(answer) else nasaFiles(answer)
    } ?: item.links
}

private fun JSONObject.text(name: String) = (opt(name) as? String).orEmpty()

private fun https(link: String) = if (link.startsWith("http://")) "https://" + link.removePrefix("http://") else link

private fun usable(link: String) = runCatching { URI(link) }.getOrNull()?.let { it.scheme == "https" && !it.host.isNullOrEmpty() } == true

internal fun parseOpenverse(text: String, page: Int, kind: OnlineKind): OnlinePage {
    val json = JSONObject(text)
    val results = json.optJSONArray("results") ?: JSONArray()
    val items = List(results.length()) { results.getJSONObject(it) }.mapNotNull { r ->
        val url = https(r.text("url")).takeIf(::usable) ?: return@mapNotNull null
        if (r.optBoolean("mature")) return@mapNotNull null
        val licence = r.text("license").let { if (it == "cc0" || it == "pdm") it.uppercase() else "CC ${it.uppercase()} ${r.text("license_version")}".trim() }
        OnlineItem("ov-${r.text("id")}", r.text("title"), r.text("creator"), licence, r.text("thumbnail").takeIf(::usable) ?: url.takeIf { kind != OnlineKind.Sound }, listOf(url),
            r.text("foreign_landing_url").ifBlank { null }, kind, r.optInt("width"), r.optInt("height"), r.optInt("duration") / 1000)
    }
    return OnlinePage(items, page < json.optInt("page_count"))
}

private val Tags = Regex("<[^>]*>")

internal fun parseCommons(text: String, kind: OnlineKind): OnlinePage {
    val json = JSONObject(text)
    json.optJSONObject("error")?.let { throw IOException(it.text("code")) }
    val pages = json.optJSONObject("query")?.optJSONArray("pages") ?: JSONArray()
    val items = List(pages.length()) { pages.getJSONObject(it) }.sortedBy { it.optInt("index") }.mapNotNull { p ->
        val info = (p.optJSONArray("imageinfo") ?: p.optJSONArray("videoinfo"))?.optJSONObject(0) ?: return@mapNotNull null
        val original = info.text("url").takeIf(::usable) ?: return@mapNotNull null
        val mime = info.text("mime")
        if (kind != OnlineKind.Video && kind != OnlineKind.Sound && mime in setOf("image/tiff", "image/vnd.djvu", "application/pdf", "image/x-xcf")) return@mapNotNull null
        val more = info.optJSONObject("extmetadata")
        fun meta(name: String) = more?.optJSONObject(name)?.text("value").orEmpty().replace(Tags, "").replace("&amp;", "&").replace(Regex("\\s+"), " ").trim()
        val smaller = if (kind == OnlineKind.Video) info.optJSONArray("derivatives")?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty()
            .filter { it.text("type").let { t -> "webm" in t || "mp4" in t } && it.optInt("height") in 360..1080 && usable(https(it.text("src"))) }
            .sortedByDescending { it.optInt("height") }.map { https(it.text("src")).substringBefore('?') } else emptyList()
        OnlineItem("wm-${p.optLong("pageid")}", p.text("title").removePrefix("File:").substringBeforeLast('.'), meta("Artist").take(80), meta("LicenseShortName"),
            info.text("thumburl").takeIf(::usable), (smaller.take(2) + original).distinct(), info.text("descriptionurl").ifBlank { null }, kind, info.optInt("width"), info.optInt("height"), info.optDouble("duration", 0.0).let { if (it.isFinite()) it.toInt() else 0 })
    }
    return OnlinePage(items, json.has("continue"))
}

internal fun parseNasa(text: String): OnlinePage {
    val all = JSONObject(text).getJSONObject("collection")
    val found = all.optJSONArray("items") ?: JSONArray()
    val items = List(found.length()) { found.getJSONObject(it) }.mapNotNull { r ->
        val data = r.optJSONArray("data")?.optJSONObject(0) ?: return@mapNotNull null
        val id = data.text("nasa_id").ifBlank { return@mapNotNull null }
        val links = r.optJSONArray("links")
        val thumb = links?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty().filter { it.text("render") == "image" }
            .let { all -> all.firstOrNull { "~thumb" in it.text("href") || "~small" in it.text("href") } ?: all.firstOrNull { it.text("rel") == "preview" } }?.text("href")?.let(::https)?.replace(" ", "%20")
        OnlineItem("na-$id", data.text("title"), "NASA", "NASA", thumb?.takeIf(::usable), emptyList(), "https://images.nasa.gov/details/${enc(id)}", OnlineKind.Video, lookup = "https://images-api.nasa.gov/asset/${enc(id)}")
    }
    val next = all.optJSONArray("links")?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty().any { it.text("rel") == "next" }
    return OnlinePage(items, next)
}

internal fun nasaFiles(text: String): List<String> {
    val items = JSONObject(text).getJSONObject("collection").optJSONArray("items") ?: JSONArray()
    val files = List(items.length()) { https(items.getJSONObject(it).text("href")).replace(" ", "%20") }.filter { it.endsWith(".mp4", true) }
    return listOf("~large", "~medium", "~orig", "~mobile", "~small", "").mapNotNull { size -> files.firstOrNull { size in it } }.distinct()
}

internal fun parseTextures(text: String, query: String): List<OnlineItem> {
    val json = JSONObject(text)
    val words = plain(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
    return json.keys().asSequence().mapNotNull { id ->
        val a = json.optJSONObject(id) ?: return@mapNotNull null
        if (a.optInt("type", 1) != 1) return@mapNotNull null
        fun list(name: String) = a.optJSONArray(name)?.let { l -> List(l.length()) { l.optString(it) } }.orEmpty()
        val about = (listOf(a.text("name"), id.replace('_', ' '), a.text("category")) + list("tags") + list("categories")).joinToString(" ").lowercase()
        if (words.any { it !in about }) return@mapNotNull null
        val rank = if (words.isNotEmpty() && words.all { it in a.text("name").lowercase() }) 1 else 0
        Triple(rank, a.optLong("download_count"), OnlineItem("ph-$id", a.text("name").ifBlank { id }, a.optJSONObject("authors")?.keys()?.asSequence()?.joinToString(", ").orEmpty(), "CC0",
            a.text("thumbnail_url").takeIf(::usable) ?: "https://cdn.polyhaven.com/asset_img/thumbs/$id.png?width=256&height=256", emptyList(), "https://polyhaven.com/a/$id", OnlineKind.Texture, lookup = "https://api.polyhaven.com/files/$id"))
    }.sortedWith(compareByDescending<Triple<Int, Long, OnlineItem>> { it.first }.thenByDescending { it.second }).map { it.third }.toList()
}

internal fun textureFile(text: String): List<String> {
    val json = JSONObject(text)
    val colour = json.keys().asSequence().firstOrNull { it.equals("Diffuse", true) } ?: json.keys().asSequence().firstOrNull { k -> listOf("diff", "col", "albedo").any { it in k.lowercase() } } ?: return emptyList()
    val sizes = json.optJSONObject(colour) ?: return emptyList()
    return listOf("2k", "4k", "1k").mapNotNull { sizes.optJSONObject(it)?.let { s -> s.optJSONObject("jpg") ?: s.optJSONObject("png") }?.text("url")?.takeIf(::usable) }
}

private val PinMeta = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
private val PinVideo = Regex("""https://v\d*\.pinimg\.com/videos/[\w./-]+?\.mp4""")
private val PinterestHost = Regex("""(?:[a-z0-9-]+\.)*pinterest\.(?:[a-z]{2,3}|com?\.[a-z]{2})|pin\.it""")

/** the clip and the picture that a pin's own page names for previews, without the other pins around it */
internal fun pinMedia(html: String): List<String> {
    fun tag(name: String) = PinMeta.findAll(html).map { it.value }.filter { Regex("""(?:property|name)\s*=\s*["']$name["']""", RegexOption.IGNORE_CASE).containsMatchIn(it) }
        .mapNotNull { Regex("""content\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.replace("&amp;", "&") }.toList()
    val clips = PinVideo.findAll(html.replace("\\u002F", "/").replace("\\/", "/")).map { it.value }.distinct().sortedByDescending { Regex("""/(\d+)p/""").find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }.take(1).toList()
    return (clips + tag("og:image") + tag("twitter:image:src") + tag("twitter:image")).map(::https)
        .filter { link -> runCatching { URI(link) }.getOrNull()?.let { it.scheme == "https" && it.host?.endsWith("pinimg.com") == true } == true }.distinctBy { it.substringAfterLast('/') }
}

internal fun fetchPin(link: String): List<String> = linkHttp(timeout = 15_000) { standardHttps(it) && PinterestHost.matches(it.host.orEmpty().lowercase()) }
    .get(link, mapOf("Accept" to "text/html", "Accept-Language" to "pt-BR,pt;q=0.9,en;q=0.5")) { response ->
        if (response.responseCode != HttpURLConnection.HTTP_OK) emptyList()
        else pinMedia(response.inputStream.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (out.size() < MaxAnswer) { val count = input.read(buffer); if (count < 0) break; out.write(buffer, 0, count) }
            out.toString("UTF-8")
        })
    }

private val PinSize = Regex("""^(https://i\.pinimg\.com)/(?:originals|\d+x(?:\d+)?(?:_RS)?)/(.+)\.(\w+)$""")
private val PixabaySize = Regex("""_(?:\d{3}|\d{2,3}x\d{2,3}|__\d+)(?=\.\w+$)""")

/** a page shows small copies of its pictures; these are the addresses of the large ones, best first */
internal fun largerPictures(link: String): List<String> {
    val plain = link.substringBefore('#')
    PinSize.matchEntire(plain.substringBefore('?'))?.let { m ->
        val (host, path, type) = m.destructured
        val types = (listOf(type) + listOf("jpg", "png", "gif", "webp")).distinct()
        return types.map { "$host/originals/$path.$it" } + "$host/736x/$path.$type" + plain
    }
    val host = runCatching { URI(plain) }.getOrNull()?.host?.lowercase().orEmpty()
    return when {
        host == "images.pexels.com" -> listOf(plain.substringBefore('?') + "?auto=compress&cs=tinysrgb&w=2560", plain.substringBefore('?'), plain)
        host == "images.unsplash.com" || host == "plus.unsplash.com" -> listOf(plain.substringBefore('?') + "?w=2400&q=85&fm=jpg", plain)
        host == "cdn.pixabay.com" -> listOf(plain.replace(PixabaySize, "_1280"), plain)
        host.endsWith("giphy.com") && "/media/" in plain -> listOf(plain.substringBefore('?').substringBeforeLast('/') + "/giphy.gif", plain)
        host.endsWith("wikimedia.org") && "/thumb/" in plain -> listOf(plain.replace("/thumb/", "/").substringBeforeLast('/'), plain)
        else -> listOf(plain)
    }.distinct()
}

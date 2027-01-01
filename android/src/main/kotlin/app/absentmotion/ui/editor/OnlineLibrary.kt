package app.absentmotion.ui.editor

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.absentmotion.R
import app.absentmotion.editor.EditorState
import app.absentmotion.export.MediaStoreExport
import app.absentmotion.library.MediaFiles
import app.absentmotion.library.OnlineBusy
import app.absentmotion.library.OnlineItem
import app.absentmotion.library.OnlineKind
import app.absentmotion.library.OnlineMedia
import app.absentmotion.library.enc
import app.absentmotion.library.fetchPin
import app.absentmotion.library.largerPictures
import app.absentmotion.media.ReadyModel
import app.absentmotion.media.readyModels
import app.absentmotion.platform.readAtMost
import app.absentmotion.ui.home.HomeIcons
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection

/** a link shared from another app, such as a pin, waiting for the library to open it */
object OnlineLink {
    var link by mutableStateOf<String?>(null)
    private val Pin = Regex("""https://(?:pin\.it|(?:[a-z]{2,3}\.)?pinterest\.[a-z.]{2,6})/\S+""", RegexOption.IGNORE_CASE)

    fun pin(text: String?): String? = text?.take(8192)?.let(Pin::find)?.value?.trimEnd('.', ',', ')', '"')

    fun take(text: String?): Boolean {
        link = pin(text) ?: return false
        return true
    }
}

internal const val OnlinePinterest = "Pinterest"
internal const val OnlineFree = "Photos"

private enum class OnlineShelf(@StringRes val label: Int, val kind: OnlineKind? = null) {
    Pinterest(R.string.online_pinterest), Photos(R.string.online_photos, OnlineKind.Photo), Pngs(R.string.online_png, OnlineKind.Png), Drawings(R.string.online_drawings, OnlineKind.Drawing),
    Videos(R.string.online_videos, OnlineKind.Video), Sounds(R.string.online_sounds, OnlineKind.Sound), Textures(R.string.online_textures, OnlineKind.Texture), Sites(R.string.online_sites),
}

private class Site(val name: String, val home: String, val find: (String) -> String)

private val Pinterest = Site("Pinterest", "https://br.pinterest.com/") { "https://br.pinterest.com/search/pins/?q=${enc(it)}" }
private val Sites = listOf(
    Site("Pexels", "https://www.pexels.com/pt-br/") { "https://www.pexels.com/pt-br/procurar/${enc(it)}/" },
    Site("Pixabay", "https://pixabay.com/pt/") { "https://pixabay.com/pt/images/search/${enc(it)}/" },
    Site("Unsplash", "https://unsplash.com/pt-br") { "https://unsplash.com/pt-br/s/fotografias/${enc(it)}" },
    Site("GIPHY", "https://giphy.com/") { "https://giphy.com/search/${enc(it)}" },
    Site("Google", "https://www.google.com/imghp") { "https://www.google.com/search?udm=2&q=${enc(it)}" },
    Site("Freesound", "https://freesound.org/") { "https://freesound.org/search/?q=${enc(it)}" },
)

private class Pick(val id: String, val links: List<String>, val item: OnlineItem? = null)

private object OnlineThumbs {
    private val kept = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>) = size > 140
    }
    private val lanes = Semaphore(6)

    fun known(link: String?): ImageBitmap? = link?.let { synchronized(kept) { kept["$it@360"] } }

    suspend fun load(link: String, side: Int = 360): ImageBitmap? = synchronized(kept) { kept["$link@$side"] } ?: lanes.withPermit {
        runInterruptible(Dispatchers.IO) {
            runCatching {
                if (link.startsWith("data:")) android.util.Base64.decode(link.substringAfter(','), android.util.Base64.DEFAULT)
                else mediaHttp().get(link) { r -> if (r.responseCode != HttpURLConnection.HTTP_OK) null else r.inputStream.use { it.readAtMost(MaxThumb) } }
            }.getOrNull()?.let { decode(it, side) }
        }
    }?.also { picture -> synchronized(kept) { kept["$link@$side"] = picture } }

    private fun decode(bytes: ByteArray, side: Int): ImageBitmap? = runCatching {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var step = 1
        while (maxOf(size.outWidth, size.outHeight) / (step * 2) >= side) step *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = step; inPreferredConfig = Bitmap.Config.ARGB_8888 })?.asImageBitmap()
    }.getOrNull()

    private const val MaxThumb = 12 shl 20
}

private var lastOnlineWords = ""

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnlineLibrary(state: EditorState, start: String) {
    val context = LocalContext.current
    val scope = LocalEditorScope.current
    val online = remember { OnlineMedia(context.cacheDir) }
    var shelf by remember { mutableStateOf(OnlineShelf.entries.firstOrNull { it.name == start } ?: OnlineShelf.Photos) }
    var words by remember { mutableStateOf(lastOnlineWords) }
    LaunchedEffect(words) { lastOnlineWords = words }
    LaunchedEffect(OnlineLink.link, words) { if (OnlineLink.link != null || OnlineLink.pin(words) != null) shelf = OnlineShelf.Pinterest }
    val asked = debounced(words, 800)
    val picks = remember { mutableStateListOf<Pick>() }
    var working by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableStateOf<OnlineItem?>(null) }
    var site by remember { mutableStateOf(Sites.first()) }
    val names by produceState(emptyMap<String, String>()) {
        value = withContext(Dispatchers.IO) { runCatching { readyModels(context.assets.open("models/index.json").use { it.readBytes().toString(Charsets.UTF_8) }).associate { ReadyModel.plain(it.name("pt")) to it.name("en").lowercase() } }.getOrDefault(emptyMap()) }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { onlineFolder(context).listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() } } }
    fun close() { state.onlineOpen = null }
    fun toggle(pick: Pick) { if (!picks.removeAll { it.id == pick.id }) picks += pick }
    fun say(text: Int) = Toast.makeText(context, context.getString(text), Toast.LENGTH_LONG).show()

    fun take(chosen: List<Pick>, gallery: Boolean) {
        if (working != null || chosen.isEmpty()) return
        scope.launch {
            val files = ArrayList<File>()
            try {
                chosen.forEachIndexed { i, pick ->
                    working = context.getString(R.string.online_getting, i + 1, chosen.size)
                    fetchPick(context, online, pick)?.let(files::add)
                }
                if (files.isEmpty()) { say(R.string.online_failed); return@launch }
                if (gallery) {
                    val saved = withContext(Dispatchers.IO) { files.count { file -> runCatching { saveToGallery(context, file) }.isSuccess } }
                    Toast.makeText(context, if (saved > 0) context.getString(R.string.online_saved, saved) else context.getString(R.string.online_failed), Toast.LENGTH_LONG).show()
                } else {
                    state.playing = false
                    close()
                    state.addEach(files.toList()) { file -> state.addPicked(context, Uri.fromFile(file), alwaysCopy = true) }
                    if (files.size < chosen.size) say(R.string.online_some_failed)
                }
                picks.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                say(R.string.online_failed)
            } finally { working = null }
        }
    }

    Box(Modifier.fillMaxSize().background(Am.TopBar).systemBarsPadding().imePadding()) {
        BackHandler { if (shown != null) shown = null else if (picks.isNotEmpty()) picks.clear() else close() }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(52.dp).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clickable(onClick = ::close), Alignment.Center) { Icon(ChromeIcons.Close, stringResource(R.string.action_close), Modifier.size(22.dp), tint = Am.OnDark) }
                SearchField(words, { words = it }, Modifier.weight(1f).height(40.dp), hint = stringResource(R.string.online_search))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp), Arrangement.spacedBy(6.dp)) {
                for (entry in OnlineShelf.entries) OnlineChip(stringResource(entry.label), entry == shelf) { shelf = entry }
            }
            val kind = shelf.kind
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (kind == null) {
                    val place = if (shelf == OnlineShelf.Pinterest) Pinterest else site
                    Column(Modifier.fillMaxSize()) {
                        if (shelf == OnlineShelf.Sites) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp), Arrangement.spacedBy(6.dp)) {
                            for (entry in Sites) OnlineChip(entry.name, entry === site, small = true) { site = entry }
                        }
                        androidx.compose.runtime.key(place) { SitePage(place, asked, picks, ::toggle, Modifier.fillMaxWidth().weight(1f)) }
                    }
                } else androidx.compose.runtime.key(kind) { Results(online, kind, asked, names, picks, ::toggle, { shown = it }) { words = it } }
            }
            val busy = working
            if (busy != null || picks.isNotEmpty()) Column(Modifier.fillMaxWidth().background(Am.Panel).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp)) {
                val credits = picks.mapNotNull { it.item?.takeIf(OnlineItem::needsCredit) }
                if (credits.isNotEmpty() && busy == null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { copyText(context, credits.joinToString("\n") { it.credit }) }.padding(vertical = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(ChromeIcons.Copy, null, Modifier.size(16.dp), tint = Am.Accent)
                    Text(stringResource(R.string.online_credit, credits.size), Modifier.weight(1f), color = Am.OnDarkDim, fontSize = 12.sp, lineHeight = 15.sp)
                }
                Row(Modifier.fillMaxWidth().height(42.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (busy != null) Text(busy, Modifier.weight(1f), color = Am.OnDark, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 1)
                    else {
                        Box(Modifier.size(42.dp).clip(CircleShape).background(Am.Button).clickable { picks.clear() }, Alignment.Center) { Icon(ChromeIcons.Close, stringResource(R.string.structure_cancel_selection), Modifier.size(18.dp), tint = Am.OnDark) }
                        OnlineAction(stringResource(R.string.online_save), HomeIcons.Download, Modifier.weight(1f), false) { take(picks.toList(), gallery = true) }
                        OnlineAction(stringResource(R.string.mediatab_add_picked, picks.size), ChromeIcons.Plus, Modifier.weight(1.3f), true) { take(picks.toList(), gallery = false) }
                    }
                }
            }
        }
        shown?.let { item -> ItemSheet(item, working != null, { shown = null }) { gallery -> shown = null; take(listOf(Pick(item.id, item.links, item)), gallery) } }
    }
}

private fun onlineFolder(context: Context) = app.absentmotion.platform.mediaInbox(context)

private suspend fun fetchPick(context: Context, online: OnlineMedia, pick: Pick): File? = runInterruptible(Dispatchers.IO) {
    val links = pick.item?.let { item -> runCatching { online.links(item) }.getOrDefault(item.links) } ?: pick.links
    links.firstNotNullOfOrNull { link -> if (Thread.currentThread().isInterrupted) throw InterruptedException() else runCatching { fetchMedia(link, onlineFolder(context), mediaHttp()) }.getOrNull() }
}

private fun saveToGallery(context: Context, file: File) {
    val type = when (file.extension.lowercase()) {
        "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "webp" -> "image/webp"; "gif" -> "image/gif"; "avif" -> "image/avif"; "svg" -> "image/svg+xml"; "bmp" -> "image/bmp"; "heic" -> "image/heic"; "heif" -> "image/heif"
        else -> MediaFiles.mime(file.name) ?: "application/octet-stream"
    }
    MediaStoreExport(context).save(null, file.name, type) { out -> file.inputStream().use { it.copyTo(out) } }
    file.delete()
}

private fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Abyssal Motion", text))
    Toast.makeText(context, context.getString(R.string.online_copied), Toast.LENGTH_SHORT).show()
}

@Composable
private fun OnlineChip(text: String, on: Boolean, small: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.height(if (small) 28.dp else 32.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Am.Accent else Am.Button).clickable(onClick = onClick).padding(horizontal = 13.dp), Alignment.Center) {
        Text(text, color = if (on) Am.OnAccent else Am.OnDark, fontSize = if (small) 12.sp else 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun OnlineAction(text: String, icon: ImageVector, modifier: Modifier, primary: Boolean, onClick: () -> Unit) {
    Row(modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).background(if (primary) Am.Accent else Am.Button).clickable(onClick = onClick).padding(horizontal = 10.dp), Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = if (primary) Am.OnAccent else Am.OnDark)
        Text(text, color = if (primary) Am.OnAccent else Am.OnDark, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun Modifier.checker(): Modifier = drawBehind {
    val cell = 7f * density
    drawRect(Color(0xFF2A4656))
    var y = 0
    while (y * cell < size.height) {
        var x = y % 2
        while (x * cell < size.width) { drawRect(Color(0xFF3B5B6D), Offset(x * cell, y * cell), Size(cell, cell)); x += 2 }
        y++
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnlineTile(thumb: String?, order: Int, see: Boolean, name: String, seconds: Int, onLong: () -> Unit, onClick: () -> Unit) {
    val picture by produceState(OnlineThumbs.known(thumb), thumb) { if (value == null && thumb != null) value = OnlineThumbs.load(thumb) }
    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(12.dp)).then(if (see) Modifier.checker() else Modifier.background(Am.Button)).combinedClickable(onLongClick = onLong, onClick = onClick), Alignment.Center) {
        val now = picture
        if (now != null) Image(now, name, Modifier.fillMaxSize().padding(if (see) 4.dp else 0.dp), contentScale = if (see) ContentScale.Fit else ContentScale.Crop)
        else Text(name, Modifier.padding(6.dp), color = Am.OnDarkDim, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (seconds > 0) Text("${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}", Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x99000000)).padding(horizontal = 4.dp), color = Color.White, fontSize = 10.sp)
        if (order > 0) {
            Box(Modifier.matchParentSize().border(2.5.dp, Am.Accent, RoundedCornerShape(12.dp)))
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).background(Am.Accent, CircleShape), Alignment.Center) { Text("$order", color = Am.OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@StringRes
private fun ideas(kind: OnlineKind): Int = when (kind) {
    OnlineKind.Photo -> R.string.online_ideas_photos
    OnlineKind.Png -> R.string.online_ideas_png
    OnlineKind.Drawing -> R.string.online_ideas_drawings
    OnlineKind.Video -> R.string.online_ideas_videos
    OnlineKind.Sound -> R.string.online_ideas_sounds
    OnlineKind.Texture -> R.string.online_ideas_textures
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Results(
    online: OnlineMedia, kind: OnlineKind, query: String, names: Map<String, String>, picks: List<Pick>, toggle: (Pick) -> Unit, show: (OnlineItem) -> Unit, suggest: (String) -> Unit,
) {
    val items = remember(query) { mutableStateListOf<OnlineItem>() }
    var page by remember(query) { mutableIntStateOf(1) }
    var more by remember(query) { mutableStateOf(true) }
    var loading by remember(query) { mutableStateOf(false) }
    var problem by remember(query) { mutableStateOf<Int?>(null) }
    var again by remember(query) { mutableIntStateOf(0) }
    val grid = rememberLazyGridState()
    val asks = query.isNotBlank() || kind == OnlineKind.Texture
    LaunchedEffect(query, page, again) {
        if (!asks) return@LaunchedEffect
        loading = true
        problem = null
        try {
            val found = runInterruptible(Dispatchers.IO) { online.search(kind, query, page, names) }
            val known = items.mapTo(HashSet()) { it.id }
            items += found.items.filter { known.add(it.id) }
            more = found.more && found.items.isNotEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = if (e is OnlineBusy) R.string.online_busy else R.string.online_offline
        } finally { loading = false }
    }
    val nearEnd by remember(query) { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= items.size - 8 } }
    LaunchedEffect(nearEnd, loading, items.size) { if (nearEnd && !loading && more && problem == null && items.isNotEmpty()) page++ }
    val player = remember { OnlineSound() }
    DisposableEffect(Unit) { onDispose { player.stop() } }
    if (!asks) {
        Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.online_ideas), color = Am.OnDarkDim, fontSize = 14.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (idea in stringResource(ideas(kind)).split(',')) OnlineChip(idea.trim(), false) { suggest(idea.trim()) }
            }
        }
        return
    }
    val sounds = kind == OnlineKind.Sound
    LazyVerticalGrid(if (sounds) GridCells.Adaptive(300.dp) else GridCells.Adaptive(108.dp), Modifier.fillMaxSize(), grid, PaddingValues(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items, key = { it.id }) { item ->
            val order = picks.indexOfFirst { it.id == item.id } + 1
            if (sounds) OnlineSoundRow(item, order, player, { show(item) }) { toggle(Pick(item.id, item.links, item)) }
            else OnlineTile(item.thumb, order, kind == OnlineKind.Png || kind == OnlineKind.Drawing, item.title, if (kind == OnlineKind.Video) item.seconds else 0, { show(item) }) { toggle(Pick(item.id, item.links, item)) }
        }
        item(key = "end", span = { GridItemSpan(maxLineSpan) }) {
            val trouble = problem
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (loading) Text(stringResource(R.string.online_searching), color = Am.OnDarkDim, fontSize = 13.sp)
                else if (trouble != null) {
                    Text(stringResource(trouble), color = Am.OnDarkDim, fontSize = 13.sp, textAlign = TextAlign.Center)
                    OnlineChip(stringResource(R.string.online_again), true) { again++ }
                } else if (items.isEmpty()) Text(stringResource(R.string.online_nothing), color = Am.OnDarkDim, fontSize = 13.sp, textAlign = TextAlign.Center)
            }
        }
    }
}

private class OnlineSound {
    var playing by mutableStateOf<String?>(null)
        private set
    private var player: MediaPlayer? = null

    fun toggle(id: String, link: String?) {
        val same = playing == id
        stop()
        if (same || link == null) return
        val next = MediaPlayer()
        player = next
        playing = id
        runCatching {
            next.setDataSource(link)
            next.setOnPreparedListener { if (player === it) it.start() }
            next.setOnCompletionListener { if (player === it) stop() }
            next.setOnErrorListener { it, _, _ -> if (player === it) stop(); true }
            next.prepareAsync()
        }.onFailure { stop() }
    }

    fun stop() {
        playing = null
        player?.let { old -> runCatching { old.release() } }
        player = null
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnlineSoundRow(item: OnlineItem, order: Int, player: OnlineSound, onLong: () -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(14.dp)).background(Am.Button).then(if (order > 0) Modifier.border(2.dp, Am.Accent, RoundedCornerShape(14.dp)) else Modifier)
        .combinedClickable(onLongClick = onLong, onClick = onClick).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val on = player.playing == item.id
        Box(Modifier.size(58.dp).clickable { player.toggle(item.id, item.links.lastOrNull()) }, Alignment.Center) { Icon(if (on) ChromeIcons.Pause else ChromeIcons.Play, stringResource(R.string.online_listen), Modifier.size(24.dp), tint = Am.Accent) }
        Column(Modifier.weight(1f)) {
            Text(item.title.ifBlank { stringResource(R.string.online_sounds) }, color = Am.OnDark, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(item.seconds.takeIf { it > 0 }?.let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }, item.author.ifBlank { null }, item.licence.ifBlank { null }).joinToString(" · "), color = Am.OnDarkDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (order > 0) Box(Modifier.size(22.dp).background(Am.Accent, CircleShape), Alignment.Center) { Text("$order", color = Am.OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun ItemSheet(item: OnlineItem, busy: Boolean, onClose: () -> Unit, onTake: (Boolean) -> Unit) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val large = remember(item) { item.thumb?.let { if ("/thumb/" in it && "px-" in it) it.replace(Regex("""/\d+px-"""), "/960px-") else it } }
    val picture by produceState(OnlineThumbs.known(item.thumb), item) { large?.let { link -> value = OnlineThumbs.load(link, 1080) ?: item.thumb?.let { OnlineThumbs.load(it) } ?: value } }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(interactionSource = null, indication = null, onClick = onClose), Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Am.Panel).clickable(interactionSource = null, indication = null) {}.padding(16.dp), Arrangement.spacedBy(10.dp)) {
            picture?.let { Image(it, item.title, Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(14.dp)).checker(), contentScale = ContentScale.Fit) }
            Text(item.title, color = Am.OnDark, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(item.author.ifBlank { null }, item.licence.ifBlank { null }, if (item.width > 0) "${item.width} x ${item.height}" else null).joinToString(" · "), color = Am.OnDarkDim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                OnlineChip(stringResource(R.string.online_copy_credit), false) { copyText(context, item.credit) }
                item.page?.let { page -> OnlineChip(stringResource(R.string.online_page), false) { runCatching { links.openUri(page) } } }
            }
            Row(Modifier.fillMaxWidth().alpha(if (busy) 0.4f else 1f), Arrangement.spacedBy(8.dp)) {
                OnlineAction(stringResource(R.string.online_save), HomeIcons.Download, Modifier.weight(1f), false) { onTake(true) }
                OnlineAction(stringResource(R.string.online_add), ChromeIcons.Plus, Modifier.weight(1f), true) { onTake(false) }
            }
        }
    }
}

private const val FindPictures = """(function(){var seen={},out=[];function add(u,w,h,y){if(!u||seen[u]||u.indexOf('blob:')==0)return;if((w&&w<90)||(h&&h<90))return;seen[u]=1;out.push([u,y])}
function best(i){var s=i.srcset||'';var top=i.currentSrc||i.src,max=0;s.split(/,\s+/).forEach(function(p){var q=p.trim().split(/\s+/),n=parseFloat(q[1]||'0');if(q[0]&&n>max){max=n;top=q[0]}});try{return new URL(top,location.href).href}catch(e){return top}}
document.querySelectorAll('img').forEach(function(i){var r=i.getBoundingClientRect();add(best(i),r.width,r.height,r.top)});
document.querySelectorAll('video').forEach(function(v){var r=v.getBoundingClientRect();[v.currentSrc,v.src].concat([].map.call(v.querySelectorAll('source'),function(s){return s.src})).forEach(function(u){add(u,r.width,r.height,r.top)});add(v.poster,r.width,r.height,r.top)});
var h=innerHeight;out.sort(function(a,b){function d(y){return y<-200?h-y:y}return d(a[1])-d(b[1])});return JSON.stringify(out.slice(0,240).map(function(o){return o[0]}))})()"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SitePage(site: Site, query: String, picks: List<Pick>, toggle: (Pick) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var back by remember { mutableStateOf(false) }
    var forward by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<String>?>(null) }
    val pick by androidx.compose.runtime.rememberUpdatedState { link: String -> toggle(Pick(link, largerPictures(link))) }
    DisposableEffect(Unit) { onDispose { web?.destroy(); web = null } }
    val outside = LocalUriHandler.current
    val pins = site === Pinterest
    fun address(words: String) = OnlineLink.pin(words) ?: if (words.isBlank()) site.home else site.find(words)
    val first = remember { OnlineLink.link ?: address(query) }
    var opened by remember { mutableStateOf(query) }
    LaunchedEffect(query, web) { if (web != null && query != opened) { opened = query; found = null; web?.loadUrl(address(query)) } }
    var pin by remember { mutableStateOf<String?>(null) }
    var fetching by remember { mutableStateOf(false) }
    LaunchedEffect(OnlineLink.link, query) {
        val shared = OnlineLink.link
        if (shared != null) { pin = shared; web?.loadUrl(shared); OnlineLink.link = null } else OnlineLink.pin(query)?.let { pin = it }
    }
    LaunchedEffect(pin) {
        val wanted = pin ?: return@LaunchedEffect
        fetching = true
        try {
            val media = runInterruptible(Dispatchers.IO) { runCatching { fetchPin(wanted) }.getOrDefault(emptyList()) }
            if (media.isNotEmpty()) {
                found = media
                if (picks.none { it.id == media.first() }) pick(media.first())
            } else Toast.makeText(context, context.getString(R.string.online_pin_open), Toast.LENGTH_LONG).show()
        } finally { fetching = false }
    }
    BackHandler(found != null || back) { if (found != null) found = null else web?.goBack() }
    Column(modifier) {
        if (pins && found == null) Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp)).background(Am.Panel).padding(10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Text(stringResource(if (fetching) R.string.online_pin_getting else R.string.online_pin_hint), Modifier.weight(1f), color = Am.OnDarkDim, fontSize = 12.sp, lineHeight = 15.sp)
            OnlineChip(stringResource(R.string.online_pin_app), true) { runCatching { outside.openUri(if (query.isBlank() || OnlineLink.pin(query) != null) "https://www.pinterest.com/" else "https://www.pinterest.com/search/pins/?q=${enc(query)}") } }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            AndroidView(factory = { base ->
                runCatching { WebView(base) }.getOrNull()?.apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setSupportMultipleWindows(false)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (request.url.host.equals("accounts.google.com", true)) { Toast.makeText(context, context.getString(R.string.online_google_blocked), Toast.LENGTH_LONG).show(); return true }
                            return request.url.scheme?.lowercase() !in setOf("https", "http")
                        }
                        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { back = view.canGoBack(); forward = view.canGoForward() }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
                    }
                    setDownloadListener { link, _, _, _, _ ->
                        if (link.startsWith("https://")) { if (picks.none { it.id == link }) pick(link); Toast.makeText(context, context.getString(R.string.online_picked), Toast.LENGTH_SHORT).show() }
                        else Toast.makeText(context, context.getString(R.string.online_failed), Toast.LENGTH_LONG).show()
                    }
                    setOnLongClickListener {
                        val hit = hitTestResult
                        val link = hit.extra
                        if ((hit.type == WebView.HitTestResult.IMAGE_TYPE || hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) && link != null && (link.startsWith("https://") || link.startsWith("data:image/"))) {
                            pick(link)
                            Toast.makeText(context, context.getString(R.string.online_picked), Toast.LENGTH_SHORT).show()
                            true
                        } else false
                    }
                    loadUrl(first)
                    web = this
                } ?: android.widget.TextView(base).apply { text = base.getString(R.string.help_unavailable); setPadding(48, 48, 48, 48) }
            }, modifier = Modifier.fillMaxSize())
            if (progress in 1..99) Box(Modifier.fillMaxWidth(progress / 100f).height(3.dp).background(Am.Accent))
            found?.let { shownLinks ->
                Column(Modifier.fillMaxSize().background(Am.TopBar).clickable(interactionSource = null, indication = null) {}) {
                    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clickable { found = null }, Alignment.Center) { Icon(ChromeIcons.Back, stringResource(R.string.topbar_back), Modifier.size(20.dp), tint = Am.OnDark) }
                        Text(stringResource(R.string.online_found, shownLinks.size), color = Am.OnDark, fontSize = 15.sp, maxLines = 1)
                    }
                    LazyVerticalGrid(GridCells.Adaptive(108.dp), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shownLinks, key = { it }) { link -> OnlineTile(link, picks.indexOfFirst { it.id == link } + 1, true, if (movingLink(link)) stringResource(R.string.online_videos) else "", 0, { pick(link) }) { pick(link) } }
                    }
                }
            }
        }
        if (found == null) Row(Modifier.fillMaxWidth().height(50.dp).background(Am.Panel).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            SiteButton(ChromeIcons.Undo, R.string.topbar_back, back) { web?.goBack() }
            SiteButton(ChromeIcons.Redo, R.string.online_forward, forward) { web?.goForward() }
            SiteButton(PanelIcons.Animate, R.string.online_reload, true) { web?.reload() }
            SiteButton(ChromeIcons.Trash, R.string.online_sign_out, true) {
                CookieManager.getInstance().removeAllCookies(null)
                android.webkit.WebStorage.getInstance().run {
                    // the 3D modeller keeps its scenes in the same place: those stay
                    getOrigins { all -> all?.keys?.forEach { origin -> if (!origin.toString().startsWith(app.absentmotion.StudioActivity.ORIGIN)) deleteOrigin(origin.toString()) } }
                }
                web?.clearCache(true)
                web?.loadUrl(site.home)
                Toast.makeText(context, context.getString(R.string.online_signed_out), Toast.LENGTH_SHORT).show()
            }
            OnlineAction(stringResource(R.string.online_take), HomeIcons.Download, Modifier.weight(1f).padding(start = 6.dp), true) {
                web?.evaluateJavascript(FindPictures) { answer ->
                    val links = runCatching { JSONArray(JSONArray("[$answer]").getString(0)) }.getOrNull()?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
                        .filter { it.startsWith("https://") || it.startsWith("data:image/") && it.length > 2000 && "svg" !in it.take(20) }.distinct()
                    if (links.isEmpty()) Toast.makeText(context, context.getString(R.string.online_none_here), Toast.LENGTH_LONG).show() else found = links
                }
            }
        }
    }
}

@Composable
private fun SiteButton(icon: ImageVector, @StringRes name: Int, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).alpha(if (enabled) 1f else 0.35f).clip(CircleShape).clickable(enabled = enabled, onClick = onClick), Alignment.Center) { Icon(icon, stringResource(name), Modifier.size(20.dp), tint = Am.OnDark) }
}

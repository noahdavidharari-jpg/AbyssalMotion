package app.absentmotion

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import android.util.Base64
import android.util.Log
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.absentmotion.editor.Studio
import app.absentmotion.editor.studioFileOf
import app.absentmotion.export.MediaStoreExport
import app.absentmotion.library.ProjectStore
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import org.json.JSONObject

/** the 3D modeller: a page that lives in the app and never touches the network */
class StudioActivity : ComponentActivity() {
    private var web: WebView? = null
    private lateinit var holder: FrameLayout
    private lateinit var ask: JSONObject
    private lateinit var out: File
    private var choosing: ValueCallback<Array<Uri>>? = null
    private var fails = 0

    private val pickMany = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { answer(it) }
    private val pickOne = registerForActivityResult(ActivityResultContracts.GetContent()) { answer(listOfNotNull(it)) }

    private fun answer(files: List<Uri>) {
        choosing?.onReceiveValue(files.toTypedArray())
        choosing = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        ask = runCatching { JSONObject(File(intent.getStringExtra(ASK).orEmpty()).readText()) }.getOrDefault(JSONObject())
        out = File(File(cacheDir, OUT), "${System.currentTimeMillis()}")
        out.mkdirs()
        holder = FrameLayout(this).apply { setBackgroundColor(Color.rgb(5, 14, 23)) }
        setContentView(holder)
        ViewCompat.setOnApplyWindowInsetsListener(holder) { view, insets ->
            val room = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(room.left, room.top, room.right, room.bottom)
            WindowInsetsCompat.CONSUMED
        }
        onBackPressedDispatcher.addCallback(this) { web?.evaluateJavascript("window.abyssalBack ? window.abyssalBack() : false") { done -> if (done != "true") finish() } ?: finish() }
        show()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun show() {
        val page = runCatching { WebView(this) }.getOrNull()
        if (page == null) {
            Toast.makeText(this, getString(R.string.studio_no_web), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        web = page
        page.setBackgroundColor(Color.rgb(5, 14, 23))
        page.overScrollMode = WebView.OVER_SCROLL_NEVER
        page.settings.run {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportZoom(false)
            textZoom = 100
        }
        page.addJavascriptInterface(Host(), "AbyssalHost")
        page.webViewClient = Pages()
        page.webChromeClient = Chrome()
        holder.addView(page, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        page.loadUrl(HOME)
    }

    override fun onPause() {
        web?.evaluateJavascript("window.abyssalKeep && window.abyssalKeep()", null)
        super.onPause()
    }

    override fun onDestroy() {
        choosing?.onReceiveValue(null)
        choosing = null
        holder.removeAllViews()
        web?.destroy()
        web = null
        if (out.list().isNullOrEmpty()) out.delete()
        super.onDestroy()
    }

    private inner class Chrome : WebChromeClient() {
        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            choosing?.onReceiveValue(null)
            choosing = callback
            val asked = params.acceptTypes.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
            val type = listOf("image", "video", "audio").firstOrNull { kind -> asked.isNotEmpty() && asked.all { it.startsWith("$kind/") } }?.let { "$it/*" } ?: "*/*"
            return runCatching { if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) pickMany.launch(type) else pickOne.launch(type) }.onFailure { answer(emptyList()) }.isSuccess
        }
    }

    private inner class Pages : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = !request.url.toString().startsWith(ROOT)

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val url = request.url.toString().substringBefore('#').substringBefore('?')
            val path = url.removePrefix(ROOT)
            if (url == path || ".." in path) return nothing(403)
            if (path == SCENE) return ask.optString("file").let(::File).takeIf { it.isFile }?.let { found("application/octet-stream", it.inputStream()) } ?: nothing(404)
            if (path == MODEL) {
                val copy = studioFileOf(this@StudioActivity, ask.optString("modelUri"), File(out, "opened.glb")) ?: return nothing(404)
                return found("model/gltf-binary", copy.inputStream())
            }
            val type = when (path.substringAfterLast('.')) {
                "html" -> "text/html"; "js" -> "text/javascript"; "wasm" -> "application/wasm"; "css" -> "text/css"; else -> "application/octet-stream"
            }
            return runCatching { found(type, assets.open("modeler/$path")) }.getOrElse { nothing(404) }
        }

        private fun found(type: String, body: java.io.InputStream) =
            WebResourceResponse(type, if (type.startsWith("text/")) "utf-8" else null, 200, "OK", mapOf("Cache-Control" to "no-cache"), body)

        private fun nothing(code: Int) = WebResourceResponse("text/plain", "utf-8", code, if (code == 404) "Not Found" else "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            Log.w(TAG, "the modeller stopped, crashed ${detail.didCrash()}")
            holder.removeView(view)
            view.destroy()
            if (web === view) web = null
            if (isFinishing || isDestroyed) return true
            Toast.makeText(this@StudioActivity, getString(R.string.studio_restarted), Toast.LENGTH_LONG).show()
            if (++fails > 2) finish() else show()
            return true
        }
    }

    /** called by the page from its own thread */
    inner class Host internal constructor() {
        private val open = ConcurrentHashMap<String, FileOutputStream>()
        private var count = 0

        private fun place(id: String): File = File(out, File(id).name)

        @JavascriptInterface
        fun info(): String = JSONObject().apply {
            for (key in listOf("project", "title", "w", "h", "fps", "scene", "saved", "name", "moves", "have", "layer", "looks")) if (ask.has(key)) put(key, ask.get(key))
            if (ask.has("file")) put("open", SCENE)
            if (ask.has("modelUri")) put("model", MODEL)
            if (!ask.has("project")) put("fresh", ProjectStore(applicationContext).newId())
        }.toString()

        @JavascriptInterface
        fun begin(name: String): String = synchronized(this) {
            val clean = name.map { if (it.isLetterOrDigit() && it.code < 128 || it in "._-") it else '_' }.joinToString("").takeLast(60).ifEmpty { "file" }
            val id = "${count++}-$clean"
            runCatching { open[id] = FileOutputStream(place(id)) }.onFailure { Log.e(TAG, "cannot write $id", it) }
            id
        }

        @JavascriptInterface
        fun chunk(id: String, text: String): Boolean = runCatching { open.getValue(id).write(Base64.decode(text, Base64.DEFAULT)) }.onFailure { Log.e(TAG, "cannot write $id", it) }.isSuccess

        @JavascriptInterface
        fun done(id: String): Boolean = runCatching { open.remove(id)!!.close() }.isSuccess

        @JavascriptInterface
        fun room(): Double = StatFs(out.path).availableBytes.toDouble()

        @JavascriptInterface
        fun save(id: String): Boolean = runCatching {
            val file = place(id)
            val name = file.name.substringAfter('-')
            val type = when (name.substringAfterLast('.').lowercase()) {
                "png" -> "image/png"; "mp4" -> "video/mp4"; "webm" -> "video/webm"; "zip" -> "application/zip"; else -> "application/octet-stream"
            }
            MediaStoreExport(applicationContext).save(null, name, type) { to -> file.inputStream().use { it.copyTo(to) } }
            file.delete()
        }.onFailure { Log.e(TAG, "cannot save $id", it) }.isSuccess

        @JavascriptInterface
        fun use(id: String) {
            val file = place(id)
            val project = ask.optString("project")
            val kept = File(File(cacheDir, MEDIA).apply { mkdirs() }, "${System.currentTimeMillis()}-${file.name.substringAfter('-')}")
            if (file.renameTo(kept)) runOnUiThread { Studio.hand(project, kept) }
        }

        @JavascriptInterface
        fun finish(made: String) {
            val scene = runCatching { JSONObject(made) }.getOrNull() ?: return
            if (ask.has("project")) scene.put("project", ask.getString("project"))
            runOnUiThread {
                Studio.hand(Studio.Made(out, scene))
                this@StudioActivity.finish()
            }
        }

        @JavascriptInterface
        fun close() = runOnUiThread { this@StudioActivity.finish() }
    }

    companion object {
        private const val TAG = "AMStudio"
        private const val ROOT = "https://appassets.androidplatform.net/modeler/"
        private const val HOME = ROOT + "index.html"
        private const val SCENE = "open/scene"
        private const val MODEL = "open/model.glb"
        private const val ASK = "ask"
        private const val OUT = "studio-out"
        private const val MEDIA = "studio-media"
        internal const val ORIGIN = "https://appassets.androidplatform.net"

        fun open(context: Context, ask: JSONObject = JSONObject()) {
            val app = context.applicationContext
            thread {
                val old = System.currentTimeMillis() - 86_400_000L
                for (name in listOf(OUT, MEDIA)) File(app.cacheDir, name).listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() }
            }
            val file = File(context.cacheDir, "studio-ask.json")
            file.writeText(ask.toString())
            context.startActivity(Intent(context, StudioActivity::class.java).putExtra(ASK, file.path).addFlags(if (context is android.app.Activity) 0 else Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

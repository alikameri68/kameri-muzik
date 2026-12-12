package com.kameri.muzik

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.util.Rational
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    companion object {
        const val HOST = "appassets.androidplatform.net"
        const val START = "https://$HOST/assets/www/index.html"
    }

    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private lateinit var lib: Library
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private lateinit var chrome: WebChromeClient
    private var fullView: View? = null
    private var fullCb: WebChromeClient.CustomViewCallback? = null
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var insetJs = ""
    private var lastPerm = ""
    @Volatile private var videoPlaying = false

    // ---------- izinler ----------
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        sendPerm(force = true)
    }
    private val legacyWriteLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cb = fileCb ?: return@registerForActivityResult
        fileCb = null
        val d = r.data
        val list = ArrayList<Uri>()
        if (r.resultCode == RESULT_OK && d != null) {
            val clip = d.clipData
            if (clip != null) for (i in 0 until clip.itemCount) list.add(clip.getItemAt(i).uri)
            else d.data?.let { list.add(it) }
        }
        cb.onReceiveValue(list.toTypedArray())
    }

    private fun mediaPerms(): Array<String> {
        val p = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= 33) {
            p.add(Manifest.permission.READ_MEDIA_AUDIO)
            p.add(Manifest.permission.READ_MEDIA_VIDEO)
            if (Build.VERSION.SDK_INT >= 34) p.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            p.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            p.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return p.toTypedArray()
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun permJson(): String {
        val o = JSONObject()
        if (Build.VERSION.SDK_INT >= 33) {
            o.put("audio", granted(Manifest.permission.READ_MEDIA_AUDIO))
            o.put(
                "video",
                when {
                    granted(Manifest.permission.READ_MEDIA_VIDEO) -> "all"
                    Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> "partial"
                    else -> "none"
                }
            )
            o.put("notif", granted(Manifest.permission.POST_NOTIFICATIONS))
            // Kullanıcı iki kez reddettiyse sistem artık sormaz; arayüz "Ayarları aç" gösterir.
            o.put("ask", shouldShowRequestPermissionRationale(Manifest.permission.READ_MEDIA_AUDIO) || !asked())
        } else {
            val g = granted(Manifest.permission.READ_EXTERNAL_STORAGE)
            o.put("audio", g); o.put("video", if (g) "all" else "none"); o.put("notif", true)
            o.put("ask", shouldShowRequestPermissionRationale(Manifest.permission.READ_EXTERNAL_STORAGE) || !asked())
        }
        return o.toString()
    }

    private fun asked() = getSharedPreferences("km", MODE_PRIVATE).getBoolean("asked", false)

    private fun sendPerm(force: Boolean) {
        val j = permJson()
        if (!force && j == lastPerm) return
        lastPerm = j
        js("window.KameriShell&&KameriShell.onLibraryPerm&&KameriShell.onLibraryPerm($j)")
    }

    // ---------- kitaplık değişince ----------
    private val libChanged = Runnable { js("window.KameriShell&&KameriShell.onLibraryChanged&&KameriShell.onLibraryChanged()") }
    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            main.removeCallbacks(libChanged)
            main.postDelayed(libChanged, 1500)
        }
    }

    private fun js(code: String) {
        main.post { try { web.evaluateJavascript(code, null) } catch (_: Exception) { } }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        lib = Library(applicationContext)

        root = FrameLayout(this)
        web = WebView(this)
        web.setBackgroundColor(ContextCompat.getColor(this, R.color.bg))
        root.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)

        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setSupportMultipleWindows(false)
        s.textZoom = 100
        s.cacheMode = WebSettings.LOAD_DEFAULT
        // İnternet radyolarının çoğu http:// yayın yapar; yalnız ses/görüntü için izin verilir.
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

        val loader = WebViewAssetLoader.Builder()
            .setDomain(HOST)
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
                val u = req.url
                if (u.host == HOST && u.path == "/net/get") return netGet(u.getQueryParameter("u"))
                if (u.host == HOST && (u.path ?: "").startsWith("/media/")) {
                    return lib.handle(u.path!!.removePrefix("/media/"), req.requestHeaders ?: emptyMap())
                }
                return loader.shouldInterceptRequest(u)
            }

            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                if (u.host == HOST) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: Exception) { }
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (insetJs.isNotEmpty()) view.evaluateJavascript(insetJs, null)
            }
        }

        chrome = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(emptyArray())
                fileCb = cb
                val i = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                if (p.mode == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                return try { fileLauncher.launch(i); true } catch (_: Exception) { fileCb = null; false }
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (fullView != null) { callback.onCustomViewHidden(); return }
                fullView = view; fullCb = callback
                root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                immersive(true)
            }

            override fun onHideCustomView() {
                fullView?.let { root.removeView(it) }
                fullView = null
                fullCb?.onCustomViewHidden(); fullCb = null
                immersive(false)
            }
        }
        web.webChromeClient = chrome

        // Sistem çubukları ve klavye: kenardan kenara çizim, boşluklar CSS'e aktarılır.
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, ins ->
            val d = resources.displayMetrics.density
            val bars = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = ins.getInsets(WindowInsetsCompat.Type.ime())
            root.setPadding(0, 0, 0, if (ime.bottom > bars.bottom) ime.bottom - bars.bottom else 0)
            val t = bars.top / d; val b = bars.bottom / d; val l = bars.left / d; val r = bars.right / d
            insetJs = "(function(s){s.setProperty('--safe-t','${t}px');s.setProperty('--safe-b','${b}px');" +
                "s.setProperty('--safe-l','${l}px');s.setProperty('--safe-r','${r}px')})(document.documentElement.style)"
            web.evaluateJavascript(insetJs, null)
            WindowInsetsCompat.CONSUMED
        }

        web.addJavascriptInterface(Bridge(), "Android")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    fullView != null -> chrome.onHideCustomView()
                    web.canGoBack() -> web.goBack()
                    // Uygulamayı kapatmak yerine arka plana al: müzik çalmaya devam etsin.
                    else -> moveTaskToBack(true)
                }
            }
        })

        Bus.sink = { cmd -> js("window.KameriShell&&KameriShell.onMedia('$cmd')") }

        contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        if (web.url == null) web.loadUrl(START)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        // Ayarlardan izin verilip dönüldüyse arayüz hemen taramaya başlasın.
        if (lastPerm.isNotEmpty()) sendPerm(force = false)
    }

    // Dikkat: web.onPause() bilerek çağrılmıyor; çağrılırsa arka planda müzik durur.

    /** Video oynarken ana ekrana dönülünce küçük pencereye (PiP) geç. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (videoPlaying && Build.VERSION.SDK_INT >= 26 &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            try {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            } catch (_: Exception) { }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        js("window.KameriShell&&KameriShell.onPip&&KameriShell.onPip($isInPictureInPictureMode)")
    }

    override fun onDestroy() {
        try { contentResolver.unregisterContentObserver(observer) } catch (_: Exception) { }
        Bus.sink = null
        if (isFinishing) Bus.service?.shutdown()
        root.removeAllViews()
        web.destroy()
        io.shutdown()
        super.onDestroy()
    }

    private fun immersive(on: Boolean) {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        if (on) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun lightColor(hex: String): Boolean = try {
        val c = Color.parseColor(hex)
        (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0 > 0.6
    } catch (_: Exception) { false }

    private fun decodeB64(b64: String): ByteArray {
        val clean = if (b64.startsWith("data:")) b64.substringAfter(',') else b64
        return Base64.decode(clean, Base64.DEFAULT)
    }

    private fun safeName(n: String) = n.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120).ifEmpty { "dosya" }

    /** window.Android — arayüzün çağırdığı yerel işlevler. Hepsi bağlayıcı iş parçacığında gelir. */
    inner class Bridge {
        @JavascriptInterface fun shellInfo(): String =
            JSONObject().put("app", "Kameri Muzik").put("ver", appVer()).put("sdk", Build.VERSION.SDK_INT)
                .put("library", true).toString()

        // ----- kitaplık -----
        @JavascriptInterface fun libraryPerm(): String = permJson().also { lastPerm = it }

        @JavascriptInterface fun requestLibrary() {
            main.post {
                val ask = JSONObject(permJson()).optBoolean("ask", true)
                getSharedPreferences("km", MODE_PRIVATE).edit().putBoolean("asked", true).apply()
                if (ask) permLauncher.launch(mediaPerms()) else openSettingsNow()
            }
        }

        @JavascriptInterface fun openAppSettings() { main.post { openSettingsNow() } }

        // ----- çalma durumu -----
        @JavascriptInterface fun mediaState(playing: Boolean, title: String?, sub: String?) {
            Bus.playing = playing; Bus.title = title ?: ""; Bus.sub = sub ?: ""
            main.post { PlaybackService.update(this@MainActivity) }
        }

        @JavascriptInterface fun mediaPos(pos: Double, dur: Double) {
            Bus.posMs = (pos * 1000).toLong()
            Bus.durMs = if (dur.isFinite() && dur > 0) (dur * 1000).toLong() else -1L
            Bus.posAt = SystemClock.elapsedRealtime()
            main.post { Bus.service?.refresh() }
        }

        @JavascriptInterface fun mediaVideo(playing: Boolean) { videoPlaying = playing }

        @JavascriptInterface fun mediaFav(fav: Boolean) {
            Bus.fav = fav
            main.post { Bus.service?.refresh() }
        }

        @JavascriptInterface fun mediaArt(dataUrl: String?) {
            if (dataUrl.isNullOrEmpty()) return
            io.execute {
                try {
                    val b = decodeB64(dataUrl)
                    val bmp: Bitmap? = BitmapFactory.decodeByteArray(b, 0, b.size)
                    if (bmp != null) { Bus.art = bmp; main.post { Bus.service?.refresh() } }
                } catch (_: Exception) { }
            }
        }

        @JavascriptInterface fun mediaStop() {
            Bus.playing = false; Bus.posMs = -1
            main.post { Bus.service?.shutdown() }
        }

        // ----- ekran -----
        @JavascriptInterface fun keepScreenOn(on: Boolean) {
            main.post {
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        @JavascriptInterface fun immersive(on: Boolean) { main.post { this@MainActivity.immersive(on) } }

        @JavascriptInterface fun setSystemBars(top: String?, bottom: String?) {
            main.post {
                val c = WindowInsetsControllerCompat(window, window.decorView)
                c.isAppearanceLightStatusBars = lightColor(top ?: "")
                c.isAppearanceLightNavigationBars = lightColor(bottom ?: "")
            }
        }

        @JavascriptInterface fun haptic(kind: String?) {
            main.post {
                web.performHapticFeedback(
                    if (kind == "long") HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.KEYBOARD_TAP
                )
            }
        }

        // ----- paylaş / kaydet -----
        @JavascriptInterface fun shareFile(b64: String, name: String, mime: String, text: String?): Boolean = try {
            val dir = File(cacheDir, "share").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val f = File(dir, safeName(name))
            f.writeBytes(decodeB64(b64))
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", f)
            val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!text.isNullOrEmpty()) i.putExtra(Intent.EXTRA_TEXT, text)
            main.post { startActivity(Intent.createChooser(i, null)) }
            true
        } catch (_: Exception) { false }

        @JavascriptInterface fun saveFile(b64: String, name: String, mime: String, dir: String?): String = try {
            val bytes = decodeB64(b64)
            val folder = if (dir == "Pictures") Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeName(name))
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/Kameri Muzik")
                }
                val coll = if (folder == Environment.DIRECTORY_PICTURES) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                else MediaStore.Downloads.EXTERNAL_CONTENT_URI
                val uri = contentResolver.insert(coll, cv) ?: throw IllegalStateException()
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IllegalStateException()
                "ok"
            } else {
                if (!granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
                    main.post { legacyWriteLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }
                    "perm"
                } else {
                    @Suppress("DEPRECATION")
                    val d = File(Environment.getExternalStoragePublicDirectory(folder), "Kameri Muzik").apply { mkdirs() }
                    File(d, safeName(name)).writeBytes(bytes)
                    "ok"
                }
            }
        } catch (_: Exception) { "err" }
    }

    /** Podcast akışı ve arama sonuçlarını, izin vermeyen (CORS) sitelerden aynı kökene aktarır. */
    private fun netGet(url: String?): WebResourceResponse {
        val h = mutableMapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store")
        fun fail(code: Int, msg: String) =
            WebResourceResponse("text/plain", "utf-8", code, msg, h, java.io.ByteArrayInputStream(ByteArray(0)))
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return fail(400, "Bad Request")
        return try {
            fun open(t: java.net.URL): java.net.HttpURLConnection {
                val c = t.openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 15000; c.readTimeout = 20000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "KameriMuzik/" + appVer())
                return c
            }
            var target = java.net.URL(url)
            var conn = open(target)
            var hops = 0
            while (conn.responseCode in 300..399 && hops < 5) {
                val loc = conn.getHeaderField("Location") ?: break
                target = java.net.URL(target, loc); conn.disconnect(); conn = open(target); hops++
            }
            if (conn.responseCode !in 200..299) return fail(502, "Bad Gateway")
            val out = java.io.ByteArrayOutputStream()
            conn.inputStream.use { inp ->
                val buf = ByteArray(16384); var total = 0
                while (true) { val n = inp.read(buf); if (n < 0) break; total += n; if (total > 8 * 1024 * 1024) break; out.write(buf, 0, n) }
            }
            val type = (conn.contentType ?: "text/plain").substringBefore(';').trim()
            conn.disconnect()
            WebResourceResponse(type, "utf-8", 200, "OK", h, java.io.ByteArrayInputStream(out.toByteArray()))
        } catch (_: Exception) { fail(502, "Bad Gateway") }
    }

    private fun appVer(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Exception) { "" }

    private fun openSettingsNow() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        } catch (_: Exception) { }
    }
}

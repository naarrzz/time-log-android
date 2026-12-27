package com.narzalcaide.timelog

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONException
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var dropHistory = false
    private val move by lazy {
        AddressMove(this) {
            dropHistory = true   // Back shouldn't land on the empty pages
            opening.start(START_URL)
        }
    }
    private lateinit var cover: Cover
    private lateinit var opening: Opening
    private lateinit var fresh: Fresh
    private lateinit var root: View
    private lateinit var look: PageLook
    private lateinit var native: NativeScreens
    private var pageReady = false
    private var toSave: String? = null
    /** The look picked in Settings. Null: it follows the phone. */
    private var pageColor: Int? = null
    var english = false
        private set
    /** The page's background now. */
    val pageNow get() = pageColor ?: getColor(R.color.page)
    /** When the app last left the front. */
    private var leftAt = 0L
    private var healTried = false
    private val queued = mutableListOf<String>()
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) LiveNotification.sync(this, Store.load(this))
    }

    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        fileCallback = null
    }

    private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val text = toSave
        toSave = null
        if (uri == null || text == null) return@registerForActivityResult
        val ok = try {
            contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
        } catch (_: IOException) {
            false
        }
        Toast.makeText(this, if (ok) R.string.backup_saved else R.string.backup_failed, Toast.LENGTH_SHORT).show()
    }

    /** Closes what's open on the page, then goes to its first tab, then leaves the app (it stays open behind the home screen). */
    private val back = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (web.canGoBack()) return web.goBack()   // from a page like Privacy
            if (!pageReady) { moveTaskToBack(true); return }
            web.evaluateJavascript("!!(window.timeLogLook && timeLogLook.back() || window.timeLogBack && timeLogBack())") { if (it != "true") moveTaskToBack(true) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false   // the page has its own blur there
        setContentView(R.layout.activity_main)

        root = findViewById(R.id.root)
        web = findViewById(R.id.web)
        cover = Cover(findViewById(R.id.cover), getSystemService(ConnectivityManager::class.java)) { load() }
        opening = Opening(web, cover, known = Store.load(this) != null)
        fresh = Fresh(web, START_URL, idle = { fileCallback == null && toSave == null && native.idle }, old = { native.old }) { cover.back(); load() }
        look = PageLook(root, web)
        native = NativeScreens(this, root as FrameLayout, web) { question, en -> sure(question, en) }
        native.onCover = { look.over = native.over; look.covered = native.covers }
        native.fastest()
        if (Updater.AVAILABLE) native.updates { Updater.checkNow(this) }
        if (savedInstanceState == null) Updater.opened()
        paint(getColor(R.color.page))
        // The page never hears of these from Android itself: newer WebViews tell it and older ones don't (PageLook does).
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            look.insets(insets)
            native.insets(insets)
            WindowInsetsCompat.CONSUMED
        }

        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        // The Backup button makes its file inside the page (a blob: address), so the page is asked for the text.
        web.setDownloadListener { url, _, _, _, _ -> if (url.startsWith("blob:${BuildConfig.SITE}/")) web.evaluateJavascript(SAVE.format(url), null) }
        bridge()
        Relay.saves()
        web.webViewClient = Client()
        web.webChromeClient = Chrome()
        onBackPressedDispatcher.addCallback(this, back)

        load()
    }

    private fun load() {
        pageReady = false
        if (!BuildConfig.DEBUG && move.needed()) move.start(web) else opening.start(START_URL)
    }

    /** A question from the page, for the app's own screens. */
    private suspend fun sure(question: String, en: Boolean): Boolean = suspendCancellableCoroutine { c ->
        if (isFinishing) c.resume(false) else Ask.show(this, question, pageColor ?: getColor(R.color.page), en, cancel = true) { if (c.isActive) c.resume(it) }
    }

    /** The page's own background goes behind the status and navigation bars too, with icons that show on it. */
    private fun paint(color: Int) {
        root.setBackgroundColor(color)
        native.color = color
        cover.color(color)
        val light = ColorUtils.calculateLuminance(color) > .5
        WindowCompat.getInsetsController(window, root).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        paint(pageColor ?: getColor(R.color.page))   // the phone went dark or light with the app open
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        front = this
        // Back only puts the app behind the home screen, so coming back after a while is an open too.
        val away = if (leftAt > 0) SystemClock.elapsedRealtime() - leftAt else 0
        fresh.front(away)   // before the page gets any taps, for when it opens anew
        catchUp()
        if (away > AWAY) Updater.opened()
        Updater.checkInBackground(this)
    }

    /** Runs [then] once the logo has left and there's something behind a popup (Updater.kt). */
    fun afterCover(then: () -> Unit) = cover.whenGone(then)

    override fun onPause() {
        leftAt = SystemClock.elapsedRealtime()
        front = null
        pageHasTaps = false
        web.onPause()
        super.onPause()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        fresh.touch()
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() {
        opening.stop()
        fresh.stop()
        cover.end()
        web.destroy()
        super.onDestroy()
    }

    /** The app is in front, or its page just finished loading. */
    private fun catchUp() {
        if (pageReady && PhoneToken.load(this) == null) evaluate("if (window.timeLogAction) window.timeLogAction('needToken');")
        // Taps that couldn't be sent when they were made get one more try. What still can't go is the page's to log.
        if (TapQueue.load(this).any { !it.sent }) {
            thread(name = "send-taps-open") { TapSender.flush(applicationContext); runOnUiThread { if (front == this) takeTaps() } }
        } else takeTaps()
        // Timers pause in the background, so ask the page to report again.
        evaluate("if (window.timeLogAction) window.timeLogAction('refresh');")
    }

    /**
     * Hands the page the taps it hasn't seen, with the time of each. Ones the server already has are marked sent: the page
     * only shows those until the server's copy reaches it. They stay saved until the page answers with queueDone, so a page
     * that never loaded loses nothing. False if the page isn't up.
     */
    fun takeTaps(): Boolean {
        if (!pageReady) return false
        val taps = TapQueue.load(this)
        if (taps.isEmpty()) return true
        pageHasTaps = taps.any { !it.sent }
        web.evaluateJavascript("if (window.timeLogAction) window.timeLogAction('queue', ${Tap.json(taps)});", null)
        return true
    }

    private fun evaluate(js: String) {
        if (pageReady) web.evaluateJavascript(js, null) else queued.add(js)
    }

    /** Messages from the page, same as the iPhone app gets. Main thread. */
    private fun receive(text: String) {
        val msg = try { JSONObject(text) } catch (_: JSONException) { return }
        if (native.receive(msg)) return
        when {
            msg.has("phoneToken") -> {
                val token = msg.optString("phoneToken")
                if (token.isEmpty()) { TapQueue.signedOut(this); SendTapsJob.cancel(this) }   // also a guest's page, each time it opens
                else TapQueue.signedIn(this, token)
            }
            msg.has("queueDone") -> {
                val done = msg.optJSONArray("queueDone") ?: return
                TapQueue.remove(this, (0 until done.length()).map { done.optLong(it) }.toSet())
                pageHasTaps = false
                // The page may have left a tap out (a deleted tile, say), and then has nothing new to report by itself.
                evaluate("if (window.timeLogAction) window.timeLogAction('refresh');")
            }
            msg.has("here") -> {   // sent as soon as the page's first script runs
                look.tell()
                if (!AddressMove.isEmptyPage(web.url)) opening.here()
            }
            msg.has("googleSignIn") -> if (BuildConfig.GOOGLE) GoogleSignIn.start(this) { if (!isDestroyed) web.evaluateJavascript(it, null) }
            msg.has("newPage") -> fresh.saved(msg.optBoolean("typing"))
            msg.has("look") -> look.page(msg.optBoolean("look"))
            msg.has("lang") -> english = msg.optString("lang") == "en"
            msg.has("haptic") -> look.haptic(msg.optString("haptic"))
            msg.has("ui") -> {   // Android keeps the page's own tab bar, so only its color matters here
                val ui = msg.optJSONObject("ui") ?: return
                pageColor = ui.optString("bg").takeIf { COLOR.matches(it) }?.let(Color::parseColor)
                    ?: when (ui.optString("scheme")) { "light" -> 0xFFF7F5EB.toInt(); "dark" -> 0xFF0F1413.toInt(); else -> null }
                paint(pageColor ?: getColor(R.color.page))
            }
            msg.has("saveFile") -> keep(msg.optString("saveFile"), "time-log-backup-${dayKey(System.currentTimeMillis())}.json")
            msg.has("backup") -> msg.optJSONObject("backup")?.let { keep(it.optString("text"), it.optString("name").ifEmpty { "time-log-backup.json" }) }
            else -> Snapshot.parse(text)?.let { page ->
                native.whenUp { cover.leave() }
                // The page can still be on what it had saved, so taps it hasn't taken in yet count on top of it.
                val snap = TapQueue.load(this).fold(page) { s, tap -> s.with(tap) }
                Store.save(this, snap)
                Show.all(this, snap)
                if (page.tiles.isNotEmpty()) askForNotificationsOnce()   // not on the login screen
            }
        }
    }

    /** Asks where to save the backup. */
    private fun keep(text: String, name: String) {
        toSave = text
        try { saveFile.launch(name) } catch (_: ActivityNotFoundException) { toSave = null }
    }

    private fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("app", Context.MODE_PRIVATE)
        if (prefs.getBoolean("askedNotifications", false)) return
        prefs.edit().putBoolean("askedNotifications", true).apply()
        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /**
     * window.TimeLogAndroid.postMessage(JSON.stringify(state)), same messages as iOS. Only Time Log's own pages get it,
     * and timeLogSendsTaps tells the page that this app saves taps by itself (Taps.kt).
     */
    @SuppressLint("JavascriptInterface")
    private fun bridge() {
        val origins = setOf(BuildConfig.SITE)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addWebMessageListener(web, "TimeLogAndroid", origins) { _, message, _, mainFrame, _ ->
                if (mainFrame && !isDestroyed) message.data?.let(::receive)
            }
            WebViewCompat.addDocumentStartJavaScript(web, "window.timeLogSendsTaps = true; window.timeLogNativeScreens = true; window.timeLogNativeGoogle = ${BuildConfig.GOOGLE}; TimeLogAndroid.postMessage('{\"here\":true}');", origins)
            look.add(origins)
        } else web.addJavascriptInterface(OldBridge(), "TimeLogAndroid")   // a very old WebView: no saving taps by itself
    }

    private inner class OldBridge {
        @JavascriptInterface
        fun postMessage(text: String) = runOnUiThread { if (!isDestroyed && Uri.parse(web.url ?: "").host == HOST) receive(text) }
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            (if (request.isForMainFrame) move.answer(request.url.toString()) else null) ?: Relay.answer(request)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            if (uri.host == HOST) return false
            // Anything else (help links, mailto) opens outside the app.
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: ActivityNotFoundException) {
            }
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
            pageReady = false
            fresh.loading()
            native.started()
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (move.finished(view, url)) return
            if (dropHistory) {
                dropHistory = false
                view.clearHistory()
            }
            if (cover.failed) return   // Android's own error page
            opening.here()   // for a very old WebView, which has no first script from the app
            pageReady = true
            native.check()
            cover.leaveSoon()
            queued.forEach { view.evaluateJavascript(it, null) }
            queued.clear()
            if (front == this@MainActivity) catchUp()
            healIfSyncMissing(view)
            fresh.loaded(url)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) { opening.stop(); cover.fail() }
        }

        /** Android can close the page to free memory, or it crashed. Without this the whole app closes. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (!isDestroyed) recreate()
            return true
        }
    }

    // The Firebase SDK is cached for a year. If a download was cut off, the broken copy keeps coming back and the
    // page can't log in or sync. When the SDK is missing after a load, clear the web cache (not the logs in local
    // storage) and load again from the network, once per launch.
    private fun healIfSyncMissing(view: WebView) {
        if (healTried || !cover.online) return   // offline, a missing SDK is just no internet: clearing would make it worse
        view.evaluateJavascript("!!(window.firebase && firebase.auth && firebase.firestore)") { result ->
            if (healTried || result != "false") return@evaluateJavascript
            healTried = true
            view.clearCache(true)
            view.reload()
        }
    }

    // Dialogs without "The page at time.narzangelo.com says", and the file picker for Restore (input type=file).
    private inner class Chrome : WebChromeClient() {
        override fun onJsAlert(view: WebView, url: String?, message: String, result: JsResult) = ask(message, result, cancel = false)
        override fun onJsConfirm(view: WebView, url: String?, message: String, result: JsResult) = ask(message, result, cancel = true)

        private fun ask(message: String, result: JsResult, cancel: Boolean): Boolean {
            if (isFinishing) return false
            Ask.show(this@MainActivity, message, pageColor ?: getColor(R.color.page), english, cancel) { if (it) result.confirm() else result.cancel() }
            return true
        }

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = filePathCallback
            return try {
                pickFile.launch(fileChooserParams.createIntent())
                true
            } catch (_: ActivityNotFoundException) {
                fileCallback = null
                false
            }
        }
    }

    companion object {
        private val HOST = Uri.parse(BuildConfig.SITE).host
        private const val START_URL = BuildConfig.SITE + BuildConfig.PAGE
        private const val AWAY = 30 * 60 * 1000L
        private val COLOR = Regex("#[0-9a-fA-F]{6}")
        private const val SAVE = "fetch('%s').then(r => r.text()).then(t => TimeLogAndroid.postMessage(JSON.stringify({ saveFile: t })))"

        /** The app while it's in front, for a tap made meanwhile (Stop in the notification shade, say). Main thread. */
        @SuppressLint("StaticFieldLeak")   // cleared in onPause
        var front: MainActivity? = null
            private set
        /** The page in front was given taps to log and hasn't answered yet, so nothing else sends them. */
        @Volatile var pageHasTaps = false
            private set
    }
}

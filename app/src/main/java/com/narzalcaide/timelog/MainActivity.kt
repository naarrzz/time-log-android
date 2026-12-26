package com.narzalcaide.timelog

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONException
import org.json.JSONObject
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var dropHistory = false
    private val move by lazy {
        AddressMove(this) {
            dropHistory = true   // Back shouldn't land on the empty pages
            web.loadUrl(START_URL)
        }
    }
    private var pageReady = false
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

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (web.canGoBack()) web.goBack()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Keep the page out from under the status bar, nav bar, cutout and keyboard.
        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime(),
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        web = findViewById(R.id.web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        bridge()
        web.webViewClient = Client()
        web.webChromeClient = Chrome()
        onBackPressedDispatcher.addCallback(this, back)

        if (!BuildConfig.DEBUG && move.needed()) move.start(web)
        else if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) web.loadUrl(START_URL)
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        front = this
        catchUp()
        Updater.checkInBackground(this)
    }

    override fun onPause() {
        front = null
        pageHasTaps = false
        web.onPause()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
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
            else -> Snapshot.parse(text)?.let { page ->   // {ui:{...}} isn't one: Android keeps the web nav
                // The page can still be on what it had saved, so taps it hasn't taken in yet count on top of it.
                val snap = TapQueue.load(this).fold(page) { s, tap -> s.with(tap) }
                Store.save(this, snap)
                Show.all(this, snap)
                if (page.tiles.isNotEmpty()) askForNotificationsOnce()   // not on the login screen
            }
        }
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
            WebViewCompat.addDocumentStartJavaScript(web, "window.timeLogSendsTaps = true;", origins)
        } else web.addJavascriptInterface(OldBridge(), "TimeLogAndroid")   // a very old WebView: no saving taps by itself
    }

    private inner class OldBridge {
        @JavascriptInterface
        fun postMessage(text: String) = runOnUiThread { if (!isDestroyed && Uri.parse(web.url ?: "").host == HOST) receive(text) }
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (request.isForMainFrame) move.answer(request.url.toString()) else null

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
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (move.finished(view, url)) return
            if (dropHistory) {
                dropHistory = false
                view.clearHistory()
                back.isEnabled = false
            }
            pageReady = true
            queued.forEach { view.evaluateJavascript(it, null) }
            queued.clear()
            if (front == this@MainActivity) catchUp()
            healIfSyncMissing(view)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            back.isEnabled = view.canGoBack()
        }
    }

    // The Firebase SDK is cached for a year. If a download was cut off, the broken copy keeps coming back and the
    // page can't log in or sync. When the SDK is missing after a load, clear the web cache (not the logs in local
    // storage) and load again from the network, once per launch.
    private fun healIfSyncMissing(view: WebView) {
        if (healTried) return
        view.evaluateJavascript("!!(window.firebase && firebase.auth && firebase.firestore)") { result ->
            if (healTried || result != "false") return@evaluateJavascript
            healTried = true
            view.clearCache(true)
            view.reload()
        }
    }

    // File picker for Restore (input type=file).
    private inner class Chrome : WebChromeClient() {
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

        /** The app while it's in front, for a tap made meanwhile (Stop in the notification shade, say). Main thread. */
        @SuppressLint("StaticFieldLeak")   // cleared in onPause
        var front: MainActivity? = null
            private set
        /** The page in front was given taps to log and hasn't answered yet, so nothing else sends them. */
        @Volatile var pageHasTaps = false
            private set
    }
}

package com.narzalcaide.timelog

import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Time Log's own page, fetched by the app instead of the WebView. (The site has two addresses, and on some networks one of
 * them never answers: a new install waited over two minutes on a blank screen, and a phone with a saved page stayed on that
 * one.) What sw.js saves always comes this way. The rest only once Opening.kt found the WebView stuck on an address that
 * doesn't answer, until the app's process ends.
 *
 * Nothing about security changes: it's Android's own HTTPS with its normal certificate and name checks, only for GETs to
 * Time Log's own site, without cookies. Android tries the site's next address after [CONNECT]. Anything it can't fetch
 * goes back to the WebView.
 */
internal object Relay {
    private const val CONNECT = 5_000
    private const val READ = 20_000   // between two pieces, so a slow download goes on

    @Volatile private var on = false

    fun start() { on = true }

    /** sw.js saves the page for the next open; its requests don't pass through the WebViewClient. Main thread, before the first load. */
    fun saves() = ServiceWorkerController.getInstance().setServiceWorkerClient(object : ServiceWorkerClient() {
        override fun shouldInterceptRequest(request: WebResourceRequest) = fetch(request)
    })

    /** What to give the WebView for [r], or null to let it ask by itself. Not on the main thread. */
    fun answer(r: WebResourceRequest): WebResourceResponse? = if (on) fetch(r) else null

    private fun fetch(r: WebResourceRequest): WebResourceResponse? {
        val url = r.url.toString()
        if (!takes(r.method, url)) return null
        return try {
            var c = open("GET", url, r.requestHeaders.orEmpty(), CONNECT)
            // The WebView takes no redirects from an app. For a file, go where the site points.
            var hops = 0
            while (!r.isForMainFrame && c.responseCode in 300..399 && hops++ < 3) {
                val next = target(c.url, c.getHeaderField("Location"))
                c.disconnect()
                c = open("GET", next ?: return null, r.requestHeaders.orEmpty(), CONNECT)
            }
            response(c)
        } catch (_: IOException) {
            null
        }
    }

    /** Asks for [url] and waits for the start of the answer. [connect]: milliseconds per address. */
    @Throws(IOException::class)
    fun open(method: String, url: String, headers: Map<String, String>, connect: Int): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = connect
        c.readTimeout = READ
        c.instanceFollowRedirects = false
        // Accept-Encoding stays Android's own: it unpacks gzip by itself only then.
        headers.forEach { (k, v) -> if (!k.equals("Accept-Encoding", true)) c.setRequestProperty(k, v) }
        c.responseCode
        return c
    }

    private fun response(c: HttpURLConnection): WebResourceResponse? {
        val code = c.responseCode
        if (code !in 200..299 && code !in 400..599) {
            c.disconnect()
            return null
        }
        val (mime, charset) = type(c.contentType)
        val body = (if (code >= 400) c.errorStream else c.inputStream) ?: ByteArrayInputStream(ByteArray(0))
        return WebResourceResponse(mime, charset, code, c.responseMessage.orEmpty().ifEmpty { "OK" }, headers(c.headerFields), body)
    }

    /** Only reading Time Log's own site. */
    fun takes(method: String, url: String) = method == "GET" && url.startsWith(BuildConfig.SITE + "/")

    /** Where a redirect goes, when that's still Time Log's own site. */
    fun target(url: URL, location: String?): String? =
        location?.let { runCatching { URL(url, it).toString() }.getOrNull() }?.takeIf { takes("GET", it) }

    /** "text/html; charset=utf-8" → text/html and utf-8. */
    fun type(header: String?): Pair<String, String?> {
        val parts = header.orEmpty().split(';').map { it.trim() }
        val charset = parts.drop(1).firstOrNull { it.startsWith("charset=", true) }?.substringAfter('=')?.trim('"')
        return parts[0].ifEmpty { "application/octet-stream" } to charset
    }

    /** The site's headers, minus the ones about how it was sent: the body is already unpacked. */
    fun headers(all: Map<String?, List<String>>): Map<String, String> = buildMap {
        for ((k, v) in all) if (k != null && k.lowercase() !in SENT) put(k, v.joinToString(", "))
    }
    private val SENT = setOf("content-encoding", "content-length", "transfer-encoding", "connection", "keep-alive")
}

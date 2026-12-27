package com.narzalcaide.timelog

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

/**
 * Keeps the page the newest one. It opens from its saved copy (sw.js) and gets the new one for the next open, but Android can
 * keep the app running for days, and on a network where one of the site's addresses never answers the WebView never got it at all.
 *
 * On every open, and on coming back after a while, the app asks the site when its page was last changed. When the one on screen is
 * older, the service worker fetches it again (through the app, Relay.kt), and once it's saved the page opens anew: right away
 * if nobody has touched it yet or it's too old for the app's own screens, else the next time the app comes to the front.
 * [idle]: nothing is open that would be lost. Main thread.
 */
internal class Fresh(private val web: WebView, private val page: String, private val idle: () -> Boolean, private val old: () -> Boolean, private val again: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var touched = false
    /** The page's file is in and it's Time Log itself, not Privacy. */
    private var up = false
    /** A newer page is saved, but this one is in use. */
    private var waits = false
    private var busy = false
    /** The change it opened anew for, so it's once for each whatever the site says. */
    private var did = 0L

    fun touch() { touched = true }

    fun loading() { up = false }

    fun loaded(url: String?) {
        up = url?.substringBefore('#') == page
        touched = false
        waits = false
        look()
    }

    /** Back in front, [away] milliseconds later. */
    fun front(away: Long) {
        if (away < MOMENT) return
        if (waits && idle()) return open()
        if (away >= AWAY) { touched = false; look() }
    }

    private fun look() {
        if (!up || busy) return
        busy = true
        thread(name = "newest-page") {
            val site = try {
                Relay.open("HEAD", page, emptyMap(), 5_000).run { (if (responseCode == 200) lastModified else 0L).also { disconnect() } }
            } catch (_: IOException) {
                0L   // no internet: the saved page is fine
            }
            main.post {
                busy = false
                if (up && site > did) web.evaluateJavascript("document.lastModified") { if (up && older(it, site)) { did = site; web.evaluateJavascript(SAVE.format(page, site), null) } }
            }
        }
    }

    /** The newer page is saved. [typing]: in a field of the page's. */
    fun saved(typing: Boolean) {
        if (up && !typing && idle() && (!touched || old())) open() else waits = true
    }

    private fun open() { waits = false; again() }

    fun stop() = main.removeCallbacksAndMessages(null)

    companion object {
        private const val MOMENT = 60_000L
        private const val AWAY = 30 * 60_000L
        private val WHEN = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss")

        /** [shown]: document.lastModified as the WebView gives it, in the phone's own time. The site's is in whole seconds too. */
        fun older(shown: String?, site: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
            val at = runCatching { LocalDateTime.parse(shown.orEmpty().trim('"'), WHEN).atZone(zone).toInstant().toEpochMilli() }.getOrNull() ?: return false
            return site - at > 1_000
        }

        // Asking for the page makes sw.js save the newest. It says so only if that's another version than the one on screen.
        private const val SAVE = "(function(p,at){var n=0;function look(){caches.match(p,{ignoreSearch:true}).then(function(r){" +
            "if(!r||!(Date.parse(r.headers.get('last-modified'))>=at)){if(++n<60)setTimeout(look,500);return}" +
            "return r.text().then(function(t){var v=/APP_VERSION = \"[^\"]+\"/.exec(t);if(v&&document.documentElement.innerHTML.indexOf(v[0])<0)" +
            "TimeLogAndroid.postMessage(JSON.stringify({newPage:true,typing:/^(INPUT|TEXTAREA)$/.test((document.activeElement||{}).tagName)}))})})" +
            ".catch(function(){})}if(!window.caches)return;fetch(p).catch(function(){});look()})('%s',%d)"
    }
}

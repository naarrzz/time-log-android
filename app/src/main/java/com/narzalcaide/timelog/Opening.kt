package com.narzalcaide.timelog

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Opens the page and says so when it takes long (Cover.kt).
 *
 * - No answer after [LOOK] ([KNOWN] when it opened on this phone before, so there's a saved copy): the app asks the site too,
 *   with a short wait per address. If the app gets an answer and the WebView still has nothing [HEAD_START] later, the page
 *   opens again through the app (Relay.kt).
 * - [SHOW] without an answer: "Opening Time Log…". [GIVE_UP]: "Can't open Time Log" and Try again. The load goes on
 *   underneath, and still opens.
 *
 * Everything runs on the main thread, except [ask].
 */
internal class Opening(private val web: WebView, private val cover: Cover, private val known: Boolean) {
    private val main = Handler(Looper.getMainLooper())
    /** Goes up per load and once the page answers: whatever belongs to an older one is dropped. */
    @Volatile private var run = 0

    fun start(url: String) {
        load(url)
        val mine = run
        main.postDelayed({ if (mine == run) thread(name = "opening") { ask(mine, url) } }, if (known) KNOWN else LOOK)
        main.postDelayed({ if (mine == run) cover.slow() }, SHOW)
        main.postDelayed({ if (mine == run) cover.fail() }, GIVE_UP)
    }

    private fun load(url: String) {
        stop()
        web.loadUrl(url)
    }

    /** The page's first script ran, so the site (or the saved copy) answered. */
    fun here() {
        stop()
        cover.opened()
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        run++
    }

    private fun ask(mine: Int, url: String) {
        for (limit in LIMITS) {
            if (mine != run) return
            val code = try {
                Relay.open("HEAD", url, emptyMap(), limit).run { responseCode.also { disconnect() } }
            } catch (_: IOException) {
                continue
            }
            if (code != 200) return   // the site itself has a problem: whatever the WebView gets is right
            Thread.sleep(HEAD_START)
            main.post {
                if (mine != run) return@post
                Relay.start()
                load(url)
                val again = run
                main.postDelayed({ if (again == run) cover.fail() }, GIVE_UP)
            }
            return
        }
    }

    private companion object {
        const val LOOK = 1_500L
        const val KNOWN = 4_000L
        const val SHOW = 3_000L
        const val GIVE_UP = 15_000L
        const val HEAD_START = 1_000L
        val LIMITS = intArrayOf(2_500, 5_000, 10_000)
    }
}

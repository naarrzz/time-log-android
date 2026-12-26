package com.narzalcaide.timelog

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.narzalcaide.timelog.screens.Page
import com.narzalcaide.timelog.screens.TimeLogApp
import org.json.JSONObject

/**
 * The app's own screens (screens/), over the page and under the cover. The page is hidden but keeps running: it's the engine,
 * and it shows again for what only it draws. A page without timeLogNativeApi, or one these screens can't read, just shows.
 */
internal class NativeScreens(private val on: ComponentActivity, root: FrameLayout, private val web: WebView, ask: suspend (String, Boolean) -> Boolean) {
    private val page = Page(web, on.lifecycleScope, ask)
    private val compose = ComposeView(on)
    /** Holds the touches, so one on an empty spot never reaches the page underneath. */
    private val box = FrameLayout(on).apply { addView(compose, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
    /** They cover the page, so the page doesn't have to make room for the keyboard. */
    var covers = false
        private set
    var onCover: () -> Unit = {}

    init {
        root.addView(box, root.indexOfChild(web) + 1, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        compose.setContent { TimeLogApp(page, ::cover) }
    }

    private fun cover(part: Float) {
        val full = part == 1f
        box.isClickable = full
        // Not drawn at all while it's covered. Not View.INVISIBLE either: its timers would slow down.
        web.alpha = if (full) 0f else 1f
        web.importantForAccessibility = if (full) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (full != covers) { covers = full; if (full) web.clearFocus(); onCover() }
        if (full || page.pageOnly) up()
    }

    private var waiting: (() -> Unit)? = null
    private val late = Runnable { up() }
    private fun up() { box.removeCallbacks(late); waiting?.let { waiting = null; it() } }

    /** Android's bars and keyboard, which MainActivity keeps from the page. */
    fun insets(all: WindowInsetsCompat) { ViewCompat.dispatchApplyWindowInsets(box, all) }

    fun started() = page.started()
    fun check() = page.check()

    /** What's for these screens. True: nobody else needs it. */
    fun receive(msg: JSONObject): Boolean {
        when {
            msg.has("ui") -> { page.ui(msg.optJSONObject("ui") ?: return false); return false }
            msg.has("changed") -> page.changed()
            msg.has("toast") -> page.toast(msg.optJSONObject("toast"))
            else -> return false
        }
        return true
    }

    /** Runs [then] once the screens are up, or right away when it's the page that shows. Never waits long. */
    fun whenUp(then: () -> Unit) {
        waiting = then
        if (covers || page.pageOnly) return up()
        box.removeCallbacks(late); box.postDelayed(late, 1_500)
    }

    /** Asks for the screen's fastest mode (90, 120 Hz and up), so scrolling isn't held at 60. */
    fun fastest() {
        @Suppress("DEPRECATION") val display = (if (Build.VERSION.SDK_INT >= 30) on.display else on.windowManager.defaultDisplay) ?: return
        val now = display.mode
        val best = display.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate } ?: return
        if (best.refreshRate > now.refreshRate + 1) on.window.attributes = on.window.attributes.apply { preferredDisplayModeId = best.modeId }
    }
}

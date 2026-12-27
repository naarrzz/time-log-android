package com.narzalcaide.timelog

import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.narzalcaide.timelog.screens.Page
import com.narzalcaide.timelog.screens.TimeLogApp
import org.json.JSONObject

/**
 * The app's own screens (screens/), over the page and under the cover. The page is hidden but keeps running: it's the engine,
 * and it shows again for what only it draws. Its sheets (sharing, restore, ...) lie over these screens; for login, setup and
 * privacy it shows as a whole. So does a page without timeLogNativeApi, or one these screens can't read.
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
        compose.setContent { TimeLogApp(page, ::cover, ::over) }
    }

    /** One of the page's sheets is over these screens. The page takes the touches and makes room for the keyboard. */
    var over = false
        private set
    private fun over(on: Boolean) {
        if (on == over) return
        over = on
        web.setBackgroundColor(if (on) Color.TRANSPARENT else color)
        web.translationZ = if (on) 1f else 0f   // drawn and touched before the screens, which stay where they are
        box.importantForAccessibility = if (on) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        lay()
        onCover()
        last?.let(::insets)
    }

    /** The page's own background, behind it while it shows as a whole. */
    var color = Color.TRANSPARENT
        set(value) { field = value; if (!over) web.setBackgroundColor(value) }

    private var full = false
    private fun cover(part: Float) {
        full = part == 1f
        box.isClickable = full
        page.lay(full)
        lay()
        if (full || page.pageOnly) up()
    }

    private fun lay() {
        val hides = full && !over
        // Not drawn at all while it's covered. Not View.INVISIBLE either: its timers would slow down.
        web.alpha = if (hides) 0f else 1f
        web.importantForAccessibility = if (hides) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (hides != covers) { covers = hides; if (hides) web.clearFocus(); onCover() }
    }

    private var waiting: (() -> Unit)? = null
    private val late = Runnable { up() }
    private fun up() { box.removeCallbacks(late); waiting?.let { waiting = null; it() } }

    /** Android's bars and keyboard, which MainActivity keeps from the page. */
    fun insets(all: WindowInsetsCompat) {
        last = all
        // The keyboard of a sheet over these screens isn't theirs.
        val mine = if (over) WindowInsetsCompat.Builder(all).setInsets(WindowInsetsCompat.Type.ime(), Insets.NONE).build() else all
        ViewCompat.dispatchApplyWindowInsets(box, mine)
    }
    private var last: WindowInsetsCompat? = null

    /** Settings gets a Check for updates row that does this. */
    fun updates(check: () -> Unit) { page.checkUpdate = check }

    /** Nothing is open over the screens, theirs or the page's. */
    val idle get() = page.sheets.isEmpty() && (page.own == null || page.own == "opening")
    /** The page is from before these screens, or they can't read it. */
    val old get() = page.old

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

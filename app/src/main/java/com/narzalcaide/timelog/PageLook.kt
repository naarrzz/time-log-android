package com.narzalcaide.timelog

import android.annotation.SuppressLint
import android.content.res.Resources
import android.util.Base64
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewCompat
import org.json.JSONObject

/** How bold a text in Inter is (one file holds them all). Android 8 only knows this from code. */
internal fun TextView.weight(w: Int) { fontVariationSettings = "'wght' $w" }

/**
 * Makes the page look like it does in the iPhone app: that font, tab bar and long press menu, and the page under the status and
 * navigation bars. The page itself doesn't change for this: the app adds assets/look to it as it opens. A WebView too old to
 * run a script first keeps the page's own look.
 */
internal class PageLook(private val root: View, private val web: WebView) {
    /** The page has the look and leaves room for the bars. One that doesn't stays between them. */
    private var on = false
    private var bars = Insets.NONE
    private var keyboard = 0
    /** The app's own screens cover the page and make room for the keyboard by themselves. */
    var covered = false
        set(value) { if (field != value) { field = value; lay() } }
    /** One of the page's sheets lies over them: the page alone makes room for the keyboard, and what's behind it stays put. */
    var over = false
        set(value) { if (field != value) { field = value; lay() } }

    /** Before the page loads. */
    @SuppressLint("RequiresFeature", "ResourceType")   // MainActivity.bridge checked the first; a font is a file too
    fun add(origins: Set<String>) {
        val res = web.resources
        val font = res.openRawResource(R.font.inter).use { Base64.encodeToString(it.readBytes(), Base64.NO_WRAP) }
        val css = JSONObject.quote(res.text("look.css"))
        WebViewCompat.addDocumentStartJavaScript(web, "window.__tlCss = $css.replaceAll('__INTER__', '$font');\n${res.text("look.js")}\n${res.text("pick.js")}", origins)
        web.setOnLongClickListener { longPress() }
    }

    private fun Resources.text(name: String) = assets.open("look/$name").use { it.reader().readText() }

    fun page(hasLook: Boolean) {
        on = hasLook
        lay()
    }

    fun insets(all: WindowInsetsCompat) {
        bars = all.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        keyboard = all.getInsets(WindowInsetsCompat.Type.ime()).bottom
        lay()
    }

    private fun lay() {
        if (!on) return root.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard))
        val room = if (covered) 0 else keyboard   // the page is as tall as what the keyboard leaves
        root.setPadding(bars.left, 0, bars.right, if (over) 0 else room)
        val low = if (over) room else 0
        (web.layoutParams as? ViewGroup.MarginLayoutParams)?.let { if (it.bottomMargin != low) { it.bottomMargin = low; web.layoutParams = it } }
        tell()
    }

    /** How much of the page the bars cover, in its own pixels. */
    fun tell() {
        val d = web.resources.displayMetrics.density
        val bottom = if (keyboard > 0) 0f else bars.bottom / d
        web.evaluateJavascript(
            "(s => { s.setProperty('--safe-top', '${bars.top / d}px'); s.setProperty('--safe-bottom', '${bottom}px'); " +
                "s.setProperty('--bar-bottom', '${tabBarBottom(bottom)}px'); s.setProperty('--buttons', '${if (bottom > GESTURES) bottom else 0f}px'); })(document.documentElement.style)", null,
        )
    }

    /** Rows and tiles with a menu are links to #m-N. True: nothing else happens, so nothing gets selected or dragged. */
    private fun longPress(): Boolean {
        if (!on) return false
        val hit = web.hitTestResult
        if (hit.type == WebView.HitTestResult.EDIT_TEXT_TYPE) return false   // paste, select
        val id = menuId(hit.extra) ?: return true.also { web.isHapticFeedbackEnabled = false }
        web.isHapticFeedbackEnabled = true
        web.evaluateJavascript("if (window.timeLogLook) timeLogLook.menu($id);", null)
        return true
    }

    /** What the page asks for on a start, a stop or a swipe. */
    fun haptic(kind: String) {
        web.isHapticFeedbackEnabled = true
        web.performHapticFeedback(
            when {
                android.os.Build.VERSION.SDK_INT >= 30 && kind == "success" -> HapticFeedbackConstants.CONFIRM
                kind == "light" -> HapticFeedbackConstants.VIRTUAL_KEY
                else -> HapticFeedbackConstants.CLOCK_TICK
            },
        )
    }

    companion object {
        /** With gestures the navigation bar is this tall at most; with three buttons it's 48. */
        private const val GESTURES = 32f

        /** On the iPhone the tab bar is 21 from the bottom, over the home line. Over Android's three buttons it can't be. */
        fun tabBarBottom(navigationBar: Float) = if (navigationBar <= GESTURES) 21f else navigationBar + 8f

        fun menuId(link: String?): Int? = link?.substringAfter("#m-", "")?.toIntOrNull()?.takeIf { link.startsWith(BuildConfig.SITE + "/") }
    }
}

package com.narzalcaide.timelog

import android.graphics.Outline
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.TextView

/**
 * The logo while the page opens, instead of a blank screen, and "Can't open Time Log" when it doesn't. It tries again by
 * itself once there's internet. After the first time the page opens from its own copy, so this is mostly for a new phone.
 */
internal class Cover(private val view: View, private val connectivity: ConnectivityManager, private val retry: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val logo = view.findViewById<View>(R.id.cover_logo)
    private val offline = view.findViewById<View>(R.id.cover_offline)
    private val words = view.findViewById<View>(R.id.cover_words)
    var failed = false
        private set

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { main.post { if (failed) again() } }
    }

    init {
        view.findViewById<TextView>(R.id.cover_title).weight(700)
        view.findViewById<TextView>(R.id.cover_retry).weight(500)
        view.findViewById<View>(R.id.cover_retry).setOnClickListener { again() }
        connectivity.registerDefaultNetworkCallback(network)
        logo.clipToOutline = true
        logo.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, v.width * .23f)
        }
        logo.alpha = 0f; logo.scaleX = .9f; logo.scaleY = .9f
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(DecelerateInterpolator())
    }

    val online get() = connectivity.activeNetwork != null

    fun color(page: Int) = view.setBackgroundColor(page)

    /** The page has something to show. */
    fun leave() {
        if (failed || view.visibility != View.VISIBLE) return
        main.removeCallbacks(late)
        view.isClickable = false   // touches go to the page already
        view.animate().alpha(0f).setDuration(160).withEndAction { view.visibility = View.GONE; gone?.let { gone = null; it() } }
    }

    private var gone: (() -> Unit)? = null
    /** Runs [then] when the logo has left, or now if it has. */
    fun whenGone(then: () -> Unit) { if (view.visibility == View.GONE) then() else gone = then }

    /** The page's file is in but it hasn't said anything: don't stand in its way forever. */
    fun leaveSoon() { main.postDelayed(late, 4_000) }
    private val late = Runnable { leave() }

    fun fail() {
        failed = true
        main.removeCallbacks(late)
        view.animate().cancel()
        view.alpha = 1f; view.isClickable = true; view.visibility = View.VISIBLE
        logo.visibility = View.GONE; offline.visibility = View.VISIBLE   // like the iPhone's
        say(R.string.offline_title, R.string.offline_text, button = true)
    }

    fun slow() = say(R.string.slow_title, R.string.slow_text, button = false)

    /** The page answered after all. */
    fun opened() {
        failed = false
        words.visibility = View.GONE
        offline.visibility = View.GONE; logo.visibility = View.VISIBLE
    }

    private fun say(title: Int, text: Int, button: Boolean) {
        view.findViewById<TextView>(R.id.cover_title).setText(title)
        view.findViewById<TextView>(R.id.cover_text).setText(text)
        view.findViewById<View>(R.id.cover_retry).visibility = if (button) View.VISIBLE else View.GONE
        words.visibility = View.VISIBLE
    }

    /** Back over the page, while a newer one opens. */
    fun back() {
        main.removeCallbacks(late)
        view.animate().cancel()
        view.alpha = 1f; view.isClickable = true; view.visibility = View.VISIBLE
        opened()
    }

    private fun again() {
        opened()
        retry()
    }

    fun end() {
        gone = null
        main.removeCallbacksAndMessages(null)
        connectivity.unregisterNetworkCallback(network)
    }
}

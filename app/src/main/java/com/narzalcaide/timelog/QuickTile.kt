package com.narzalcaide.timelog

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.service.quicksettings.TileService
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Quick Settings: shows what's running. A tap opens the picker over whatever is on screen. */
class QuickTile : TileService() {
    override fun onStartListening() {
        val running = Store.load(this)?.running
        qsTile?.apply {
            state = if (running != null) android.service.quicksettings.Tile.STATE_ACTIVE else android.service.quicksettings.Tile.STATE_INACTIVE
            label = running?.name ?: getString(R.string.app_name)
            if (Build.VERSION.SDK_INT >= 29) subtitle = running?.let { since(this@QuickTile, it) } ?: getString(R.string.widget_idle)
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val open = Intent(this, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            // This asks to unlock by itself.
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            val go = Runnable { startActivityAndCollapse(open) }
            if (isLocked) unlockAndRun(go) else go.run()
        }
    }
}

fun since(context: Context, r: Running): String =
    context.getString(R.string.since, java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(r.start)))

/** Your tiles in a small sheet at the bottom of the screen, without opening Time Log itself. */
class PickActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val snap = Store.load(this)
        if (snap == null || snap.tiles.isEmpty()) {   // not set up or signed out
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return finish()
        }
        setContentView(R.layout.activity_pick)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        findViewById<View>(R.id.outside).setOnClickListener { finish() }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, 0)   // a long list stops below the status bar
            findViewById<View>(R.id.sheet).setPadding(0, 0, 0, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        val running = snap.running
        findViewById<TextView>(R.id.pick_title).run { weight(700); text = running?.title ?: getString(R.string.pick_title) }
        findViewById<Chronometer>(R.id.pick_chrono).apply {
            visibility = if (running == null) View.GONE else View.VISIBLE
            if (running != null) { base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - running.start); start() }
        }
        findViewById<TextView>(R.id.pick_stop).apply {
            weight(600)
            visibility = if (running == null) View.GONE else View.VISIBLE
            setOnClickListener { Taps.stop(this@PickActivity); finish() }
        }

        val rows = findViewById<LinearLayout>(R.id.pick_rows)
        val gap = dp(8)
        snap.shortcuts(snap.tiles.size).chunked(COLUMNS).forEachIndexed { r, line ->
            val row = LinearLayout(this).apply { isBaselineAligned = false }
            for (i in 0 until COLUMNS) {
                val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = gap }
                row.addView(line.getOrNull(i)?.let(::button) ?: View(this), p)
            }
            rows.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (r > 0) topMargin = gap })
        }
    }

    private fun button(t: Tile) = TextView(this).apply {
        val color = parseColor(t.color)
        val shape = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
        background = RippleDrawable(ColorStateList.valueOf(0x33000000), shape, null)
        text = t.name
        contentDescription = getString(R.string.start_tile, t.name)
        setTextColor(textColorOn(color))
        setTextAppearanceCompat()
        gravity = Gravity.BOTTOM or Gravity.START   // like the tiles in the app
        minHeight = dp(72)
        setPadding(dp(10), dp(10), dp(6), dp(10))
        setOnClickListener { Taps.start(this@PickActivity, t.id); finish() }
    }

    private fun TextView.setTextAppearanceCompat() {
        textSize = 14.5f
        typeface = resources.getFont(R.font.inter)
        weight(600)
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object { const val COLUMNS = 3 }
}

/** App icon shortcuts can only open an activity, so this one starts the tile and is gone before anything shows. */
class TapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.data?.pathSegments?.firstOrNull()
        val tile = Store.load(this)?.tiles?.firstOrNull { it.id == id }
        if (tile != null) {
            Taps.start(this, tile.id)
            Toast.makeText(this, getString(R.string.started_tile, tile.name), Toast.LENGTH_SHORT).show()
        } else {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))   // a deleted tile, or signed out
        }
        finish()
    }
}

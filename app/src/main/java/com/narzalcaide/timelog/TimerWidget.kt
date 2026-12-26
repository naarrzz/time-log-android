package com.narzalcaide.timelog

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews

// Home screen widget, in the iPhone app's two looks: small (what's running, on its tile's color) and medium (that, today's
// biggest totals and 4 tiles to start). Android also lets it be lower or taller than those.
class TimerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, build(context, manager.getAppWidgetOptions(it))) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        manager.updateAppWidget(id, build(context, options))
    }

    companion object {
        private const val LOW = 100     // dp: less than this is only one row high
        private const val NARROW = 210  // dp: less than this is only two columns wide
        private const val TALL = 230    // dp: a narrow one with room for tiles under the timer

        /** Which layout fits. 0: the launcher didn't say. */
        internal fun layout(width: Int, height: Int): Int = when {
            height in 1..<LOW -> R.layout.widget_timer
            width == 0 || width >= NARROW -> R.layout.widget_medium
            height >= TALL -> R.layout.widget_timer_tall
            else -> R.layout.widget_small
        }

        private val totals = listOf(
            listOf(R.id.total0, R.id.total0_dot, R.id.total0_name, R.id.total0_time),
            listOf(R.id.total1, R.id.total1_dot, R.id.total1_name, R.id.total1_time),
            listOf(R.id.total2, R.id.total2_dot, R.id.total2_name, R.id.total2_time),
        )

        private val slots = listOf(
            Triple(R.id.slot0, R.id.slot0_bg, R.id.slot0_text),
            Triple(R.id.slot1, R.id.slot1_bg, R.id.slot1_text),
            Triple(R.id.slot2, R.id.slot2_bg, R.id.slot2_text),
            Triple(R.id.slot3, R.id.slot3_bg, R.id.slot3_text),
        )

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TimerWidget::class.java))
            ids.forEach { manager.updateAppWidget(it, build(context, manager.getAppWidgetOptions(it))) }
        }

        private fun build(context: Context, options: Bundle?): RemoteViews {
            // The launcher gives the size in portrait as the smallest width and the largest height.
            val width = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
            val height = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
            val layout = layout(width, height)
            val views = RemoteViews(context.packageName, layout)
            val snap = Store.load(context)
            val now = System.currentTimeMillis()
            val running = snap?.running
            views.setOnClickPendingIntent(R.id.widget_root, Notifs.open(context))
            if (running != null) views.setChronometer(R.id.chrono, SystemClock.elapsedRealtime() - (now - running.start), null, true)
            else views.setChronometer(R.id.chrono, SystemClock.elapsedRealtime(), null, false)
            views.setViewVisibility(R.id.chrono, if (running != null) View.VISIBLE else View.GONE)

            if (layout == R.layout.widget_small) {
                val fill = running?.let { parseColor(it.color) } ?: context.getColor(R.color.widget_bg)
                val ink = textColorOn(fill)
                views.setInt(R.id.fill, "setColorFilter", fill)
                views.setTextViewText(R.id.name, running?.name ?: context.getString(R.string.widget_idle))
                views.setTextViewText(R.id.sub, if (running == null) context.getString(R.string.widget_idle_2) else running.sub.orEmpty())
                views.setViewVisibility(R.id.sub, if (running != null && running.sub.isNullOrBlank()) View.GONE else View.VISIBLE)
                listOf(R.id.chrono, R.id.name, R.id.sub).forEach { views.setTextColor(it, ink) }
                return views
            }

            views.setTextViewText(R.id.name, running?.title ?: context.getString(R.string.widget_idle))
            if (layout == R.layout.widget_medium) {
                val room = if (height == 0) 3 else (height - 84) / 17   // under the name and the timer
                val top = snap?.totals(now).orEmpty().take(room.coerceIn(0, 3))
                totals.forEachIndexed { i, (row, dot, name, time) ->
                    val total = top.getOrNull(i)
                    views.setViewVisibility(row, if (total == null) View.GONE else View.VISIBLE)
                    if (total != null) {
                        views.setInt(dot, "setColorFilter", parseColor(total.color))
                        views.setTextViewText(name, total.name)
                        views.setTextViewText(time, formatDuration(total.ms))
                    }
                }
            } else {
                views.setViewVisibility(R.id.dot, if (running != null) View.VISIBLE else View.GONE)
                if (running != null) views.setInt(R.id.dot, "setColorFilter", parseColor(running.color))
                views.setTextViewText(R.id.total, context.getString(R.string.widget_today, formatDuration(snap?.todayTotalMs(now) ?: 0L)))
            }

            if (layout == R.layout.widget_timer) return views   // no tiles in this one

            val tiles = snap?.shortcuts().orEmpty()
            views.setViewVisibility(R.id.shortcuts, if (tiles.isEmpty()) View.GONE else View.VISIBLE)
            slots.forEachIndexed { i, (slot, bg, text) ->
                val tile = tiles.getOrNull(i)
                if (tile == null) {
                    views.setViewVisibility(slot, View.INVISIBLE)
                } else {
                    val color = parseColor(tile.color)
                    views.setViewVisibility(slot, View.VISIBLE)
                    views.setInt(bg, "setColorFilter", color)
                    views.setTextViewText(text, tile.name)
                    views.setTextColor(text, textColorOn(color))
                    views.setOnClickPendingIntent(slot, Notifs.tap(context, "timelog://tile/${tile.id}"))
                    views.setContentDescription(slot, context.getString(R.string.start_tile, tile.name))
                }
            }
            return views
        }
    }
}

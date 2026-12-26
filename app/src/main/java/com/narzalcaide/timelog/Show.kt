package com.narzalcaide.timelog

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.net.Uri
import android.service.quicksettings.TileService
import androidx.annotation.WorkerThread
import java.util.concurrent.Executors

/** Everything outside the app that shows what's running, always updated together so none of them disagrees. */
object Show {
    private val background = Executors.newSingleThreadExecutor()   // one, so the newest always comes last

    fun all(context: Context, snap: Snapshot?) {
        LiveNotification.sync(context, snap)
        Alerts.schedule(context, snap)
        TimerWidget.updateAll(context)
        val app = context.applicationContext
        background.execute { Shortcuts.update(app, snap) }   // slower, and nobody is looking at them right after a tap
        try {
            TileService.requestListeningState(context, ComponentName(context, QuickTile::class.java))
        } catch (_: RuntimeException) {
            // Some phones refuse when the tile isn't in Quick Settings. It reads the latest when it's opened anyway.
        }
    }
}

/** Long press on the app icon: the tiles you'd most likely start next. */
object Shortcuts {
    private const val COUNT = 4   // what launchers have room for

    @WorkerThread fun update(context: Context, snap: Snapshot?) {
        val sm = context.getSystemService(ShortcutManager::class.java) ?: return
        val tiles = snap?.shortcuts(minOf(COUNT, sm.maxShortcutCountPerActivity)).orEmpty()
        // Android limits how often this can change from the background, so only when it's different.
        val now = tiles.map { it.id to it.name }
        try {
            if (sm.dynamicShortcuts.sortedBy { it.rank }.map { it.id to it.shortLabel.toString() } == now) return
            sm.dynamicShortcuts = tiles.mapIndexed { i, t ->
                ShortcutInfo.Builder(context, t.id)
                    .setShortLabel(t.name)
                    .setLongLabel(context.getString(R.string.start_tile, t.name))
                    .setIcon(Icon.createWithAdaptiveBitmap(icon(t)))
                    .setRank(i)
                    .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse("timelog://tile/${t.id}"), context, TapActivity::class.java))
                    .build()
            }
        } catch (_: IllegalStateException) {
            // The phone is still locked after a restart.
        } catch (_: IllegalArgumentException) {
        }
    }

    // The tile's color with its first letter, like the tile itself.
    private fun icon(t: Tile): Bitmap {
        val size = 216
        val color = parseColor(t.color)
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = textColorOn(color); textSize = 84f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        }
        val letter = t.name.trim().ifEmpty { "?" }.let { String(Character.toChars(it.codePointAt(0))) }.uppercase()
        Canvas(b).run { drawColor(color); drawText(letter, size / 2f, size / 2f - (p.ascent() + p.descent()) / 2, p) }
        return b
    }
}

package com.narzalcaide.timelog.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A drawing on a 24 by 24 grid: lines [w] wide, or filled (0). [dash]: a dashed line. */
internal class Ink(d: String, val w: Float = 0f, val dash: FloatArray? = null, val shift: Float = 0f) {
    val path: Path by lazy(LazyThreadSafetyMode.NONE) { PathParser().parsePathString(d).toPath() }
}

/** The page's own icons (index.html) and the ones look.js draws in the iPhone's shapes. */
internal enum class Ic(vararg val inks: Ink) {
    Now(Ink("M12 3.1a8.9 8.9 0 1 0 0 17.8a8.9 8.9 0 0 0 0-17.8ZM12 6.9V12H8.1", 1.8f)),
    Gaps(Ink("M20.9 12a8.9 8.9 0 1 1-17.8 0a8.9 8.9 0 1 1 17.8 0Z", 1.8f, floatArrayOf(4.6f, 2.39f), 2.3f)),
    Week(Ink("M4.3 9.2h2.2a.8.8 0 0 1 .8.8v7.6H3.5V10a.8.8 0 0 1 .8-.8ZM9 4h2.2a.8.8 0 0 1 .8.8v12.8H8.2V4.8A.8.8 0 0 1 9 4ZM13.7 6.3h2.2a.8.8 0 0 1 .8.8v10.5h-3.8V7.1a.8.8 0 0 1 .8-.8ZM18.4 11.2h1.7a.8.8 0 0 1 .8.8v5.6h-3.3V12a.8.8 0 0 1 .8-.8ZM3 19.2h18a.7.7 0 0 1 0 1.4H3a.7.7 0 0 1 0-1.4Z")),
    Settings(
        Ink("M3 6.2h11.3M18.9 6.2H21M3 12h2.1M9.7 12H21M3 17.8h11.3M18.9 17.8H21", 1.6f),
        Ink("M14.3 6.2a2.3 1.7 0 1 0 4.6 0a2.3 1.7 0 1 0-4.6 0ZM5.1 12a2.3 1.7 0 1 0 4.6 0a2.3 1.7 0 1 0-4.6 0ZM14.3 17.8a2.3 1.7 0 1 0 4.6 0a2.3 1.7 0 1 0-4.6 0Z", 1.6f),
    ),
    Play(Ink("M7 5.2c0-.9.9-1.4 1.7-1l11 6.9c.7.4.7 1.4 0 1.8l-11 6.9c-.8.4-1.7-.1-1.7-1Z")),
    Squares(Ink("M8.6 7.6h9.6a2.2 2.2 0 0 1 2.2 2.2v8.4a2.2 2.2 0 0 1-2.2 2.2H9.8a2.2 2.2 0 0 1-2.2-2.2V9.8a2.2 2.2 0 0 1 1-1.9M7.4 16.4H5.8a2.2 2.2 0 0 1-2.2-2.2V5.8a2.2 2.2 0 0 1 2.2-2.2h8.4a2.2 2.2 0 0 1 2.2 2.2v1.6", 1.6f)),
    Earlier(Ink("M4.2 12a8.2 8.2 0 1 1 2.5 5.9M12.4 7.4V12l3 2.6", 1.6f), Ink("M1.6 11h5.2c.5 0 .7.5.4.9l-2.6 3.2c-.2.3-.6.3-.8 0l-2.6-3.2c-.3-.4-.1-.9.4-.9Z")),
    Pencil(Ink("M16.6 4.4a1.9 1.9 0 0 1 2.7 0l.3.3a1.9 1.9 0 0 1 0 2.7L8.3 18.7l-4.1 1.1 1.1-4.1Z", 1.6f)),
    Trash(Ink("M4 6.3h16M5.8 6.3l.8 12.4a2.1 2.1 0 0 0 2.1 2h6.6a2.1 2.1 0 0 0 2.1-2l.8-12.4M9 6.1V4.8a1.6 1.6 0 0 1 1.6-1.6h2.8A1.6 1.6 0 0 1 15 4.8v1.3M9.4 10l.3 7M12 10v7M14.6 10l-.3 7", 1.5f)),
    StopCircle(Ink("M12 3.1a8.9 8.9 0 1 0 0 17.8a8.9 8.9 0 0 0 0-17.8Z", 1.6f), Ink("M9.7 8.6h4.6c.6 0 1.1.5 1.1 1.1v4.6c0 .6-.5 1.1-1.1 1.1H9.7c-.6 0-1.1-.5-1.1-1.1V9.7c0-.6.5-1.1 1.1-1.1Z")),
    Plus(Ink("M12 5v14M5 12h14", 2f)),
    Check(Ink("M5.5 13.2l4.3 5.2 8.8-12.8", 1.9f)),
    Close(Ink("M6 6l12 12M18 6L6 18", 2.2f)),
    Back(Ink("M15 5l-7 7 7 7", 2.3f)),
    Next(Ink("M9 5l7 7-7 7", 2.3f)),
    Grip(Ink("M5 8.5h14M5 12h14M5 15.5h14", 1.7f)),
    Up(Ink("M12 19V5M6 11l6-6 6 6", 2f)),
    Label(Ink("M4 4h7.5l8.5 8.5-7.5 7.5L4 11.5ZM8.3 8.3h.01", 1.9f)),
    SwipeEdit(Ink("M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z", 2f)),
    SwipeDelete(Ink("M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3", 2f)),

    // Settings
    Goals(Ink("M20.5 12a8.5 8.5 0 1 1-17 0a8.5 8.5 0 1 1 17 0ZM16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0ZM12 12h.01", 1.8f)),
    Sched(Ink("M8 2v4M16 2v4M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM3 10h18", 1.8f)),
    Share(Ink("M13 7a4 4 0 1 1-8 0a4 4 0 1 1 8 0ZM3 21v-2a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v2M16 3.13a4 4 0 0 1 0 7.75M21 21v-2a4 4 0 0 0-3-3.85", 1.8f)),
    Looks(Ink("M16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0ZM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4", 1.8f)),
    Lang(Ink("M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0ZM3 12h18M12 3c5 5 5 13 0 18M12 3c-5 5-5 13 0 18", 1.8f)),
    Shortcuts(Ink("M5.5 4h3A1.5 1.5 0 0 1 10 5.5v3A1.5 1.5 0 0 1 8.5 10h-3A1.5 1.5 0 0 1 4 8.5v-3A1.5 1.5 0 0 1 5.5 4zM15.5 4h3A1.5 1.5 0 0 1 20 5.5v3a1.5 1.5 0 0 1-1.5 1.5h-3A1.5 1.5 0 0 1 14 8.5v-3A1.5 1.5 0 0 1 15.5 4zM5.5 14h3a1.5 1.5 0 0 1 1.5 1.5v3A1.5 1.5 0 0 1 8.5 20h-3A1.5 1.5 0 0 1 4 18.5v-3A1.5 1.5 0 0 1 5.5 14zM15.5 14h3a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5h-3a1.5 1.5 0 0 1-1.5-1.5v-3a1.5 1.5 0 0 1 1.5-1.5z", 1.8f)),
    Watch(Ink("M9.5 6.5h5a3 3 0 0 1 3 3v5a3 3 0 0 1-3 3h-5a3 3 0 0 1-3-3v-5a3 3 0 0 1 3-3zM9 6.5l.6-4h4.8l.6 4M9 17.5l.6 4h4.8l.6-4M17.5 11v2", 1.8f)),
    Backup(Ink("M3 14.5 5.7 6.2A2 2 0 0 1 7.6 4.8h8.8a2 2 0 0 1 1.9 1.4L21 14.5M5 13h14a2 2 0 0 1 2 2v2.5a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V15a2 2 0 0 1 2-2zM17 16.3h.01M13.5 16.3h.01", 1.8f)),
    Restore(Ink("M3.5 12a8.5 8.5 0 1 0 2.7-6.2M3.5 4v4.5H8M12 7.5V12l3 2", 1.8f)),
    Lock(Ink("M6.5 11h11a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2zM8 11V7.5a4 4 0 0 1 8 0V11", 1.8f)),
    Person(Ink("M16 7.5a4 4 0 1 1-8 0a4 4 0 1 1 8 0ZM4.5 20.5v-1a4.5 4.5 0 0 1 4.5-4.5h6a4.5 4.5 0 0 1 4.5 4.5v1", 1.8f)),
    Update(Ink("M12 3.5v11M7.5 10.2l4.5 4.5 4.5-4.5M4 15.5v2.8a2.2 2.2 0 0 0 2.2 2.2h11.6a2.2 2.2 0 0 0 2.2-2.2v-2.8", 1.8f)),
    Dots(Ink("M5 12h.01M12 12h.01M19 12h.01", 2.4f));

    companion object {
        val tabs = mapOf("now" to Now, "gaps" to Gaps, "week" to Week, "settings" to Settings)
        fun setting(id: String) = when (id) {
            "goals" -> Goals; "sched", "schedule", "schedules" -> Sched; "share", "sharing" -> Share; "looks", "theme" -> Looks; "lang", "language" -> Lang; "shortcuts" -> Shortcuts
            "watch" -> Watch; "backup" -> Backup; "restore" -> Restore; "privacy" -> Lock; "signout", "login" -> Person; "update" -> Update; else -> Dots
        }
    }
}

@Composable
internal fun Icon(ic: Ic, size: Float, color: Color, modifier: Modifier = Modifier, label: String? = null) {
    Canvas((if (label == null) modifier else modifier.semantics { contentDescription = label }).size(size.dp)) {
        scale(this.size.width / 24f, Offset.Zero) {
            ic.inks.forEach { i ->
                val cap = if (i.dash == null) StrokeCap.Round else StrokeCap.Butt
                drawPath(i.path, color, style = if (i.w == 0f) Fill else Stroke(i.w, cap = cap, join = StrokeJoin.Round, pathEffect = i.dash?.let { PathEffect.dashPathEffect(it, i.shift) }))
            }
        }
    }
}

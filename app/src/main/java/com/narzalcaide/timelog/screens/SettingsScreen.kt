package com.narzalcaide.timelog.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.narzalcaide.timelog.BuildConfig

/** Short lists. The page says which rows there are; what the app doesn't draw itself opens on the page. */
@Composable
internal fun SettingsScreen(u: Shell, m: SettingsModel, list: LazyListState) {
    val c = LocalLook.current; val page = u.page
    Screen(list) {
        part("top", 0.dp) { ScreenTitle(m.t["title", "Settings"], "") }
        part("me", 14.dp) {
            Card {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Ring(m.ring)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                        T(m.who, 16f, 700)
                        if (m.sync.isNotEmpty()) T(m.sync.tied(), 14f, 400, if (page.app?.warn == true) c.warn else c.soft)
                    }
                }
            }
        }
        val update = page.checkUpdate?.let { SetRow("update", "Check for updates", BuildConfig.VERSION_NAME, false) }
        m.groups.forEach { group -> part("group-${group.title}") {
            // The app's own version, at the end of the group with the language in it.
            val g = if (update != null && group.rows.any { it.id == "lang" }) group.copy(rows = group.rows + update) else group
            Column {
                T(g.title, 13f, 600, c.soft, Modifier.padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 7.dp).semantics { heading() })
                Card(pad = 0.dp) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                        g.rows.forEachIndexed { i, r ->
                            if (i > 0) Rule()
                            Row(Modifier.press(RoundedCornerShape(6.dp), .985f, .45f) {
                                when (r.id) {
                                    "goals" -> page.open(Sheet.Goals)
                                    "sched" -> page.open(Sheet.Scheds)
                                    "looks" -> page.open(Sheet.Looks)
                                    "lang" -> page.open(Sheet.Lang)
                                    "update" -> page.checkUpdate?.invoke()
                                    else -> page.openOwn(r.id)
                                }
                            }.fillMaxWidth().heightIn(min = 52.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                                if (r.danger) T(r.text, 16f, 400, c.warn, Modifier.weight(1f))
                                else {
                                    Box(Modifier.size(24.dp), Alignment.Center) { Icon(Ic.setting(r.id), 23f, c.accent) }
                                    T(r.text, 16f, modifier = Modifier.weight(1f))
                                    if (r.value.isNotEmpty()) T(r.value, 14f, 400, c.soft, Modifier.widthIn(max = 170.dp), align = TextAlign.End, lines = 1)
                                    Chevron()
                                }
                            }
                        }
                    }
                }
            }
        } }
        if (m.foot.isNotEmpty()) part("foot", 22.dp) { T(m.foot, 12f, 400, c.soft, Modifier.fillMaxWidth(), align = TextAlign.Center) }
    }
}

/** Today as a ring, midnight at the top. */
@Composable
private fun Ring(segs: List<Seg>) {
    val c = LocalLook.current
    Canvas(Modifier.size(52.dp)) {
        val k = size.width / 46f; val r = 18f * k; val s = Stroke(7f * k)
        val at = Offset(center.x - r, center.y - r); val box = Size(2 * r, 2 * r)
        drawCircle(c.fill, r, style = s)
        segs.forEach { if (it.cat != null) drawArc(c.mark(it.cat), it.s * 360f - 90f, ((it.e - it.s) * 360f - 2f).coerceAtLeast(1.5f), false, at, box, style = s) }
    }
}

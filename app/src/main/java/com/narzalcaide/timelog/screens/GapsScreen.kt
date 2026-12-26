package com.narzalcaide.timelog.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** One gap at a time: what came before and after it, and a tap for what it was. */
@Composable
internal fun GapsScreen(u: Shell, m: GapsModel, list: LazyListState) {
    val t = m.t; val page = u.page
    val prev = page.step(m.key, -1, m.min); val next = if (m.today) null else page.step(m.key, 1, "")
    val sync = !page.app?.sync.isNullOrEmpty()
    Screen(list) {
        part("top", 0.dp) { ScreenTitle(t["title", "Gaps"], m.line) { DayMenu(u, m) } }
        if (sync) part("sync", 14.dp) { SyncLine(u) }
        part("gap", 14.dp) {
            Flip(m.key, page.way, prev != null, next != null, go = { by -> (if (by < 0) prev else next)?.let { page.goGapDay(it, by) } }) {
                if (m.gap != null) GapPart(u, m, m.gap) else Done(u, m)
            }
        }
    }
}

/** The day that's open. It drops down the last 7 with the gaps each still has, which add up to the badge. */
@Composable
private fun DayMenu(u: Shell, m: GapsModel) {
    val c = LocalLook.current; val t = m.t
    val box = remember { arrayOf(Rect.Zero) }
    val label = t["pickDay", "Pumili ng araw", "Pick a day"]
    Row(Modifier.onGloballyPositioned { box[0] = it.boundsInRoot() }.press(CircleShape, label = label) {
        u.picks.open(Pick.Menu(box[0], label, m.days.map { d -> MenuRow(d.title, if (d.n > 0) "${d.n}" else if (d.done) "✓" else "", d.key == m.key) { u.page.goGapDay(d.key, if (d.key == m.key) 0 else if (d.key < m.key) -1 else 1) } }
            + MenuRow(t["other", "Ibang araw…", "Another day…"], "", false) { u.picks.open(Pick.Date(box[0], label, m.key, m.min, m.max) { u.page.goGapDay(it, if (it < m.key) -1 else 1) }) }))
    }.background(c.surface).border(.5.dp, c.edge, CircleShape).heightIn(min = 44.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        T(m.title, 15f, 600, spacing = .009f, lines = 1); Chevron(down = true)
    }
}

@Composable
private fun GapPart(u: Shell, m: GapsModel, g: Gap) {
    val c = LocalLook.current; val t = m.t; val page = u.page
    var busy by remember(m) { mutableStateOf(false) }   // a second tap would land on the gap after it
    fun fill(k: Cat) { if (!busy) { busy = true; page.go("gapFill", "key" to m.key, "start" to g.start, "end" to g.end, "cat" to k.id) { if (!it.ok) busy = false } } }
    val lift = remember { Animatable(1f) }
    LaunchedEffect(g.start) { if (page.way == 0) { lift.snapTo(0f); lift.animateTo(1f, Motion.move(.001f)) } }

    Column {
        Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(if (m.total > 14) 2.dp else 5.dp)) {
                repeat(m.total.coerceAtMost(60)) { i ->
                    val on by animateColorAsState(if (i < m.step) c.spark else c.fill, Motion.fade(), label = "step")
                    Box(Modifier.weight(1f).height(5.dp).background(on, CircleShape))
                }
            }
            T(buildAnnotatedString { withStyle(SpanStyle(color = c.ink, fontWeight = FontWeight(600))) { append(m.count) }; append(" "); append(m.left.tied()) }, 14f, 400, c.soft, digits = true)
        }
        Card(Modifier.padding(top = 14.dp).graphicsLayer { alpha = .3f + .7f * lift.value; translationY = (1f - lift.value) * 8.dp.toPx() }, 0.dp) {
            Column(Modifier.padding(start = 18.dp, top = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(5.dp)) {
                m.before?.let { Beside(it) }
                Column(Modifier.fillMaxWidth().drawBehind {
                    val w = 4.dp.toPx()
                    drawLine(c.spark, Offset(w / 2, 0f), Offset(w / 2, size.height), w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w * 2, w), 0f))
                }.padding(start = 18.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(2.dp)) {
                    T(g.when_, 23f, 700, big = true, spacing = -.008f, digits = true, heading = true)
                    T(g.ask.tied(), 14f, 400, c.soft)
                }
                m.after?.let { Beside(it) }
            }
        }
        if (m.usual.isNotEmpty()) {
            Heading(t["usual", "Usually ito ginagawa mo", "You usually do this"], Modifier.padding(start = 4.dp, end = 4.dp, top = 22.dp, bottom = 12.dp), 17f)
            Grid(m.usual) { x, cell -> TileButton(x, "", false, cell, 82.dp, 17.dp) { fill(x) } }
        }
        if (m.rest.isNotEmpty()) {
            Heading(t["rest", "Iba pa", "More"], Modifier.padding(start = 4.dp, end = 4.dp, top = 22.dp, bottom = 12.dp), 17f)
            Grid(m.rest) { x, cell -> TileButton(x, "", false, cell, 48.dp, 13.dp, middle = true) { fill(x) } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(15.dp)
            Btn(t["skip", "Skip"], Modifier.weight(1f), height = 46.dp, size = 15f, shape = shape) { if (!busy) { busy = true; page.go("gapSkip", "key" to m.key, "start" to g.start) { busy = false } } }
            Btn(t["split", "Hatiin ang oras", "Split the time"], Modifier.weight(1f), height = 46.dp, size = 15f, shape = shape) { page.open(Sheet.Add(m.key, null, g.start, g.end, gap = g.end)) }
        }
    }
}

/** What came right before or after the gap. */
@Composable
private fun Beside(x: Side) {
    val c = LocalLook.current
    Row(Modifier.heightIn(min = 38.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Mark(c.mark(x.cat), 38.dp)
        Column { T(x.cat.name, 15f, 600); T(x.text, 13f, 400, c.soft) }
    }
}

@Composable
private fun Done(u: Shell, m: GapsModel) {
    val d = m.done ?: return
    Card(pad = 0.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Heading(d.title, Modifier.padding(bottom = 4.dp))
            T(d.text.tied(), 15f, 400, LocalLook.current.soft, align = TextAlign.Center, heading = true)
            if (d.next != null) Btn(d.next.text, Modifier.padding(top = 16.dp), primary = true, height = 44.dp) { u.page.goGapDay(d.next.id, -1) }
        }
    }
}

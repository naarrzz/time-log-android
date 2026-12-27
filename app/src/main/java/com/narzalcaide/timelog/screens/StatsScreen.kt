package com.narzalcaide.timelog.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

@Composable
internal fun StatsScreen(u: Shell, m: WeekModel, list: LazyListState) {
    val t = m.t; val page = u.page; val mine = m.whoOn == null
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(page.opened, m.mode) { sweep.snapTo(0f); sweep.animateTo(1f, tween(450, easing = LinearOutSlowInEasing)) }
    val part = { sweep.value }
    // A swipe anywhere on the screen is another week or month. What changes with it moves along.
    val flip = rememberFlip(m.title + m.mode, page.way); val moves = Modifier.flipped(flip)
    Screen(list, Modifier.flips(flip, m.canPrev, m.canNext) { page.goWeek(it) }) {
        part("top", 0.dp) {
            ScreenTitle(t["title", "Stats"], "") {
                if (mine) Seg(remember(t) { listOf(Choice("week", t["week", "Week"]), Choice("month", t["month", "Month"])) }, page.mode) { page.goMode(it) }
            }
        }
        if (m.who.size > 1) part("who", 14.dp) {
            Box(Modifier.fillMaxWidth(), Alignment.Center) { Seg(remember(m.who) { m.who.map { it.first } }, page.who.orEmpty()) { page.goWho(it) } }
        }
        if (m.insight.isNotEmpty()) part("insight", 14.dp) { Insight(m, part) }
        part("time", if (m.insight.isEmpty()) 14.dp else 18.dp, moves) { TimeCard(u, m, part) }
        part("shares", modifier = moves) {
            Section(t["shares", "Saan napunta oras mo?", "Where'd your time go?"]) {
                if (m.shares.isEmpty()) Quiet(t["empty", "Wala pa. Chill ka pa siguro.", "Nothing yet."])
                m.shares.forEachIndexed { i, x -> if (i > 0) Rule(); ShareLine(x, part) }
                m.subs.forEach { Rows(it, m.shares.isNotEmpty()) }
            }
        }
        if (m.kasabay.isNotEmpty()) part("kasabay", modifier = moves) { Section(t["kasabay", "Kasabay", "Multitasking"]) { m.kasabay.forEachIndexed { i, b -> Rows(b, i > 0) } } }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) = Column {
    Heading(title, Modifier.padding(start = 4.dp, end = 4.dp, bottom = 12.dp), 17f)
    Card(pad = 0.dp) { Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) { content() } }
}

/** The headline, and a bar per goal: a piece per time for "5x a week". */
@Composable
private fun Insight(m: WeekModel, sweep: () -> Float) {
    val c = LocalLook.current
    Card {
        T(m.insight, 18f, 700, big = true, spacing = .004f, line = 1.25f, heading = true)
        m.goals.forEach { g ->
            Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
                    T(g.title, 14f, 500, modifier = Modifier.weight(1f))
                    T(g.value, 13f, 400, c.soft, digits = true, align = TextAlign.End)
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) {
                    val n = g.parts.size.coerceAtLeast(1)
                    // the sweep crosses the pieces one after another
                    g.parts.forEachIndexed { i, p -> Track(p, if (g.over) c.warn else if (c.dark) g.mark else g.c, Modifier.weight(1f), 7.dp) { (sweep() * n - i).coerceIn(0f, 1f) } }
                }
            }
        }
    }
}

@Composable
private fun TimeCard(u: Shell, m: WeekModel, sweep: () -> Float) {
    val page = u.page; val t = m.t
    var hit by remember(m.title, m.whoOn) { mutableStateOf<Pair<String, Seg>?>(null) }
    var day by remember(m.title, m.whoOn) { mutableStateOf<String?>(null) }
    Card {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            T(m.title, 16f, 700, modifier = Modifier.weight(1f), big = true, spacing = .004f, lines = 1)
            RoundBtn(Ic.Back, t["prev", "Nakaraang linggo", "Previous week"], icon = 17f, enabled = m.canPrev) { page.goWeek(-1) }
            RoundBtn(Ic.Next, t["next", "Susunod na linggo", "Next week"], icon = 17f, enabled = m.canNext) { page.goWeek(1) }
        }
        if (m.month != null) Month(m, m.month, sweep) { page.openDay(it) }
        else if (m.days.isNotEmpty()) {
            WeekBars(m, hit, sweep, { if (m.whoOn == null) page.openDay(it) else day = if (day == it) null else it }) { hit = it; if (m.whoOn != null) day = it.first }
            Row(Modifier.padding(horizontal = margin() + 10.dp)) { Axis(Modifier.padding(top = 2.dp)) }
            if (m.whoOn == null || hit != null) Picked(m, hit) { if (m.whoOn == null) page.openDay(it) else day = it }
        }
        if (m.note.isNotEmpty()) Quiet(m.note, Modifier.padding(top = 10.dp))
        val open = m.days.firstOrNull { it.key == day }
        if (m.whoOn != null && open != null) {
            Heading(open.label, Modifier.padding(top = 18.dp, bottom = 4.dp))
            if (open.logs.isEmpty()) Quiet(open.empty)
            open.logs.forEachIndexed { i, x -> if (i > 0) Rule(); LogFace(x, t) }
        }
    }
}

/** The room for a day's name and its hours beside its strip. It grows with the phone's text size. */
@Composable
private fun margin() = 30.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)

/** Seven days as strips. Tap a color, or hold and slide to read along. A day's name opens that day. */
@Composable
private fun WeekBars(m: WeekModel, hit: Pair<String, Seg>?, sweep: () -> Float, onDay: (String) -> Unit, onHit: (Pair<String, Seg>) -> Unit) {
    val c = LocalLook.current
    val buzz = rememberBuzz()
    val days by rememberUpdatedState(m.days); val pick by rememberUpdatedState(onHit); val open by rememberUpdatedState(onDay); val was by rememberUpdatedState(hit)
    val edge = margin()
    Column(Modifier.pointerInput(edge) {
        val side = (edge + 10.dp).toPx(); val row = 30.dp.toPx()
        fun at(p: Offset) {
            val d = days.getOrNull((p.y / row).toInt().coerceIn(0, days.lastIndex))?.takeIf { !it.off } ?: return
            val x = ((p.x - side) / (size.width - 2 * side)).coerceIn(0f, .9999f)
            val s = d.segs.firstOrNull { x >= it.s && x < it.e } ?: return
            if (was?.first == d.key && was?.second?.s == s.s) return
            buzz.light(); pick(d.key to s)
        }
        awaitEachGesture {
            val down = awaitFirstDown()
            if (down.position.x < side - 6.dp.toPx()) {
                while (true) {
                    val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (e.isConsumed || (e.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                    if (!e.pressed) { e.consume(); days.getOrNull((down.position.y / row).toInt())?.takeIf { !it.off }?.let { buzz.light(); open(it.key) }; return@awaitEachGesture }
                }
            }
            var tapped = false; var moved = false
            withTimeoutOrNull(200) {
                while (true) {
                    val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (e == null || e.isConsumed || abs(e.position.x - down.position.x) > 8.dp.toPx() || abs(e.position.y - down.position.y) > 8.dp.toPx()) { moved = true; break }
                    if (!e.pressed) { e.consume(); tapped = true; break }
                }
            }
            if (moved) return@awaitEachGesture
            at(down.position)
            if (tapped) return@awaitEachGesture
            while (true) {   // reading along: nothing scrolls meanwhile
                val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                e.consume()
                if (!e.pressed) break
                at(e.position)
            }
        }
    }) {
        m.days.forEach { d ->
            Row(Modifier.fillMaxWidth().height(30.dp).semantics { contentDescription = "${d.label}, ${d.hours}" }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                T(d.title, 13f, 400, c.soft, Modifier.width(edge), lines = 1, wrap = false)
                DayBar(d.segs, Modifier.weight(1f), sweep = sweep, hit = hit?.takeIf { it.first == d.key }?.second)
                T(d.hours, 13f, 400, c.soft, Modifier.width(edge), digits = true, align = TextAlign.End, lines = 1, wrap = false)
            }
        }
    }
}

/** What's picked in the strips. A tap opens its day. */
@Composable
private fun Picked(m: WeekModel, hit: Pair<String, Seg>?, open: (String) -> Unit) {
    val c = LocalLook.current
    Column(Modifier.padding(top = 12.dp)) {
        Rule()
        Row((if (hit == null) Modifier else Modifier.press(RoundedCornerShape(8.dp), .99f) { open(hit.first) }).fillMaxWidth().heightIn(min = 44.dp).padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (hit == null) T(m.t["hint", "I-tap o i-hold ang kulay para makita kung ano.", "Tap or hold a color to see what it was."].tied(), 13f, 400, c.soft)
            else {
                val s = hit.second
                if (s.cat != null) Mark(c.mark(s.cat), 18.dp)
                T(buildAnnotatedString { withStyle(SpanStyle(color = c.ink, fontWeight = FontWeight(600))) { append(s.title.ifEmpty { s.cat?.name.orEmpty() }) }; append(" · ${s.dur.replace(' ', '\u00a0')}") }, 13f, 400, c.soft, Modifier.weight(1f), digits = true)
                T(s.when_, 13f, 400, c.soft, digits = true, lines = 1, wrap = false)
            }
        }
    }
}

/** A calendar, Sunday first. Each day shows its strip and hours; a tap opens it. */
@Composable
private fun Month(m: WeekModel, days: List<WeekDay>, sweep: () -> Float, open: (String) -> Unit) {
    val c = LocalLook.current
    val shape = RoundedCornerShape(9.dp)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) { m.dows.forEach { T(it, 11f, 400, c.soft, Modifier.weight(1f), align = TextAlign.Center) } }
        (List(m.lead) { null } + days).chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
                week.forEach { d ->
                    if (d == null) Spacer(Modifier.weight(1f))
                    else Column((if (d.off) Modifier.weight(1f).graphicsLayer { alpha = .35f } else Modifier.weight(1f).press(shape) { open(d.key) }.semantics { contentDescription = "${d.label}, ${d.hours}" })
                        .background(c.fill, shape).then(if (d.today) Modifier.border(2.dp, c.accent, shape) else Modifier).height(54.dp).padding(5.dp), Arrangement.spacedBy(4.dp)) {
                        T(d.n, 12f, 600, lines = 1, line = 1.2f)
                        if (!d.off) {
                            DayBar(d.segs, height = 6.dp, sweep = sweep)
                            T(d.hours, 11f, 400, c.soft, digits = true, lines = 1, wrap = false, line = 1.2f)
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Where the time went. The bar carries the color, so there's no mark in front. */
@Composable
private fun ShareLine(x: Share, sweep: () -> Float) {
    val c = LocalLook.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) { T(x.title, 15f, 600); Track(x.part, c.mark(x.cat), sweep = sweep) }
        Column(Modifier.width(66.dp), horizontalAlignment = Alignment.End) {
            T(x.dur, 14f, 600, digits = true, lines = 1, wrap = false)
            T(x.pct, 12f, 500, c.soft, digits = true, lines = 1)
        }
    }
}

@Composable
private fun Rows(b: Block, space: Boolean) {
    val c = LocalLook.current
    if (b.title.isNotEmpty()) Small(b.title, Modifier.padding(top = if (space) 14.dp else 4.dp, bottom = 2.dp))
    if (b.text.isNotEmpty()) Quiet(b.text, Modifier.padding(vertical = 6.dp))
    b.rows.forEachIndexed { i, x -> if (i > 0) Rule(); Line(if (c.dark) x.mark else x.c, x.title, x.sub, x.value) }
}

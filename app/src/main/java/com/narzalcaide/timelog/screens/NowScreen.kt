package com.narzalcaide.timelog.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** What every screen needs: the page, and what opens over the screens. */
@Stable
internal class Shell(val page: Page, val menu: MenuHost, val picks: PickHost) {
    val row = OpenRow()
    /** Where each screen is scrolled to, also while the page shows over it. */
    val lists = TABS.associateWith { LazyListState() }
    var opened = 0; var toTop = 0
}

/** A screen's name, and a line under it. */
@Composable
internal fun ScreenTitle(title: String, line: String, side: (@Composable () -> Unit)? = null) = Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(1.dp)) {
        T(title, 28f, 700, modifier = Modifier.semantics { heading() }, big = true, spacing = -.011f, line = 1.1f, lines = 1)
        if (line.isNotEmpty()) T(line, 13f, 400, LocalLook.current.soft, lines = 1)
    }
    side?.invoke()
}

/** "Offline…" and the like. It only shows when there's something to say. */
@Composable
internal fun SyncLine(u: Shell) {
    val a = u.page.app ?: return
    val c = LocalLook.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        T(a.sync.removeSuffix(a.fix).trim().tied(), 13f, 400, if (a.warn) c.warn else c.soft)
        if (a.fix.isNotEmpty()) Btn(a.fix) { u.page.go("syncFix") }
    }
}

@Composable
internal fun NowScreen(u: Shell, m: NowModel, list: LazyListState) {
    val t = m.t
    val sync = !u.page.app?.sync.isNullOrEmpty()
    Screen(list) {
        part("top", 0.dp) { ScreenTitle(t["title", "Ngayon", "Now"], m.date) }
        if (sync) part("sync", 14.dp) { SyncLine(u) }
        part("live", 14.dp) { LiveCard(u, m) }
        part("tiles", if (m.live == null) 18.dp else 4.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Heading(t["ask", "So, anong ganap?", "So, whatcha doin'?"], Modifier.weight(1f))
                    Btn(t["editTiles", "Edit tiles"]) { u.page.open(Sheet.Tiles) }
                }
                Grid(m.tiles + null) { x, cell ->
                    if (x == null) AddTile(t["addTile", "Add tile"], cell) { u.page.open(Sheet.NewTile) }
                    else key(x.cat.id) { NowTile(u, x, t, cell) }
                }
            }
        }
        part("day") { DayPart(u, m) }
        if (!m.day.today && m.day.totals.isNotEmpty()) part("totals") {
            Card {
                Heading(t["total", "Total"], Modifier.padding(bottom = 8.dp))
                m.day.totals.forEachIndexed { i, x -> if (i > 0) Rule(); Line(LocalLook.current.mark(x.cat), x.title, value = x.dur) }
            }
        }
    }
}

@Composable
private fun NowTile(u: Shell, x: Tile, t: Words, modifier: Modifier) {
    val id = x.cat.id
    TileButton(x.cat, x.dur, x.run, modifier, menu = u.menu, held = {
        val live = u.page.now?.live
        listOfNotNull(
            if (x.run) MenuItem(t["stopMenu", "Stop"], Ic.StopCircle, true) { u.page.stop() } else MenuItem(t["start", "Simulan", "Start"], Ic.Play) { u.page.tap(id, on = true) },
            if (live == null || live.cat.id == id) null else MenuItem(if (live.kas.any { it.cat.id == id }) t["kasEnd", "Tapusin ang Kasabay", "End multitask"] else t["kasabayOn", "Kasabay", "Multitask"], Ic.Squares) { u.page.go("kas", "cat" to id) },
            MenuItem(t["earlier", "I-log ng mas maaga", "Log it earlier"], Ic.Earlier) { u.page.open(Sheet.Add(u.page.day, id)) },
        )
    }) { u.page.tap(id, on = !x.run) }
}

@Composable
private fun AddTile(text: String, modifier: Modifier, onTap: () -> Unit) {
    val c = LocalLook.current
    Column(modifier.press(RoundedCornerShape(15.dp), label = text, onClick = onTap).background(c.fill).heightIn(min = 70.dp).padding(10.dp), Arrangement.SpaceBetween) {
        T("+", 20f, 600, c.soft, line = 1f)
        T(text, 14f, 600, c.soft, spacing = -.006f, line = 1.15f, lines = 2)
    }
}

// MARK: what's running

@Composable
private fun LiveCard(u: Shell, m: NowModel) {
    val c = LocalLook.current; val t = m.t; val live = m.live
    val back by animateColorAsState(if (live == null) c.surface else c.tint(live.cat.c), Motion.fade(), label = "back")
    val bar by animateColorAsState(if (live == null) c.line else c.mark(live.cat), Motion.fade(), label = "bar")
    val box = remember { arrayOf(Rect.Zero) }
    Column {
        Row(Modifier.fillMaxWidth().clip(CardShape).background(back).padding(horizontal = 16.dp, vertical = 14.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(bar, RoundedCornerShape(2.dp)))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        T(live?.label ?: m.idle, 13f, 400, c.soft, lines = 1)
                        T(live?.cat?.name ?: m.idleTitle, 21f, 700, big = true, spacing = .004f, heading = true)
                    }
                    if (live != null) Timer(u.page, live.start)
                }
                if (live != null) Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(6.dp, Alignment.End)) {
                    Btn(t["edit", "Edit"], Modifier.onGloballyPositioned { box[0] = it.boundsInRoot() }) {
                        u.picks.open(Pick.Time(box[0], t["since", "Since when?"], Page.minuteOf(live.logStart), sure = { u.page.startAt(Page.lastAt(it, System.currentTimeMillis())) }, left = { u.page.toastHide() }))
                    }
                    Btn(t["stop", "Stop na", "Stop"], quiet = c.accent, dot = c.accent) { u.page.stop() }
                }
            }
        }
        if (live != null) key(live.cat.id) { Extras(u, live, t) }
    }
}

@Composable
private fun Timer(page: Page, start: Long) = T(Page.timer(page.clock - start), 28f, 700, big = true, spacing = -.004f, digits = true, lines = 1, wrap = false)

/** One line under the live card. Each side opens its choices only when tapped. */
@Composable
private fun Extras(u: Shell, live: Live, t: Words) {
    var open by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val enter = expandVertically(Motion.move()) + fadeIn(Motion.fade()); val exit = shrinkVertically(Motion.move()) + fadeOut(Motion.gone())
    fun turn(id: String) { open = if (open == id) "" else id; adding = false }
    Column(Modifier.padding(top = 6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp)) {
            Side(live.sub?.let { it + if (live.subDur.isEmpty()) "" else " · ${live.subDur}" } ?: t["specifically", "+ Specifically"], live.sub != null, open == "subs", if (live.sub != null) Ic.Label else null) { turn("subs") }
            Side(if (live.kas.isEmpty()) t["kasabay", "+ Kasabay", "+ Multitask"] else t["kasabayOn", "Kasabay", "Multitask"] + ": " + live.kas[0].cat.name + if (live.kas.size > 1) " +${live.kas.size - 1}" else "", live.kas.isNotEmpty(), open == "kas", null) { turn("kas") }
        }
        AnimatedVisibility(open == "subs", enter = enter, exit = exit) {
            Box(Modifier.padding(top = 4.dp, bottom = 6.dp)) {
                if (adding) NewLabel(t) { name -> adding = false; if (name != null) { u.page.go("subAdd", "name" to name); open = "" } }
                else Chips {
                    live.subs.forEach { s -> Chip(s, live.sub == s) { u.page.go("sub", "v" to s.takeIf { live.sub != s }) { if (it.ok) open = "" } } }
                    Btn(if (live.subs.isEmpty()) "+ " + t["add", "Add"] else "+", label = t["subNew", "Ano 'yan?", "What is it?"]) { adding = true }
                }
            }
        }
        AnimatedVisibility(open == "kas", enter = enter, exit = exit) {
            Column(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(12.dp)) {
                if (live.hint.isNotEmpty()) Quiet(live.hint, size = 13f)
                Chips {
                    (if (more) live.all else live.quick).forEach { k ->
                        val on = live.kas.firstOrNull { it.cat.id == k.id }
                        Chip(k.name + if (on == null) "" else " · ${on.dur}", on != null, live = true) { u.page.go("kas", "cat" to k.id) }
                    }
                    if (live.all.size > live.quick.size) Btn(if (more) t["less", "Less"] else t["more", "Iba pa", "More"]) { more = !more }
                }
            }
        }
    }
}

@Composable
private fun Side(text: String, set: Boolean, open: Boolean, icon: Ic?, onTap: () -> Unit) {
    val c = LocalLook.current
    val ink = if (open) c.accent else if (set) c.ink else c.soft
    Row(Modifier.press(RoundedCornerShape(8.dp), onClick = onTap).heightIn(min = 44.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, 16f, ink)
        T(text, 14f, 600, ink, spacing = .009f, lines = 1)
    }
}

@Composable
private fun NewLabel(t: Words, done: (String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun add() { if (name.isNotBlank()) done(name.trim()) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Field(name, { name = it }, t["subNew", "Ano 'yan?", "What is it?"], Modifier.weight(1f).focusRequester(focus), keys = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), onDone = ::add)
        Btn(t["add", "Add"]) { add() }
        Btn(t["nvm", "Nvm"]) { done(null) }
    }
}

// MARK: the day

@Composable
private fun DayPart(u: Shell, m: NowModel) {
    val t = m.t; val d = m.day; val page = u.page
    val box = remember { arrayOf(Rect.Zero) }
    val open = u.row
    val prev = page.step(d.key, -1, d.min); val next = if (d.today) null else page.step(d.key, 1, "")
    val pickDay = t["pickDay", "Pumili ng araw", "Pick a day"]
    Flip(d.key, page.way, prev != null, next != null, go = { by -> page.goDay(if (by < 0) prev else next, by) }) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Row(Modifier.weight(1f)) {
                    Row(Modifier.onGloballyPositioned { box[0] = it.boundsInRoot() }.press(RoundedCornerShape(10.dp), .98f, label = pickDay) {
                        u.picks.open(Pick.Date(box[0], pickDay, d.key, d.min, d.max) { page.goDay(it, if (it < d.key) -1 else 1) })
                    }.heightIn(min = 44.dp).padding(end = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Heading(d.title); Chevron(down = true) }
                }
                if (!d.today) Btn(t["today", "Today"]) { page.goDay(null, 1) }
                RoundBtn(Ic.Plus, t["addLog", "Magdagdag ng log", "Add a log"]) { page.open(Sheet.Add(d.key)) }
            }
            Card {
                DayBar(d.segs, now = d.now)
                Axis(Modifier.padding(top = 6.dp))
                Column(Modifier.padding(top = 8.dp)) {
                    if (d.logs.isEmpty()) Quiet(d.empty, Modifier.padding(vertical = 8.dp))
                    d.logs.forEachIndexed { i, x -> key(x.id ?: "head-${x.when_}") { LogLine(u, x, d.key, t, open, i > 0) } }
                    if (d.partner.isNotEmpty()) {
                        Small(t["sharedYou", "Shared sa'yo", "Shared with you"], Modifier.padding(top = 14.dp, bottom = 2.dp))
                        d.partner.forEachIndexed { i, x -> if (i > 0) Rule(); PartnerLine(u, x, d.key, t) }
                    }
                }
            }
        }
    }
}

/** A log: what it was, when, and how long. A ride of a longer trip sits under it, a little in. */
@Composable
internal fun LogFace(x: LogRow, t: Words) {
    val c = LocalLook.current
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = if (x.part) 22.dp else 0.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Mark(c.mark(x.cat))
        Column(Modifier.weight(1f)) {
            T(buildAnnotatedString {
                append(x.title)
                if (x.sub.isNotEmpty()) withStyle(SpanStyle(color = c.soft, fontWeight = FontWeight(500))) { append(" · ${x.sub}") }
            }, 15f, if (x.part) 500 else 600)
            T(buildAnnotatedString {
                append(x.when_ + if (x.kas.isEmpty()) "" else " · ${x.kas}")
                if (x.shared) { append(" · "); withStyle(SpanStyle(color = c.accent, fontWeight = FontWeight(600))) { append(t["shared", "Shared"]) } }
            }, 13f, 400, c.soft)
        }
        T(x.dur, 14f, if (x.head) 700 else 600, digits = true, lines = 1, wrap = false)
    }
}

@Composable
private fun LogLine(u: Shell, x: LogRow, day: String, t: Words, open: OpenRow, rule: Boolean) {
    val page = u.page; val id = x.id
    Column {
        if (rule) Rule(if (x.part) Modifier.padding(start = 22.dp) else Modifier)
        if (id == null) { LogFace(x, t); return@Column }
        val edit = { page.open(Sheet.Edit(day, id)) }
        val face = @Composable {
            Box(Modifier.holdable(u.menu, {
                val change = MenuItem(t["editLog", "I-edit", "Edit"], Ic.Pencil) { edit() }
                Held(
                    if (x.live) listOf(change, MenuItem(t["stopMenu", "Stop"], Ic.StopCircle, true) { page.stop() })
                    else listOfNotNull(change, if (x.canAgain) MenuItem(t["again", "Simulan ulit", "Start again"], Ic.Play) { page.tap(x.cat.id, on = true) } else null, MenuItem(t["del", "Burahin", "Delete"], Ic.Trash, true) { page.delete(day, id) }),
                    16.dp, true,
                ) { LogFace(x, t) }
            }, onTap = edit)) { LogFace(x, t) }
        }
        if (x.live) face()
        else SwipeRow(id, open, id in page.gone, t["editLog", "I-edit", "Edit"], t["del", "Burahin", "Delete"], edit, { page.delete(day, id) }, face)
    }
}

@Composable
private fun PartnerLine(u: Shell, x: Partner, day: String, t: Words) {
    val add = t["addTheirs", "Idagdag", "Add"]; val c = LocalLook.current
    Line(c.mark(x.cat), x.title, listOf(x.when_, x.who).filter(String::isNotEmpty).joinToString(" · "), end = {
        if (x.mine) T(t["haveIt", "Nasa log mo na", "Already in your log"], 13f, 400, c.soft)
        else if (x.end > x.start) Btn(add) { u.page.open(Sheet.Add(day, x.addCat, x.start, x.end)) }
    })
}

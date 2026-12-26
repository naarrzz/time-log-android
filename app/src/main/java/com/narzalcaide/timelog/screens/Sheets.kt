package com.narzalcaide.timelog.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** The sheets that are open, one over the other. */
@Composable
internal fun SheetHost(u: Shell) = u.page.sheets.forEach { o ->
    key(o) {
        when (val s = o.sheet) {
            is Sheet.Edit -> EditSheet(u, o, s)
            is Sheet.Add -> AddSheet(u, o, s)
            Sheet.Tiles -> TilesSheet(u, o)
            Sheet.NewTile -> NewTileSheet(u, o)
            Sheet.Goals, Sheet.Scheds -> ListSheet(u, o, s == Sheet.Goals)
            is Sheet.Goal -> GoalSheet(u, o, s)
            is Sheet.Sched -> SchedSheet(u, o, s)
            Sheet.Looks, Sheet.Lang -> PickSheet(u, o, s == Sheet.Looks)
        }
    }
}

/**
 * A sheet from the bottom. Pull it down, tap beside it, or press Back to close it. [keep]: there are changes that would be lost,
 * so only its own buttons and Back do. [view]: the part that scrolls. [left]: it closed.
 */
@Composable
internal fun SheetFrame(u: Shell, o: OpenSheet, keep: Boolean = false, scroll: ScrollState = rememberScrollState(), foot: (@Composable () -> Unit)? = null, view: (LayoutCoordinates) -> Unit = {}, left: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalLook.current; val e = LocalEdges.current; val page = u.page
    val low = if (WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp) 0.dp else e.bottom   // over the keyboard there's no bar to clear
    val scope = rememberCoroutineScope()
    val show = remember { Animatable(0f) }
    val pull = remember { Animatable(0f) }
    var tall by remember { mutableIntStateOf(1) }
    val gone by rememberUpdatedState(left); val held by rememberUpdatedState(keep)
    LaunchedEffect(o.closing) {
        if (!o.closing) show.animateTo(1f, Motion.move(.0005f))
        else { gone(); show.animateTo(0f, Motion.move(.004f)); page.sheets.remove(o) }
    }
    BackHandler(!o.closing) { o.closing = true }
    val drag = remember {
        object : NestedScrollConnection {
            private fun move(by: Float) { val to = (pull.value + by).coerceAtLeast(0f); scope.launch { pull.snapTo(to) } }
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pull.value <= 0f || available.y >= 0f) return Offset.Zero
                val by = maxOf(available.y, -pull.value); move(by); return Offset(0f, by)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                move(available.y * if (held) .25f else 1f); return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull.value <= 0f) return Velocity.Zero
                if (!held && pull.value + available.y * .12f > minOf(tall * .35f, 700f)) o.closing = true else scope.launch { pull.animateTo(0f, Motion.drop(.5f), available.y) }
                return available
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .35f * (show.value * (1f - pull.value / tall)).coerceIn(0f, 1f)) }.pointerInput(Unit) {
        awaitEachGesture { awaitFirstDown().consume(); if (waitForUpOrCancellation() != null && !held) o.closing = true }
    }.imePadding(), Alignment.BottomCenter) {
        val shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = minOf(maxHeight * .92f, maxHeight - e.top - 8.dp)).onSizeChanged { tall = it.height.coerceAtLeast(1) }
                .graphicsLayer { translationY = (1f - show.value) * (size.height + 40f) + pull.value }.clip(shape).background(c.bg).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }.nestedScroll(drag),
        ) {
            Column(Modifier.weight(1f, false).onGloballyPositioned { view(it) }.verticalScroll(scroll, overscrollEffect = null).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = if (foot == null) low + 24.dp else 14.dp), Arrangement.spacedBy(14.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 5.dp).background(c.line, RoundedCornerShape(3.dp)))
                content()
            }
            if (foot != null) Column(Modifier.fillMaxWidth()) { Rule(Modifier.graphicsLayer { alpha = if (scroll.canScrollForward) 1f else 0f }); Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = low + 14.dp)) { foot() } }
        }
    }
}

@Composable
internal fun SheetTitle(text: String, done: String? = null, onDone: () -> Unit = {}) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    T(text, 20f, 700, modifier = Modifier.weight(1f).semantics { heading() }, big = true, spacing = .004f, heading = true)
    if (done != null) Btn(done, onClick = onDone)
}

@Composable
internal fun Wrong(text: String) {
    if (text.isNotEmpty()) T(text, 13f, 400, LocalLook.current.warn, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** A sheet's content, from the page. Until it's in, nothing shows; if it's gone, the sheet closes. */
@Composable
private fun <X> rememberSheet(u: Shell, o: OpenSheet, view: String, args: JSONObject, again: Int, read: (JSONObject, Boolean) -> X?): X? {
    var m by remember { mutableStateOf<X?>(null) }
    LaunchedEffect(again) { val x = u.page.sheet(view, args, read); if (x != null) m = x else if (!o.closing) { if (m == null) u.page.sheets.remove(o) else o.closing = true } }
    return m
}

private fun json(vararg p: Pair<String, Any?>) = JSONObject().apply { p.forEach { (k, v) -> if (v != null) put(k, v) } }

// MARK: edit a log

@Composable
private fun EditSheet(u: Shell, o: OpenSheet, s: Sheet.Edit) {
    var again by remember { mutableIntStateOf(0) }
    val m = rememberSheet(u, o, "log", json("key" to s.key, "id" to s.id), again, ::logModel) ?: return
    val page = u.page; val t = m.t
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf(m.cat.id) }
    var sub by remember { mutableStateOf(m.sub) }
    var start by remember { mutableIntStateOf(Page.minuteOf(m.start)) }; var end by remember { mutableIntStateOf(Page.minuteOf(m.end)) }
    var wrong by remember { mutableStateOf("") }
    val timed = start != Page.minuteOf(m.start) || end != Page.minuteOf(m.end)
    val changed = !m.live && (timed || cat != m.cat.id || sub != m.sub)
    fun save() {
        val a = json("key" to s.key, "id" to s.id)
        if (start != Page.minuteOf(m.start)) a.put("start", Page.atMinute(s.key, start))   // a field left alone keeps its exact time
        if (end != Page.minuteOf(m.end)) a.put("end", Page.atMinute(s.key, end, true))
        if (cat != m.cat.id) { a.put("cat", cat); if (sub != null) a.put("sub", sub) } else if (sub != m.sub) a.put("sub", sub ?: JSONObject.NULL)
        scope.launch { val r = page.act("logSave", a); if (r.ok) { page.reload(); o.closing = true } else wrong = r.error }
    }
    SheetFrame(u, o, foot = {
        Chips {
            if (m.live) {
                val box = remember { arrayOf(Rect.Zero) }
                Btn(t["moveStart", "Palitan ang start", "Change the start"], Modifier.onGloballyPositioned { box[0] = it.boundsInRoot() }) {
                    val at = page.now?.live?.logStart ?: m.start
                    u.picks.open(Pick.Time(box[0], page.words["since", "Since when?"], Page.minuteOf(at), sure = { page.startAt(Page.lastAt(it, System.currentTimeMillis())).also { no -> if (no == null) o.closing = true } }, left = { page.toastHide() }))
                }
            }
            if (m.canDelete) Btn(t["del", "Delete log"], danger = true) { o.closing = true; page.delete(s.key, s.id) }
            if (changed) { Btn(t["cancel", "Cancel"]) { o.closing = true }; Btn(t["save", "Save"], primary = true) { save() } }
            else Btn(t["done", "Done"], primary = true) { o.closing = true }
        }
    }) {
        SheetTitle(t["title", "Ayusin natin 'to", "Let's fix this"])
        if (!m.live) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
            TimeField(t["start", "Start"], start, u.picks) { start = it; wrong = "" }
            TimeField(t["end", "End"], end, u.picks) { end = it; wrong = "" }
        }
        Wrong(wrong)
        if (m.line.isNotEmpty()) Quiet(m.line)
        if (!m.live) {
            Grid(m.cats) { x, cell -> TileButton(x, "", x.id == cat, cell) { if (cat != x.id) { cat = x.id; sub = if (x.id == m.cat.id) m.sub else null; wrong = "" } } }
            Labels(t, m.subs[cat].orEmpty(), sub) { sub = it }
            if (m.shares.isNotEmpty()) Chips {
                T(t["sharedTo", "Shared kay:", "Shared with:"], 13f, 400, LocalLook.current.soft)
                m.shares.forEach { (x, on) -> Chip(x.text, on) { scope.launch { page.act("logShare", json("key" to s.key, "id" to s.id, "sid" to x.id)); again++; page.reload() } } }
            }
        }
        Column {
            Small(t["kasabay", "Kasabay", "Multitasking"], Modifier.padding(bottom = 4.dp))
            KasPart(u, s, m) { closed -> if (closed) o.closing = true else again++; page.reload() }
        }
    }
}

@Composable
private fun Labels(t: Words, subs: List<String>, on: String?, pick: (String?) -> Unit) {
    if (subs.isEmpty()) return
    Chips {
        T(t["specifically", "Specifically"] + ":", 13f, 400, LocalLook.current.soft, Modifier.padding(end = 2.dp))
        subs.forEach { Chip(it, it == on) { pick(it.takeIf { x -> x != on }) } }
    }
}

/** What ran alongside a log: its total at a glance, its times one tap away. */
@Composable
private fun KasPart(u: Shell, s: Sheet.Edit, m: LogModel, changed: (closed: Boolean) -> Unit) {
    val page = u.page; val t = m.t; val c = LocalLook.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.animateContentSize(Motion.move())) {
        if (m.kas.isEmpty()) Quiet(t["kasNone", "Wala. Focused, love it.", "None. Focused, love it."])
        m.kas.forEachIndexed { i, k ->
            if (i > 0) Rule()
            Line(c.mark(k.cat), k.cat.name, k.when_, k.dur, chevron = true, modifier = Modifier.press(RoundedCornerShape(8.dp), .99f) { open = if (open == k.id) null else k.id })
            AnimatedVisibility(open == k.id, enter = expandVertically(Motion.move()) + fadeIn(Motion.fade()), exit = shrinkVertically(Motion.move()) + fadeOut(Motion.gone())) {
                var from by remember(k) { mutableIntStateOf(Page.minuteOf(k.start)) }; var to by remember(k) { mutableIntStateOf(Page.minuteOf(k.end)) }
                var wrong by remember(k) { mutableStateOf("") }
                val key = m.key.ifEmpty { s.key }
                Column(Modifier.padding(top = 4.dp, bottom = 12.dp), Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                        TimeField(t["start", "Start"], from, u.picks) { from = it; wrong = "" }
                        if (!k.running) TimeField(t["end", "End"], to, u.picks) { to = it; wrong = "" }
                    }
                    Wrong(wrong)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Btn(t["saveTime", "Save time"], primary = true) {
                            scope.launch {
                                val r = page.act("kasSave", json("key" to key, "id" to s.id, "kid" to k.id, "start" to if (from == Page.minuteOf(k.start)) k.start else Page.atMinute(key, from),
                                    "end" to if (k.running) null else if (to == Page.minuteOf(k.end)) k.end else Page.atMinute(key, to, true)))
                                if (r.ok) { open = null; changed(r.closed) } else wrong = r.error
                            }
                        }
                        Btn(t["kasDel", "Delete"]) { scope.launch { val r = page.act("kasDelete", json("key" to key, "id" to s.id, "kid" to k.id)); if (r.ok) { open = null; changed(r.closed) } else wrong = r.error } }
                    }
                }
            }
        }
        if (m.kasCats.isNotEmpty()) {
            Btn(if (adding) page.words["nvm", "Nvm"] else t["kasAdd", "+ Add Kasabay", "+ Add"], Modifier.padding(top = 10.dp)) { adding = !adding }
            if (adding) Chips(Modifier.padding(top = 10.dp)) {
                m.kasCats.forEach { x -> Chip(x.name, false) { scope.launch { val r = page.act("kasAdd", json("key" to m.key.ifEmpty { s.key }, "id" to s.id, "cat" to x.id)); adding = false; open = r.raw?.textOrNull("id"); changed(r.closed) } } }
            }
        }
    }
}

// MARK: add a log, or fill part of a gap

@Composable
private fun AddSheet(u: Shell, o: OpenSheet, s: Sheet.Add) {
    val gap = if (s.gap > 0) JSONObject().put("start", s.start).put("end", s.gap) else null
    val m = rememberSheet(u, o, "add", json("key" to s.key, "cat" to s.cat, "start" to s.start.takeIf { it > 0 }, "end" to s.end.takeIf { it > 0 }, "title" to s.title.ifEmpty { null }, "gap" to gap), 0, ::addModel) ?: return
    val page = u.page; val t = m.t
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(m.title) }
    var from by remember { mutableStateOf(m.start) }; var until by remember { mutableStateOf(m.end) }   // where the fields started
    var start by remember { mutableIntStateOf(Page.minuteOf(m.start)) }; var end by remember { mutableIntStateOf(Page.minuteOf(m.end)) }
    var cat by remember { mutableStateOf(m.cat) }; var sub by remember { mutableStateOf<String?>(null) }
    var wrong by remember { mutableStateOf("") }
    fun save() {
        val a = json("key" to m.key, "cat" to cat, "sub" to sub, "start" to if (start == Page.minuteOf(from)) from else Page.atMinute(m.key, start), "end" to if (end == Page.minuteOf(until)) until else Page.atMinute(m.key, end, true),
            "gap" to if (s.gap > 0) JSONObject().put("start", from).put("end", s.gap) else null)
        scope.launch {
            val r = page.act("addSave", a)
            val next = r.raw?.optJSONObject("next")
            if (!r.ok) wrong = r.error
            else if (next != null) {   // something's left, so it asks about the rest right away: Jeep, then Lakad
                title = next.text("title"); from = next.time("start"); until = next.time("end"); start = Page.minuteOf(from); end = Page.minuteOf(until); cat = next.textOrNull("cat"); sub = null; wrong = ""
                page.reload()
            } else { page.reload(); o.closing = true }
        }
    }
    SheetFrame(u, o, foot = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Wrong(wrong)
            Chips {
                Btn(t["cancel", "Nvm"]) { o.closing = true }
                Btn(t["save", "Save"], primary = true) { save() }
            }
        }
    }, left = { if (s.gap > 0) scope.launch { page.act("addStop"); page.reload() } }) {
        SheetTitle(title)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            TimeField(t["start", "Start"], start, u.picks) { start = it; wrong = "" }
            TimeField(t["end", "End"], end, u.picks) { end = it; wrong = "" }
        }
        Grid(m.cats) { x, cell -> TileButton(x, "", x.id == cat, cell) { if (cat != x.id) { cat = x.id; sub = null; wrong = "" } } }
        Labels(t, m.subs[cat].orEmpty(), sub) { sub = it }
    }
}

// MARK: a new tile

@Composable
private fun NewTileSheet(u: Shell, o: OpenSheet) {
    val m = rememberSheet(u, o, "tiles", JSONObject(), 0, ::tilesModel) ?: return
    val page = u.page; val t = m.t; val en = page.en
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var paint by remember { mutableStateOf(m.colors.firstOrNull { x -> m.list.none { !it.hidden && it.c.equals(x, true) } } ?: m.fresh) }
    var wrong by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun save() {
        if (name.isBlank()) { wrong = if (en) "Add a name first." else "Lagyan muna ng pangalan."; return }
        scope.launch { val r = page.act("tilesSave", JSONObject().put("list", tilesJson(m.list + TileDraft("new", name, paint, false, emptyList(), fresh = true)))); if (r.ok) { page.reload(); o.closing = true } else wrong = r.error }
    }
    SheetFrame(u, o) {
        SheetTitle(if (en) "New tile. What's the occasion?" else "New tile, anong ganap?")
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Swatch(u, paint, t["color", "Kulay", "Color"], m.colors) { paint = it }
            Field(name, { name = it; wrong = "" }, t["name", "Pangalan", "Name"], Modifier.weight(1f).focusRequester(focus), m.max, KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), ::save)
        }
        Wrong(wrong)
        Chips {
            Btn(page.words["nvm", "Nvm"]) { o.closing = true }
            Btn(page.words["add", "Add"], primary = true) { save() }
        }
    }
}

/** A tile's color, to tap. */
@Composable
internal fun Swatch(u: Shell, paint: String, label: String, colors: List<String>, onChange: (String) -> Unit) {
    val box = remember { arrayOf(Rect.Zero) }
    val set by rememberUpdatedState(onChange)
    val c = LocalLook.current
    Box(Modifier.onGloballyPositioned { box[0] = it.boundsInRoot() }.press(RoundedCornerShape(10.dp), .94f, label = label) { u.picks.open(Pick.Paint(box[0], label, paint, colors) { set(it) }) }
        .background(c.surface).size(40.dp).padding(4.dp).background(color(paint) ?: Color.Gray, RoundedCornerShape(7.dp)))
}

// MARK: goals and schedules

@Composable
private fun ListSheet(u: Shell, o: OpenSheet, goals: Boolean) {
    val m = u.page.settings ?: return
    val t = m.t; val c = LocalLook.current
    SheetFrame(u, o) {
        SheetTitle(if (goals) t["goals", "Goals at limits", "Goals and limits"] else t["sched", "Schedule"], t["done", "Done"]) { o.closing = true }
        Quiet(if (goals) t["goalsText", ""] else t["schedText", ""])
        Card(pad = 0.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                val rows = if (goals) m.goals else m.scheds
                if (rows.isEmpty()) Quiet(t["none", "Wala pa.", "None yet."], Modifier.padding(vertical = 8.dp))
                rows.forEachIndexed { i, r ->
                    if (i > 0) Rule()
                    Line(c.mark(r.cat), r.title, r.sub, "", chevron = true, modifier = Modifier.press(RoundedCornerShape(8.dp), .99f) { u.page.open(if (goals) Sheet.Goal(r.id) else Sheet.Sched(r.id)) }) {
                        if (r.value.isNotEmpty()) T(r.value, 14f, 400, c.soft, digits = true)
                    }
                }
            }
        }
        Row { Btn(if (goals) t["goalAdd", "+ Add goal o limit", "+ Add goal or limit"] else t["schedAdd", "+ Add schedule"]) { u.page.open(if (goals) Sheet.Goal(null) else Sheet.Sched(null)) } }
    }
}

@Composable
private fun Part(title: String, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Small(title); content() }

@Composable
private fun GoalSheet(u: Shell, o: OpenSheet, s: Sheet.Goal) {
    val m = rememberSheet(u, o, "goal", json("id" to s.id), 0, ::goalModel) ?: return
    val page = u.page; val t = m.t
    val scope = rememberCoroutineScope()
    var cat by remember { mutableStateOf(m.cat) }; var kind by remember { mutableStateOf(m.kind) }; var per by remember { mutableStateOf(m.per) }
    var times by remember { mutableIntStateOf(m.times) }; var hours by remember { mutableStateOf(m.hours) }; var wrong by remember { mutableStateOf("") }
    fun save() { scope.launch {
        val r = page.act("goalSave", json("id" to m.id, "cat" to cat, "kind" to kind, "per" to per, "times" to times, "hours" to hours.replace(',', '.').toDoubleOrNull()))
        if (r.ok) { page.reload(); o.closing = true } else wrong = r.error
    } }
    SheetFrame(u, o) {
        SheetTitle(t["title", "Goal o limit", "Goal or limit"])
        Part(t["tile", "Anong tile?", "Which tile?"]) { Chips { m.cats.forEach { x -> Chip(x.name, x.id == cat) { cat = x.id; wrong = "" } } } }
        Row { Seg(m.kinds, kind) { kind = it; wrong = "" } }
        Row { Seg(m.pers, per) { per = it; wrong = "" } }
        AnimatedVisibility(per == "day" && kind == "goal", enter = expandVertically(Motion.move()) + fadeIn(Motion.fade()), exit = shrinkVertically(Motion.move()) + fadeOut(Motion.gone())) {
            Part(t["times", "Ilang beses a week?", "How many times a week?"]) { Chips { m.timesOpts.forEach { x -> Chip(x.text, x.id == "$times") { times = x.id.toIntOrNull() ?: 7 } } } }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            T(t["hours", "Ilang oras?", "How many hours?"], 13f, 400, LocalLook.current.soft)
            Field(hours, { x -> hours = x.filter { it.isDigit() || it == '.' || it == ',' }; wrong = "" }, "0", Modifier.width(100.dp), 5, KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), ::save)
        }
        Wrong(wrong)
        Chips {
            if (!m.isNew && m.id != null) Btn(t["del", "Delete"], danger = true) { page.go("goalDelete", "id" to m.id); o.closing = true }
            Btn(t["cancel", "Nvm"]) { o.closing = true }
            Btn(t["save", "Save"], primary = true) { save() }
        }
    }
}

@Composable
private fun SchedSheet(u: Shell, o: OpenSheet, s: Sheet.Sched) {
    val m = rememberSheet(u, o, "sched", json("id" to s.id), 0, ::schedModel) ?: return
    val page = u.page; val t = m.t; val c = LocalLook.current
    val scope = rememberCoroutineScope()
    fun minute(hm: String) = hm.split(":").let { (it.getOrNull(0)?.toIntOrNull() ?: 9) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    fun hm(x: Int) = "${(x / 60).toString().padStart(2, '0')}:${(x % 60).toString().padStart(2, '0')}"
    var cat by remember { mutableStateOf(m.cat) }; var days by remember { mutableStateOf(m.days) }
    var start by remember { mutableIntStateOf(minute(m.start)) }; var end by remember { mutableIntStateOf(minute(m.end)) }
    var until by remember { mutableStateOf(m.until) }; var wrong by remember { mutableStateOf("") }
    SheetFrame(u, o) {
        SheetTitle(t["title", "Schedule"])
        Part(t["tile", "Anong tile?", "Which tile?"]) { Chips { m.cats.forEach { x -> Chip(x.name, x.id == cat) { cat = x.id; wrong = "" } } } }
        Part(t["days", "Anong araw?", "Which days?"]) { Chips { m.dows.forEach { x -> val d = x.id.toIntOrNull() ?: return@forEach; Chip(x.text, d in days) { days = if (d in days) days - d else days + d; wrong = "" } } } }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            TimeField(t["start", "Start"], start, u.picks) { start = it; wrong = "" }
            TimeField(t["end", "End"], end, u.picks) { end = it; wrong = "" }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val label = t["until", "Last day (optional)"]
            T(label, 13f, 400, c.soft)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val box = remember { arrayOf(Rect.Zero) }
                Box(Modifier.onGloballyPositioned { box[0] = it.boundsInRoot() }.press(RoundedCornerShape(10.dp), .98f, label = label) { u.picks.open(Pick.Date(box[0], label, until, "", "") { until = it }) }
                    .background(c.surface).heightIn(min = 40.dp).widthIn(min = 132.dp).padding(horizontal = 12.dp), Alignment.CenterStart) { T(if (until.isEmpty()) "–" else dayText(until), 16f, 400, if (until.isEmpty()) c.soft else c.ink, digits = true, lines = 1) }
                if (until.isNotEmpty()) RoundBtn(Ic.Close, page.words["del", "Burahin", "Delete"], 32.dp, 15f) { until = "" }
            }
        }
        Wrong(wrong)
        Chips {
            if (!m.isNew && m.id != null) Btn(t["del", "Delete"], danger = true) { page.go("schedDelete", "id" to m.id); o.closing = true }
            Btn(t["cancel", "Nvm"]) { o.closing = true }
            Btn(t["save", "Save"], primary = true) {
                scope.launch {
                    val r = page.act("schedSave", json("id" to m.id, "cat" to cat, "days" to JSONArray(days.toList()), "start" to hm(start), "end" to hm(end), "until" to until.ifEmpty { null }))
                    if (r.ok) { page.reload(); o.closing = true } else wrong = r.error
                }
            }
        }
    }
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private fun dayText(key: String): String { val p = key.split("-").map { it.toIntOrNull() ?: 0 }; return if (p.size == 3) "${MONTHS.getOrElse(p[1] - 1) { "" }} ${p[2]}, ${p[0]}" else key }

// MARK: looks and language

@Composable
private fun PickSheet(u: Shell, o: OpenSheet, looks: Boolean) {
    val page = u.page; val m = page.settings ?: return; val t = m.t
    SheetFrame(u, o) {
        SheetTitle(if (looks) t["looks", "Looks"] else t["lang", "Language"], t["done", "Done"]) { o.closing = true }
        if (looks) Seg(m.themes, page.theme ?: m.theme, Modifier.fillMaxWidth(), wide = true) { page.theme = it; page.go("theme", "v" to it) }
        else Seg(m.langs, m.lang, Modifier.fillMaxWidth(), wide = true) { page.go("lang", "v" to it) { page.reload() } }
        Spacer(Modifier.size(2.dp))
    }
}

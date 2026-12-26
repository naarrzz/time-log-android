package com.narzalcaide.timelog.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

/** A tile being edited. Its labels are kept as typed ("Push, Pull") until it's saved. */
@Stable
private class Draft(val id: String, name: String, c: String, hidden: Boolean, subs: List<String>, val was: Boolean, val fresh: Boolean) {
    var name by mutableStateOf(name); var c by mutableStateOf(c); var hidden by mutableStateOf(hidden); var subs by mutableStateOf(subs.joinToString(", "))
    fun out() = TileDraft(id, name, c, hidden, subs.split(',').map { it.trim().take(24) }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(12), was, fresh)
}

/**
 * Drag by the handle: the row follows the finger, the others slide out of its way, and the list scrolls near its ends.
 * [from]: the row being held, as its place in the list, or -1. [y]: how far it is from its place.
 */
@Stable
private class Reorder(val scroll: ScrollState) {
    var from by mutableIntStateOf(-1); var to by mutableIntStateOf(-1)
    var y by mutableFloatStateOf(0f)
    /** Goes up with each drop, so rows that slid aside start from their new places. */
    var turn by mutableIntStateOf(0)
    val tall = mutableStateMapOf<String, Int>()
    var finger = 0f
    /** The part of the sheet that scrolls. */
    var view: LayoutCoordinates? = null
}

@Composable
internal fun TilesSheet(u: Shell, o: OpenSheet) {
    var m by remember { mutableStateOf<TilesModel?>(null) }
    LaunchedEffect(Unit) { val x = u.page.sheet("tiles", JSONObject(), ::tilesModel); if (x == null) u.page.sheets.remove(o) else m = x }
    m?.let { TilesEdit(u, o, it) }
}

@Composable
private fun TilesEdit(u: Shell, o: OpenSheet, m: TilesModel) {
    val page = u.page; val t = m.t
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val list = remember { mutableStateListOf<Draft>().apply { addAll(m.list.map { Draft(it.id, it.name, it.c, it.hidden, it.subs, it.was, false) }) } }
    var open by remember { mutableStateOf<String?>(null) }
    var removed by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf("") }
    var newest by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val order = remember { Reorder(scroll) }
    val gap = with(LocalDensity.current) { 8.dp.toPx() }
    // Tiles taken off in an earlier save sit behind a button. One taken off just now stays in place, to put back.
    val shown = list.filter { !it.was || removed }
    val changed = list.map { it.out() } != m.list
    fun move(from: Int, to: Int) {
        if (from == to || from !in shown.indices || to !in shown.indices) return
        val places = shown.map { list.indexOf(it) }; val now = shown.toMutableList().apply { add(to, removeAt(from)) }
        places.forEachIndexed { n, i -> list[i] = now[n] }
    }
    fun save() { focus.clearFocus(); scope.launch { val r = page.act("tilesSave", JSONObject().put("list", tilesJson(list.map { it.out() }))); if (r.ok) { page.reload(); o.closing = true } else wrong = r.error } }

    SheetFrame(u, o, keep = changed, scroll = scroll, view = { order.view = it }, foot = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Wrong(wrong)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Btn(t["add", "+ Add tile"]) {
                    val d = Draft("new-${list.size}", "", m.colors.firstOrNull { x -> list.none { !it.hidden && it.c.equals(x, true) } } ?: m.fresh, false, emptyList(), false, true)
                    list.add(d); open = null; newest = d.id; wrong = ""
                }
                Box(Modifier.weight(1f))
                Btn(t["cancel", "Cancel"]) { o.closing = true }
                Btn(t["save", "Save"], primary = true) { save() }
            }
        }
    }) {
        SheetTitle(t["title", "Edit tiles"])
        Quiet(t["text", ""])
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEachIndexed { i, d ->
                key(d.id) {
                    TileRow(u, m, d, order, i, shown, gap, open == d.id, newest == d.id, { newest = null }, { open = if (open == d.id) null else d.id; wrong = "" }, { a, b -> move(a, b) }) { open = null }
                }
            }
        }
        val off = list.count { it.was }
        if (off > 0) Row { Btn(if (removed) t["hideRemoved", "Itago ang tinanggal", "Hide removed"] else t["removed", "Tinanggal na tiles ($off)", "Removed tiles ($off)"]) { removed = !removed } }
    }
}

@Composable
private fun TileRow(u: Shell, m: TilesModel, d: Draft, order: Reorder, i: Int, shown: List<Draft>, gap: Float, open: Boolean, fresh: Boolean, focused: () -> Unit, toggle: () -> Unit, move: (Int, Int) -> Unit, shut: () -> Unit) {
    val c = LocalLook.current; val t = m.t
    val held = order.from == i && order.from >= 0
    // The others make room: up or down by the height of the row being held.
    val aside = remember(order.turn) { Animatable(0f) }
    val room = if (order.from < 0 || held) 0f else {
        val h = (order.tall[shown.getOrNull(order.from)?.id] ?: 0) + gap
        if (i in (order.from + 1)..order.to) -h else if (i in order.to until order.from) h else 0f
    }
    LaunchedEffect(room, order.turn) { if (aside.value != room) aside.animateTo(room, Motion.move(.5f)) }
    val lift = remember { Animatable(0f) }
    LaunchedEffect(held) { lift.animateTo(if (held) 1f else 0f, Motion.snap(.001f)) }
    val shape = RoundedCornerShape(12.dp)
    val label = t["move", "I-drag pataas o pababa", "Drag to move"]
    val name = remember { FocusRequester() }
    LaunchedEffect(fresh) { if (fresh) { order.scroll.animateScrollTo(order.scroll.maxValue); name.requestFocus(); focused() } }

    Column(Modifier.zIndex(if (held || lift.value > .01f) 1f else 0f).onSizeChanged { order.tall[d.id] = it.height }.graphicsLayer { translationY = if (held) order.y else aside.value; val k = 1f + .015f * lift.value; scaleX = k; scaleY = k }
        .then(if (lift.value > .01f) Modifier.dropShadow(shape, Shadow(24.dp, Color.Black.copy(alpha = .26f * lift.value.coerceIn(0f, 1f)), offset = DpOffset(0.dp, 8.dp))).background(c.bg, shape) else Modifier)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Box(Modifier.semantics {
                contentDescription = "$label, ${d.name}"
                customActions = listOfNotNull(if (i > 0) CustomAccessibilityAction("↑") { move(i, i - 1); true } else null, if (i < shown.lastIndex) CustomAccessibilityAction("↓") { move(i, i + 1); true } else null)
            }.dragHandle(order, d, shown, gap, move).size(32.dp, 44.dp), Alignment.Center) { Icon(Ic.Grip, 22f, if (held) c.accent else c.soft) }
            Swatch(u, d.c, t["color", "Kulay", "Color"], m.colors) { d.c = it }
            Field(d.name, { d.name = it }, t["name", "Pangalan", "Name"], Modifier.weight(1f).focusRequester(name), m.max, KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), dim = d.hidden)
            if (d.hidden) Btn(t["back", "Ibalik", "Put back"], Modifier.width(78.dp), height = 40.dp) { d.hidden = false }
            else RoundBtn(if (open) Ic.Close else Ic.Dots, t["subs", "Sub-labels"], 40.dp, if (open) 16f else 21f) { toggle() }
        }
        AnimatedVisibility(open && !d.hidden, enter = expandVertically(Motion.move()) + fadeIn(Motion.fade()), exit = shrinkVertically(Motion.move()) + fadeOut(Motion.gone())) {
            Column(Modifier.padding(start = 40.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                Field(d.subs, { d.subs = it }, t["subsHint", "Sub-labels (optional): ano specifically?"], Modifier.fillMaxWidth(), 320, KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
                    RoundBtn(Ic.Up, label, 36.dp, 18f, enabled = i > 0) { move(i, 0) }
                    Btn(t["remove", "Remove"], danger = true) { d.hidden = true; shut() }
                }
            }
        }
    }
}

@Composable
private fun Modifier.dragHandle(order: Reorder, d: Draft, shown: List<Draft>, gap: Float, move: (Int, Int) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val buzz = rememberBuzz()
    val rows by rememberUpdatedState(shown); val done by rememberUpdatedState(move)
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    return onGloballyPositioned { at[0] = it }.pointerInput(d.id) {
        awaitEachGesture {
            val down = awaitFirstDown()
            if (order.from >= 0) return@awaitEachGesture
            down.consume()
            // The handle moves with its row, so what counts is where the finger is on the screen.
            fun y(e: PointerInputChange) = at[0]?.takeIf { it.isAttached }?.localToRoot(e.position)?.y ?: order.finger
            val list = rows; val from = list.indexOf(d)
            if (from < 0) return@awaitEachGesture
            val tall = list.map { (order.tall[it.id] ?: 0) + gap }
            val tops = tall.runningFold(0f) { a, h -> a + h }
            val start = y(down); val scrolled = order.scroll.value
            fun place() {   // a row gives way once half of it is covered
                order.y = (order.finger - start + (order.scroll.value - scrolled)).coerceIn(-tops[from], tops[list.size] - tops[from] - tall[from])
                val up = tops[from] + order.y; val low = up + tall[from]
                var to = 0
                list.indices.forEach { n -> if (n != from && tops[n] + tall[n] / 2 < if (n < from) up else low) to++ }
                if (to != order.to) { order.to = to; buzz.tick() }
            }
            order.finger = start; order.y = 0f; order.to = from; order.from = from
            buzz.light()
            val run: Job = scope.launch {   // scrolls while the finger is near an end, and follows it every frame
                while (true) {
                    withFrameNanos { }
                    val box = order.view?.takeIf { it.isAttached }?.boundsInRoot()
                    val up = if (box == null) 0f else box.top + edge - order.finger; val low = if (box == null) 0f else order.finger - (box.bottom - edge)
                    val by = if (up > 0) -(up / 4).coerceAtMost(26f) else if (low > 0) (low / 4).coerceAtMost(26f) else 0f
                    if (by != 0f) order.scroll.scrollBy(by)
                    place()
                }
            }
            while (true) {
                val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                e.consume()
                if (!e.pressed) break
                order.finger = y(e)
            }
            run.cancel()
            val to = order.to
            val rest = if (to > from) (from + 1..to).sumOf { tall[it].toDouble() }.toFloat() else -(to until from).sumOf { tall[it].toDouble() }.toFloat()
            scope.launch {
                Animatable(order.y).animateTo(rest, Motion.drop(.5f)) { order.y = value }
                done(from, to)
                order.turn++; order.from = -1; order.to = -1; order.y = 0f
            }
        }
    }
}

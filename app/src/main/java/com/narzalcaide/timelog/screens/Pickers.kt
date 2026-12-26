package com.narzalcaide.timelog.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** What a field asks for: a time (minutes since midnight), a day, or a color, on glass beside it. */
@Stable
internal sealed class Pick(val anchor: Rect, val label: String) {
    /** [sure]: only the check sets it, with the label over the wheels; it says what's wrong, or null once it's done. [left]: closed without that. */
    class Time(anchor: Rect, label: String, val minute: Int, val sure: (suspend (Int) -> String?)? = null, val left: () -> Unit = {}, val set: (Int) -> Unit = {}) : Pick(anchor, label)
    /** A short list that drops down from its button. */
    class Menu(anchor: Rect, label: String, val rows: List<MenuRow>) : Pick(anchor, label)
    class Date(anchor: Rect, label: String, val day: String, val min: String, val max: String, val set: (String) -> Unit) : Pick(anchor, label)
    class Paint(anchor: Rect, label: String, val color: String, val colors: List<String>, val set: (String) -> Unit) : Pick(anchor, label)
}

internal class MenuRow(val text: String, val value: String, val on: Boolean, val act: () -> Unit)

@Stable
internal class PickHost {
    var pick by mutableStateOf<Pick?>(null); private set
    var closing by mutableStateOf(false); private set
    fun open(p: Pick) { pick = p; closing = false }
    fun close(done: Boolean = false): Boolean { val p = pick; if (p == null || closing) return false; closing = true; if (!done && p is Pick.Time) p.left(); return true }
    internal fun gone() { pick = null; closing = false }
}

@Composable
internal fun PickOver(host: PickHost, reset: String, done: String) {
    val p = host.pick ?: return
    val c = LocalLook.current; val e = LocalEdges.current
    val show = remember(p) { Animatable(0f) }
    LaunchedEffect(p, host.closing) { if (!host.closing) show.animateTo(1f, spring(.75f, 420f, .001f)) else { show.animateTo(0f, Motion.gone()); host.gone() } }
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(p) { awaitEachGesture { awaitFirstDown().consume(); if (waitForUpOrCancellation() != null) host.close() } }) {
        val d = LocalDensity.current
        val wide = if (p is Pick.Menu) 220.dp else minOf(352.dp, maxWidth - 32.dp)
        val tall = when (p) { is Pick.Time -> if (p.sure != null) 348.dp else 298.dp; is Pick.Date -> 414.dp; is Pick.Menu -> 44.dp * p.rows.size + 12.dp; is Pick.Paint -> 364.dp }
        val top: Dp; val left: Dp; val under: Boolean
        with(d) {
            val hi = e.top + 8.dp; val low = maxHeight - e.bottom - 12.dp; val gap = 10.dp
            val b = p.anchor.bottom.toDp(); val a = p.anchor.top.toDp()
            top = if (b + gap + tall <= low) b + gap else if (a - gap - tall >= hi) a - gap - tall else maxOf(hi, low - tall)
            under = top >= a
            left = (if (p is Pick.Menu) p.anchor.right.toDp() - wide else p.anchor.center.x.toDp() - wide / 2).coerceIn(16.dp, maxOf(16.dp, maxWidth - wide - 16.dp))
        }
        Box(Modifier.offset(left, top).size(wide, tall).graphicsLayer {
            transformOrigin = TransformOrigin(if (p is Pick.Menu) .85f else .5f, if (under) 0f else 1f)
            val k = if (host.closing) .9f + .1f * show.value else .4f + .6f * show.value
            scaleX = k; scaleY = k; alpha = (show.value * 1.7f).coerceIn(0f, 1f)
        }.semantics { contentDescription = p.label }) {
            val shape = RoundedCornerShape(if (p is Pick.Menu) 18.dp else 34.dp)
            ShadowOf(shape, 40.dp, 12.dp, Color.Black.copy(alpha = .24f))
            // It mostly opens over a sheet, which the glass can't see through, so it's solid everywhere.
            Box(Modifier.fillMaxSize().background(c.surface, shape).border(.5.dp, c.edge, shape).pointerInput(p) { awaitEachGesture { awaitFirstDown().consume() } }) {
                when (p) {
                    is Pick.Time -> TimeWheels(p, reset, done) { host.close(true) }
                    is Pick.Menu -> Rows(p) { host.close() }
                    is Pick.Date -> Days(p, reset, done) { host.close() }
                    is Pick.Paint -> Colors(p, reset, done) { host.close() }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.Foot(reset: String, done: String, undo: () -> Unit, ok: () -> Unit) {
    val c = LocalLook.current
    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp), Arrangement.SpaceBetween) {
        Box(Modifier.press(RoundedCornerShape(24.dp), onClick = undo).background(c.fill).height(48.dp).padding(horizontal = 17.dp), Alignment.Center) { T(reset, 17f, lines = 1) }
        Box(Modifier.press(CircleShape, onClick = ok).semantics { contentDescription = done }.background(c.btn).size(48.dp), Alignment.Center) { Icon(Ic.Check, 26f, c.btnInk) }
    }
}

@Composable
private fun Rows(p: Pick.Menu, close: () -> Unit) {
    val c = LocalLook.current
    Column(Modifier.padding(6.dp)) {
        p.rows.forEach { r ->
            Row(Modifier.press(RoundedCornerShape(12.dp), 1f) { close(); r.act() }.background(if (r.on) c.fill else Color.Transparent).fillMaxWidth().height(44.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                T(r.text, 15f, 500, modifier = Modifier.weight(1f), lines = 1)
                T(r.value, 15f, 600, c.soft, digits = true, lines = 1)
            }
        }
    }
}

// MARK: time

private val ROW = 32.dp

@Composable
private fun BoxScope.TimeWheels(p: Pick.Time, reset: String, done: String, close: () -> Unit) {
    val c = LocalLook.current
    var minute by remember { mutableIntStateOf(p.minute) }
    var again by remember { mutableIntStateOf(0) }
    var wrong by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun put(m: Int) { minute = m; wrong = ""; if (p.sure == null) p.set(m) }
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = 23.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (p.sure != null) Box(Modifier.height(50.dp).padding(horizontal = 24.dp), Alignment.TopCenter) { if (wrong.isEmpty()) T(p.label, 17f, 600, lines = 1) else T(wrong, 14f, 500, c.warn, align = TextAlign.Center, lines = 2, heading = true) }
        Box(Modifier.fillMaxWidth().height(192.dp)) {
            Box(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 9.dp).height(34.dp).background(c.fill, RoundedCornerShape(17.dp)))
            Row(Modifier.fillMaxSize(), Arrangement.Center) {
                Wheel(remember { (0 until 12).map { "${if (it == 0) 12 else it}" } }, p.minute / 60 % 12, true, again, true) { put(minute / 720 * 720 + it * 60 + minute % 60) }
                Wheel(remember { (0 until 60).map { it.toString().padStart(2, '0') } }, p.minute % 60, true, again, true) { put(minute / 60 * 60 + it) }
                Wheel(remember { listOf("AM", "PM") }, p.minute / 720, false, again, false) { put(minute % 720 + it * 720) }
            }
        }
    }
    Foot(reset, done, { put(p.minute); again++ }) {
        val sure = p.sure
        if (sure == null) close() else if (!busy) { busy = true; scope.launch { val no = sure(minute); busy = false; if (no == null) close() else wrong = no } }
    }
}

/** A wheel whose rows roll away around a drum. [loop]: it goes round. [again] goes up to turn it back to [at]. */
@Composable
private fun Wheel(names: List<String>, at: Int, loop: Boolean, again: Int, end: Boolean, turned: (Int) -> Unit) {
    val n = names.size
    val times = if (loop) maxOf(5, 1200 / n) else 1
    val home = (if (loop) times / 2 * n else 0) + at
    val list = rememberLazyListState(home)
    val scope = rememberCoroutineScope()
    val buzz = rememberBuzz()
    val tell by rememberUpdatedState(turned)
    val px = with(LocalDensity.current) { ROW.toPx() }
    val mid by remember { derivedStateOf { (list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset / px).roundToInt().coerceIn(0, n * times - 1) } }
    LaunchedEffect(again) { if (again > 0) list.scrollToItem(home) }
    LaunchedEffect(Unit) { snapshotFlow { mid }.drop(1).collect { buzz.tick(); tell(it % n) } }
    LazyColumn(Modifier.width(71.dp).height(192.dp), list, PaddingValues(vertical = 80.dp), flingBehavior = rememberSnapFlingBehavior(list)) {
        items(n * times) { i ->
            Box(Modifier.fillMaxWidth().height(ROW).graphicsLayer {
                val off = i - (list.firstVisibleItemIndex + list.firstVisibleItemScrollOffset / px)
                val a = off * 19f * PI.toFloat() / 180f
                if (abs(a) >= 1.53f) { alpha = 0f; return@graphicsLayer }
                translationY = sin(a) * 96.5.dp.toPx() - off * px
                scaleY = cos(a)
                alpha = if (abs(off) < .5f) 1f else .42f * cos(a) + .06f
            }.clickable(remember { MutableInteractionSource() }, null) { scope.launch { list.animateScrollToItem(i) } }
                .padding(start = if (end) 0.dp else 16.dp, end = if (end) 14.dp else 0.dp), if (end) Alignment.CenterEnd else Alignment.CenterStart) {
                T(names[i % n], 22.5f, spacing = -.01f, digits = true, lines = 1, wrap = false)
            }
        }
    }
}

/** A time to tap, with its name over it. */
@Composable
internal fun TimeField(label: String, minute: Int, picks: PickHost, onChange: (Int) -> Unit) {
    val c = LocalLook.current
    val box = remember { arrayOf(Rect.Zero) }
    val set by rememberUpdatedState(onChange)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        T(label, 13f, 400, c.soft)
        Box(Modifier.onGloballyPositioned { box[0] = it.boundsInRoot() }.press(RoundedCornerShape(10.dp), .98f, label = label) { picks.open(Pick.Time(box[0], label, minute) { set(it) }) }
            .background(c.surface).width(92.dp).height(40.dp), Alignment.Center) { T(Page.clockOf(minute), 16f, spacing = -.01f, digits = true, lines = 1, wrap = false) }
    }
}

// MARK: a day

private fun title(at: Int) = "${Calendar.getInstance().apply { clear(); set(at / 12, at % 12, 1) }.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.ENGLISH)} ${at / 12}"
private fun key(at: Int, d: Int) = "%04d-%02d-%02d".format(Locale.ROOT, at / 12, at % 12 + 1, d)

@Composable
private fun BoxScope.Days(p: Pick.Date, reset: String, done: String, close: () -> Unit) {
    val c = LocalLook.current
    val buzz = rememberBuzz()
    val today = remember { Page.dayKey() }
    fun monthOf(k: String) = k.ifEmpty { today }.split("-").let { (it.getOrNull(0)?.toIntOrNull() ?: 2026) * 12 + (it.getOrNull(1)?.toIntOrNull() ?: 1) - 1 }
    var month by remember { mutableIntStateOf(monthOf(p.day)) }
    val cal = remember(month) { Calendar.getInstance().apply { clear(); set(month / 12, month % 12, 1) } }
    val lead = cal.get(Calendar.DAY_OF_WEEK) - 1; val last = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(start = 7.dp, end = 7.dp, top = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(42.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            T(title(month), 17f, 600, modifier = Modifier.weight(1f), lines = 1)
            listOf(Ic.Back to -1, Ic.Next to 1).forEach { (ic, by) ->
                val can = if (by < 0) p.min.isEmpty() || key(month, 1) > p.min else p.max.isEmpty() || key(month, last) < p.max
                Box(Modifier.press(CircleShape, enabled = can, label = title(month + by)) { month += by }.size(46.dp, 42.dp), Alignment.Center) { Icon(ic, 24f, c.ink) }
            }
        }
        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) { listOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT").forEach { T(it, 12.5f, 600, c.soft.copy(alpha = .75f), Modifier.weight(1f), align = TextAlign.Center, lines = 1, wrap = false) } }
        val weeks = (lead + last + 6) / 7
        (0 until weeks).forEach { r ->
            Row(Modifier.fillMaxWidth()) {
                (1..7).forEach { col ->
                    val day = r * 7 + col - lead
                    Box(Modifier.weight(1f).height(if (weeks > 5) 40.dp else 46.dp), Alignment.Center) {
                        if (day in 1..last) {
                            val k = key(month, day); val picked = k == p.day
                            val can = (p.min.isEmpty() || k >= p.min) && (p.max.isEmpty() || k <= p.max)
                            Box(Modifier.press(CircleShape, enabled = can) { buzz.tick(); p.set(k); close() }.background(if (picked) c.btn else Color.Transparent).size(40.dp), Alignment.Center) {
                                T("$day", 20f, if (picked) 600 else 400, if (picked) c.btnInk else if (k == today) c.accent else c.ink, spacing = -.02f, lines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
    Foot(reset, done, { month = monthOf(p.day) }, close)
}

// MARK: a color

/** Ready ones that go together, then any other: which color, and how light. */
@Composable
private fun BoxScope.Colors(p: Pick.Paint, reset: String, done: String, close: () -> Unit) {
    val c = LocalLook.current
    val buzz = rememberBuzz()
    fun hsv(s: String) = FloatArray(3).also { android.graphics.Color.colorToHSV((color(s) ?: Color.Gray).toArgb(), it) }
    val was = remember { hsv(p.color) }
    var now by remember { mutableStateOf(p.color) }
    var hue by remember { mutableFloatStateOf(was[0]) }
    var tone by remember { mutableFloatStateOf(toneOf(was)) }
    fun put(s: String) { now = s; p.set(s); val h = hsv(s); hue = h[0]; tone = toneOf(h) }
    fun mix() { val s = "#%06X".format(Locale.ROOT, 0xFFFFFF and hueTone(hue, tone).toArgb()); now = s; p.set(s) }
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp), Arrangement.spacedBy(16.dp)) {
        p.colors.take(15).chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                row.forEach { s ->
                    val on = s.equals(now, true)
                    Box(Modifier.press(RoundedCornerShape(12.dp), .92f, label = s) { buzz.tick(); put(s) }.size(48.dp).drawBehind { if (on) drawRoundRect(c.ink, Offset(1.25.dp.toPx(), 1.25.dp.toPx()), Size(size.width - 2.5.dp.toPx(), size.height - 2.5.dp.toPx()), CornerRadius(11.dp.toPx()), Stroke(2.5.dp.toPx())) }
                        .padding(if (on) 5.dp else 0.dp).background(color(s) ?: Color.Gray, RoundedCornerShape(if (on) 8.dp else 12.dp)))
                }
                repeat(5 - row.size) { Spacer(Modifier.size(48.dp)) }
            }
        }
        Slide(remember { Brush.horizontalGradient((0..12).map { hueTone(it * 30f % 360f, .5f) }) }, hue / 360f, hueTone(hue, .5f)) { hue = (it * 360f).coerceAtMost(359.9f); mix() }
        Slide(remember(hue) { Brush.horizontalGradient((0..8).map { hueTone(hue, it / 8f) }) }, tone, hueTone(hue, tone)) { tone = it; mix() }
    }
    Foot(reset, done, { put(p.color) }, close)
}

/** Dark to light through the full color: one slider instead of a square. */
private fun hueTone(hue: Float, t: Float): Color = if (t < .5f) Color.hsv(hue, .85f, .3f + 1.1f * t) else Color.hsv(hue, .85f - 1.1f * (t - .5f), .85f + .2f * (t - .5f))
private fun toneOf(h: FloatArray): Float = (if (h[2] < .85f) (h[2] - .3f) / 1.1f else .5f + (.85f - h[1]) / 1.1f).coerceIn(0f, 1f)

@Composable
private fun Slide(track: Brush, at: Float, knob: Color, move: (Float) -> Unit) {
    val go by rememberUpdatedState(move)
    Box(Modifier.fillMaxWidth().height(36.dp).pointerInput(Unit) {
        val r = 14.dp.toPx()
        fun part(x: Float) = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
        awaitEachGesture { val d = awaitFirstDown(); d.consume(); go(part(d.position.x)); drag(d.id) { it.consume(); go(part(it.position.x)) } }
    }.drawBehind {
        val r = 14.dp.toPx(); val h = 20.dp.toPx()
        drawRoundRect(track, Offset(0f, (size.height - h) / 2), Size(size.width, h), CornerRadius(h / 2))
        val x = r + (size.width - 2 * r) * at
        drawCircle(Color.Black.copy(alpha = .18f), r + 1.dp.toPx(), Offset(x, size.height / 2 + 1.dp.toPx()))
        drawCircle(Color.White, r, Offset(x, size.height / 2)); drawCircle(knob, r - 3.dp.toPx(), Offset(x, size.height / 2))
    })
}

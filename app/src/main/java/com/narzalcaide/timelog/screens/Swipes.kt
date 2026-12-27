package com.narzalcaide.timelog.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Waits until a finger clearly goes sideways. Null: it scrolls, it lifted, or something inside took it. */
private suspend fun AwaitPointerEventScope.awaitSideways(down: PointerInputChange): PointerInputChange? {
    val slop = viewConfiguration.touchSlop
    var x = 0f; var y = 0f
    while (true) {
        val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return null
        if (e.isConsumed || !e.pressed) return null
        val by = e.positionChange(); x += by.x; y += by.y
        if (abs(x) > slop && abs(x) > abs(y) * 1.3f) return e
        if (abs(y) > slop) return null
    }
}

/** The one log row showing its Edit or Delete button. */
@Stable
internal class OpenRow {
    var id by mutableStateOf<String?>(null)
    /** Where it is. A finger anywhere else puts it back. */
    var box = Rect.Zero
}

internal fun Modifier.closes(open: OpenRow) = pointerInput(open) {
    awaitEachGesture { val d = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); if (open.id != null && !open.box.contains(d.position)) open.id = null }
}

/**
 * Swipe a log like in Mail and Health: left shows Delete, right shows Edit, and a long swipe either way does it. While it's
 * pulled aside the row is its own rounded card, with a gap before the button. [gone]: it's being deleted, so it folds away.
 */
@Composable
internal fun SwipeRow(id: String, open: OpenRow, gone: Boolean, edit: String, delete: String, onEdit: () -> Unit, onDelete: () -> Unit, content: @Composable () -> Unit) {
    val c = LocalLook.current
    val scope = rememberCoroutineScope()
    val buzz = rememberBuzz()
    val x = remember { Animatable(0f) }
    val here = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var width by remember { mutableIntStateOf(1) }
    var far by remember { mutableStateOf(false) }
    val fold = animateFloatAsState(if (gone) 0f else 1f, tween(FOLD, easing = FastOutLinearInEasing), label = "fold")
    val near = animateFloatAsState(if (far) 1f else 0f, Motion.snap(.001f), label = "near")
    val doEdit by rememberUpdatedState(onEdit); val doDelete by rememberUpdatedState(onDelete)
    fun shut() { scope.launch { x.animateTo(0f, Motion.drop(.5f)) } }
    LaunchedEffect(open.id) { if (open.id != id && x.value != 0f && !gone) x.animateTo(0f, Motion.drop(.5f)) }
    LaunchedEffect(gone) { if (gone) x.animateTo(-width.toFloat(), tween(FOLD - 20, easing = FastOutLinearInEasing)) else if (x.value <= -width + 1f) x.snapTo(0f) }
    val full = with(LocalDensity.current) { 24.dp.toPx() }
    /** How far the row has become its own card: 0 at rest. */
    fun aside() = (abs(x.value) / full).coerceIn(0f, 1f)
    val showing by remember { derivedStateOf { x.value != 0f } }

    Box(Modifier.fillMaxWidth().layout { m, k -> val p = m.measure(k); layout(p.width, (p.height * fold.value).roundToInt()) { p.place(0, 0) } }.graphicsLayer { alpha = fold.value }.clipToBounds().onSizeChanged { width = it.width.coerceAtLeast(1) }
        .onGloballyPositioned { here[0] = it; if (open.id == id) open.box = it.boundsInRoot() }
        .semantics { customActions = listOf(CustomAccessibilityAction(edit) { doEdit(); true }, CustomAccessibilityAction(delete) { doDelete(); true }) }
        .pointerInput(id) {
            val snap = 68.dp.toPx(); val tracker = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val go = awaitSideways(down) ?: return@awaitEachGesture
                open.id = id; open.box = here[0]?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
                tracker.resetTracking()
                var at = x.value; var past = false
                fun move(e: PointerInputChange) {
                    tracker.addPosition(e.uptimeMillis, e.position)
                    at += e.positionChange().x
                    e.consume()
                    scope.launch { x.snapTo(at) }
                    val now = abs(at) > width * .55f
                    if (now != past) { past = now; far = now; buzz.edge(now) }
                }
                move(go)
                val done = horizontalDrag(go.id) { move(it) }
                val v = tracker.calculateVelocity().x
                far = false
                when {
                    done && past -> { open.id = null; if (at < 0) doDelete() else { shut(); doEdit() } }
                    done && (abs(at) > 40.dp.toPx() || abs(at) > 14.dp.toPx() && abs(v) > 500.dp.toPx() && (v > 0) == (at > 0)) -> scope.launch { x.animateTo(if (at < 0) -snap else snap, Motion.drop(.5f), v) }
                    else -> { open.id = null; shut() }
                }
            }
        }) {
        // the button grows with the swipe; past the point where letting go acts, its icon jumps next to the row
        if (showing) listOf(false, true).forEach { del ->
            Box(Modifier.matchParentSize().padding(vertical = 4.dp), if (del) Alignment.CenterEnd else Alignment.CenterStart) {
                Box(Modifier.fillMaxHeight().layout { m, k ->
                    val w = if ((x.value < 0) == del) (abs(x.value) - 8.dp.toPx()).coerceAtLeast(0f).roundToInt() else 0
                    val p = m.measure(k.copy(minWidth = w, maxWidth = w)); layout(w, p.height) { p.place(0, 0) }
                }.press(CircleShape, 1f, .2f) { open.id = null; if (del) doDelete() else { shut(); doEdit() } }.semantics { contentDescription = if (del) delete else edit }.background(if (del) Color(0xFFFF3B30) else Color(0xFF007AFF)), Alignment.Center) {
                    Icon(if (del) Ic.SwipeDelete else Ic.SwipeEdit, 20f, Color.White, Modifier.graphicsLayer {
                        val w = abs(x.value) - 8.dp.toPx()
                        translationX = (if (del) -1 else 1) * near.value * (w / 2 - 30.dp.toPx()).coerceAtLeast(0f); alpha = ((w - 12.dp.toPx()) / 24.dp.toPx()).coerceIn(0f, 1f)
                    })
                }
            }
        }
        Box(Modifier.fillMaxWidth().graphicsLayer { translationX = x.value }) {
            Box(Modifier.fillMaxWidth().drawBehind { val a = aside(); drawRoundRect(lerp(c.surface, c.ink, .07f * a), cornerRadius = CornerRadius(16.dp.toPx() * a)) }.layout { m, k ->
                val pad = (12.dp.toPx() * aside()).roundToInt()
                val p = m.measure(k.offset(horizontal = -2 * pad)); layout(k.maxWidth, p.height) { p.place(pad, 0) }
            }) { content() }
            // with a button showing, a tap on the row only puts it back
            if (open.id == id && showing) Box(Modifier.matchParentSize().pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); if (awaitTap()) { open.id = null; shut() } } })
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitTap(): Boolean {
    while (true) {
        val e = awaitPointerEvent().changes.firstOrNull() ?: return false
        if (e.isConsumed) return false
        if (!e.pressed) { e.consume(); return true }
    }
}

/**
 * Flip through days (or weeks): right for the one before, left for the one after. It follows the finger a little, and the new
 * one slides in from its side once [key] changes. With nothing that way it only gives a bit.
 */
@Composable
internal fun Flip(key: Any?, way: Int, back: Boolean, on: Boolean, modifier: Modifier = Modifier, go: (Int) -> Unit, content: @Composable () -> Unit) {
    val flip = rememberFlip(key, way)
    Box(modifier.flips(flip, back, on, go)) { Box(Modifier.fillMaxWidth().flipped(flip)) { content() } }
}

/** Where a [Flip] is, for a screen that takes the swipe anywhere ([flips]) and moves only some of its parts ([flipped]). */
@Stable
internal class FlipState { val x = Animatable(0f); val shown = Animatable(1f) }

internal fun Modifier.flipped(f: FlipState) = graphicsLayer { translationX = f.x.value * density; alpha = f.shown.value }

@Composable
internal fun rememberFlip(key: Any?, way: Int): FlipState {
    val f = remember { FlipState() }
    val x = f.x; val shown = f.shown
    val was = remember { arrayOf(key) }
    LaunchedEffect(key) {
        if (was[0] == key) return@LaunchedEffect
        was[0] = key
        if (way == 0) { x.snapTo(0f); shown.snapTo(1f); return@LaunchedEffect }
        shown.snapTo(.25f); x.snapTo(way * 34f)
        launch { shown.animateTo(1f, Motion.fade()) }
        x.animateTo(0f, Motion.move(.2f))
    }
    return f
}

@Composable
internal fun Modifier.flips(f: FlipState, back: Boolean, on: Boolean, go: (Int) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val buzz = rememberBuzz()
    val x = f.x
    val can by rememberUpdatedState(back to on); val move by rememberUpdatedState(go)
    return pointerInput(Unit) {
        val tracker = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val first = awaitSideways(down) ?: return@awaitEachGesture
            tracker.resetTracking()
            var dx = 0f; var past = false
            fun open() = if (dx > 0) can.first else can.second
            fun follow(e: PointerInputChange) {
                tracker.addPosition(e.uptimeMillis, e.position)
                dx = e.position.x - down.position.x
                e.consume()
                val ok = open()
                scope.launch { x.snapTo(dx / density * if (ok) .4f else .12f) }
                val p = ok && abs(dx) > 60.dp.toPx()
                if (p != past) { past = p; if (p) buzz.edge(true) }
            }
            follow(first)
            val done = horizontalDrag(first.id) { follow(it) }
            val v = tracker.calculateVelocity().x
            if (done && open() && (past || abs(v) > 700.dp.toPx() && (v > 0) == (dx > 0))) move(if (dx > 0) -1 else 1)
            scope.launch { x.animateTo(0f, Motion.drop(.2f)) }
        }
    }
}

package com.narzalcaide.timelog.screens

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// MARK: touch

/** Small vibrations. The page asks for its own on a start, a stop or a save (PageLook.haptic); these are for what only the app draws. */
@Stable
internal class Buzz(private val view: View) {
    fun tick() = go(HapticFeedbackConstants.CLOCK_TICK)
    fun light() = go(HapticFeedbackConstants.VIRTUAL_KEY)
    fun hold() = go(HapticFeedbackConstants.LONG_PRESS)
    /** A finger went past the point where letting go acts. */
    fun edge(on: Boolean) = go(if (Build.VERSION.SDK_INT >= 34) (if (on) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE) else HapticFeedbackConstants.CLOCK_TICK)
    private fun go(kind: Int) { view.performHapticFeedback(kind) }
}

@Composable
internal fun rememberBuzz(): Buzz { val v = LocalView.current; return remember(v) { Buzz(v) } }

/** A tap that gives a little under the finger. Android widens small ones to 48 dp to touch by itself. */
@Composable
internal fun Modifier.press(shape: Shape = CircleShape, to: Float = .96f, fade: Float = .3f, enabled: Boolean = true, label: String? = null, role: Role? = Role.Button, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val k = animateFloatAsState(if (down) 1f else 0f, Motion.snap(.001f), label = "press")
    return graphicsLayer { val p = k.value; scaleX = 1f - (1f - to) * p; scaleY = scaleX; alpha = (if (enabled) 1f else .35f) * (1f - fade * p).coerceIn(0f, 1f) }
        .clip(shape).then(if (label == null) Modifier else Modifier.semantics { contentDescription = label }).clickable(src, null, enabled, null, role, onClick = onClick)
}

/** What a long press opens: the choices, and a copy of what was held to lift out of the page (HoldMenu.kt). */
@Stable
internal class Held(val items: List<MenuItem>, val radius: Dp, val row: Boolean, val copy: @Composable () -> Unit) { var bounds: Rect = Rect.Zero }

@Stable
internal class MenuItem(val text: String, val icon: Ic, val danger: Boolean = false, val act: () -> Unit)

/** Tap, or hold for a menu. The finger can go straight from holding to a choice and let go there. */
@Composable
internal fun Modifier.holdable(menu: MenuHost?, held: (() -> Held?)?, label: String? = null, pressed: (Offset?) -> Unit = {}, onTap: () -> Unit): Modifier {
    val tap by rememberUpdatedState(onTap); val open by rememberUpdatedState(held); val press by rememberUpdatedState(pressed)
    val box = remember { arrayOf(Rect.Zero) }
    val buzz = rememberBuzz()
    fun hold(): Boolean { val h = open?.invoke() ?: return false; if (menu == null || h.items.isEmpty()) return false; h.bounds = box[0]; buzz.hold(); menu.open(h); return true }
    return onGloballyPositioned { box[0] = it.boundsInRoot() }.semantics(mergeDescendants = true) {
        role = Role.Button; if (label != null) contentDescription = label
        onClick { tap(); true }; if (open != null) onLongClick { hold() }
    }.pointerInput(menu) {
        awaitEachGesture {
            val down = awaitFirstDown()
            press(down.position)
            var long = false
            val up = try { withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() } } catch (_: PointerEventTimeoutCancellationException) { long = true; null }
            press(null)
            if (!long) { if (up != null) { up.consume(); tap() }; return@awaitEachGesture }
            val opened = hold()
            while (true) {
                val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                e.consume()
                if (opened) menu?.finger(box[0].topLeft + e.position, e.pressed)
                if (!e.pressed) break
            }
        }
    }
}

// MARK: buttons

/** The page's .btn: a gray capsule. */
@Composable
internal fun Btn(text: String, modifier: Modifier = Modifier, primary: Boolean = false, danger: Boolean = false, quiet: Color? = null, height: Dp = 36.dp, size: Float = 14f, shape: Shape = CircleShape, enabled: Boolean = true, dot: Color? = null, label: String? = null, onClick: () -> Unit) {
    val c = LocalLook.current
    val ink = when { quiet != null -> quiet; primary -> c.btnInk; danger -> c.warn; else -> c.ink }
    Row(modifier.press(shape, enabled = enabled, label = label, onClick = onClick).background(if (primary) c.btn else c.fill).heightIn(min = height).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (dot != null) { Box(Modifier.size(9.dp).background(dot, RoundedCornerShape(2.5.dp))); Spacer(Modifier.width(7.dp)) }
        T(text, size, 600, ink, spacing = .009f, lines = 1)
    }
}

/** A round button with an icon. */
@Composable
internal fun RoundBtn(ic: Ic, label: String, size: Dp = 36.dp, icon: Float = 19f, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalLook.current
    Box(modifier.press(CircleShape, enabled = enabled, onClick = onClick).semantics { contentDescription = label }.background(c.fill).size(size), Alignment.Center) { Icon(ic, icon, c.ink) }
}

/** A choice that stays picked: filled when it is. [live]: it's running, so a dot pulses. */
@Composable
internal fun Chip(text: String, on: Boolean, live: Boolean = false, onClick: () -> Unit) {
    val c = LocalLook.current
    Row(Modifier.press(CircleShape, onClick = onClick).semantics { selected = on }.background(if (on) c.btn else c.fill).heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val ink = if (on) c.btnInk else c.ink
        if (on && live) { Pulse(ink); Spacer(Modifier.width(6.dp)) }
        T(text, 14f, 600, ink, spacing = .009f, lines = 1)
    }
}

@Composable
private fun Pulse(color: Color) {
    val a = remember { Animatable(1f) }
    LaunchedEffect(Unit) { while (true) { a.animateTo(.35f, tween(800)); a.animateTo(1f, tween(800)) } }
    Box(Modifier.size(7.dp).graphicsLayer { alpha = a.value }.background(color, CircleShape))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Chips(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) =
    FlowRow(modifier, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically, content = content)

/** The page's .seg: the picked side's pill slides over. It moves at once; the page's answer follows. */
@Composable
internal fun Seg(items: List<Choice>, on: String, modifier: Modifier = Modifier, wide: Boolean = false, onPick: (String) -> Unit) {
    val c = LocalLook.current
    val buzz = rememberBuzz()
    val density = LocalDensity.current
    val spots = remember(items) { arrayOfNulls<Pair<Dp, Dp>>(items.size) }
    var laid by remember(items) { mutableStateOf(false) }
    val at = items.indexOfFirst { it.id == on }
    Box(modifier.background(c.fill, CircleShape).padding(3.dp)) {
        val spot = if (laid && at >= 0) spots[at] else null
        if (spot != null) {
            val x by animateDpAsState(spot.first, Motion.snap(.1.dp), label = "x"); val w by animateDpAsState(spot.second, Motion.snap(.1.dp), label = "w")
            Box(Modifier.matchParentSize()) { Box(Modifier.offset(x = x).width(w).fillMaxHeight().dropShadow(CircleShape, Shadow(3.dp, Color.Black.copy(alpha = .14f), offset = DpOffset(0.dp, 1.dp))).background(c.pick, CircleShape)) }
        }
        Row(if (wide) Modifier.fillMaxWidth() else Modifier) {
            items.forEachIndexed { i, x ->
                Box((if (wide) Modifier.weight(1f) else Modifier).onGloballyPositioned { p ->
                    val left = with(density) { (p.positionInParentX()).toDp() }; val w = with(density) { p.size.width.toDp() }
                    if (spots[i] != left to w) { spots[i] = left to w; if (spots.all { it != null }) { laid = false; laid = true } }
                }.clip(CircleShape).clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { if (i != at) { buzz.tick(); onPick(x.id) } }
                    .semantics { selected = i == at }.heightIn(min = if (wide) 44.dp else 38.dp).padding(horizontal = if (wide) 4.dp else 15.dp, vertical = 6.dp), Alignment.Center) { T(x.text, 14f, 600, lines = 1) }
            }
        }
    }
}

private fun androidx.compose.ui.layout.LayoutCoordinates.positionInParentX(): Float = parentLayoutCoordinates?.localPositionOf(this, Offset.Zero)?.x ?: 0f

// MARK: tiles

/** A tile's name. How big it can be: one with a word too long for the tile, or over three lines, shrinks a little rather than breaking in the middle, down to [least]. */
private fun nameType(size: Float, color: Color = Color.Unspecified) = type(size, 600, color, spacing = -.006f, line = 1.15f, breaks = LineBreak.Simple)
private fun fitName(m: TextMeasurer, name: String, size: Float, least: Float, room: Float): Float {
    var s = size
    while (s > least) {
        val x = m.measure(name, nameType(s), constraints = Constraints(maxWidth = room.toInt().coerceAtLeast(1)))
        if (x.multiParagraph.intrinsics.minIntrinsicWidth <= room && x.lineCount <= 3) break
        s -= .5f
    }
    return s
}

/** How wide a tile in this grid is, for its name to fit. */
private val LocalTile = compositionLocalOf { 114.dp }

/** Tiles three in a row, as tall as the tallest in their row. */
@Composable
internal fun <X> Grid(items: List<X>, modifier: Modifier = Modifier, gap: Dp = 8.dp, cell: @Composable (X, Modifier) -> Unit) = BoxWithConstraints(modifier) {
    CompositionLocalProvider(LocalTile provides (maxWidth - gap * 2) / 3) {
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            items.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(gap)) {
                    row.forEach { cell(it, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** An activity where it's big: a solid tile of its color, its name at the bottom left and today's time at the top right. */
@Composable
internal fun TileFace(cat: Cat, dur: String, width: Dp, modifier: Modifier = Modifier, tall: Dp = 70.dp, radius: Dp = 15.dp, middle: Boolean = false) {
    val m = rememberTextMeasurer(4)
    val room = with(LocalDensity.current) { (width - 20.dp).toPx() }
    val name = remember(cat.name) { cat.name.replace("/", "/\u200b") }
    val scale = LocalDensity.current.fontScale
    val size = remember(name, room, scale) { fitName(m, name, 14f, if (scale > 1f) 12f / scale else 12f, room) }
    Box(modifier.clip(RoundedCornerShape(radius)).background(cat.tile).heightIn(min = tall).padding(10.dp)) {
        if (dur.isNotEmpty()) T(dur, 12f, 500, cat.on.copy(alpha = .85f), Modifier.align(Alignment.TopEnd), spacing = .016f, line = 1.15f, digits = true, lines = 1, wrap = false)
        BasicText(name, Modifier.align(if (middle) Alignment.CenterStart else Alignment.BottomStart).padding(top = if (dur.isEmpty()) 0.dp else 17.dp), nameType(size, cat.on), overflow = TextOverflow.Clip)
    }
}

/** A tile to tap. [run]: it's running, so it lifts with a ring around it. */
@Composable
internal fun TileButton(cat: Cat, dur: String, run: Boolean, modifier: Modifier = Modifier, tall: Dp = 70.dp, radius: Dp = 15.dp, middle: Boolean = false, menu: MenuHost? = null, held: (() -> List<MenuItem>)? = null, onTap: () -> Unit) {
    val c = LocalLook.current
    val width = LocalTile.current
    val scope = rememberCoroutineScope()
    var down by remember { mutableStateOf(false) }
    val wave = remember { Animatable(1f) }
    var from by remember { mutableStateOf(Offset.Zero) }
    val press = animateFloatAsState(if (down) 1f else 0f, Motion.snap(.001f), label = "press")
    val on = animateFloatAsState(if (run) 1f else 0f, Motion.snap(.001f), label = "run")
    Box(modifier.graphicsLayer {
        val s = 1f - (if (run) .02f else .04f) * press.value
        scaleX = s; scaleY = s; translationY = -2.dp.toPx() * on.value + press.value * on.value * 1.dp.toPx()
    }.then(if (run) Modifier.dropShadow(RoundedCornerShape(radius), Shadow(16.dp, cat.tile, (-6).dp, DpOffset(0.dp, 8.dp))) else Modifier).drawBehind {
        val k = on.value
        if (k > .01f) { val out = 3.25.dp.toPx(); drawRoundRect(c.ink.copy(alpha = k.coerceIn(0f, 1f)), Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(radius.toPx() + out), Stroke(2.5.dp.toPx())) }
    }.holdable(menu, if (held == null) null else ({ Held(held(), radius, false) { TileFace(cat, dur, width, Modifier.fillMaxWidth().fillMaxHeight(), tall, radius, middle) } }),
        label = listOf(cat.name, dur).filter(String::isNotEmpty).joinToString(", "),
        pressed = { at -> down = at != null; if (at != null) { from = at; scope.launch { wave.snapTo(0f); wave.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) } } }, onTap = onTap).semantics { selected = run }) {
        TileFace(cat, dur, width, Modifier.fillMaxWidth().fillMaxHeight().clearAndSetSemantics { }, tall, radius, middle)
        Canvas(Modifier.matchParentSize().clip(RoundedCornerShape(radius))) { val w = wave.value; if (w < 1f) drawCircle(cat.on, size.maxDimension * 1.1f * w, from, alpha = .22f * (1f - w)) }
    }
}

// MARK: cards and marks

internal val CardShape = RoundedCornerShape(20.dp)

@Composable
internal fun Card(modifier: Modifier = Modifier, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalLook.current
    Column(modifier.fillMaxWidth().clip(CardShape).background(c.surface).border(.5.dp, c.edge, CardShape).padding(pad), content = content)
}

/** An activity where it's small: an upright bar of its color. Never a dot. */
@Composable
internal fun Mark(color: Color, height: Dp = 36.dp) = Box(Modifier.width(4.dp).height(height).background(color, RoundedCornerShape(2.dp)))

@Composable
internal fun Rule(modifier: Modifier = Modifier) { val c = LocalLook.current; Box(modifier.fillMaxWidth().height(.5.dp).background(c.line)) }

/** A small heading in capitals, inside a card or a sheet. */
@Composable
internal fun Small(text: String, modifier: Modifier = Modifier) = T(text.uppercase(), 13f, 400, LocalLook.current.soft, modifier, spacing = .02f)

@Composable
internal fun Quiet(text: String, modifier: Modifier = Modifier, size: Float = 15f) = T(text.tied(), size, 400, LocalLook.current.soft, modifier)

/** A row: an activity's bar, its name and a line under it, a value at the end, and a chevron if it opens something. */
@Composable
internal fun Line(color: Color, title: String, sub: String = "", value: String = "", chevron: Boolean = false, strong: Boolean = false, modifier: Modifier = Modifier, end: (@Composable () -> Unit)? = null) {
    val c = LocalLook.current
    Row(modifier.fillMaxWidth().heightIn(min = 50.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Mark(color, if (sub.isEmpty()) 22.dp else 36.dp)
        Column(Modifier.weight(1f)) {
            T(title, 16f, 500)
            if (sub.isNotEmpty()) T(sub.tied(), 13f, 400, c.soft)
        }
        if (value.isNotEmpty()) T(value, 16f, if (strong) 600 else 400, c.soft, digits = true, lines = 1)
        end?.invoke()
        if (chevron) Chevron()
    }
}

@Composable
internal fun Chevron(modifier: Modifier = Modifier, down: Boolean = false) {
    val c = LocalLook.current
    Canvas(modifier.size(if (down) 11.dp else 7.dp, if (down) 7.dp else 12.dp)) {
        val s = Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Square)
        val p = androidx.compose.ui.graphics.Path().apply { val i = 1.5.dp.toPx(); if (down) { moveTo(i, i); lineTo(size.width / 2, size.height - i); lineTo(size.width - i, i) } else { moveTo(i, i); lineTo(size.width - i, size.height / 2); lineTo(i, size.height - i) } }
        drawPath(p, c.soft.copy(alpha = if (down) 1f else .55f), style = s)
    }
}

/** A day as a strip: each activity in its color. [sweep]: how much of it shows, for when it opens. [hit]: the one picked. */
@Composable
internal fun DayBar(segs: List<Seg>, modifier: Modifier = Modifier, height: Dp = 14.dp, now: Float? = null, sweep: () -> Float = { 1f }, hit: Seg? = null) {
    val c = LocalLook.current
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(4.dp.toPx()); val w = size.width; val h = size.height
        drawRoundRect(c.fill, cornerRadius = r)
        val whole = androidx.compose.ui.graphics.Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, r)) }
        drawContext.canvas.save(); drawContext.canvas.clipPath(whole)
        clipRect(right = w * sweep()) {
            segs.forEach { s ->
                if (s.cat == null) return@forEach
                val x = s.s * w; val end = s.e * w
                drawRect(c.mark(s.cat), Offset(x, 0f), Size((end - x).coerceAtLeast(1f), h))
                if (end - x > 3.dp.toPx() && end < w - 1f) drawRect(c.surface, Offset(end - 1.dp.toPx(), 0f), Size(1.dp.toPx(), h))
            }
        }
        drawContext.canvas.restore()
        if (hit != null) {
            val x = hit.s * w; val wide = ((hit.e - hit.s) * w).coerceAtLeast(4.dp.toPx())
            fun ring(out: Float, color: Color) = drawRoundRect(color, Offset(x - out, -out), Size(wide + 2 * out, h + 2 * out), CornerRadius(2.dp.toPx() + out), Stroke(2.dp.toPx()))
            ring(1.dp.toPx(), c.surface); ring(3.dp.toPx(), c.ink)
        }
        if (now != null) {
            val x = now * w; val p = 3.dp.toPx(); val half = 1.5.dp.toPx(); val ring = 2.dp.toPx()
            drawRoundRect(c.surface, Offset(x - half - ring, -p - ring), Size(2 * (half + ring), h + 2 * (p + ring)), CornerRadius(half + ring))
            drawRoundRect(c.spark, Offset(x - half, -p), Size(2 * half, h + 2 * p), CornerRadius(half))
        }
    }
}

@Composable
internal fun Axis(modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    listOf("12 AM", "6 AM", "12 PM", "6 PM", "12 AM").forEach { T(it, 11f, 400, LocalLook.current.soft, digits = true, lines = 1, wrap = false) }
}

/** A progress bar. [sweep] as in [DayBar]. */
@Composable
internal fun Track(part: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp, sweep: () -> Float = { 1f }) {
    val c = LocalLook.current
    val v = animateFloatAsState(part.coerceIn(0f, 1f), Motion.move(.001f), label = "part")
    Canvas(modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(c.fill, cornerRadius = r)
        val w = size.width * v.value * sweep()
        if (w > .5f) drawRoundRect(color, size = Size(w.coerceAtLeast(size.height), size.height), cornerRadius = r)
    }
}

// MARK: fields

@Composable
internal fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, max: Int = 24, keys: KeyboardOptions = KeyboardOptions.Default, onDone: (() -> Unit)? = null, dim: Boolean = false) {
    val c = LocalLook.current
    BasicTextField(
        value, { onChange(it.take(max)) }, modifier.graphicsLayer { alpha = if (dim) .4f else 1f }, textStyle = type(16f, color = c.ink), singleLine = true, cursorBrush = SolidColor(c.accent),
        keyboardOptions = keys, keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions { onDone() },
    ) { inner ->
        Box(Modifier.background(c.surface, RoundedCornerShape(10.dp)).heightIn(min = 40.dp).padding(horizontal = 10.dp, vertical = 8.dp), Alignment.CenterStart) {
            if (value.isEmpty()) T(hint, 16f, 400, c.soft.copy(alpha = .8f), lines = 1)
            inner()
        }
    }
}

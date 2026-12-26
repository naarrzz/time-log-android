package com.narzalcaide.timelog.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private val ROW = 42.dp
private val PAD = 10.dp
private val WIDE = 250.dp

/** The long press menu: what was held lifts, the rest dims, and the choices sit on glass beside it. */
@Stable
internal class MenuHost {
    var held by mutableStateOf<Held?>(null); private set
    var closing by mutableStateOf(false); private set
    /** The choice under the finger, while it's still down from the hold. */
    var over by mutableIntStateOf(-1)
    /** Where the choices are, in the window: their top, one's height, and the sides. */
    internal var top = 0f; internal var step = 0f; internal var left = 0f; internal var right = 0f
    private var moved = false; private var from: Offset? = null

    fun open(h: Held) { held = h; closing = false; over = -1; moved = false; from = null }
    fun close(): Boolean { if (held == null || closing) return false; closing = true; return true }
    internal fun gone() { held = null; closing = false; over = -1 }

    fun finger(at: Offset, down: Boolean) {
        val h = held ?: return
        val start = from ?: at.also { from = it }
        if ((at - start).getDistance() > step * .4f) moved = true
        val i = if (step > 0 && at.x in left..right && at.y >= top) ((at.y - top) / step).toInt().takeIf { it in h.items.indices } ?: -1 else -1
        if (down) { if (moved) over = i } else if (moved && i >= 0) choose(i) else over = -1
    }

    fun choose(i: Int) { val h = held ?: return; if (closing) return; closing = true; h.items.getOrNull(i)?.act?.invoke() }
}

@Composable
internal fun HoldMenu(host: MenuHost) {
    val h = host.held ?: return
    val c = LocalLook.current; val e = LocalEdges.current
    val dim = remember(h) { Animatable(0f) }; val lift = remember(h) { Animatable(0f) }; val list = remember(h) { Animatable(0f) }
    LaunchedEffect(h, host.closing) {
        if (!host.closing) {
            launch { dim.animateTo(1f, Motion.fade()) }; launch { lift.animateTo(1f, spring(.6f, 480f, .001f)) }; list.animateTo(1f, spring(.72f, 420f, .001f))
        } else {
            launch { lift.animateTo(0f, Motion.fade()) }; launch { list.animateTo(0f, Motion.gone()) }; dim.animateTo(0f, Motion.gone()); host.gone()
        }
    }
    val buzz = rememberBuzz()
    LaunchedEffect(host.over) { if (host.over >= 0) buzz.tick() }

    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .2f * dim.value.coerceIn(0f, 1f)) }.pointerInput(h) {
        awaitEachGesture { awaitFirstDown().consume(); if (waitForUpOrCancellation() != null) host.close() }
    }) {
        val d = LocalDensity.current
        val wide = constraints.maxWidth.toFloat(); val high = constraints.maxHeight.toFloat()
        val b = h.bounds
        val pad = with(d) { if (h.row) 12.dp.toPx() else 0f }
        val x = b.left - pad; val w = b.width + 2 * pad
        val rows = h.items.size
        val tall = with(d) { (ROW * rows + PAD * 2).toPx() }; val gap = with(d) { 12.dp.toPx() }; val menuW = with(d) { WIDE.toPx() }; val side = with(d) { 12.dp.toPx() }
        val low = high - with(d) { (e.bottom + 12.dp).toPx() }; val hi = with(d) { (e.top + 8.dp).toPx() }
        val below = b.bottom + gap + tall <= low
        val toRight = x + w / 2 > wide * .6f
        val left = (if (toRight) x + w - menuW else x).coerceIn(side, maxOf(side, wide - menuW - side))
        val top = if (below) b.bottom + gap else maxOf(hi, b.top - gap - tall)
        host.left = left; host.right = left + menuW; host.top = top + with(d) { PAD.toPx() }; host.step = with(d) { ROW.toPx() }

        with(d) {
            Box(Modifier.offset(x.toDp(), b.top.toDp()).size(w.toDp(), b.height.toDp()).graphicsLayer { val k = if (host.closing) 1f + .03f * lift.value else .97f + .06f * lift.value; scaleX = k; scaleY = k; alpha = (dim.value * 3f).coerceIn(0f, 1f) }) {
                val shape = RoundedCornerShape(if (h.row) 16.dp else h.radius)
                ShadowOf(shape, 22.dp, 10.dp, Color.Black.copy(alpha = .28f))
                Box(if (h.row) Modifier.fillMaxSize().background(c.surface, shape).padding(horizontal = 12.dp) else Modifier.fillMaxSize(), Alignment.CenterStart) { h.copy() }
            }
            Box(Modifier.offset(left.toDp(), top.toDp()).width(WIDE).height(tall.toDp()).graphicsLayer {
                transformOrigin = TransformOrigin(if (toRight) .8f else .2f, if (below) 0f else 1f)
                val k = if (host.closing) .85f + .15f * list.value else .3f + .7f * list.value
                scaleX = k; scaleY = k; alpha = (list.value * 1.6f).coerceIn(0f, 1f)
            }) {
                val shape = RoundedCornerShape(34.dp)
                ShadowOf(shape, 40.dp, 12.dp, Color.Black.copy(alpha = .22f))
                Column(Modifier.fillMaxSize().glass(shape, c.surface.copy(alpha = .62f), 20.dp).padding(vertical = PAD)) {
                    h.items.forEachIndexed { i, m ->
                        val ink = if (m.danger) c.warn else c.ink
                        Row(Modifier.fillMaxWidth().height(ROW).background(if (host.over == i) c.fill else Color.Transparent).semantics { role = Role.Button; contentDescription = m.text; onClick { host.choose(i); true } }
                            .pointerInput(h, i) { awaitEachGesture { awaitFirstDown().consume(); host.over = i; val up = waitForUpOrCancellation(); host.over = -1; if (up != null) { up.consume(); host.choose(i) } } }
                            .padding(start = 27.dp, end = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                            Icon(m.icon, 24f, ink)
                            T(m.text, 17f, 400, ink, spacing = -.006f, lines = 1)
                        }
                    }
                }
            }
        }
    }
}

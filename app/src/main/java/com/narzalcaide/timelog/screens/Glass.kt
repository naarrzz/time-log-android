package com.narzalcaide.timelog.screens

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the phone's bars cover at the top and the bottom, where the tab bar sits (PageLook.tabBarBottom), and the room at the sides. */
@Stable
internal data class Edges(val top: Dp = 0.dp, val bottom: Dp = 0.dp, val bar: Dp = 21.dp, val side: Dp = 16.dp) {
    /** Room at the end of a screen, so its last card clears the tab bar. */
    val end get() = bar + 86.dp
    val buttons get() = if (bottom > 32.dp) bottom else 0.dp
}
internal val LocalEdges = staticCompositionLocalOf { Edges() }

/** The screens as drawn, for the glass over them to blur. [moves] reads what scrolls there, so the glass is drawn again with it. */
@Stable
internal class Backdrop(val layer: GraphicsLayer) { var moves: () -> Unit = {} }
internal val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

internal fun Modifier.backdrop(b: Backdrop) = drawWithContent {
    b.layer.record { this@drawWithContent.drawContent() }
    drawLayer(b.layer)
}

private const val SHRINK = 4f   // blurred at a quarter of the size: it looks the same and costs a sixteenth
internal val BLURS = Build.VERSION.SDK_INT >= 31

/**
 * The page's glass: what's behind, blurred and a little stronger in color, under a film of [film], with light on its top edge.
 * Android 11 and older can't blur, so there it's nearly solid. Only this small area is blurred, never a list. [night]: dark
 * glass on any page, for toasts.
 */
@Composable
internal fun Modifier.glass(shape: Shape, film: Color, blur: Dp = 8.dp, rim: Boolean = true, night: Boolean = false): Modifier {
    val c = LocalLook.current
    val behind = LocalBackdrop.current.takeIf { BLURS }
    val kept = if (behind != null) rememberGraphicsLayer() else null
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.drawWithCache {
        val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val soft = blur.toPx() / SHRINK * 1.4f
        val edge = if (night) Color(0x29FFFFFF) else c.glassEdge
        val sheen = if (night) null else Brush.verticalGradient(0f to c.sheen, .38f to Color.Transparent)
        val light = Brush.linearGradient(0f to edge, .3f to Color.Transparent, .7f to Color.Transparent, 1f to edge.copy(alpha = edge.alpha * .6f), start = Offset.Zero, end = Offset(size.width, size.height))
        val top = Brush.verticalGradient(0f to if (night) Color(0x38FFFFFF) else c.glassTop, (1.5.dp.toPx() / size.height).coerceAtMost(1f) to Color.Transparent)
        val vivid = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(c.vivid) })
        val solid = film.copy(alpha = .97f)
        onDrawBehind {
            clipPath(path) {
                if (behind != null && kept != null) {
                    behind.moves()
                    kept.renderEffect = BlurEffect(soft, soft, TileMode.Clamp)
                    kept.colorFilter = vivid
                    kept.record(IntSize((size.width / SHRINK).roundToInt().coerceAtLeast(1), (size.height / SHRINK).roundToInt().coerceAtLeast(1))) {
                        drawRect(c.bg)
                        scale(1f / SHRINK, Offset.Zero) { translate(-at.x, -at.y) { drawLayer(behind.layer) } }
                    }
                    scale(SHRINK, Offset.Zero) { drawLayer(kept) }
                    drawRect(film)
                } else drawRect(solid)
                if (sheen != null) drawRect(sheen)
                if (rim) drawPath(path, top, style = Stroke(2.dp.toPx()))
            }
            if (rim) drawPath(path, light, style = Stroke(1.dp.toPx()))
        }
    }
}

/** A shadow only around its shape, so it doesn't darken glass from below. */
@Composable
internal fun BoxScope.ShadowOf(shape: Shape, radius: Dp, y: Dp, color: Color) = Box(
    Modifier.matchParentSize().drawWithCache {
        val hole = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        onDrawWithContent { clipPath(hole, ClipOp.Difference) { this@onDrawWithContent.drawContent() } }
    }.dropShadow(shape, Shadow(radius, color, offset = DpOffset(0.dp, y))),
)

/** What scrolls up behind the clock and battery blurs away, and the same behind Android's three buttons on phones that have them. */
@Composable
internal fun BoxScope.Ends() {
    val c = LocalLook.current; val e = LocalEdges.current
    Fade(Modifier.align(Alignment.TopCenter).height(e.top + 10.dp), Brush.verticalGradient(0f to c.bg.copy(alpha = .75f), 1f to Color.Transparent), Brush.verticalGradient(.45f to Color.Black, 1f to Color.Transparent))
    if (e.buttons > 0.dp) Fade(Modifier.align(Alignment.BottomCenter).height(e.buttons), Brush.verticalGradient(listOf(c.bg.copy(alpha = .7f), c.bg.copy(alpha = .7f))), null)
}

@Composable
private fun Fade(modifier: Modifier, film: Brush, mask: Brush?) {
    val c = LocalLook.current
    Box(modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(film)
        if (mask != null) drawRect(mask, blendMode = BlendMode.DstIn)
    }.then(if (BLURS) Modifier.glass(androidx.compose.ui.graphics.RectangleShape, c.bg.copy(alpha = .2f), 5.dp, rim = false) else Modifier.background(c.bg.copy(alpha = .8f))))
}

// MARK: the tab bar

/**
 * The floating tab bar, the size look.css gives the page's: the screen's width less 21 on each side, 62 tall. A tap slides the
 * pill over. Hold or drag, and the pill lifts into a lens that follows the finger and opens the tab it's let go on.
 */
@Composable
internal fun TabBar(tabs: List<Choice>, open: String, badge: Int, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val c = LocalLook.current
    val scope = rememberCoroutineScope()
    val buzz = rememberBuzz()
    val at = tabs.indexOfFirst { it.id == open }.coerceAtLeast(0)
    val pos = remember { Animatable(at.toFloat()) }
    var held by remember { mutableStateOf(false) }
    var over by remember { mutableIntStateOf(at) }
    val lens = animateFloatAsState(if (held) 1f else 0f, spring(.62f, if (held) 420f else 700f, .001f), label = "lens")
    val pick by rememberUpdatedState(onPick)
    val now by rememberUpdatedState(at)
    LaunchedEffect(at) { if (!held) { over = at; pos.animateTo(at.toFloat(), spring(.68f, 330f, .001f)) } }

    BoxWithConstraints(modifier.padding(horizontal = 21.dp).widthIn(max = 480.dp).fillMaxWidth().height(62.dp)) {
        val step = (maxWidth - 22.dp) / tabs.size
        val stepPx = with(androidx.compose.ui.platform.LocalDensity.current) { step.toPx() }
        ShadowOf(CircleShape, 22.dp, 6.dp, Color.Black.copy(alpha = .16f))
        Box(
            Modifier.fillMaxSize().glass(CircleShape, c.surface.copy(alpha = .72f)).pointerInput(tabs.size) {
                val pad = 11.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun place(x: Float): Float = ((x - pad) / stepPx - .5f).coerceIn(0f, tabs.lastIndex.toFloat())
                    fun follow(x: Float) {
                        val f = place(x)
                        scope.launch { pos.animateTo(f, spring(1f, 2400f, .001f)) }
                        val k = f.roundToInt()
                        if (k != over) { over = k; buzz.tick() }
                    }
                    var dragging = false; var last = down.position.x; var up = false; var gone = false
                    // A quick tap shouldn't flash the lens, so it waits a beat. Then it comes to the finger, wherever that is.
                    withTimeoutOrNull(180) {
                        while (true) {
                            val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: run { gone = true; return@withTimeoutOrNull }
                            last = e.position.x; e.consume()
                            if (!e.pressed) { up = true; return@withTimeoutOrNull }
                            if (abs(last - down.position.x) > 6.dp.toPx()) { dragging = true; return@withTimeoutOrNull }
                        }
                    }
                    if (gone) return@awaitEachGesture
                    if (up) { pick(tabs[place(last).roundToInt()].id); return@awaitEachGesture }
                    held = true; over = now
                    follow(last)
                    while (true) {
                        val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        e.consume()
                        if (!e.pressed) { up = true; break }
                        follow(e.position.x)
                    }
                    held = false
                    val to = if (up) over else now
                    over = to
                    scope.launch { pos.animateTo(to.toFloat(), spring(.68f, 330f, .001f)) }
                    if (up) pick(tabs[to].id)
                }
            },
        ) {
            // the pill under the open tab
            Box(Modifier.padding(4.dp).fillMaxHeight().width(step + 14.dp).graphicsLayer {
                translationX = pos.value * stepPx; alpha = 1f - lens.value.coerceIn(0f, 1f)
                val moving = abs(pos.value - pos.targetValue).coerceAtMost(1f)
                scaleX = 1f + .06f * moving; scaleY = 1f - .05f * moving
            }.clip(RoundedCornerShape(27.dp)).background(c.fill))
            Row(Modifier.fillMaxSize().padding(horizontal = 11.dp)) {
                tabs.forEachIndexed { i, t ->
                    Tab(t, if (i == over) c.accent else c.ink, i == over, if (t.id == "gaps") badge else 0, Modifier.width(step).semantics(mergeDescendants = true) {
                        selected = i == at; role = Role.Tab; contentDescription = if (t.id == "gaps" && badge > 0) "${t.text}, $badge" else t.text; onClick { pick(t.id); true }
                    })
                }
            }
        }
        // the lens, with its own bigger copy of the tabs
        Box(Modifier.offset(x = 4.dp - 11.dp).width(step + 14.dp + 22.dp).fillMaxHeight().padding(vertical = 2.dp).graphicsLayer {
            val k = lens.value
            translationX = pos.value * stepPx; alpha = (k * 2f).coerceIn(0f, 1f)
            scaleX = 1f + .2f * k; scaleY = 1f + .2f * k
        }.clearAndSetSemantics { }) {
            ShadowOf(RoundedCornerShape(29.dp), 16.dp, 6.dp, Color.Black.copy(alpha = .2f))
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(29.dp)).background(c.surface.copy(alpha = .97f)).lensEdge()) {
                Row(Modifier.fillMaxHeight().wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(step * tabs.size).graphicsLayer { translationX = (step + 36.dp).toPx() / 2 - (pos.value + .5f) * stepPx }) {
                    tabs.forEach { Tab(it, c.accent, false, 0, Modifier.width(step)) }
                }
            }
        }
    }
}

/** The lens's edge splits light into faint color, like thick glass. */
private fun Modifier.lensEdge() = drawWithCache {
    val brush = Brush.sweepGradient(listOf(Color(0x805AC8FA), Color(0x40FFFFFF), Color(0x73FFD65A), Color(0x40FFFFFF), Color(0x73FF78DC), Color(0x40FFFFFF), Color(0x805AC8FA)))
    val r = 29.dp.toPx(); val w = 2.dp.toPx()
    onDrawWithContent {
        drawContent()
        drawRoundRect(brush, Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), androidx.compose.ui.geometry.CornerRadius(r - w / 2), style = Stroke(w))
        drawRoundRect(Color.Black.copy(alpha = .12f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r), style = Stroke(1f))
    }
}

@Composable
private fun Tab(t: Choice, color: Color, pop: Boolean, badge: Int, modifier: Modifier) {
    val grow = remember { Animatable(1f) }
    LaunchedEffect(pop) { if (pop) { grow.snapTo(.86f); grow.animateTo(1f, spring(.5f, 420f, .001f)) } }
    Box(modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Icon(Ic.tabs[t.id] ?: Ic.Dots, 28f, color, Modifier.graphicsLayer { scaleX = grow.value; scaleY = grow.value })
            T(t.text, 10f, 600, color, Modifier.clearAndSetSemantics { }, spacing = .03f, lines = 1, wrap = false)
        }
        if (badge > 0) Box(Modifier.align(Alignment.TopCenter).offset(x = 18.dp, y = 2.dp).height(18.dp).widthIn(min = 18.dp).drawBehind { drawRoundRect(Color(0xFFD70015), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)) }.padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
            T("$badge", 11.5f, 500, Color.White, Modifier.clearAndSetSemantics { }, lines = 1, wrap = false)
        }
    }
}

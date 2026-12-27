package com.narzalcaide.timelog.screens

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.narzalcaide.timelog.PageLook
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * The app's screens, over the page. [cover]: 1 while they hide it fully, 0 while the page shows (login, setup, its own sheets,
 * or a page without screens for the app). [over]: one of the page's sheets lies over them.
 */
@Composable
internal fun TimeLogApp(page: Page, cover: (Float) -> Unit, over: (Boolean) -> Unit) {
    val conf = LocalConfiguration.current
    // Held sideways, a tablet gets the page's two columns, as before.
    val wide = conf.orientation == Configuration.ORIENTATION_LANDSCAPE && conf.screenWidthDp >= 740
    val on = page.shows && !wide
    val seen = animateFloatAsState(if (on) 1f else 0f, if (page.first) snap() else tween(if (on) 160 else 140), label = "seen")
    LaunchedEffect(page.pageOnly) { if (page.pageOnly) cover(0f) }
    LaunchedEffect(on) { if (!on) cover(0f) }
    LaunchedEffect(on, seen.value == 1f) { if (on && seen.value == 1f) { page.first = false; withFrameNanos { }; cover(1f) } }
    LaunchedEffect(on && page.over) { over(on && page.over) }
    val u = remember(page) { Shell(page, MenuHost(), PickHost()) }
    LaunchedEffect(on) {
        if (!on) { u.menu.close(); u.picks.close(); return@LaunchedEffect }
        var minute = System.currentTimeMillis() / 60_000
        while (true) {   // the timer turns with its own seconds
            page.clock = System.currentTimeMillis()
            if (page.clock / 60_000 != minute) { minute = page.clock / 60_000; page.minute() }
            val start = page.now?.live?.start ?: 0
            delay(1_005 - (page.clock - start).mod(1_000L))
        }
    }
    TimeLogTheme(page.theme ?: page.app?.theme ?: "auto") {
        if (page.ready && (on || seen.value > 0f)) Box(Modifier.fillMaxSize().graphicsLayer { alpha = seen.value }) { Screens(u) }
    }
}

@Composable
private fun Screens(u: Shell) {
    val c = LocalLook.current; val page = u.page
    val app = page.app ?: return
    val lists = u.lists
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val typing = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
    val layer = rememberGraphicsLayer()
    val glass = remember(layer) { Backdrop(layer) }
    LaunchedEffect(page.toTop) { if (page.toTop != u.toTop) { u.toTop = page.toTop; lists[page.tab]?.animateScrollToItem(0) } }
    LaunchedEffect(page.opened) { if (page.opened != u.opened) { u.opened = page.opened; lists[page.tab]?.scrollToItem(0) } }   // a tab opens at its top, like the page's
    glass.moves = { lists[page.tab]?.let { it.firstVisibleItemIndex; it.firstVisibleItemScrollOffset }; page.now; page.gaps; page.week; page.settings }
    BackHandler(page.tab != "now" && page.own == null) { page.pick("now") }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.bg).closes(u.row)) {
        val low = bars.calculateBottomPadding()
        val edges = remember(bars.calculateTopPadding(), low, maxWidth) { Edges(bars.calculateTopPadding(), low, PageLook.tabBarBottom(low.value).dp, maxOf(16.dp, (maxWidth - 488.dp) / 2)) }
        CompositionLocalProvider(LocalEdges provides edges, LocalBackdrop provides glass, LocalOverscrollFactory provides Bounces) {
            AnimatedContent(page.tab, Modifier.fillMaxSize().backdrop(glass).background(c.bg), transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }, label = "tab") { tab ->
                val list = lists.getValue(tab)
                Box(Modifier.fillMaxSize()) {
                    when (tab) {
                        "gaps" -> page.gaps?.let { GapsScreen(u, it, list) }
                        "week" -> page.week?.let { StatsScreen(u, it, list) }
                        "settings" -> page.settings?.let { SettingsScreen(u, it, list) }
                        else -> page.now?.let { NowScreen(u, it, list) }
                    }
                }
            }
            Ends()
            if (!typing || page.sheets.isNotEmpty()) TabBar(app.tabs, page.tab, page.badge, Modifier.align(Alignment.BottomCenter).padding(bottom = edges.bar)) { page.pick(it) }
            SheetHost(u)
            ToastBar(u, Modifier.align(Alignment.BottomCenter))
            BackHandler(u.picks.pick != null) { u.picks.close() }
            PickOver(u.picks, "Reset", "Done")
            BackHandler(u.menu.held != null) { u.menu.close() }
            HoldMenu(u.menu)
        }
    }
}

/** A screen: a list that scrolls under the clock and the tab bar. */
@Composable
internal fun Screen(list: LazyListState, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    val e = LocalEdges.current
    LazyColumn(modifier.fillMaxSize(), list, PaddingValues(e.side, e.top + 14.dp, e.side, e.end + 6.dp), content = content)
}

/** One part of a screen, [top] under the one before it (the page's gaps: 14 under the name, 18 between cards). */
internal fun LazyListScope.part(key: String, top: Dp = 18.dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) = item(key, key.substringBefore('-')) { Box(Modifier.padding(top = top).then(modifier)) { content() } }

// MARK: a short message

/** The page says what and for how long; this draws it, over the tab bar or over an open sheet. */
@Composable
private fun ToastBar(u: Shell, modifier: Modifier) {
    val c = LocalLook.current; val e = LocalEdges.current; val page = u.page
    val t = page.toast.takeIf { page.own == null }   // over a sheet of the page's, the page shows its own
    var last by remember { mutableStateOf(t) }
    if (t != null) last = t
    val sheet = page.sheets.any { !it.closing }
    val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val low by animateDpAsState(if (ime > 0.dp) ime + 12.dp else if (sheet) e.bottom + 16.dp else e.bar + 74.dp, Motion.move(.5.dp), label = "low")
    AnimatedVisibility(t != null, modifier.padding(start = 16.dp, end = 16.dp, bottom = low), enter = fadeIn(Motion.fade()) + slideInVertically(Motion.snap()) { it / 3 }, exit = fadeOut(Motion.gone())) {
        val x = last ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(16.dp)
        val box = remember { arrayOf(Rect.Zero) }
        Box(Modifier.widthIn(max = 488.dp).fillMaxWidth().onGloballyPositioned { box[0] = it.boundsInRoot() }) {
            ShadowOf(shape, 28.dp, 10.dp, androidx.compose.ui.graphics.Color.Black.copy(alpha = .3f))
            Column(
                // over a sheet the glass would show the screen behind it, so it's solid there
                Modifier.fillMaxWidth().then(if (sheet) Modifier.background(c.toast, shape) else Modifier.glass(shape, c.toast.copy(alpha = .84f), 20.dp, night = true)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
                    .padding(horizontal = 14.dp, vertical = 12.dp).animateContentSize(Motion.move()).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp),
            ) {
                T(x.text.tied(), 14f, 400, c.toastInk)
                if (x.buttons.isNotEmpty()) Chips {
                    x.buttons.forEach { b ->
                        Box(Modifier.press(CircleShape) {
                            if (!b.time) page.toastTap(x, b)
                            else {
                                page.toastHold(x, b)
                                u.picks.open(Pick.Time(box[0], page.words["since", "Since when?"], Page.minuteOf(if (b.at > 0) b.at else System.currentTimeMillis()), sure = { page.toastTime(x, b, Page.lastAt(it, System.currentTimeMillis())) }, left = { page.toastHide() }))
                            }
                        }.background(androidx.compose.ui.graphics.Color.White.copy(alpha = .14f)).heightIn(min = 36.dp).padding(horizontal = 14.dp, vertical = 8.dp), Alignment.Center) { T(b.text, 14f, 600, c.toastInk, spacing = .009f, lines = 1) }
                    }
                }
            }
        }
    }
}

// MARK: the end of a list

/** Lists pull past their end and spring back, like the iPhone's (Android stretches them). */
internal object Bounces : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = Bounce()
    override fun hashCode() = 1
    override fun equals(other: Any?) = other === this
}

private class Bounce : OverscrollEffect {
    private var off by mutableStateOf(Offset.Zero)

    /** How much of the finger's move still shows, less the further it's pulled. */
    private fun give(pulled: Float) = .5f / (1f + abs(pulled) / 260f)

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
        val back = undo(off.y, delta.y)   // coming back first undoes the pull, then scrolls
        if (back != 0f) { val n = off.y + back * give(off.y); off = Offset(0f, if ((n > 0f) != (off.y > 0f) || abs(n) < .5f) 0f else n) }
        val used = Offset(0f, back); val left = delta - used
        val done = performScroll(left); val over = left - done
        if (source != NestedScrollSource.UserInput) return used + done
        if (abs(over.y) > .5f) off += Offset(0f, over.y * give(off.y))
        return used + done + over
    }

    private fun undo(o: Float, d: Float) = if (o == 0f || d == 0f || (o > 0f) == (d > 0f)) 0f else { val room = abs(o) / give(o); d.coerceIn(-room, room) }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        val start = if (off != Offset.Zero) velocity.y * .25f else (velocity.y - performFling(velocity).y) * .12f
        if (off == Offset.Zero && abs(start) < 40f) return
        animate(Offset.VectorConverter, off, Offset.Zero, Offset(0f, start), spring(1f, 210f, Offset(.5f, .5f))) { v, _ -> off = v }
    }

    override val isInProgress get() = off != Offset.Zero

    override val node: DelegatableNode = object : Modifier.Node(), LayoutModifierNode {
        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val p = measurable.measure(constraints)
            return layout(p.width, p.height) { p.placeWithLayer(0, 0) { translationY = off.y } }
        }
    }
}

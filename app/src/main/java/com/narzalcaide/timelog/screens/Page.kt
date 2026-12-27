package com.narzalcaide.timelog.screens

import android.util.Log
import android.webkit.WebView
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.narzalcaide.timelog.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Calendar
import kotlin.coroutines.resume

/** The oldest page these screens can draw (window.timeLogNativeApi). */
private const val NEEDS = 1

/** How long a deleted row takes to fold away. */
internal const val FOLD = 200

/** A sheet over the screens. */
internal sealed interface Sheet {
    data class Edit(val key: String, val id: String) : Sheet
    /** The times are given when it fills a gap or adds what someone shared; 0: the page picks them. [gap]: where the gap being filled in parts ends. */
    data class Add(val key: String?, val cat: String? = null, val start: Long = 0, val end: Long = 0, val title: String = "", val gap: Long = 0) : Sheet
    data object Tiles : Sheet
    data object NewTile : Sheet
    data object Goals : Sheet
    data class Goal(val id: String?) : Sheet
    data object Scheds : Sheet
    data class Sched(val id: String?) : Sheet
    data object Looks : Sheet
    data object Lang : Sheet
}

@Stable
internal class OpenSheet(val sheet: Sheet) { var closing by mutableStateOf(false) }

/**
 * The page is the engine (data, sync, rules, translations); the screens only draw what it gives. This holds what it said last
 * and does the asking: timeLogModel(view, args) for a screen, timeLogDo(op, args) for a tap. Main thread, except the reading.
 */
@Stable
internal class Page(private val web: WebView, private val scope: CoroutineScope, private val ask: suspend (String, Boolean) -> Boolean) {
    // ---------- what the page said ----------
    /** timeLogNativeApi. 0: the page has none, so it's the page that shows. */
    var api by mutableIntStateOf(0); private set
    /** A screen couldn't be read. The page shows from then on, until it loads again. */
    var broken by mutableStateOf(false); private set
    /** What the page itself is showing ("login", "quiz", a sheet), or null when these screens may. */
    var own by mutableStateOf<String?>("opening"); private set
    /** [own] is a sheet, and the page around it is see-through: it goes over these screens. */
    var over by mutableStateOf(false); private set
    var app by mutableStateOf<AppModel?>(null); private set
    var now by mutableStateOf<NowModel?>(null); private set
    var gaps by mutableStateOf<GapsModel?>(null); private set
    var week by mutableStateOf<WeekModel?>(null); private set
    var settings by mutableStateOf<SettingsModel?>(null); private set
    var badge by mutableIntStateOf(0); private set
    /** Picked in Looks just now: shows at once, before the page answers. */
    var theme by mutableStateOf<String?>(null)

    // ---------- what's on screen ----------
    var tab by mutableStateOf("now"); private set
    /** The day open in Ngayon. null: today. */
    var day by mutableStateOf<String?>(null); private set
    /** Which way the last change of day went, for the slide. */
    var way by mutableIntStateOf(0); private set
    var mode by mutableStateOf("week"); private set
    var off by mutableIntStateOf(0); private set
    var who by mutableStateOf<String?>(null); private set
    var toast by mutableStateOf<Toast?>(null); private set
    val sheets = mutableStateListOf<OpenSheet>()
    /** The clock, for the timer and for what changes by the minute. */
    var clock by mutableLongStateOf(System.currentTimeMillis())
    /** Logs just swiped away: gone at once, while the page is still doing it. */
    val gone = mutableStateListOf<String>()
    /** Goes up when a tab opens, so its bars sweep in. */
    var opened by mutableIntStateOf(0); private set
    /** Tapping the open tab again goes to its top. */
    var toTop by mutableIntStateOf(0); private set

    val en get() = app?.en == true
    /** Looks for a newer app. Null: the store does that. */
    var checkUpdate: (() -> Unit)? = null
    val words get() = now?.t ?: Words(en = en)
    val ready get() = api >= NEEDS && !broken && app != null && now != null
    /** These screens may cover the page. */
    val shows get() = ready && (own == null || over)
    val old get() = broken || checked && api < NEEDS
    /** The page shows, and that's settled: something of its own is open, it has no screens for the app, or they can't be read. */
    val pageOnly get() = old || own != null && own != "opening" && !over
    /** Nothing has been shown since the page loaded, so the first screen is just there instead of fading in. */
    var first = true

    // ---------- messages ----------
    fun started() {   // the page is loading (again)
        api = 0; own = "opening"; over = false; laid = null; broken = false; asked = false; checked = false; first = true; toast = null; tab = "now"; day = null; sent = null
        sheets.clear()
        loaders.forEach { it.stop() }
    }

    private var asked = false
    private var checked by mutableStateOf(false)

    /** Its scripts are up. Without timeLogNativeApi, that was all: the page shows as it always did. */
    fun check() {
        if (asked && api > 0) return
        asked = true
        scope.launch {
            val v = eval("window.timeLogNativeScreens && window.timeLogNativeApi || 0")?.toDoubleOrNull()?.toInt() ?: 0
            checked = true
            if (v == api) return@launch
            api = v
            if (api >= NEEDS) { appLoader.load(); nowLoader.load() }
        }
    }

    fun ui(o: JSONObject) {
        if (!o.has("web")) return check()
        val was = own
        own = if (o.isNull("web")) null else o.optString("web").ifEmpty { null }
        over = own != null && o.optBoolean("over")
        badge = o.optInt("badge")
        val t = o.optString("tab")
        if (t in TABS && t != tab && t != sent) show(t)   // the page went there by itself
        if (t == sent) sent = null
        if (own != null) { sheets.clear(); toast = null }
        if (own == "login") {   // someone signed out: nothing of theirs shows for whoever comes next
            now = null; gaps = null; week = null; settings = null; tab = "now"; day = null; mode = "week"; off = 0; who = null
            loaders.forEach { it.stop() }
        }
        check()
        if (api >= NEEDS && own == null && was != null) refresh()
    }

    private var laid: Boolean? = null

    /** These screens came up, or went: the page's sheets go over them, or it shows as a whole. A page before 0.17.0 only does the last. */
    fun lay(on: Boolean) {
        if (laid == on || api < NEEDS) return
        laid = on
        scope.launch { if (!act("over", args("on" to on)).ok && laid == on) laid = null }
    }

    fun changed() { if (api >= NEEDS) refresh() }

    fun toast(o: JSONObject?) { toast = o?.let(::toastModel)?.takeIf { !it.picks } }

    // ---------- models ----------
    private sealed interface Got { data class Model(val o: JSONObject) : Got; data object Nothing : Got; data class Failed(val why: String) : Got }

    private suspend fun eval(js: String): String? = suspendCancellableCoroutine { c -> web.evaluateJavascript(js) { if (c.isActive) c.resume(it) } }

    /** A JavaScript string, out of the quotes evaluateJavascript puts it in. */
    private fun plain(raw: String?): String? = try { raw?.let { JSONTokener(it).nextValue() as? String } } catch (_: JSONException) { null }

    private suspend fun model(view: String, args: JSONObject): Got {
        val raw = eval("(function(){try{return window.timeLogModel?timeLogModel(${JSONObject.quote(view)},$args):null}catch(e){return '!'+e}})()")
        return withContext(Dispatchers.Default) {
            val text = plain(raw)
            when {
                text == null -> Got.Nothing
                text.startsWith("!") -> Got.Failed(text)
                else -> parse(text)?.let { if (it.has("error") && it.length() == 1) Got.Failed(it.text("error")) else Got.Model(it) } ?: if (text == "null") Got.Nothing else Got.Failed("not JSON")
            }
        }
    }

    /** One of the screens. Asked again while an answer is on its way, it asks once more after. */
    private inner class Loader<X>(val view: String, val args: () -> JSONObject, val read: (JSONObject, Boolean) -> X?, val have: () -> Boolean, val set: (X) -> Unit) {
        private var busy = false; private var again = false; private var run = 0
        var stale = true
        fun stop() { run++; busy = false; again = false; stale = true }
        fun load() {
            if (busy) { again = true; return }
            busy = true; stale = false
            val mine = run
            scope.launch {
                do {
                    again = false
                    val got = model(view, args())
                    if (mine != run) return@launch
                    if (got is Got.Model) {
                        val x = withContext(Dispatchers.Default) { runCatching { read(got.o, en) }.getOrNull() }
                        if (mine != run) return@launch
                        if (x != null) { set(x) } else fail("$view: can't be read")
                    } else if (got is Got.Failed) fail("$view: ${got.why}")
                    else if (own == null && !have()) { delay(250); again = true }   // the page is still starting
                } while (again && mine == run)
                if (mine == run) busy = false
            }
        }
    }

    private fun fail(why: String) {
        if (BuildConfig.DEBUG) Log.w("TimeLog", "screens off, $why")
        broken = true; sheets.clear()
    }

    private val appLoader = Loader("app", ::JSONObject, { o, _ -> appModel(o) }, { app != null }) { app = it; if (theme == it.theme) theme = null }
    private val nowLoader = Loader("now", { args("day" to day) }, ::nowModel, { now != null }) { now = it; if (deleting == 0) gone.clear() }
    private var gapAsk: JSONObject? = null   // a day to go to, or the tab just opened; the page stays on its day otherwise
    private val gapsLoader = Loader("gaps", { gapAsk.also { gapAsk = null } ?: JSONObject() }, ::gapsModel, { gaps != null }) { gaps = it }
    private val weekLoader = Loader("week", { args("mode" to mode, "off" to off).put("who", who ?: JSONObject.NULL) }, ::weekModel, { week != null }) { week = it; if (it.whoOn == null) who = null }
    private val setLoader = Loader("settings", ::JSONObject, ::settingsModel, { settings != null }) { settings = it }
    private val loaders = listOf(appLoader, nowLoader, gapsLoader, weekLoader, setLoader)

    private fun args(vararg p: Pair<String, Any?>) = JSONObject().apply { p.forEach { (k, v) -> if (v != null) put(k, v) } }
    private fun loaderOf(t: String) = when (t) { "gaps" -> gapsLoader; "week" -> weekLoader; "settings" -> setLoader; else -> nowLoader }

    private var warming = false

    /** The open screen now, the rest a moment later, so a tab opens with its content. */
    private fun refresh() {
        appLoader.load()
        loaderOf(tab).load()
        loaders.forEach { if (it !== appLoader && it !== loaderOf(tab)) it.stale = true }
        if (warming) return
        warming = true
        scope.launch {
            delay(350)
            warming = false
            if (shows) TABS.forEach { t -> loaderOf(t).run { if (stale) load() } }
        }
    }

    /** Every minute: times on tiles and rows. */
    fun minute() { if (shows) { loaderOf(tab).load(); loaders.forEach { if (it !== appLoader && it !== loaderOf(tab)) it.stale = true } } }

    // ---------- getting around ----------
    private var sent: String? = null

    fun pick(t: String) {
        if (t == tab) { toTop++; return }
        sent = t
        show(t)
        scope.launch { act("tab", args("v" to t)) }
    }

    private fun show(t: String) {
        tab = t; way = 0
        if (t == "gaps") gapAsk = args("open" to true)
        opened++
        loaderOf(t).load()
    }

    fun goDay(key: String?, dir: Int) { way = dir; day = key?.takeIf { it < dayKey() }; nowLoader.load() }
    fun goGapDay(key: String, dir: Int) { way = dir; gapAsk = args("day" to key); gapsLoader.load() }
    /** One day back or on from the one that's open, if there is one. */
    fun step(from: String, by: Int, min: String): String? = shift(from, by).takeIf { it <= dayKey() && (min.isEmpty() || it >= min) }
    fun goWeek(by: Int) { val m = week ?: return; if (if (by < 0) m.canPrev else m.canNext) { way = by; off = (off - by).coerceAtLeast(0); weekLoader.load() } }
    fun goMode(m: String) { if (m != mode) { mode = m; off = 0; way = 0; opened++; weekLoader.load() } }
    fun goWho(id: String?) { who = id?.ifEmpty { null }; off = 0; mode = "week"; way = 0; weekLoader.load() }
    /** A day from Stats opens in Ngayon. */
    fun openDay(key: String) { day = key.takeIf { it < dayKey() }; way = 0; if (tab != "now") pick("now") else nowLoader.load() }

    fun open(s: Sheet) { if (sheets.none { it.sheet == s && !it.closing }) sheets.add(OpenSheet(s)) }
    fun close(s: Sheet) { sheets.lastOrNull { it.sheet == s && !it.closing }?.closing = true }
    fun closeTop(): Boolean { val s = sheets.lastOrNull { !it.closing } ?: return false; s.closing = true; return true }

    suspend fun <X> sheet(view: String, args: JSONObject, read: (JSONObject, Boolean) -> X?): X? =
        when (val g = model(view, args)) {
            is Got.Model -> withContext(Dispatchers.Default) { runCatching { read(g.o, en) }.getOrNull() }
            else -> null
        }

    // ---------- doing ----------
    /** One of the page's actions. Its question ("Mapapalitan nito…") comes up as a dialog first. */
    suspend fun act(op: String, args: JSONObject = JSONObject()): Answer {
        suspend fun once() = answer(plain(eval("(function(){try{var r=window.timeLogDo?timeLogDo(${JSONObject.quote(op)},$args):null;return r==null||typeof r==='string'?r:JSON.stringify(r)}catch(e){return JSON.stringify({ok:false,error:''+e})}})()")))
        var a = once()
        if (!a.ok && a.confirm.isNotEmpty()) {
            if (!ask(a.confirm, en)) return Answer(false)
            args.put("sure", true)
            a = once()
        }
        if (BuildConfig.DEBUG && !a.ok) Log.w("TimeLog", "$op: ${a.error.ifEmpty { "no" }}")
        return a
    }

    /** An action from a screen: what went wrong shows as a toast, and the screen is asked for again either way. */
    fun go(op: String, vararg p: Pair<String, Any?>, then: (Answer) -> Unit = {}) {
        val a = args(*p)
        scope.launch {
            val r = act(op, a)
            if (!r.ok && r.error.isNotEmpty()) say(r.error)
            then(r)
            loaderOf(tab).load(); appLoader.load()
        }
    }

    /** Something was saved from a sheet: the screen under it shows it at once. */
    fun reload() { loaderOf(tab).load(); appLoader.load() }

    private var said = 0
    fun say(text: String) {
        val t = Toast("app-${++said}", text, emptyList(), false)
        toast = t
        scope.launch { delay(3_000); if (toast?.id == t.id) toast = null }
    }

    private fun toastArgs(t: Toast, b: ToastButton) = args("id" to (t.id.toLongOrNull() ?: t.id), "i" to b.i)

    fun toastTap(t: Toast, b: ToastButton) {
        if (toast?.id == t.id) toast = null
        val a = toastArgs(t, b)
        scope.launch { val r = act("toast", a); if (!r.ok && r.error.isNotEmpty()) say(r.error); loaderOf(tab).load() }
    }

    /** "Pili akong time": the page keeps its toast open while the time is picked here. What's wrong with [at] comes back, or null once it's in. */
    fun toastHold(t: Toast, b: ToastButton) { if (toast?.id == t.id) toast = null; val a = toastArgs(t, b); scope.launch { act("toast", a) } }
    suspend fun toastTime(t: Toast, b: ToastButton, at: Long): String? = timed(act("toast", toastArgs(t, b).put("at", at)))
    suspend fun startAt(at: Long): String? = timed(act("startAt", args("at" to at)))
    private fun timed(r: Answer): String? { loaderOf(tab).load(); return if (r.ok) null else r.error }
    fun toastHide() { scope.launch { act("toastHide") } }

    /** One of the page's own screens (Settings). Privacy is a page of its own: opened from here, Back comes back from it; opened by a script, the WebView skips it. */
    fun openOwn(id: String) = if (id == "privacy") web.loadUrl("${BuildConfig.SITE}/privacy.html?lang=${if (en) "en" else "fil"}") else go("web", "v" to id)

    /**
     * A tap on a tile starts it, or stops it when it's the one running. The tile changes before the page has answered. [on] says which
     * was meant, from what was on screen, so a tile already started on another device isn't stopped by someone who meant to start it.
     */
    fun tap(cat: String, on: Boolean) {
        val at = System.currentTimeMillis()
        day = null
        now = if (on) now?.tapped(cat, at, "Busy since ${clockOf(at)}") else now?.stopped()
        go("start", "cat" to cat, "on" to on)
    }

    fun stop() { now = now?.stopped(); go("stop") }

    private var deleting = 0

    /** The row folds away first, then the page deletes it and offers Undo. */
    fun delete(key: String, id: String) {
        if (id in gone) return
        gone.add(id); deleting++
        scope.launch { delay(FOLD.toLong()); go("logDelete", "key" to key, "id" to id) { deleting-- } }
    }

    companion object {
        fun dayKey(at: Long = System.currentTimeMillis()) = com.narzalcaide.timelog.dayKey(at)

        private fun calendar(key: String) = Calendar.getInstance().apply {
            val (y, m, d) = key.split("-").map { it.toIntOrNull() ?: 1 }.let { Triple(it.getOrElse(0) { 2000 }, it.getOrElse(1) { 1 }, it.getOrElse(2) { 1 }) }
            clear(); set(y, m - 1, d, 0, 0, 0)
        }

        fun shift(key: String, by: Int): String = dayKey(calendar(key).apply { set(Calendar.HOUR_OF_DAY, 12); add(Calendar.DAY_OF_MONTH, by) }.timeInMillis)

        /** Minutes since midnight as a time on [key]'s day. As an end, 12:00 AM is the midnight after it. */
        fun atMinute(key: String, minute: Int, end: Boolean = false): Long = calendar(key).apply {
            if (end && minute == 0) add(Calendar.DAY_OF_MONTH, 1) else { set(Calendar.HOUR_OF_DAY, minute / 60); set(Calendar.MINUTE, minute % 60) }
        }.timeInMillis

        fun minuteOf(at: Long): Int = Calendar.getInstance().run { timeInMillis = at; get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE) }

        /** The last time the clock showed [minute], at or before [now]. */
        fun lastAt(minute: Int, now: Long): Long { val t = atMinute(dayKey(now), minute); return if (t <= now) t else atMinute(shift(dayKey(now), -1), minute) }

        fun clockOf(minute: Int): String { val h = minute / 60 % 24; return "${if (h % 12 == 0) 12 else h % 12}:${(minute % 60).toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}" }
        fun clockOf(at: Long) = clockOf(minuteOf(at))

        /** 1:05:09, how long since [ms] ago. */
        fun timer(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "${s / 3600}:${(s / 60 % 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}" }
    }
}

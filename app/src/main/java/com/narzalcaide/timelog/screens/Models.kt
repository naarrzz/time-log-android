package com.narzalcaide.timelog.screens

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/*
 * What the page gives the app's screens (window.timeLogModel), read here and nowhere else.
 * Everything is read leniently: a field that's missing or odd gets a harmless value, so a newer page never breaks an older app.
 */

// MARK: reading

internal fun parse(text: String?): JSONObject? = try { text?.let(::JSONObject) } catch (_: JSONException) { null }

internal fun JSONObject.text(vararg names: String): String = names.firstNotNullOfOrNull { k -> if (isNull(k)) null else opt(k)?.toString()?.takeIf { it.isNotEmpty() } }.orEmpty()
internal fun JSONObject.textOrNull(vararg names: String): String? = text(*names).ifEmpty { null }
internal fun JSONObject.yes(vararg names: String): Boolean = names.any { k -> when (val v = opt(k)) { is Boolean -> v; is Number -> v.toDouble() != 0.0; is String -> v == "true" || v == "1"; else -> false } }
internal fun JSONObject.part(name: String, or: Float = 0f): Float = optDouble(name, or.toDouble()).let { if (it.isNaN() || it.isInfinite()) or else it.toFloat() }
internal fun JSONObject.time(vararg names: String): Long = names.firstNotNullOfOrNull { k -> optLong(k, 0L).takeIf { it != 0L } } ?: 0L
internal fun JSONObject.obj(vararg names: String): JSONObject? = names.firstNotNullOfOrNull { optJSONObject(it) }

internal fun <T> JSONArray?.each(read: (Any?) -> T?): List<T> = if (this == null) emptyList() else (0 until length()).mapNotNull { i -> read(if (isNull(i)) null else opt(i)) }
internal fun <T> JSONObject.list(vararg names: String, read: (JSONObject) -> T?): List<T> = names.firstNotNullOfOrNull { optJSONArray(it) }.each { (it as? JSONObject)?.let(read) }
internal fun JSONObject.texts(vararg names: String): List<String> = names.firstNotNullOfOrNull { optJSONArray(it) }.each { it?.toString()?.takeIf(String::isNotEmpty) }

/** "#RRGGBB", "#RGB" or "rgb(r,g,b)", the ways the page writes a color. */
internal fun color(s: String?): Color? {
    val t = s?.trim() ?: return null
    if (t.startsWith("#")) {
        val n = t.drop(1).toLongOrNull(16) ?: return null
        return when (t.length) {
            4 -> Color(0xFF000000 or ((n shr 8 and 15) * 17 shl 16) or ((n shr 4 and 15) * 17 shl 8) or ((n and 15) * 17))
            7 -> Color(0xFF000000 or n)
            else -> null
        }
    }
    val p = Regex("""^rgba?\(\s*(\d+)[ ,]+(\d+)[ ,]+(\d+)""").find(t)?.groupValues?.drop(1)?.map { it.toInt().coerceIn(0, 255) } ?: return null
    return Color(p[0], p[1], p[2])
}

/** The fixed words of a screen, from the page in the user's language. The ones written here only show if the page leaves one out. */
@Immutable
internal data class Words(private val map: Map<String, String> = emptyMap(), private val en: Boolean = false) {
    operator fun get(key: String, fil: String, english: String = fil): String = map[key]?.ifEmpty { null } ?: if (en) english else fil
    fun has(key: String) = !map[key].isNullOrEmpty()

    companion object {
        fun of(o: JSONObject?, en: Boolean) = Words(o?.keys()?.asSequence()?.associateWith { o.text(it) }.orEmpty(), en)
    }
}

// MARK: pieces used everywhere

/** An activity. [c] is its own color, [mark] the same for a bar on a dark card, [tile] and [on] a tile's fill and text. */
@Immutable
internal data class Cat(val id: String, val name: String, val c: Color, val mark: Color, val tile: Color, val on: Color)

private val GRAY = Color(0xFF999999)

internal fun cat(o: JSONObject?): Cat? {
    if (o == null) return null
    val name = o.text("name", "t")
    if (o.isNull("id") && name.isEmpty()) return null
    val c = color(o.text("c", "color")) ?: GRAY
    return Cat(o.text("id"), name, c, color(o.text("mark")) ?: c, color(o.text("tile")) ?: c, color(o.text("on").takeIf { o.opt("on") is String }) ?: Color.White)
}

/** A stretch of a day, as parts of it (0 to 1). No [cat]: nothing logged. */
@Immutable
internal data class Seg(val s: Float, val e: Float, val cat: Cat?, val when_: String = "", val dur: String = "", val title: String = "")

private fun seg(o: JSONObject) = Seg(o.part("s").coerceIn(0f, 1f), o.part("e").coerceIn(0f, 1f), cat(o.obj("cat")), o.text("when"), o.text("dur"), o.text("title")).takeIf { it.e > it.s }
private fun JSONObject.segs(vararg names: String = arrayOf("segs")) = list(*names, read = ::seg)

/** A choice: its id and its words. */
@Immutable
internal data class Choice(val id: String, val text: String)

private fun choice(v: Any?): Choice? = when (v) {
    is JSONObject -> Choice(v.text("id", "v", "i"), v.text("t", "name", "text")).takeIf { it.text.isNotEmpty() }
    null -> null
    else -> Choice(v.toString(), v.toString())
}
internal fun JSONObject.choices(vararg names: String): List<Choice> = names.firstNotNullOfOrNull { optJSONArray(it) }.each(::choice)

/** One row of time: an activity with how long, and what share of the whole. */
@Immutable
internal data class Share(val cat: Cat, val title: String, val sub: String, val dur: String, val pct: String, val part: Float)

private fun share(o: JSONObject): Share? {
    val c = cat(o.obj("cat")) ?: cat(o) ?: return null
    val pct = o.opt("pct")
    return Share(c, o.text("title", "text", "t").ifEmpty { c.name }, o.text("sub", "s"), o.text("dur", "v", "value"), if (pct is Number) "${pct.toInt()}%" else o.text("pct"), o.part("part"))
}

/** Rows under a small heading, or [text] when there are none. */
@Immutable
internal data class Block(val title: String, val text: String, val rows: List<Item>)

/** A row with its own color, for what isn't one activity ("Hati ang atensyon"). */
@Immutable
internal data class Item(val title: String, val sub: String, val value: String, val c: Color, val mark: Color)

private fun item(o: JSONObject): Item? = o.text("title").ifEmpty { null }?.let { val c = color(o.text("c")) ?: GRAY; Item(it, o.text("sub"), o.text("value"), c, color(o.text("mark")) ?: c) }
private fun JSONObject.blocks(name: String) = list(name) { b -> Block(b.text("title"), b.text("text"), b.list("rows", read = ::item)).takeIf { it.rows.isNotEmpty() || it.text.isNotEmpty() } }

// MARK: the app

@Immutable
internal data class AppModel(
    val api: Int, val en: Boolean, val theme: String, val tab: String, val badge: Int, val signedIn: Boolean,
    val sync: String, val warn: Boolean, val fix: String, val tabs: List<Choice>,
)

internal val TABS = listOf("now", "gaps", "week", "settings")

internal fun appModel(o: JSONObject): AppModel {
    val sync = o.obj("sync")
    val tabs = o.choices("tabs").associateBy { it.id }
    val en = o.text("lang") == "en"
    return AppModel(
        o.optInt("api", 1), en, o.text("theme").ifEmpty { "auto" }, o.text("tab").takeIf { it in TABS } ?: "now", o.optInt("badge"), o.yes("signedIn"),
        sync?.text("text").orEmpty(), sync?.yes("warn") == true, sync?.text("fix").orEmpty(),
        TABS.map { id -> tabs[id] ?: Choice(id, when (id) { "now" -> if (en) "Now" else "Ngayon"; "gaps" -> "Gaps"; "week" -> "Stats"; else -> "Settings" }) },
    )
}

// MARK: Ngayon

@Immutable
internal data class Kas(val cat: Cat, val start: Long, val dur: String)

@Immutable
internal data class Live(
    val cat: Cat, val label: String, val start: Long, val logStart: Long, val sub: String?, val subDur: String, val subs: List<String>,
    val kas: List<Kas>, val quick: List<Cat>, val all: List<Cat>, val hint: String,
)

@Immutable
internal data class Tile(val cat: Cat, val dur: String, val run: Boolean)

@Immutable
internal data class LogRow(
    val id: String?, val live: Boolean, val cat: Cat, val title: String, val sub: String, val when_: String, val dur: String, val kas: String,
    val shared: Boolean, val head: Boolean, val part: Boolean, val canEdit: Boolean, val canAgain: Boolean,
)

@Immutable
internal data class Partner(val cat: Cat, val title: String, val when_: String, val who: String, val mine: Boolean, val start: Long, val end: Long, val addCat: String?)

@Immutable
internal data class Day(
    val key: String, val title: String, val today: Boolean, val min: String, val max: String, val segs: List<Seg>, val now: Float?,
    val logs: List<LogRow>, val empty: String, val totals: List<Share>, val partner: List<Partner>,
)

@Immutable
internal data class NowModel(val date: String, val live: Live?, val idle: String, val idleTitle: String, val tiles: List<Tile>, val day: Day, val t: Words)

private fun kas(o: JSONObject): Kas? = cat(o.obj("cat") ?: o)?.let { Kas(it, o.time("start"), o.text("dur")) }

private fun live(o: JSONObject): Live? {
    val c = cat(o.obj("cat")) ?: return null
    return Live(c, o.text("label"), o.time("start"), o.time("logStart", "start"), o.textOrNull("sub"), o.text("subDur"), o.texts("subs"), o.list("kas", read = ::kas), o.list("kasQuick", read = ::cat), o.list("kasAll", read = ::cat), o.text("kasHint"))
}

private fun tile(o: JSONObject): Tile? = cat(o.obj("cat") ?: o)?.let { Tile(it, o.text("dur"), o.yes("run") || o.opt("on") == true) }

private fun logRow(o: JSONObject): LogRow? {
    val c = cat(o.obj("cat")) ?: return null
    val trip = o.text("trip"); val live = o.yes("live"); val sub = o.text("sub"); val id = o.textOrNull("id")
    val part = trip == "part"; val head = trip == "head"
    val title = o.text("title").ifEmpty { if (part && sub.isNotEmpty()) sub else c.name }
    return LogRow(
        id, live, c, title, if (part || head || sub == title) "" else sub, o.text("when"), o.text("dur"),
        (o.opt("kas") as? JSONArray)?.each { v -> (v as? JSONObject)?.let { cat(it.obj("cat") ?: it)?.name } ?: v?.toString() }?.joinToString(", ") ?: o.text("kas"),
        o.yes("shared"), head, part, id != null && !head, o.yes("again"),
    )
}

private fun partner(o: JSONObject): Partner? {
    val c = cat(o.obj("cat")) ?: return null
    return Partner(c, o.text("title").ifEmpty { listOf(c.name, o.text("sub")).filter(String::isNotEmpty).joinToString(" · ") }, o.text("when"), o.text("who"), o.yes("mine"), o.time("start"), o.time("end"), o.textOrNull("addCat"))
}

private fun day(o: JSONObject) = Day(
    o.text("key"), o.text("title"), o.yes("today"), o.text("min"), o.text("max"), o.segs(), if (o.isNull("now") || !o.has("now")) null else o.part("now"),
    o.list("logs", read = ::logRow), o.text("empty"), o.list("totals", read = ::share), o.list("partner", read = ::partner),
)

internal fun nowModel(o: JSONObject, en: Boolean): NowModel? {
    val d = o.obj("day") ?: return null
    val idle = o.obj("idle")
    return NowModel(o.text("date"), o.obj("live")?.let(::live), idle?.text("label").orEmpty(), idle?.text("title").orEmpty(), o.list("tiles", read = ::tile), day(d), Words.of(o.obj("t"), en))
}

/** Shows a start at once: the tile runs from now, until the page's own answer comes. One that already runs stays as it is. */
internal fun NowModel.tapped(id: String, at: Long, label: String): NowModel {
    val tile = tiles.firstOrNull { it.cat.id == id } ?: return this
    if (live?.cat?.id == id) return this
    return copy(
        live = Live(tile.cat, label, at, at, null, "", emptyList(), emptyList(), emptyList(), emptyList(), ""),
        tiles = tiles.map { it.copy(run = it.cat.id == id) },
    )
}
internal fun NowModel.stopped(): NowModel = copy(live = null, tiles = tiles.map { if (it.run) it.copy(run = false) else it })

// MARK: Gaps

@Immutable
internal data class GapDay(val key: String, val title: String, val n: Int, val done: Boolean)

@Immutable
internal data class Side(val cat: Cat, val text: String)

@Immutable
internal data class Gap(val start: Long, val end: Long, val when_: String, val dur: String, val ask: String)

@Immutable
internal data class GapsDone(val title: String, val text: String, val next: Choice?)

@Immutable
internal data class GapsModel(
    val line: String, val key: String, val title: String, val today: Boolean, val min: String, val max: String, val days: List<GapDay>,
    val step: Int, val total: Int, val count: String, val left: String, val gap: Gap?, val before: Side?, val after: Side?,
    val usual: List<Cat>, val rest: List<Cat>, val done: GapsDone?, val t: Words,
)

private fun side(o: JSONObject?): Side? = cat(o?.obj("cat"))?.let { Side(it, o!!.text("text")) }

internal fun gapsModel(o: JSONObject, en: Boolean): GapsModel? {
    val d = o.obj("day") ?: return null
    val gap = o.obj("gap")?.let { Gap(it.time("start"), it.time("end"), it.text("when"), it.text("dur"), it.text("ask")) }?.takeIf { it.end > it.start }
    val done = o.obj("done")?.let { x ->
        GapsDone(x.text("title"), x.text("text"), x.obj("next")?.let { Choice(it.text("key"), it.text("title")) }?.takeIf { it.id.isNotEmpty() })
    }
    if (gap == null && done == null) return null
    val step = o.optInt("step", 1); val total = o.optInt("total", 1)
    return GapsModel(
        o.text("line"), d.text("key"), d.text("title"), d.yes("today"), d.text("min"), d.text("max"),
        o.list("days") { GapDay(it.text("key"), it.text("title"), it.optInt("n"), it.yes("done")) },
        step, total, o.text("count"), o.text("left"), gap, side(o.obj("before")), side(o.obj("after")),
        o.list("usual", read = ::cat), o.list("rest", read = ::cat), done, Words.of(o.obj("t"), en),
    )
}

// MARK: Stats

@Immutable
internal data class GoalLine(val title: String, val value: String, val c: Color, val mark: Color, val parts: List<Float>, val over: Boolean)

@Immutable
internal data class WeekDay(val key: String, val title: String, val n: String, val label: String, val off: Boolean, val today: Boolean, val hours: String, val segs: List<Seg>, val logs: List<LogRow>, val empty: String)

@Immutable
internal data class WeekModel(
    val mode: String, val off: Int, val title: String, val canPrev: Boolean, val canNext: Boolean, val insight: String, val goals: List<GoalLine>, val days: List<WeekDay>,
    val lead: Int, val dows: List<String>, val month: List<WeekDay>?, val shares: List<Share>, val subs: List<Block>, val kasabay: List<Block>,
    val who: List<Pair<Choice, Boolean>>, val whoOn: String?, val note: String, val t: Words,
)

private fun weekDay(o: JSONObject) = WeekDay(
    o.text("key"), o.text("title"), o.text("n").ifEmpty { o.text("key").takeLast(2).trimStart('0') }, o.text("label"), o.yes("future", "off"), o.yes("today"), o.text("hours"), o.segs(),
    o.list("logs", read = ::logRow), o.text("empty"),
)

internal fun weekModel(o: JSONObject, en: Boolean): WeekModel? {
    val month = o.obj("month"); val insight = o.obj("insight")
    if (!o.has("days") && month == null && !o.has("shares")) return null
    return WeekModel(
        o.text("mode").ifEmpty { "week" }, o.optInt("off"), o.text("title"), o.yes("canPrev"), o.yes("canNext"), insight?.text("text").orEmpty(),
        insight?.list("goals") { g ->
            val c = color(g.text("c")) ?: GRAY
            GoalLine(g.text("title"), g.text("value"), c, color(g.text("mark")) ?: c, g.optJSONArray("parts").each { (it as? Number)?.toFloat()?.coerceIn(0f, 1f) }, g.yes("over"))
        }.orEmpty(),
        o.list("days", read = ::weekDay), month?.optInt("lead") ?: 0, month?.texts("dows").orEmpty(), month?.list("days", read = ::weekDay), o.list("shares", read = ::share), o.blocks("subs"), o.blocks("kasabay"),
        o.list("who") { Choice(it.text("id"), it.text("name")) to it.yes("on") }, o.textOrNull("whoOn"), o.text("note"), Words.of(o.obj("t"), en),
    )
}

// MARK: Settings

/** A row of Settings. The page decides which show, in what order. */
@Immutable
internal data class SetRow(val id: String, val text: String, val value: String, val danger: Boolean)

@Immutable
internal data class SetGroup(val title: String, val rows: List<SetRow>)

@Immutable
internal data class ListRow(val id: String, val cat: Cat, val title: String, val sub: String, val value: String)

@Immutable
internal data class SettingsModel(
    val who: String, val sync: String, val ring: List<Seg>, val groups: List<SetGroup>, val goals: List<ListRow>, val scheds: List<ListRow>,
    val theme: String, val themes: List<Choice>, val lang: String, val langs: List<Choice>, val signedIn: Boolean, val foot: String, val t: Words,
)

private fun listRow(o: JSONObject): ListRow? = cat(o.obj("cat"))?.let { ListRow(o.text("id"), it, o.text("title").ifEmpty { it.name }, o.text("sub"), o.text("value")) }

internal fun settingsModel(o: JSONObject, en: Boolean): SettingsModel? {
    val groups = o.list("groups") { g ->
        SetGroup(g.text("title"), g.list("rows") { x -> SetRow(x.text("id"), x.text("t"), x.text("value"), x.yes("danger")).takeIf { it.id.isNotEmpty() && it.text.isNotEmpty() } })
    }.filter { it.rows.isNotEmpty() }
    if (groups.isEmpty()) return null
    return SettingsModel(
        o.text("who"), o.text("sync"), o.segs("ring"), groups, o.list("goals", read = ::listRow), o.list("schedules", read = ::listRow),
        o.text("theme").ifEmpty { "auto" }, o.choices("themes"), o.text("lang").ifEmpty { if (en) "en" else "fil" }, o.choices("langs"),
        o.yes("signedIn"), o.text("foot", "version"), Words.of(o.obj("t"), en),
    )
}

// MARK: sheets

@Immutable
internal data class KasRow(val id: String, val cat: Cat, val start: Long, val end: Long, val running: Boolean, val when_: String, val dur: String)

/** Each tile's labels, by its id. */
private fun JSONObject.subsOf(): Map<String, List<String>> = obj("subs")?.let { s -> s.keys().asSequence().toList().associateWith { s.texts(it) } }.orEmpty()

@Immutable
internal data class LogModel(
    val key: String, val line: String, val cat: Cat, val sub: String?, val subs: Map<String, List<String>>, val start: Long, val end: Long, val live: Boolean, val canDelete: Boolean,
    val kas: List<KasRow>, val kasCats: List<Cat>, val cats: List<Cat>, val shares: List<Pair<Choice, Boolean>>, val t: Words,
)

internal fun logModel(o: JSONObject, en: Boolean): LogModel? {
    val c = cat(o.obj("cat")) ?: return null
    return LogModel(
        o.text("key"), o.text("line"), c, o.textOrNull("sub"), o.subsOf(), o.time("start"), o.time("end"), o.yes("live"), o.yes("canDelete"),
        o.list("kas") { k -> cat(k.obj("cat"))?.let { KasRow(k.text("id"), it, k.time("start"), k.time("end"), k.yes("running"), k.text("when"), k.text("dur")) } },
        o.list("kasCats", read = ::cat), o.list("cats", read = ::cat), o.list("shares") { Choice(it.text("id"), it.text("name")) to it.yes("on") }, Words.of(o.obj("t"), en),
    )
}

@Immutable
internal data class AddModel(val key: String, val title: String, val start: Long, val end: Long, val cat: String?, val subs: Map<String, List<String>>, val cats: List<Cat>, val t: Words)

internal fun addModel(o: JSONObject, en: Boolean): AddModel? {
    val cats = o.list("cats", read = ::cat)
    if (cats.isEmpty()) return null
    return AddModel(
        o.text("key"), o.text("title"), o.time("start"), o.time("end"), o.obj("cat")?.text("id") ?: o.textOrNull("cat"),
        o.subsOf(), cats, Words.of(o.obj("t"), en),
    )
}

/** A tile while it's being edited. [was]: it was already taken off before this. [fresh]: added just now. */
@Immutable
internal data class TileDraft(val id: String, val name: String, val c: String, val hidden: Boolean, val subs: List<String>, val was: Boolean = hidden, val fresh: Boolean = false)

@Immutable
internal data class TilesModel(val list: List<TileDraft>, val colors: List<String>, val fresh: String, val max: Int, val t: Words)

internal fun tilesModel(o: JSONObject, en: Boolean): TilesModel? =
    if (!o.has("list")) null
    else TilesModel(o.list("list") { x -> x.textOrNull("id")?.let { TileDraft(it, x.text("name"), x.text("c", "color"), x.yes("hidden"), x.texts("subs")) } }, o.texts("colors"), o.text("fresh").ifEmpty { "#4FB394" }, o.optInt("max", 24), Words.of(o.obj("t"), en))

/** The tiles as the page saves them. One added just now has no id yet, and an unfinished one goes away. */
internal fun tilesJson(list: List<TileDraft>): JSONArray = JSONArray().also { a ->
    list.filterNot { it.fresh && (it.hidden || it.name.isBlank()) }.forEach { x ->
        a.put(JSONObject().apply { if (!x.fresh) put("id", x.id); put("name", x.name.trim()); put("c", x.c); if (x.hidden) put("hidden", true); put("subs", JSONArray(x.subs)) })
    }
}

@Immutable
internal data class GoalModel(val id: String?, val cat: String?, val kind: String, val per: String, val times: Int, val hours: String, val isNew: Boolean, val cats: List<Cat>, val kinds: List<Choice>, val pers: List<Choice>, val timesOpts: List<Choice>, val t: Words)

internal fun goalModel(o: JSONObject, en: Boolean): GoalModel? {
    val cats = o.list("cats", read = ::cat)
    if (cats.isEmpty()) return null
    val hours = o.opt("hours")
    return GoalModel(
        o.textOrNull("id"), o.obj("cat")?.text("id") ?: o.textOrNull("cat"), o.text("kind").ifEmpty { "goal" }, o.text("per").ifEmpty { "day" }, o.optInt("times", 7).takeIf { it in 1..7 } ?: 7,
        (hours as? Number)?.toDouble()?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: o.text("hours"), if (o.has("isNew")) o.yes("isNew") else o.isNull("id"), cats,
        o.choices("kinds").ifEmpty { listOf(Choice("goal", "Goal"), Choice("limit", "Limit")) },
        o.choices("pers").ifEmpty { listOf(Choice("day", "Per day"), Choice("week", "Per week")) },
        o.choices("timesOpts").ifEmpty { listOf(Choice("7", if (en) "Every day" else "Araw-araw")) + (6 downTo 1).map { Choice("$it", "${it}x") } }, Words.of(o.obj("t"), en),
    )
}

@Immutable
internal data class SchedModel(val id: String?, val cat: String?, val days: Set<Int>, val start: String, val end: String, val until: String, val isNew: Boolean, val cats: List<Cat>, val dows: List<Choice>, val t: Words)

internal fun schedModel(o: JSONObject, en: Boolean): SchedModel? {
    val cats = o.list("cats", read = ::cat)
    if (cats.isEmpty()) return null
    val dow = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    return SchedModel(
        o.textOrNull("id"), o.obj("cat")?.text("id") ?: o.textOrNull("cat"), o.optJSONArray("days").each { (it as? Number)?.toInt() }.toSet(),
        o.text("start").ifEmpty { "09:00" }, o.text("end").ifEmpty { "18:00" }, o.text("until"), if (o.has("isNew")) o.yes("isNew") else o.isNull("id"), cats,
        o.choices("dows").ifEmpty { listOf(1, 2, 3, 4, 5, 6, 0).map { Choice("$it", dow[it]) } }, Words.of(o.obj("t"), en),
    )
}

// MARK: toasts and answers

/** [time]: asks for a time of day first, starting from [at]. */
@Immutable
internal data class ToastButton(val i: Int, val text: String, val time: Boolean, val at: Long)

/** [picks]: "Since when?", which the page keeps open while the app shows its own time wheels. Not drawn. */
@Immutable
internal data class Toast(val id: String, val text: String, val buttons: List<ToastButton>, val picks: Boolean)

internal fun toastModel(o: JSONObject): Toast? {
    val text = o.text("text")
    if (text.isEmpty()) return null
    var n = -1
    val buttons = o.list("actions") { a -> n++; ToastButton(if (a.has("i")) a.optInt("i") else n, a.text("t", "text"), a.text("kind") == "time", a.time("value", "at")).takeIf { it.text.isNotEmpty() } }
    return Toast(o.text("id"), text, buttons, o.isNull("ms") && buttons.any { it.time })
}

/** What the page says to an action. [closed]: the log it was about merged with its neighbor or is gone. */
@Immutable
internal data class Answer(val ok: Boolean, val error: String = "", val confirm: String = "", val closed: Boolean = false, val raw: JSONObject? = null)

internal fun answer(text: String?): Answer {
    val o = parse(text) ?: return Answer(false)
    return Answer(o.yes("ok"), o.text("error"), o.text("confirm"), o.yes("closed"), o)
}

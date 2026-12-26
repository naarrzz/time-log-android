package com.narzalcaide.timelog.screens

import androidx.compose.ui.graphics.Color
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The models as the page (web 0.16.0) really gives them, from made-up logs: src/test/resources/models. */
class ModelsTest {
    private fun file(name: String) = javaClass.classLoader!!.getResource("models/$name.json")!!.readText()
    private fun json(name: String) = JSONObject(file(name))
    private fun Words.keys() = Words::class.java.getDeclaredField("map").apply { isAccessible = true }.get(this) as Map<*, *>

    @Test fun app() {
        val m = appModel(json("app"))
        assertEquals(1, m.api); assertFalse(m.en); assertEquals("auto", m.theme); assertEquals(42, m.badge)
        assertEquals("", m.sync)   // "sync": null when all is well
        assertEquals(listOf("Ngayon", "Gaps", "Stats", "Settings"), m.tabs.map { it.text })
        assertTrue(appModel(json("app-en")).en)
    }

    @Test fun now() {
        val m = nowModel(json("now"), false)!!
        assertEquals("Sun, Dec 27", m.date)
        val live = m.live!!
        assertEquals("Side projects", live.cat.name); assertEquals("Coding", live.sub); assertEquals("", live.subDur)
        assertEquals(listOf("Coding", "Planning"), live.subs); assertEquals(listOf("Scroll"), live.kas.map { it.cat.name }); assertEquals(9, live.all.size)
        assertEquals(1798372252204, live.start); assertEquals(live.start, live.logStart)
        assertEquals(10, m.tiles.size); assertEquals("side", m.tiles.single { it.run }.cat.id)
        val d = m.day
        assertTrue(d.today); assertEquals("2026-12-27", d.key); assertEquals("2026-12-08", d.min); assertEquals(.8617f, d.now!!, .001f)
        assertTrue(d.logs[0].live); assertEquals("live", d.logs[0].id); assertFalse(d.logs[0].canAgain); assertEquals("Coding", d.logs[0].sub)
        assertTrue(d.logs.drop(1).all { it.canAgain && it.canEdit })
        assertEquals("So, anong ganap?", m.t["ask", "x"])
        assertEquals("So, whatcha doin'?", nowModel(json("now-en"), true)!!.t["ask", "x"])
    }

    @Test fun nothingRunning() {
        val m = nowModel(json("now-idle"), false)!!
        assertNull(m.live); assertEquals("Wala kang ganap?", m.idle); assertEquals("Tap ka lang sa baba", m.idleTitle)
        assertTrue(m.tiles.none { it.run })
    }

    @Test fun anotherDay() {
        val d = nowModel(json("now-yesterday"), false)!!.day
        assertFalse(d.today); assertNull(d.now); assertEquals("Kahapon", d.title); assertEquals(7, d.totals.size); assertEquals("6h 30m", d.totals[0].dur)
        val kas = d.logs.first { it.kas.isNotEmpty() }
        assertTrue(kas.kas.startsWith("Kasabay: "))
    }

    @Test fun aTrip() {
        val o = JSONObject("""{"day":{"key":"2026-12-27","logs":[
            {"id":null,"live":false,"cat":{"id":"b","name":"Biyahe","c":"#7C8A93"},"title":"Biyahe","sub":null,"when":"5:00 PM – 6:00 PM","dur":"1h","trip":"head"},
            {"id":"a","live":false,"cat":{"id":"b","name":"Biyahe","c":"#7C8A93"},"title":"Jeep","sub":null,"when":"5:00 PM – 5:30 PM","dur":"30m","trip":"part","again":true}]}}""")
        val (head, part) = nowModel(o, false)!!.day.logs
        assertTrue(head.head); assertNull(head.id); assertFalse(head.canEdit)
        assertTrue(part.part); assertEquals("Jeep", part.title); assertTrue(part.canEdit)
    }

    @Test fun aTapShowsBeforeThePageAnswers() {
        val m = nowModel(json("now"), false)!!
        val gym = m.tapped("gym", 5_000, "Busy since 1:00 PM")
        assertEquals("gym", gym.live!!.cat.id); assertEquals(5_000, gym.live!!.start); assertEquals(listOf("gym"), gym.tiles.filter { it.run }.map { it.cat.id })
        assertEquals(m, m.tapped("side", 5_000, ""))   // already running: "Simulan ulit" changes nothing
        assertNull(m.stopped().live); assertTrue(m.stopped().tiles.none { it.run })
        assertEquals(m, m.tapped("nope", 1, ""))
    }

    @Test fun gaps() {
        val m = gapsModel(json("gaps"), false)!!
        assertEquals("42 gaps sa last 7 days", m.line); assertEquals("1 of 6", m.count); assertEquals(1, m.step); assertEquals(6, m.total)
        assertEquals(7, m.days.size); assertEquals(42, m.days.sumOf { it.n })
        assertEquals("6:30 AM – 7:00 AM", m.gap!!.when_); assertEquals("Tulog/Pahinga", m.before!!.cat.name); assertEquals("mula 7:00 AM", m.after!!.text)
        assertEquals(3, m.usual.size); assertEquals(7, m.rest.size); assertNull(m.done)
        val done = gapsModel(JSONObject("""{"line":"x","day":{"key":"2026-12-27","title":"Today"},"gap":null,"done":{"title":"Walang gaps","text":"Kumpleto","next":{"key":"2026-12-26","title":"Next: Kahapon"}}}"""), false)!!
        assertNull(done.gap); assertEquals("2026-12-26", done.done!!.next!!.id)
    }

    @Test fun week() {
        val m = weekModel(json("week-now"), false)!!
        assertEquals("week", m.mode); assertTrue(m.canPrev); assertFalse(m.canNext); assertNull(m.whoOn); assertNull(m.month)
        assertEquals("Gym: kulang pa ng 4x this week.", m.insight)
        assertEquals(5, m.goals[0].parts.size); assertEquals("1 / 5x · today 1.5h / 1.5h", m.goals[0].value); assertEquals(Color(0xFFC9A227), m.goals[0].c)
        assertEquals(7, m.days.size); assertTrue(m.days[0].today); assertTrue(m.days[1].off)
        assertTrue(m.days[0].segs.any { it.cat == null && it.title == "Walang log" && it.dur.isNotEmpty() && it.when_.isNotEmpty() })
        assertEquals("35%", m.shares[0].pct); assertEquals(1f, m.shares[0].part)
        assertEquals("Specifically", m.subs[0].title); assertEquals("", m.kasabay[0].title); assertEquals("Favorite combo mo", m.kasabay[1].title)
        assertEquals("Hati ang atensyon", m.kasabay[0].rows[0].title)
        assertEquals("", m.who[0].first.id); assertTrue(m.who[0].second)
    }

    @Test fun month() {
        val m = weekModel(json("month"), false)!!
        assertEquals("month", m.mode); assertEquals(2, m.lead); assertEquals(7, m.dows.size); assertEquals(31, m.month!!.size); assertTrue(m.month!![0].off); assertEquals("1", m.month!![0].n)
    }

    @Test fun someoneElse() {
        val m = weekModel(json("week-someone-else"), false)!!
        assertEquals("theirs", m.whoOn); assertEquals("", m.insight); assertTrue(m.note.isNotEmpty()); assertEquals("Walang naka-log dito.", m.days[0].empty)
    }

    @Test fun settings() {
        val m = settingsModel(json("settings"), false)!!
        assertEquals(4, m.groups.size); assertEquals(listOf("goals", "sched", "share"), m.groups[0].rows.map { it.id })
        val rows = m.groups.flatMap { it.rows }
        assertTrue(rows.filter { it.danger }.map { it.id }.containsAll(listOf("reset", "signout", "delete")))
        assertTrue(rows.filter { !it.danger }.all { Ic.setting(it.id) != Ic.Dots })   // every row has its icon
        assertEquals("1.5h / day · 5x a week", m.goals[0].value); assertEquals("Mon–Fri, 9:00 AM – 6:00 PM", m.scheds[0].sub)
        assertEquals(listOf("auto", "light", "dim", "dark"), m.themes.map { it.id }); assertEquals("fil", m.lang)
    }

    @Test fun sheets() {
        val log = logModel(json("log"), false)!!
        assertFalse(log.live); assertTrue(log.canDelete); assertEquals(10, log.cats.size); assertTrue(log.subs.getValue("biyahe").size > 5); assertEquals("theirs", log.shares[0].first.id)
        val live = logModel(json("log-live"), false)!!
        assertTrue(live.live); assertTrue(live.kas[0].running); assertEquals(9, live.kasCats.size)
        assertNull(logModel(JSONObject("""{"gone":true}"""), false))
        val add = addModel(json("add"), false)!!
        assertEquals("Add log", add.title); assertNull(add.cat); assertTrue(add.end > add.start)
        val tiles = tilesModel(json("tiles"), false)!!
        assertEquals(10, tiles.list.size); assertEquals("#4FB394", tiles.fresh); assertEquals(24, tiles.max)
        val goal = goalModel(json("goal"), false)!!
        assertEquals("1.5", goal.hours); assertEquals(5, goal.times); assertEquals("7", goal.timesOpts[0].id); assertFalse(goal.isNew); assertEquals(listOf("goal", "limit"), goal.kinds.map { it.id })
        val fresh = goalModel(json("goal-new"), false)!!
        assertTrue(fresh.isNew); assertNull(fresh.id); assertNull(fresh.cat); assertEquals("", fresh.hours)
        val sched = schedModel(json("sched"), false)!!
        assertEquals(setOf(1, 2, 3, 4, 5), sched.days); assertEquals("", sched.until); assertEquals("1", sched.dows[0].id)
    }

    @Test fun tilesGoBackAsThePageWantsThem() {
        val list = listOf(TileDraft("gym", " Gym ", "#C9A227", false, listOf("Push")), TileDraft("old", "Old", "#112233", true, emptyList()),
            TileDraft("new-2", "Basa", "#445566", false, emptyList(), fresh = true), TileDraft("new-3", "  ", "#445566", false, emptyList(), fresh = true))
        val a = tilesJson(list)
        assertEquals(3, a.length())   // the unfinished one goes away
        assertEquals("Gym", a.getJSONObject(0).getString("name")); assertTrue(a.getJSONObject(1).getBoolean("hidden"))
        assertFalse(a.getJSONObject(2).has("id"))   // no id: a new tile
    }

    @Test fun toasts() {
        val all = org.json.JSONArray(file("messages"))
        val first = toastModel(all.getJSONObject(0).getJSONObject("toast"))!!
        assertEquals("5", first.id); assertEquals(1, first.buttons.size); assertFalse(first.picks)
        assertTrue(toastModel(JSONObject("""{"id":9,"text":"Since when?","actions":[{"i":1,"t":"Goods","kind":"time","value":123}],"ms":null}"""))!!.picks)
        val more = toastModel(JSONObject("""{"id":8,"text":"Kanina pa ba 'yan?","actions":[{"i":0,"t":"15 mins na","kind":"tap"},{"i":3,"t":"Pili akong time","kind":"time","value":123}],"ms":8000}"""))!!
        assertFalse(more.picks); assertTrue(more.buttons[1].time); assertEquals(3, more.buttons[1].i); assertEquals(123, more.buttons[1].at)
    }

    @Test fun answers() {
        assertTrue(answer("""{"ok":true}""").ok)
        assertEquals("Sure ka?", answer("""{"ok":false,"confirm":"Sure ka?"}""").confirm)
        assertFalse(answer(null).ok); assertFalse(answer("null").ok); assertFalse(answer("oops").ok)
        assertTrue(answer("""{"ok":true,"closed":true}""").closed)
    }

    /** A page newer or older than the app: fields missing, of another kind, or unknown never throw. */
    @Test fun oddFieldsAreHarmless() {
        val views = mapOf<String, (JSONObject) -> Any?>("app" to { o -> appModel(o) }, "now" to { nowModel(it, false) }, "gaps" to { gapsModel(it, false) }, "week-now" to { weekModel(it, false) }, "month" to { weekModel(it, false) },
            "settings" to { settingsModel(it, false) }, "log" to { logModel(it, false) }, "add" to { addModel(it, false) }, "tiles" to { tilesModel(it, false) }, "goal" to { goalModel(it, false) }, "sched" to { schedModel(it, false) })
        views.forEach { (name, read) ->
            json(name).keys().asSequence().toList().forEach { k ->
                listOf(JSONObject.NULL, "text", 7, true, JSONObject(), org.json.JSONArray("[1,\"a\",null,{}]")).forEach { odd -> read(json(name).put(k, odd)) }
                read(json(name).apply { remove(k) })
            }
            read(JSONObject()); assertNotNull(read(json(name).put("somethingNew", JSONObject())))
        }
    }

    @Test fun colors() {
        assertEquals(Color(0xFFC9A227), color("#C9A227")); assertEquals(Color(0xFFFFFFFF), color("#fff")); assertEquals(Color(0xFF2D7D90), color("rgb(45, 125, 144)"))
        assertNull(color("red")); assertNull(color("#12")); assertNull(color(null)); assertNull(color(""))
    }

    @Test fun times() {
        assertEquals("12:00 AM", Page.clockOf(0)); assertEquals("12:05 PM", Page.clockOf(725)); assertEquals("11:59 PM", Page.clockOf(1439))
        assertEquals("1:05:09", Page.timer(3_909_000)); assertEquals("0:00:00", Page.timer(-5))
        assertEquals("2026-12-31", Page.shift("2027-01-01", -1)); assertEquals("2026-03-01", Page.shift("2026-02-28", 1))
        val nine = Page.atMinute("2026-12-27", 540)
        assertEquals(540, Page.minuteOf(nine)); assertEquals("2026-12-27", Page.dayKey(nine))
        assertEquals("2026-12-28", Page.dayKey(Page.atMinute("2026-12-27", 0, end = true)))   // an end at 12:00 AM is that night's
        assertEquals(nine, Page.lastAt(540, nine + 1)); assertEquals(Page.atMinute("2026-12-26", 540), Page.lastAt(540, nine - 1))
    }

    @Test fun noWordIsLeftAlone() {
        assertEquals("Kumpleto today. Ang sipag,\u00a0infairness.", "Kumpleto today. Ang sipag, infairness.".tied())
        assertEquals("2h\u00a021m", "2h 21m".tied().replace(" ", "\u00a0")); assertEquals("Wala pa.", "Wala pa.".tied())
    }
}

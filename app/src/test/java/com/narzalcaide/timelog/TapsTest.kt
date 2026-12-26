package com.narzalcaide.timelog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.Calendar

class TapsTest {
    private val noon = Calendar.getInstance().apply { set(2026, 11, 26, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private val min = 60_000L
    private fun run(id: String, start: Long) = Running(id, id, "#112233", start, start, null)
    private fun snap(running: Running?) = Snapshot(
        running, listOf("work", "gym", "kain", "bahay", "org").map { Tile(it, it, "#112233") }, listOf("gym", "kain"),
        listOf(Total("work", "work", "#112233", 30 * min)), 2, dayKey(noon),
    )

    @Test fun startSwitchesAndKeepsTheTimeOfTheOldTile() {
        val s = snap(run("work", noon - 60 * min)).with(Tap(Tap.START, "gym", noon))
        assertEquals("gym", s.running?.id)
        assertEquals(noon, s.running?.start)
        assertEquals(90 * min, s.today.single { it.id == "work" }.ms)
        assertEquals(listOf("work", "kain", "bahay", "org"), s.shortcuts().map { it.id })
        assertEquals(2, s.gaps)
    }

    @Test fun stopLeavesNothingRunning() {
        val s = snap(run("work", noon - 60 * min)).with(Tap(Tap.STOP, null, noon))
        assertNull(s.running)
        assertEquals(90 * min, s.todayTotalMs(noon))
    }

    @Test fun oldNewsAndUnknownTilesChangeNothing() {
        val s = snap(run("work", noon))
        assertSame(s, s.with(Tap(Tap.START, "gym", noon - min)))   // before the running log began
        assertSame(s, s.with(Tap(Tap.START, "gone", noon + min)))
        assertSame(s, s.with(Tap(Tap.START, "work", noon + min)))  // already running
        val none = snap(null)
        assertSame(none, none.with(Tap(Tap.STOP, null, noon)))
    }

    @Test fun aTapAfterMidnightStartsANewDay() {
        val next = noon + 13 * 60 * min   // 1 AM
        val s = snap(run("work", noon)).with(Tap(Tap.START, "gym", next))
        assertEquals(dayKey(next), s.day)
        assertEquals(listOf(60 * min), s.today.map { it.ms })   // only the hour after midnight
        assertEquals(0, s.gaps)
    }

    @Test fun tapsInOrderEndOnTheLastOne() {
        val taps = listOf(Tap(Tap.START, "gym", noon), Tap(Tap.STOP, null, noon + 5 * min), Tap(Tap.START, "kain", noon + 9 * min))
        val s = taps.fold(snap(run("work", noon - min))) { a, t -> a.with(t) }
        assertEquals("kain", s.running?.id)
        assertEquals(5 * min, s.today.single { it.id == "gym" }.ms)
    }

    @Test fun savedAndReadBackTheSame() {
        val s = snap(Running("work", "Work \"standby\"", "#112233", noon, noon + min, "Tickets"))
        assertEquals(s, Snapshot.parse(s.toJson()))
        assertEquals(snap(null), Snapshot.parse(snap(null).toJson()))
        val taps = listOf(Tap(Tap.START, "gym", noon), Tap(Tap.STOP, null, noon + 1, sent = true))
        assertEquals(taps, Tap.list(Tap.json(taps)))
        assertEquals(emptyList<Tap>(), Tap.list("not json"))
    }

    @Test fun onlyTheNewestSentTapStays() {
        val taps = listOf(Tap(Tap.START, "a", 1), Tap(Tap.START, "b", 2), Tap(Tap.START, "c", 3))
        assertEquals(listOf(2L to true, 3L to false), Tap.markSent(taps, setOf(1, 2)).map { it.at to it.sent })
        assertEquals(listOf(3L to true), Tap.markSent(taps, setOf(1, 2, 3)).map { it.at to it.sent })
    }
}

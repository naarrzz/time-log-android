package com.narzalcaide.timelog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar

class LookTest {
    private val noon = Calendar.getInstance().apply { set(2026, 11, 26, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private val min = 60_000L

    @Test fun onlyTheAppsOwnRowsHaveAMenu() {
        assertEquals(12, PageLook.menuId("${BuildConfig.SITE}/#m-12"))
        assertNull(PageLook.menuId("${BuildConfig.SITE}/privacy.html"))
        assertNull(PageLook.menuId("https://example.com/#m-12"))
        assertNull(PageLook.menuId("${BuildConfig.SITE}/#m-1);alert(1"))
        assertNull(PageLook.menuId(null))
    }

    @Test fun tabBarSitsAboveThreeButtons() {
        assertEquals(21f, PageLook.tabBarBottom(0f))
        assertEquals(21f, PageLook.tabBarBottom(24f))
        assertEquals(56f, PageLook.tabBarBottom(48f))
    }

    @Test fun widgetPicksTheLookThatFits() {
        assertEquals(R.layout.widget_medium, TimerWidget.layout(0, 0))
        assertEquals(R.layout.widget_medium, TimerWidget.layout(340, 180))
        assertEquals(R.layout.widget_small, TimerWidget.layout(180, 225))
        assertEquals(R.layout.widget_timer_tall, TimerWidget.layout(170, 340))
        assertEquals(R.layout.widget_timer, TimerWidget.layout(340, 80))
    }

    @Test fun totalsCountWhatsRunningBiggestFirst() {
        val s = Snapshot(
            Running("gym", "Gym", "#C9A227", noon - 90 * min, noon - 90 * min, null), emptyList(), emptyList(),
            listOf(Total("work", "Work", "#2F6FBF", 80 * min), Total("kain", "Kain", "#8DB255", 85 * min)), 0, dayKey(noon),
        )
        assertEquals(listOf("gym", "kain", "work"), s.totals(noon).map { it.id })
        assertEquals(255 * min, s.todayTotalMs(noon))
        assertEquals("1h", formatDuration(60 * min))
        assertEquals("1h 30m", formatDuration(90 * min))
    }

    @Test fun googlesAnswerCantBreakOutOfTheScript() {
        assertEquals("if (window.timeLogGoogle) window.timeLogGoogle(\"\", \"cancelled\");", GoogleSignIn.answer(null, "cancelled"))
        assertTrue(GoogleSignIn.answer("a\");x(\"", "").contains("""a\");x(\"""))
    }

    /** The app cuts these in by name, so a renamed one would quietly do nothing. */
    @Test fun theStylesHaveAPlaceForTheFont() {
        val css = File("src/main/assets/look/look.css").readText()
        assertEquals(2, Regex("__INTER__\\)").findAll(css).count())
        assertTrue(css.contains("--safe-top") && css.contains("--bar-bottom") && css.contains("--buttons"))
    }
}

package com.narzalcaide.timelog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdaterTest {
    private val json = """[{"v":"0.6.0","en":["c"],"fil":["k"]},{"v":"0.5.10","en":["b"]},{"v":"0.5.2","en":["a"],"fil":["l"]},{"v":"0.5.1","en":["old"]}]"""

    @Test fun `versions go number by number`() {
        assertTrue(Updater.isNewer("v0.5.10", "0.5.9"))
        assertTrue(Updater.isNewer("v1.0", "0.9.9"))
        assertFalse(Updater.isNewer("v0.5.1", "0.5.1"))
        assertFalse(Updater.isNewer("v0.5", "0.5.1"))
        assertFalse(Updater.isNewer("nightly", "0.5.1"))
    }

    @Test fun `only what came after the installed one, up to the release`() {
        assertEquals(listOf("0.5.10", "0.5.2"), Updater.since(json, "0.5.1", "0.5.10", true).map { it.version })
        assertEquals(emptyList<Release>(), Updater.since(json, "0.6.0", "0.6.0", true))
    }

    @Test fun `in the app's language, or English when there's no Filipino`() {
        assertEquals(listOf(listOf("k"), listOf("b"), listOf("l")), Updater.since(json, "0.5.1", "0.6.0", false).map { it.notes })
    }

    @Test fun `a missing or broken file is no notes, not a crash`() {
        assertEquals(emptyList<Release>(), Updater.since(null, "0.5.1", "0.5.2", false))
        assertEquals(emptyList<Release>(), Updater.since("<html>", "0.5.1", "0.5.2", false))
    }

    /** changes.json goes with the release, so this version has to be in it. */
    @Test fun `changes json has this version in both languages`() {
        val text = File("../changes.json").readText()
        for (en in listOf(true, false)) {
            val all = Updater.since(text, "0", BuildConfig.VERSION_NAME, en)
            assertEquals(BuildConfig.VERSION_NAME, all.first().version)
            assertTrue(all.all { it.notes.isNotEmpty() })
        }
    }
}

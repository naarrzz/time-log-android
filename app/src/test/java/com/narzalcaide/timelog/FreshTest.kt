package com.narzalcaide.timelog

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class FreshTest {
    private val manila = ZoneId.of("Asia/Manila")
    private val site = Instant.parse("2026-12-27T12:37:19Z").toEpochMilli()

    @Test fun aPageFromBeforeTheSitesLastChangeIsOld() {
        assertTrue(Fresh.older("\"12/26/2026 19:46:02\"", site, manila))
        assertTrue(Fresh.older("\"12/27/2026 20:37:10\"", site, manila))
    }

    @Test fun theSamePageOrANewerOneIsNot() {
        assertFalse(Fresh.older("\"12/27/2026 20:37:19\"", site, manila))
        assertFalse(Fresh.older("\"12/27/2026 20:40:00\"", site, manila))
    }

    @Test fun withoutADateItStays() {
        assertFalse(Fresh.older(null, site, manila))
        assertFalse(Fresh.older("null", site, manila))
        assertFalse(Fresh.older("\"12/26/2026 19:46:02\"", 0L, manila))
    }
}

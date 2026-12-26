package com.narzalcaide.timelog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL

class RelayTest {
    private val site = BuildConfig.SITE

    @Test fun onlyReadsTimeLogsOwnSite() {
        assertTrue(Relay.takes("GET", "$site/"))
        assertTrue(Relay.takes("GET", "$site/sw.js"))
        assertFalse(Relay.takes("POST", "$site/"))
        assertFalse(Relay.takes("GET", "$site.example.com/"))
        assertFalse(Relay.takes("GET", "https://www.gstatic.com/x.js"))
    }

    @Test fun redirectsStayOnTheSite() {
        assertEquals("$site/privacy", Relay.target(URL("$site/privacy.html"), "/privacy"))
        assertNull(Relay.target(URL("$site/"), "https://example.com/"))
        assertNull(Relay.target(URL("$site/"), null))
    }

    @Test fun headersForTheWebView() {
        assertEquals("text/html" to "utf-8", Relay.type("text/html; charset=utf-8"))
        assertEquals("application/octet-stream" to null, Relay.type(null))
        assertEquals(mapOf("ETag" to "1"), Relay.headers(mapOf(null to listOf("HTTP/1.1 200"), "Content-Encoding" to listOf("gzip"), "ETag" to listOf("1"))))
    }
}

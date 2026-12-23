package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteLinkTest {
    @Test
    fun emptyMeansNoSiteAndSchemeIsOptional() {
        assertNull(SiteLink.resolve(""))
        assertNull(SiteLink.resolve("  "))
        assertEquals("https://ritm.example", SiteLink.resolve(" ritm.example "))
        assertEquals("https://ritm.example/a", SiteLink.resolve("https://ritm.example/a"))
        assertEquals("http://ritm.example", SiteLink.resolve("http://ritm.example"))
    }
}

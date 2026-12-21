package com.nixeo.ritm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridEmergencyTest {
    private val now = 1_800_000_000_000L
    private val h = 3600_000L
    private fun post(text: String, hoursAgo: Double) = GridPost(text, now - (hoursAgo * h).toLong(), "")

    @Test
    fun freshEmergencyInPoltavaRaisesFlag() {
        assertTrue(GridStatus.emergencyNow(listOf(post("У Полтавській області застосовуються аварійні відключення", 1.0)), now))
    }

    @Test
    fun laterMessageClearsFlag() {
        val posts = listOf(
            post("У Полтавській області застосовуються аварійні відключення", 3.0),
            post("Аварійні відключення на Полтавщині скасовано", 1.0)
        )
        assertFalse(GridStatus.emergencyNow(posts, now))
    }

    @Test
    fun oldEmergencyIsIgnored() {
        assertFalse(GridStatus.emergencyNow(listOf(post("У Полтавській області аварійні відключення", 13.0)), now))
    }
}

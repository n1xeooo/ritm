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

    /** Графики по стране и аварийные только в Киеве — в одном сообщении (так писал Укренерго 29.12.2026). */
    private val kyivOnly = "Завтра у більшості регіонів України заплановані погодинні відключення електроенергії. " +
        "Діятимуть графіки обмеження потужності. У Києві та області продовжують діяти аварійні відключення."

    @Test
    fun emergencyElsewhereInNationwidePostIsNotOurs() {
        org.junit.Assert.assertEquals(GridLevel.SCHEDULES, GridStatus.levelOf(kyivOnly))
        val morning = post("У Харківській, Сумській та Полтавській областях запроваджено аварійні відключення. " +
            "Графіки погодинних відключень не діють. Аварійні відключення скасують, щойно це дозволить ситуація.", 10.0)
        assertTrue(GridStatus.emergencyNow(listOf(morning), now))
        assertFalse(GridStatus.emergencyNow(listOf(morning, post(kyivOnly, 1.0)), now))
    }

    @Test
    fun emergencyInAnotherSentenceStillBelongsToPoltava() {
        assertTrue(GridStatus.emergencyNow(listOf(post("Складна ситуація на Полтавщині. Застосовано аварійні відключення.", 1.0)), now))
        assertTrue(GridStatus.emergencyNow(listOf(post("У більшості областей діють аварійні відключення.", 1.0)), now))
        // Аварийные только у других — прежний вывод о Полтаве не меняется.
        val posts = listOf(post("На Полтавщині аварійні відключення.", 3.0), post("У Києві діють аварійні відключення.", 1.0))
        assertTrue(GridStatus.emergencyNow(posts, now))
    }

    @Test
    fun cardShowsEmergencyOnlyWhileItLasts() {
        val morning = post("У Полтавській області аварійні відключення.", 10.0)
        org.junit.Assert.assertEquals(GridLevel.EMERGENCY, GridStatus.level(listOf(morning), now))
        org.junit.Assert.assertEquals(GridLevel.SCHEDULES, GridStatus.level(listOf(morning, post(kyivOnly, 1.0)), now))
        // Давнее аварийное без продолжения: уже не утверждаем, что оно действует.
        org.junit.Assert.assertEquals(GridLevel.UNKNOWN, GridStatus.level(listOf(post("У Полтавській області аварійні відключення.", 20.0)), now))
    }
}

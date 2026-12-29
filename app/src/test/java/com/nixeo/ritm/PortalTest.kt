package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime

class PortalTest {
    // 24.12.2026 — четверг.
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m)

    @Test
    fun venueHours() {
        assertEquals(true, Venues.isOpen("24/7", at(24, 3)))
        assertNull(Venues.isOpen("", at(24, 3)))
        assertNull(Venues.isOpen("за домовленістю", at(24, 12)))
        assertEquals(true, Venues.isOpen("Mo-Su 08:00-21:00", at(24, 20, 59)))
        assertEquals(false, Venues.isOpen("Mo-Su 08:00-21:00", at(24, 21)))
        assertEquals(false, Venues.isOpen("Mo-Fr 09:00-18:00; Sa,Su off", at(26, 12)))
        assertEquals(true, Venues.isOpen("Mo-Fr 09:00-18:00, Sa 10:00-15:00", at(26, 12)))
        // Смена после полуночи принадлежит вчерашнему дню.
        assertEquals(true, Venues.isOpen("Th 18:00-02:00", at(25, 1)))
        assertEquals(false, Venues.isOpen("Th 18:00-02:00", at(25, 2)))
        assertEquals(true, Venues.isOpen("Fr-Mo 10:00-20:00", at(27, 11)))
        assertEquals(true, Venues.isOpen("10:00-14:00,15:00-20:00", at(24, 16)))
        assertEquals(false, Venues.isOpen("10:00-14:00,15:00-20:00", at(24, 14, 30)))
    }

    @Test
    fun bundledVenuesAreReadable() {
        val list = Venues.parse(File("src/main/assets/venues.json").readText())
        assertTrue(list.size > 350)
        assertTrue(VenueKind.entries.all { k -> list.any { it.kind == k } })
        val cafe = list.first { it.name == "33 CoffeeWave" }
        assertTrue("кава" in cafe.searchable)
        assertTrue(cafe.km(49.5883, 34.5514) in 3.0..8.0)
    }

    @Test
    fun homePricesSurviveSaving() {
        val p = HomePrices(listOf(listOf(41.0, null, 49.23), listOf(null, 1.5, 2.0)), 1000L)
        assertEquals(p.cells, HomePrices.decode(p.encode()).cells)
        assertTrue(p.fresh(2000L))
        assertFalse(p.fresh(1000L + 13 * 3_600_000L))
        assertFalse(HomePrices.decode("зламано").fresh())
        assertFalse(HomePrices.decode(null).fresh())
    }

    @Test
    fun seasonsAndTabs() {
        assertEquals(listOf(0, 0, 1, 2, 3, 0), listOf(12, 2, 3, 8, 11, 1).map(::seasonIndex))
        assertTrue(Tabs.place(Tabs.SETTINGS) > Tabs.place(Tabs.MORE))
        assertNull(Tabs.title(Tabs.HOME, AppLanguage.UK))
    }

    @Test
    fun seasonIconKeepsOldLauncherNameForWinter() {
        // На это имя ссылаются ярлыки из старых версий.
        assertEquals("MainActivity", SeasonIcon.aliases[seasonIndex(12)])
        assertEquals(listOf("IconSpring", "IconSummer", "IconAutumn"), listOf(4, 7, 10).map { SeasonIcon.aliases[seasonIndex(it)] })
    }

    @Test
    fun emptyHomePricesAreNotFresh() {
        val now = 100 * 3_600_000L
        val hour = now - 3_600_000L
        assertFalse(HomePrices(List(5) { listOf(null, null, null) }, now - 1).fresh(now)) // первый запуск без сети
        assertTrue(HomePrices(listOf(listOf(1.0, 2.0, 3.0), listOf(null, 2.0, 3.0)), hour).fresh(now))
        assertFalse(HomePrices(listOf(listOf(1.0, null, 3.0)), hour).fresh(now)) // АТБ не ответил — пробуем снова
        assertTrue(HomePrices(listOf(listOf(1.0, null, 3.0)), now - 60_000L).fresh(now))
    }
}

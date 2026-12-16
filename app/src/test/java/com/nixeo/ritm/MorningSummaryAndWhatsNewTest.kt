package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MorningSummaryAndWhatsNewTest {
    private val ru = stringsFor(AppLanguage.RU)

    /** Сутки со светом, кроме часов [from, to) — там отключение. */
    private fun day(vararg outHours: IntRange): List<SlotState> = List(SLOTS_PER_DAY) { slot ->
        if (outHours.any { slot / 2 in it }) SlotState.OUT else SlotState.ON
    }

    @Test
    fun morningSummaryCountsOnlyRemainingOutages() {
        val n = MorningSummary.build(day(2 until 4, 10 until 13, 18 until 21), fromSlot = 16, queue = "3.1", placeLabel = "Дом", strings = ru)!!
        assertTrue(n.title, n.title.startsWith("Сегодня отключений: 2, 6 ч без света"))
        assertTrue(n.title.endsWith("· Дом"))
        assertEquals("Ближайшее в 10:00. 10:00–13:00, 18:00–21:00", n.text)
    }

    @Test
    fun morningSummaryDuringOutageCountsRestOnly() {
        // 11:00 — отключение 10–13 уже идёт: осталось 2 ч из 3.
        val n = MorningSummary.build(day(10 until 13), fromSlot = 22, queue = "3.1", placeLabel = null, strings = ru)!!
        assertTrue(n.title, n.title.startsWith("Сегодня отключений: 1, 2 ч без света"))
        assertTrue(n.text, n.text.startsWith("Сейчас света нет."))
    }

    @Test
    fun morningSummaryWithoutOutages() {
        val n = MorningSummary.build(day(1 until 3), fromSlot = 16, queue = "3.1", placeLabel = null, strings = ru)!!
        assertTrue(n.title.startsWith("Сегодня отключений больше нет"))
        assertNull(MorningSummary.build(List(SLOTS_PER_DAY) { SlotState.MAYBE }, 0, "3.1", null, ru))
    }

    @Test
    fun whatsNewShowsVersionsSinceLastSeen() {
        val versions = { seen: String?, current: String -> WhatsNew.since(seen, current).map { it.version } }
        assertEquals(listOf("1.2.0"), versions("1.1.1", "1.2.0"))
        assertEquals(listOf("1.2.0", "1.1.1"), versions("1.1.0", "1.2.0"))
        assertEquals(listOf("1.2.0"), versions(null, "1.2.0")) // обновились с версии без этого экрана
        assertEquals(emptyList<String>(), versions("1.2.0", "1.2.0"))
        assertEquals(listOf("1.1.1"), versions("1.1.0", "1.1.1")) // будущие версии не показываем
    }
}

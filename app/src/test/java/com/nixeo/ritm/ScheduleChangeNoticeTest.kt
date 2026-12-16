package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduleChangeNoticeTest {

    private fun day(vararg rules: Pair<IntRange, SlotState>): List<SlotState> =
        List(SLOTS_PER_DAY) { slot -> rules.firstOrNull { slot in it.first }?.second ?: SlotState.ON }

    @Test
    fun addedOutageTomorrowListsResultingOutages() {
        val before = day(36..39 to SlotState.OUT)
        val after = day(20..23 to SlotState.OUT, 36..39 to SlotState.OUT)

        val notice = buildScheduleChangeNotice(before, after, "4.2", "Дом", isTomorrow = true, fromSlot = 30, strings = ruStrings())!!

        assertEquals("Очередь 4.2 · Дом: график на завтра изменён", notice.title)
        assertEquals("Новое отключение 10:00–12:00\nОтключения: 10:00–12:00, 18:00–20:00 (4 ч)", notice.text)
    }

    @Test
    fun canceledOutageTodayInUkrainian() {
        val before = day(20..23 to SlotState.OUT)
        val after = day()

        val notice = buildScheduleChangeNotice(before, after, "4.2", null, isTomorrow = false, fromSlot = 0, strings = ukStrings())!!

        assertEquals("Черга 4.2: графік на сьогодні змінено", notice.title)
        assertEquals("Вимкнення 10:00–12:00 скасовано\nВимкнень за графіком більше немає", notice.text)
    }

    @Test
    fun changesOnlyInThePastTodayProduceNoNotice() {
        val before = day(2..3 to SlotState.OUT)
        val after = day()

        assertNull(buildScheduleChangeNotice(before, after, "4.2", null, isTomorrow = false, fromSlot = 20, strings = ruStrings()))
    }

    @Test
    fun ongoingChangeTodayIsClippedToNow() {
        val before = day(20..27 to SlotState.OUT)
        val after = day()

        val notice = buildScheduleChangeNotice(before, after, "4.2", null, isTomorrow = false, fromSlot = 24, strings = ruStrings())!!

        assertEquals("Отключение 12:00–14:00 отменено\nОтключений по графику больше нет", notice.text)
    }

    @Test
    fun adjacentRunsOfTheSameKindAreMerged() {
        val before = day(22..23 to SlotState.MAYBE)
        val after = day(20..23 to SlotState.OUT)

        val notice = buildScheduleChangeNotice(before, after, "1.1", null, isTomorrow = true, fromSlot = 0, strings = ruStrings())!!

        assertEquals("Новое отключение 10:00–12:00\nОтключения: 10:00–12:00 (2 ч)", notice.text)
    }

    @Test
    fun tomorrowPublishedListsOutages() {
        val slots = day(20..23 to SlotState.OUT, 36..39 to SlotState.OUT)

        val notice = buildTomorrowPublishedNotice(slots, "4.2", "Дом", ruStrings())!!

        assertEquals("Очередь 4.2 · Дом: опубликован график на завтра", notice.title)
        assertEquals("Отключения: 10:00–12:00, 18:00–20:00 (4 ч)", notice.text)
    }

    @Test
    fun tomorrowPublishedWithoutOutagesAndWithUnknownSlotsInUkrainian() {
        val slots = day(44..47 to SlotState.MAYBE)

        val notice = buildTomorrowPublishedNotice(slots, "1.1", null, ukStrings())!!

        assertEquals("Черга 1.1: опубліковано графік на завтра", notice.title)
        assertEquals("Вимкнень за графіком немає\nМожливі зміни: 2 год", notice.text)
    }

    @Test
    fun tomorrowPublishedWithOnlyUnknownSlotsProducesNoNotice() {
        val slots = List(SLOTS_PER_DAY) { SlotState.MAYBE }

        assertNull(buildTomorrowPublishedNotice(slots, "1.1", null, ruStrings()))
    }

    @Test
    fun manyChangesAreSummarized() {
        val before = day()
        val after = day(
            2..3 to SlotState.OUT, 10..11 to SlotState.OUT, 18..19 to SlotState.OUT,
            26..27 to SlotState.OUT, 34..35 to SlotState.OUT
        )

        val notice = buildScheduleChangeNotice(before, after, "1.1", null, isTomorrow = true, fromSlot = 0, strings = ruStrings())!!

        assertEquals(
            "Новое отключение 01:00–02:00. Новое отключение 05:00–06:00. Новое отключение 09:00–10:00. Ещё изменений: 2\n" +
                "Отключения: 01:00–02:00, 05:00–06:00, 09:00–10:00, 13:00–14:00, … (5 ч)",
            notice.text
        )
    }
}

package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleOverlapTest {
    /** Сутки, где свет есть в указанных часах [from, to), остальное — отключение. */
    private fun day(vararg onHours: IntRange): List<SlotState> = List(SLOTS_PER_DAY) { slot ->
        val hour = slot / 2
        if (onHours.any { hour in it }) SlotState.ON else SlotState.OUT
    }

    @Test
    fun commonLightWindowsAreFound() {
        val a = day(0 until 6, 12 until 18)
        val b = day(4 until 14)
        val o = ScheduleOverlapCalc.compare(a, b)
        assertTrue(o.hasOverlap)
        assertEquals(listOf("04:00" to "06:00", "12:00" to "14:00"), o.bothOn.map { it.startText to it.endText })
        assertEquals(4 * 60, o.bothOnMinutes)
        assertEquals(o.bothOn[0], o.longestBothOn)
    }

    @Test
    fun oppositeSchedulesHaveNoOverlap() {
        val a = day(0 until 12)
        val b = day(12 until 24)
        val o = ScheduleOverlapCalc.compare(a, b)
        assertFalse(o.hasOverlap)
        assertEquals(0, o.bothOnMinutes)
        assertEquals(0, o.bothOutMinutes)
        assertEquals(listOf(OverlapState.ONLY_FIRST, OverlapState.ONLY_SECOND), o.runs.map { it.state })
    }

    @Test
    fun maybeSlotsAreUnknownNotLight() {
        val a = day(0 until 24).toMutableList().apply { this[0] = SlotState.MAYBE; this[1] = SlotState.MAYBE }
        val b = day(0 until 24)
        val o = ScheduleOverlapCalc.compare(a, b)
        assertEquals(OverlapState.UNKNOWN, o.slots[0])
        assertEquals("01:00" to "24:00", o.bothOn.single().let { it.startText to it.endText })
    }

    @Test
    fun runsCoverTheWholeDay() {
        val o = ScheduleOverlapCalc.compare(day(3 until 9, 15 until 20), day(5 until 17))
        assertEquals(0, o.runs.first().startSlot)
        assertEquals(SLOTS_PER_DAY, o.runs.last().endSlot)
        o.runs.zipWithNext().forEach { (x, y) -> assertEquals(x.endSlot, y.startSlot) }
        assertEquals(SLOTS_PER_DAY * 30, o.runs.sumOf { it.durationMinutes })
    }

    @Test
    fun nextCommonWindowFromNow() {
        val o = ScheduleOverlapCalc.compare(day(2 until 4, 10 until 12), day(0 until 24))
        assertEquals("02:00", o.nextBothOn(0)?.startText)
        assertEquals("02:00", o.nextBothOn(5)?.startText) // 02:30 — окно уже идёт
        assertEquals("10:00", o.nextBothOn(8)?.startText)
        assertNull(o.nextBothOn(30))
    }
}

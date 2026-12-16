package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class RitmAnalyticsTest {

    @Test
    fun continuityBridgesAcrossMidnightWhenTomorrowContinuesSameState() {
        // Today: slot 46..47 (23:00..24:00) ON
        val today = List(SLOTS_PER_DAY) { if (it >= 44) SlotState.ON else SlotState.OUT }
        // Tomorrow: 00:00..02:30 (slots 0..4) ON, then 02:30 (slot 5) OUT
        val tomorrow = List(SLOTS_PER_DAY) { if (it < 5) SlotState.ON else SlotState.OUT }

        val result = analyzeContinuity(today, tomorrow, LocalTime.of(23, 0, 0))

        assertEquals(SlotState.ON, result.currentState)
        assertEquals(SlotState.OUT, result.nextState)
        assertTrue(result.crossesMidnight)
        assertEquals("02:30", result.nextChangeTime)
        assertEquals(3 * 3600 + 30 * 60, result.secondsToNextChange)
        assertEquals((4 + 5) * 30, result.currentIntervalTotalMinutes)
    }

    @Test
    fun continuityDetectsMidnightFlipAt0000() {
        val today = List(SLOTS_PER_DAY) { SlotState.ON }
        val tomorrow = List(SLOTS_PER_DAY) { if (it < 4) SlotState.OUT else SlotState.ON }

        val result = analyzeContinuity(today, tomorrow, LocalTime.of(23, 30, 0))

        assertTrue(result.crossesMidnight)
        assertEquals("00:00", result.nextChangeTime)
        assertEquals(SlotState.OUT, result.nextState)
        assertEquals(30 * 60, result.secondsToNextChange)
    }

    @Test
    fun continuityWithinSameDayDoesNotMarkCrossesMidnight() {
        val today = List(SLOTS_PER_DAY) { if (it < 20) SlotState.ON else SlotState.OUT }
        val tomorrow = List(SLOTS_PER_DAY) { SlotState.ON }

        val result = analyzeContinuity(today, tomorrow, LocalTime.of(9, 0, 0))

        assertFalse(result.crossesMidnight)
        assertEquals("10:00", result.nextChangeTime)
        assertEquals(3600, result.secondsToNextChange)
    }

    @Test
    fun upcomingRunsSkipCurrentAndCrossMidnight() {
        // Сегодня: 18:00–22:00 без света, 22:00–24:00 свет; завтра: 00:00–01:00 свет, дальше без света до 03:00, потом свет.
        val today = List(SLOTS_PER_DAY) { if (it in 36..43) SlotState.OUT else SlotState.ON }
        val tomorrow = List(SLOTS_PER_DAY) { if (it in 2..5) SlotState.OUT else SlotState.ON }

        val next = upcomingRuns(today, tomorrow, nowSlot = 38)

        assertEquals(2, next.size)
        assertEquals(UpcomingRun("22:00", SlotState.ON, 3 * 60, tomorrow = false, openEnded = false), next[0])
        assertEquals(UpcomingRun("01:00", SlotState.OUT, 2 * 60, tomorrow = true, openEnded = false), next[1])
    }

    @Test
    fun upcomingRunsWithoutTomorrowMarkLastAsOpenEnded() {
        val today = List(SLOTS_PER_DAY) { if (it in 36..43) SlotState.OUT else SlotState.ON }

        val next = upcomingRuns(today, null, nowSlot = 38)

        assertEquals(listOf(UpcomingRun("22:00", SlotState.ON, 2 * 60, tomorrow = false, openEnded = true)), next)
    }

    @Test
    fun weeklyStatsComputesUptimeAndAverages() {
        val today = LocalDate.of(2026, 12, 16)
        val day1 = List(SLOTS_PER_DAY) { if (it < 24) SlotState.ON else SlotState.OUT } // 12h ON, 12h OUT
        val day2 = List(SLOTS_PER_DAY) { if (it < 36) SlotState.ON else SlotState.OUT } // 18h ON, 6h OUT
        val versions = listOf(
            ScheduleVersion("1", "hist", today.minusDays(1).format(DATE_LABEL_FMT), "10:00", "R", mapOf("4.2" to day1), setOf("4.2"), 10L),
            ScheduleVersion("2", "today", today.format(DATE_LABEL_FMT), "10:00", "R", mapOf("4.2" to day2), setOf("4.2"), 20L)
        )

        val stats = computeWeeklyStats(versions, "4.2", today, daysBack = 7)!!
        assertEquals(2, stats.days.size)
        assertEquals(15f, stats.avgHoursOn, 0.01f)
        assertEquals(9f, stats.avgHoursOut, 0.01f)
        assertEquals(63, stats.uptimePercent) // 30 / 48 = 62.5 -> 63%
    }

    @Test
    fun localizedDiffAndShareFormattingWorkInBothLanguages() {
        val prev = ScheduleVersion(
            "p", "today", "16.12.2026", "08:00", "R",
            mapOf("4.2" to List(SLOTS_PER_DAY) { SlotState.ON }),
            setOf("4.2"), 10L
        )
        val curr = ScheduleVersion(
            "c", "today", "16.12.2026", "09:00", "R",
            mapOf("4.2" to List(SLOTS_PER_DAY) { if (it in 10..11) SlotState.OUT else SlotState.ON }),
            setOf("4.2"), 20L, isEmergency = true
        )

        val ukDiffs = describeQueueChangesLocalized(prev, curr, "4.2", ukStrings())
        assertEquals(listOf("05:00–06:00: світло є → світла немає"), ukDiffs)

        val shareRu = formatScheduleShareText("4.2", "Дом", "16.12.2026", curr.queues["4.2"]!!, true, ruStrings())
        assertTrue(shareRu.contains("4.2 (Дом)"))
        assertTrue(shareRu.contains("Аварийные отключения"))
        assertTrue(shareRu.contains("05:00–06:00"))
    }
}

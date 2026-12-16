package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class RitmReminderSchedulerTest {

    @Test
    fun schedulesMidnightTransitionBetweenConsecutiveDays() {
        val today = LocalDate.of(2026, 12, 16)
        val tomorrow = today.plusDays(1)
        val todaySlots = List(SLOTS_PER_DAY) { SlotState.ON }
        val tomorrowSlots = List(SLOTS_PER_DAY) { if (it < 4) SlotState.OUT else SlotState.ON }

        val versions = listOf(
            ScheduleVersion("t1", "today", today.format(DATE_LABEL_FMT), "12:00", "R", mapOf("4.2" to todaySlots), setOf("4.2"), 10L),
            ScheduleVersion("t2", "tomorrow", tomorrow.format(DATE_LABEL_FMT), "18:00", "R", mapOf("4.2" to tomorrowSlots), setOf("4.2"), 20L)
        )

        val nowMs = LocalDateTime.of(today, LocalTime.of(20, 0)).atZone(KYIV_ZONE).toInstant().toEpochMilli()
        val planned = RitmReminderScheduler.collectPlannedReminders(
            versions = versions,
            queue = "4.2",
            leadMinutes = 15,
            nowMs = nowMs
        )

        val expectedMidnightFire = LocalDateTime.of(today, LocalTime.of(23, 45))
            .atZone(KYIV_ZONE).toInstant().toEpochMilli()

        assertTrue(planned.any { it.changeTimeLabel == "00:00" && it.nextState == SlotState.OUT && it.fireAtMillis == expectedMidnightFire })
        assertTrue(planned.any { it.changeTimeLabel == "02:00" && it.nextState == SlotState.ON })
    }

    @Test
    fun respectsQuietHoursWrappingMidnight() {
        assertTrue(RitmReminderScheduler.isHourInQuietRange(23, 23, 7))
        assertTrue(RitmReminderScheduler.isHourInQuietRange(3, 23, 7))
        assertFalse(RitmReminderScheduler.isHourInQuietRange(7, 23, 7))
        assertFalse(RitmReminderScheduler.isHourInQuietRange(15, 23, 7))

        val today = LocalDate.of(2026, 12, 16)
        // Outage at 03:00 (fire at 02:45 -> quiet) and outage at 14:00 (fire at 13:45 -> allowed)
        val slots = List(SLOTS_PER_DAY) { i ->
            when {
                i in 6..7 -> SlotState.OUT
                i in 28..29 -> SlotState.OUT
                else -> SlotState.ON
            }
        }
        val versions = listOf(
            ScheduleVersion("t1", "today", today.format(DATE_LABEL_FMT), "00:00", "R", mapOf("4.2" to slots), setOf("4.2"), 10L)
        )
        val nowMs = LocalDateTime.of(today, LocalTime.of(0, 1)).atZone(KYIV_ZONE).toInstant().toEpochMilli()

        val planned = RitmReminderScheduler.collectPlannedReminders(
            versions = versions,
            queue = "4.2",
            leadMinutes = 15,
            nowMs = nowMs,
            quietHoursEnabled = true,
            quietStartHour = 23,
            quietEndHour = 7
        )

        assertEquals(listOf("14:00", "15:00"), planned.map { it.changeTimeLabel })
    }
}

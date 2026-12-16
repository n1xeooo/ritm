package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ScheduleRepositoryTest {

    @Test
    fun mergeVersionsRetainsRecentHistoryAndDropsStale() {
        val today = LocalDate.of(2026, 12, 16)
        val slotsA = List(SLOTS_PER_DAY) { SlotState.ON }
        val slotsB = List(SLOTS_PER_DAY) { if (it < 10) SlotState.OUT else SlotState.ON }

        val tooOld = ScheduleVersion(
            id = "old",
            dayKey = "hist",
            dateLabel = today.minusDays(20).format(DATE_LABEL_FMT),
            updatedAt = "10:00",
            source = "R",
            queues = mapOf("4.2" to slotsA),
            availableQueues = setOf("4.2"),
            updatedAtEpochMillis = 1L
        )
        val recent = ScheduleVersion(
            id = "recent",
            dayKey = "hist",
            dateLabel = today.minusDays(3).format(DATE_LABEL_FMT),
            updatedAt = "10:00",
            source = "R",
            queues = mapOf("4.2" to slotsA),
            availableQueues = setOf("4.2"),
            updatedAtEpochMillis = 2L
        )
        val todayNew = ScheduleVersion(
            id = "today",
            dayKey = "today",
            dateLabel = today.format(DATE_LABEL_FMT),
            updatedAt = "12:00",
            source = "R",
            queues = mapOf("4.2" to slotsB),
            availableQueues = setOf("4.2"),
            updatedAtEpochMillis = 3L
        )

        val merged = ScheduleRepository.mergeVersions(
            fetched = listOf(todayNew),
            existing = listOf(tooOld, recent),
            today = today
        )

        assertEquals(listOf("today", "recent"), merged.map { it.id })
    }
}

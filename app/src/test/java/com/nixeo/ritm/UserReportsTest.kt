package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UserReportsTest {

    @Test
    fun classifiesAgainstSchedule() {
        // По графику света нет, включение через 20 минут, а свет уже есть — дали раньше.
        assertEquals(ReportKind.EARLY to 20,
            UserReports.classify(SlotState.ON, SlotState.OUT, SlotState.ON, 20, SlotState.ON, 100))
        // По графику свет уже 25 минут как есть, а на деле нет — запаздывают.
        assertEquals(ReportKind.LATE to 25,
            UserReports.classify(SlotState.OUT, SlotState.ON, SlotState.OUT, 200, SlotState.OUT, 25))
        // Совпало.
        assertEquals(ReportKind.MATCH to 0,
            UserReports.classify(SlotState.OUT, SlotState.OUT, SlotState.ON, 20, SlotState.ON, 100))
        // По графику свет есть надолго, а его нет — внеплановое.
        assertEquals(ReportKind.UNPLANNED to 0,
            UserReports.classify(SlotState.OUT, SlotState.ON, SlotState.OUT, 400, SlotState.OUT, 300))
    }

    @Test
    fun summaryAveragesShifts() {
        val r = { kind: ReportKind, d: Int -> PowerReport(0, "3.1", SlotState.ON, kind, d) }
        val s = UserReports.summary(listOf(r(ReportKind.EARLY, 30), r(ReportKind.LATE, 10), r(ReportKind.MATCH, 0)))!!
        assertEquals(3, s.total)
        assertEquals(1, s.matches)
        assertEquals(10, s.avgShiftMinutes) // (30 − 10) / 2
        assertNull(UserReports.summary(emptyList()))
    }
}

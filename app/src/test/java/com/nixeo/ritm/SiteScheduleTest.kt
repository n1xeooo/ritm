package com.nixeo.ritm

import com.nixeo.ritm.lapka.LapkaApi
import com.nixeo.ritm.lapka.LapkaPowerState
import com.nixeo.ritm.lapka.LapkaQueueSchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ответ /api/light: вся область одним файлом, из него берём одну очередь облэнерго. */
class SiteScheduleTest {
    private val day = (List(8) { "on" } + listOf("second-half-off", "off", "off", "first-half-off") + List(12) { "on" })
    private fun slots(v: List<String>) = v.joinToString(",", "[", "]") { "\"$it\"" }

    private fun region(tomorrow: String = "null", emergency: Boolean = false) = """{
        "appSlug":"poltava","name":"Полтавська область","mode":"scheduled","emergencyScope":"none","status":"scheduled",
        "updatedAt":"20:52","todayDateIso":"2026-12-29","operatorsSummary":[{"code":"oblenergo"}],
        "operators":[
          {"key":"uz","code":"uz","name":"АТ «Укрзалізниця»","queues":[{"id":"4.2","todaySlots":${slots(List(24) { "off" })}}]},
          {"key":"obl","code":"oblenergo","name":"АТ «Полтаваобленерго»","updatedAt":"20:52","hasEmergency":$emergency,"queues":[
            {"id":"4.1","todaySlots":${slots(List(24) { "on" })},"todayIntervals":[]},
            {"id":"4.2","todaySlots":${slots(day)},"todayIntervals":[{"start":"08:30","end":"11:30","durationMinutes":180}],
             "todayOffMinutes":180,"tomorrowSlots":$tomorrow,"tomorrowIntervals":null,"tomorrowOffMinutes":null}]}]}"""

    private fun parse(region: String, today: String = "2026-12-29") = LapkaQueueSchedule.fromJson(LapkaApi.queueJson(region, "4.2", today))

    @Test
    fun takesTheRightQueueAndOperator() {
        val s = parse(region())
        assertEquals("4.2", s.queueId)
        assertEquals(LapkaApi.DEFAULT_REGION_SLUG, s.regionSlug)
        assertEquals("АТ «Полтаваобленерго»", s.operatorName)
        assertEquals("2026-12-29", s.today.dateIso)
        assertEquals(6, s.today.halfHourSlots.count { it == LapkaPowerState.OFF })
        assertEquals(LapkaPowerState.OFF, s.today.halfHourSlots[17]) // 08:30
        assertEquals("08:30", s.today.intervals.single().start)
        assertNull(s.tomorrow)
        assertFalse(s.isEmergency)
    }

    @Test
    fun tomorrowAndEmergencyArePassedThrough() {
        val s = parse(region(tomorrow = slots(List(24) { "on" }), emergency = true))
        assertEquals("2026-12-30", s.tomorrow!!.dateIso)
        assertTrue(s.isEmergency)
    }

    @Test
    fun yesterdaysCopyAndUnknownQueueAreRejected() {
        assertTrue(runCatching { parse(region(), today = "2026-12-30") }.isFailure)
        assertTrue(runCatching { LapkaApi.queueJson(region(), "9.9", "2026-12-29") }.isFailure)
        assertTrue(runCatching { LapkaApi.queueJson("Джерело відповіло 502", "4.2", "2026-12-29") }.isFailure)
    }

    @Test
    fun siteMayPreferOblenergo() {
        val e = runCatching { LapkaApi.queueJson("""{"off":true}""", "4.2", "2026-12-29") }.exceptionOrNull()
        assertTrue(e is com.nixeo.ritm.lapka.SiteUsesOblenergoException)
    }
}

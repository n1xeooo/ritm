package com.nixeo.ritm

import com.nixeo.ritm.schedule.SiteScheduleApi
import com.nixeo.ritm.schedule.PowerState
import com.nixeo.ritm.schedule.QueueSchedule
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

    private fun parse(region: String, today: String = "2026-12-29") = QueueSchedule.fromJson(SiteScheduleApi.queueJson(region, "4.2", today))

    @Test
    fun takesTheRightQueueAndOperator() {
        val s = parse(region())
        assertEquals("4.2", s.queueId)
        assertEquals(SiteScheduleApi.DEFAULT_REGION_SLUG, s.regionSlug)
        assertEquals("АТ «Полтаваобленерго»", s.operatorName)
        assertEquals("2026-12-29", s.today.dateIso)
        assertEquals(6, s.today.halfHourSlots.count { it == PowerState.OFF })
        assertEquals(PowerState.OFF, s.today.halfHourSlots[17]) // 08:30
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
        assertTrue(runCatching { SiteScheduleApi.queueJson(region(), "9.9", "2026-12-29") }.isFailure)
        assertTrue(runCatching { SiteScheduleApi.queueJson("Джерело відповіло 502", "4.2", "2026-12-29") }.isFailure)
    }

    @Test
    fun siteMayPreferOblenergo() {
        val e = runCatching { SiteScheduleApi.queueJson("""{"off":true}""", "4.2", "2026-12-29") }.exceptionOrNull()
        assertTrue(e is com.nixeo.ritm.schedule.SiteUsesOblenergoException)
    }

    private val row = "0".repeat(17) + "111111" + "0".repeat(25)
    private fun poe(iso: String = "2026-12-29", at: String = "2026-12-29T20:00:00Z", second: String = "null", first: String = row) =
        """{"off":true,"source":"poe","iso":"$iso","at":"$at","days":[{"4.2":"$first","4.1":"01"},$second]}"""
    private val today = java.time.LocalDate.of(2026, 12, 29)
    private val now = java.time.Instant.parse("2026-12-29T20:10:00Z")

    @Test
    fun sharedOblenergoTable() {
        val (a, b) = PoeSchedule.fromSite(poe(second = """{"4.2":"${"1".repeat(48)}"}"""), today, now)!!
        assertEquals(setOf("4.2"), a.queues.keys) // неполная строка 4.1 отброшена
        assertEquals("2026-12-30", b!!.date.toString())
        val s = PoeSchedule.toSchedule("4.2", a, b, now.atZone(KYIV_ZONE))!!
        assertEquals("08:30", s.today.intervals.single().start)
        assertEquals("11:30", s.today.intervals.single().end)
        assertTrue(s.tomorrow!!.halfHourSlots.all { it == PowerState.OFF })
        assertNull(PoeSchedule.fromSite(poe(), today, now)!!.second)
    }

    @Test
    fun sharedTableMayHoldReserveData() {
        val reserve = poe().replace("\"poe\"", "\"other\"")
        assertTrue(PoeSchedule.fromSite(reserve, today, now) != null)
        assertTrue(PoeSchedule.siteCopyIsReserve(reserve))
        assertFalse(PoeSchedule.siteCopyIsReserve(poe()))
    }

    @Test
    fun oldOrMissingSharedTableIsIgnored() {
        assertNull(PoeSchedule.fromSite("""{"off":true}""", today, now))
        assertNull(PoeSchedule.fromSite(poe(iso = "2026-12-28"), today, now))
        assertNull(PoeSchedule.fromSite(poe(at = "2026-12-29T19:30:00Z"), today, now))
        assertNull(PoeSchedule.fromSite(poe(first = "0".repeat(47) + "x"), today, now))
        assertNull(PoeSchedule.fromSite("<html>", today, now))
    }
}

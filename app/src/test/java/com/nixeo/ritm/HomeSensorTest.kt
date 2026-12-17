package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSensorTest {
    private fun msg(on: Boolean, at: Long, battery: Int? = null) =
        """{"id":"x","time":${at / 1000},"event":"message","topic":"ritm-abc","tags":["${if (on) "ritm-on" else "ritm-off"}","at-$at"${battery?.let { ",\"bat-$it\"" } ?: ""}],"message":"..."}"""

    @Test
    fun lastStateAndSinceWhen() {
        val h = 3600_000L
        val text = listOf(
            """{"event":"open","time":1}""",
            msg(true, 1 * h),
            msg(true, 2 * h),        // отметка «на связи»
            msg(false, 3 * h, 90),   // свет пропал
            msg(false, 3 * h + 30 * 60_000L, 85)
        ).joinToString("\n")
        val s = HomeSensor.parse(text)!!
        assertFalse(s.powerOn)
        assertEquals(3 * h, s.sinceMs)
        assertEquals(3 * h + 30 * 60_000L, s.lastSeenMs)
        assertEquals(85, s.battery)
    }

    @Test
    fun ignoresForeignMessagesAndEmpty() {
        assertNull(HomeSensor.parse(""))
        assertNull(HomeSensor.parse("""{"event":"message","time":5,"tags":["other"],"message":"hi"}"""))
    }

    @Test
    fun staleAfterTwentyFiveMinutes() {
        val s = SensorState(true, 0, lastSeenMs = 0, battery = null)
        assertFalse(s.isStale(nowMs = 20 * 60_000L))
        assertTrue(s.isStale(nowMs = 30 * 60_000L))
    }

    @Test
    fun lowBatteryOnlyWithoutCharging() {
        assertTrue(SensorState(false, 0, 0, battery = 12).batteryLow)
        assertFalse(SensorState(true, 0, 0, battery = 12).batteryLow)
        assertFalse(SensorState(false, 0, 0, battery = 40).batteryLow)
        assertFalse(SensorState(false, 0, 0, battery = null).batteryLow)
    }

    @Test
    fun topicCodes() {
        val t = HomeSensor.newTopic()
        assertTrue(t.startsWith("ritm-") && t.length == 25)
        assertEquals(t, HomeSensor.normalizeTopic("  ${t.uppercase()} "))
        assertEquals(t, HomeSensor.normalizeTopic("https://ntfy.sh/$t"))
        assertNull(HomeSensor.normalizeTopic("hello"))
        assertNotNull(HomeSensor.normalizeTopic("ritm-abcdefghjkmn"))
    }

    @Test
    fun liveMessageWinsOverLaggingHistory() {
        // История ntfy ещё не получила свежее «света нет», а живая подписка уже принесла его.
        val history = """{"event":"message","time":100,"tags":["ritm-on","at-100000"]}"""
        val live = """{"event":"message","time":200,"tags":["ritm-off","at-200000","changed"]}"""
        val s = HomeSensor.parse(history + "\n" + live)!!
        assertFalse(s.powerOn)
        assertEquals(200_000L, s.sinceMs)
        // Когда история догонит — то же сообщение дважды не ломает итог.
        val caughtUp = HomeSensor.parse(history + "\n" + live + "\n" + live)!!
        assertFalse(caughtUp.powerOn)
        assertEquals(200_000L, caughtUp.sinceMs)
    }
}

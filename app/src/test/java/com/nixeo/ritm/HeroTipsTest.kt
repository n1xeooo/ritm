package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroTipsTest {

    private fun run(state: SlotState, minutes: Int, openEnded: Boolean = false) =
        UpcomingRun("22:00", state, minutes, tomorrow = false, openEnded = openEnded)

    @Test
    fun topicsFollowSchedule() {
        assertEquals(TipTopic.CHARGE_NOW, tipTopic(SlotState.ON, SlotState.OUT, 40, 180, run(SlotState.OUT, 240)))
        assertEquals(TipTopic.BEFORE_OUTAGE, tipTopic(SlotState.ON, SlotState.OUT, 150, 300, run(SlotState.OUT, 240)))
        assertEquals(TipTopic.LONG_LIGHT, tipTopic(SlotState.ON, SlotState.OUT, 400, 500, run(SlotState.OUT, 240)))
        assertEquals(TipTopic.SHORT_WINDOW, tipTopic(SlotState.OUT, SlotState.ON, 170, 240, run(SlotState.ON, 90)))
        assertEquals(TipTopic.LONG_OUTAGE, tipTopic(SlotState.OUT, SlotState.ON, 170, 240, run(SlotState.ON, 120, openEnded = true)))
        assertEquals(TipTopic.SHORT_OUTAGE, tipTopic(SlotState.OUT, SlotState.ON, 50, 120, run(SlotState.ON, 300)))
        assertEquals(TipTopic.UNCERTAIN, tipTopic(SlotState.MAYBE, null, 50, 120, null))
    }

    @Test
    fun dayPeriodBoundaries() {
        assertEquals(DayPeriod.NIGHT, DayPeriod.fromHour(5))
        assertEquals(DayPeriod.MORNING, DayPeriod.fromHour(6))
        assertEquals(DayPeriod.MORNING, DayPeriod.fromHour(10))
        assertEquals(DayPeriod.DAY, DayPeriod.fromHour(11))
        assertEquals(DayPeriod.DAY, DayPeriod.fromHour(21))
        assertEquals(DayPeriod.NIGHT, DayPeriod.fromHour(22))
    }

    @Test
    fun tipsDependOnTimeOfDayAndInsertTimes() {
        val morning = heroTip(SlotState.ON, SlotState.OUT, 150, "09:00", 300, run(SlotState.OUT, 240), lang = AppLanguage.UK, hour = 7)
        assertEquals(HeroTip("Душ і фен до 09:00", "Встигніть помитися й висушити голову до 09:00."), morning)

        val night = heroTip(SlotState.OUT, SlotState.ON, 170, "02:00", 240, run(SlotState.ON, 90), lang = AppLanguage.RU, hour = 23)
        assertEquals("Свет на 1 ч 30 мин: проверьте, что телефон и павербанк подключены к сети.", night.text)
    }

    @Test
    fun variantRotatesWithinTopicAndWraps() {
        val tipAt = { v: Int ->
            heroTip(SlotState.OUT, SlotState.ON, 170, "22:00", 300, run(SlotState.ON, 300), lang = AppLanguage.RU, variant = v, hour = 14)
        }
        val all = tipsFor(TipTopic.LONG_OUTAGE, "22:00", run(SlotState.ON, 300), lang = AppLanguage.RU, hour = 14)
        assertNotEquals(tipAt(0), tipAt(1))
        assertEquals(tipAt(0), tipAt(all.size))
        assertEquals(tipAt(all.size - 1), tipAt(-1))
    }

    @Test
    fun everyTopicAndPeriodHasSeveralTipsInBothLanguages() {
        for (topic in TipTopic.entries) {
            for (hour in listOf(8, 15, 2)) {
                val ru = tipsFor(topic, "18:00", run(SlotState.ON, 90), lang = AppLanguage.RU, hour = hour)
                val uk = tipsFor(topic, "18:00", run(SlotState.ON, 90), lang = AppLanguage.UK, hour = hour)
                assertTrue("$topic @$hour", ru.size >= 2)
                assertEquals("$topic @$hour", ru.size, uk.size)
            }
        }
    }
}

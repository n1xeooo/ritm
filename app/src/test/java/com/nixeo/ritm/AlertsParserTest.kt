package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Разбор живого отчёта alerts.in.ua (v3/alerts/active.md): область целиком, районы, уровень. */
class AlertsParserTest {

    private fun report(status: String, threats: String = "NSTR.") =
        "# SITREP — UKRAINE AIR RAID WARNING STATUS\n" +
            "WARNING STATE  ACTIVE — 3 areas in 2 oblasts (2 red, 1 yellow)\n" +
            "ORIGINATOR     alerts.in.ua — open-source civil-defence alert monitoring\n\n" +
            "3. CURRENT WARNING STATUS\n\n" +
            status + "\n\n" +
            "4. THREATS\n\n" +
            threats + "\n"

    @Test
    fun wholeOblastYellowAlert() {
        val body = report(
            "**Sumska oblast (Сумська область)** — air raid alert in effect since 06:58, ongoing for 5 h.\n" +
                "Alert level: red (missile / mass-strike level).\n\n" +
                "**Poltavska oblast (Полтавська область)** — air raid alert in effect since 11:23, ongoing for 51 min.\n" +
                "Alert level: yellow (drone level)."
        )
        val state = AlertsRepository.parse(body, AppLanguage.UK)!!
        assertTrue(state.active)
        assertEquals(AlertLevel.YELLOW, state.level)
        assertEquals("Полтавська область", state.place)
        assertEquals("11:23", state.since)
        assertEquals(
            "У місті оголошено повітряну тривогу, 🟡 жовтий рівень небезпеки. Пройдіть у найближче укриття.",
            AlertTexts.notification(state, lang = AppLanguage.UK)
        )
        assertEquals(
            "В городе объявлена воздушная тревога, 🟡 жёлтый уровень опасности. Пройдите в ближайшее укрытие.",
            AlertTexts.notification(state, lang = AppLanguage.RU)
        )
    }

    @Test
    fun onlyKremenchukRaionIsNotPoltava() {
        val body = report(
            "**Poltavska oblast (Полтавська область)** — air raid alert in effect since 10:00, ongoing for 1 h. " +
                "1 area affected:\n- Kremenchutskyi raion (Кременчуцький район)\n[red (missile / mass-strike level)]"
        )
        assertFalse(AlertsRepository.parse(body, AppLanguage.UK)!!.active)
    }

    @Test
    fun poltavaRaionInAffectedListIsRedAlert() {
        val body = report(
            "**Poltavska oblast (Полтавська область)** — air raid alert in effect since 09:41, ongoing for 2 h. " +
                "2 areas affected:\n- Kremenchutskyi raion (Кременчуцький район)\n- Poltavskyi raion (Полтавський район)\n" +
                "[red (missile / mass-strike level)]"
        )
        val state = AlertsRepository.parse(body, AppLanguage.RU)!!
        assertTrue(state.active)
        assertEquals(AlertLevel.RED, state.level)
        assertEquals("Полтавський район", state.place)
        assertEquals("Полтавский район", AlertTexts.place(state.place, lang = AppLanguage.RU))
        assertEquals("09:41", state.since)
    }

    @Test
    fun missingLevelMeansRed() {
        val body = report("**Poltavska oblast (Полтавська область)** — air raid alert in effect since 12:00.")
        assertEquals(AlertLevel.RED, AlertsRepository.parse(body, AppLanguage.UK)!!.level)
    }

    @Test
    fun threatMentionIsNotAnAlert() {
        val body = report(
            status = "**Kyivska oblast (Київська область)** — air raid alert in effect since 11:23.\nAlert level: red.",
            threats = "**Drone (Реактивний БпЛА курсом на Полтаву)** — heading to Poltava."
        )
        assertFalse(AlertsRepository.parse(body, AppLanguage.UK)!!.active)
    }

    @Test
    fun unexpectedPageIsIgnored() {
        assertNull(AlertsRepository.parse("<html>maintenance</html>", AppLanguage.UK))
    }
}

package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ответ /api/alarm: записи api.ukrainealarm.com только по Полтаве. */
class UkraineAlarmTest {
    private fun alert(id: String, type: String = "AIR", level: String? = "Red", at: String = "2026-12-28T09:03:06.252142Z") =
        """{"regionId":"$id","type":"$type","lastUpdate":"2026-12-28T09:30:00Z","activeAlertLevels":[""" +
            (level?.let { """{"alertLevel":"$it","reason":"","createdAt":"$at"}""" } ?: "") + "]}"

    private fun region(id: String, vararg alerts: String) = """{"regionId":"$id","regionName":"Полтава","activeAlerts":[${alerts.joinToString(",")}]}"""
    private fun parse(vararg regions: String, total: Int = 40, lang: AppLanguage = AppLanguage.UK) =
        UkraineAlarm.parse("""{"total":$total,"list":[${regions.joinToString(",")}]}""", lang)

    @Test
    fun oblastAlert() {
        val s = parse(region("19", alert("19", level = "Yellow")))!!
        assertTrue(s.active)
        assertEquals("Полтавська область", s.place)
        assertEquals(AlertLevel.YELLOW, s.level)
        assertEquals("11:03", s.since) // UTC → Киев
        assertEquals("Повітряна тривога · Полтавська область · з 11:03", s.text)
    }

    @Test
    fun nearestPlaceWinsButRedLevelIsKept() {
        val s = parse(region("19", alert("19", level = "Red")), region("109", alert("109", level = "Yellow")))!!
        assertEquals("Полтавський район", s.place)
        assertEquals(AlertLevel.RED, s.level)
    }

    @Test
    fun parentAlertInsideCommunityKeepsItsPlace() {
        assertEquals("Полтавський район", parse(region("1060", alert("109")))!!.place)
    }

    @Test
    fun missingLevelMeansRedAndTimeFallsBack() {
        val s = parse(region("109", alert("109", level = null)))!!
        assertEquals(AlertLevel.RED, s.level)
        assertEquals("11:30", s.since)
    }

    @Test
    fun otherKindsAndPlacesAreTranslated() {
        val s = parse(region("1060", alert("1060", type = "ARTILLERY")), lang = AppLanguage.RU)!!
        assertEquals("artillery", s.kindCode)
        assertEquals("Угроза артобстрела · Полтавская громада · с 11:03", s.text)
    }

    @Test
    fun noPoltavaMeansCalm() {
        assertFalse(parse()!!.active)
        assertFalse(parse(region("107", alert("107")))!!.active) // Кременчуцький район — не Полтава
        assertFalse(parse(region("19", alert("19", type = "INFO")))!!.active)
    }

    @Test
    fun failuresAreNotAnAllClear() {
        assertNull(parse(total = 0))
        assertNull(UkraineAlarm.parse("Джерело відповіло 429", AppLanguage.UK))
        assertNull(UkraineAlarm.parse("""{"total":5}""", AppLanguage.UK))
        assertNull(UkraineAlarm.parse("[]", AppLanguage.UK))
    }

    @Test
    fun entryWithoutRegionIdIsMatchedByName() {
        fun place(name: String) = UkraineAlarm.parse(
            """{"total":1,"list":[{"regionId":null,"regionName":"$name","activeAlerts":[
                {"type":"AIR","lastUpdate":"2026-12-28T09:00:00Z","activeAlertLevels":[{"alertLevel":"Yellow","reason":""}]}]}]}""", AppLanguage.UK
        )!!
        assertEquals("Полтавська область", place("Полтавська область").place)
        assertEquals("Полтавський район", place("Полтавський район").place)
        assertEquals("Полтавська територіальна громада", place("м. Полтава та Полтавська територіальна громада").place)
        assertEquals("11:00", place("Полтавська область").since)
        assertEquals(AlertLevel.YELLOW, place("Полтавська область").level)
        assertFalse(place("Новополтавська громада").active)
    }

    @Test
    fun staleAnswerIsIgnored() {
        val body = """{"total":1,"list":[],"at":"2026-12-28T09:27:05.334Z"}"""
        val at = java.time.Instant.parse("2026-12-28T09:27:05Z")
        assertFalse(UkraineAlarm.parse(body, AppLanguage.UK, at.plusSeconds(70))!!.active)
        assertNull(UkraineAlarm.parse(body, AppLanguage.UK, at.plusSeconds(600)))
    }

    /** Прямой ответ API: вся страна массивом, тревоги района бывают внутри записи громады. */
    @Test
    fun directApiAnswer() {
        val kyiv = region("31", alert("31"))
        val s = UkraineAlarm.parseApi("[$kyiv,${region("1060", alert("1060", level = "Yellow"), alert("109"))}]", AppLanguage.UK)!!
        assertTrue(s.active)
        assertEquals("Полтавська територіальна громада", s.place)
        assertEquals(AlertLevel.RED, s.level)
        assertFalse(UkraineAlarm.parseApi("[$kyiv]", AppLanguage.UK)!!.active)
        assertNull(UkraineAlarm.parseApi("[]", AppLanguage.UK))
        assertNull(UkraineAlarm.parseApi("The number of requests in 1 minute has been exceeded.", AppLanguage.UK))
    }

    @Test
    fun notificationTexts() {
        val s = parse(region("109", alert("109", level = "Yellow")))!!
        assertEquals("У місті оголошено повітряну тривогу, 🟡 жовтий рівень небезпеки. Пройдіть у найближче укриття.", AlertTexts.notification(s, AppLanguage.UK))
        assertEquals("В городе объявлена воздушная тревога, 🟡 жёлтый уровень опасности. Пройдите в ближайшее укрытие.", AlertTexts.notification(s, AppLanguage.RU))
        assertEquals("Полтавский район", AlertTexts.place(s.place, AppLanguage.RU))
    }
}

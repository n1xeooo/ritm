package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UtilitiesTest {
    private val day = LocalDate.of(2026, 12, 31)
    private fun notice(vararg places: UtilityPlace, text: String = "", unparsed: Boolean = false, to: LocalDate? = null) =
        UtilityNotice("x", UtilityKind.WATER, text, null, day, to, null, places.toList(), unparsed)

    @Test
    fun streetsAreComparedByNameAndType() {
        assertTrue(Utilities.sameStreet("бульв. Б.Хмельницького", "бульв. Богдана Хмельницького"))
        assertTrue(Utilities.sameStreet("вул. Панаса Мирного", "Мирного"))
        assertTrue(Utilities.sameStreet("вул. Соборності", "вулиця Соборности"))
        assertTrue(Utilities.sameStreet("м. Полтава, вул. Старий Поділ", "вул. Старий Поділ"))
        assertTrue(Utilities.sameStreet("вул. Володимира В’язуна", "вул. Володимира В'язуна"))
        assertFalse(Utilities.sameStreet("пров. Бригадний", "вул. Бригадний"))
        assertFalse(Utilities.sameStreet("вул. Володимира Івасюка", "вул. Володимира Андрієвського"))
        assertFalse(Utilities.sameStreet("вул. М. Вавілова", "вул. Сергія Вавілова"))
        assertFalse(Utilities.sameStreet("", ""))
    }

    @Test
    fun housesIncludeCornersLettersAndRanges() {
        assertTrue(Utilities.sameHouse("28", "28/13"))
        assertTrue(Utilities.sameHouse("8а", "8-А"))
        assertTrue(Utilities.sameHouse("1/16", "1/16 (ліцей №13)"))
        assertTrue(Utilities.sameHouse("12", "10-16"))
        assertFalse(Utilities.sameHouse("8", "8А"))
        assertFalse(Utilities.sameHouse("1", "15"))
        assertFalse(Utilities.sameHouse("17", "10-16"))
    }

    @Test
    fun noticeTouchesMyAddress() {
        val n = notice(UtilityPlace("вул. Котляревського", listOf("15", "16")), UtilityPlace("вул. Джерельна", emptyList()))
        assertTrue(Utilities.touches(n, HomeAddress("вул. Котляревського", "15")))
        assertFalse(Utilities.touches(n, HomeAddress("вул. Котляревського", "17")))
        assertTrue(Utilities.touches(n, HomeAddress("вул. Котляревського", "")))
        assertTrue(Utilities.touches(n, HomeAddress("Джерельна", "4")))
        assertTrue(Utilities.touches(notice(), HomeAddress("вул. Будь-яка", "1")))
        // Сайт не разобрал улицы — это не «весь город».
        val raw = notice(text = "не буде води на Соборності", unparsed = true)
        assertTrue(Utilities.touches(raw, HomeAddress("вул. Соборності", "3")))
        assertFalse(Utilities.touches(raw, HomeAddress("вул. Джерельна", "3")))
    }

    @Test
    fun readsSiteAnswer() {
        val b = Utilities.parse("""{"at":"2026-12-31T12:00:00+02:00","failed":["gas"],"items":[
            {"id":"water:1","kind":"water","title":"t","text":"тест","url":"https://a.ua/b","published":"2026-12-31","from":"2026-12-31","to":null,"hours":null,"places":[{"street":"вул. Джерельна","houses":[]}]},
            {"id":"heat:2","kind":"heat","text":"","url":"javascript:1","published":"2026-12-30","from":"2026-12-30","to":"2027-01-02","hours":"9:00–17:00","places":[{"street":"вул. Полюсна","houses":["10","12"]}]},
            {"id":"old","kind":"gas","published":"2026-12-01","from":"2026-12-01","places":[]},
            {"id":"bad","kind":"internet","from":"2026-12-31"}]}""")
        assertEquals(listOf("water:1", "heat:2", "old"), b.notices.map { it.id })
        assertEquals(setOf("gas"), b.failed)
        assertEquals(null, b.notices[1].url)
        assertEquals(listOf("water:1", "heat:2"), Utilities.current(b, HomeAddress("вул. Джерельна", "1"), day).map { it.id })
        assertEquals("heat:2", Utilities.current(b, HomeAddress("вул. Полюсна", "12"), day).first().id)
        assertEquals("Сьогодні", Utilities.day(b.notices[0], AppLanguage.UK, day))
        assertEquals("30 грудня – 2 січня, 9:00–17:00", Utilities.day(b.notices[1], AppLanguage.UK, day))
        assertEquals("вул. Полюсна, 10, 12", Utilities.where(b.notices[1], AppLanguage.UK))
    }
}

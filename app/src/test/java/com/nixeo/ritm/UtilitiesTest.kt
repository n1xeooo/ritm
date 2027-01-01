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

    /** Настоящий ответ сайта от 01.01.2027. */
    @Test
    fun readsLiveAnswer() {
        val b = Utilities.parse("""{"at":"2027-01-01T17:50:52+02:00","failed":[],"items":[{"id":"water:timchasove-pripinennya-vodopostachannya1-192s440","kind":"water","title":"Тимчасове припинення водопостачання","text":"У зв’язку з ремонтом водопровідної мережі 31.12.2026 тимчасово припинено холодне водопостачання за адресами: * вул. Котляревського, 15, 16; * вул. Соборності, 25, 27, 28/13, 32.","url":"https://vodokanal.poltava.ua/uk/novini/timchasove-pripinennya-vodopostachannya1234567891011121314151617181920212223242526272829303132333435363738394041424344454647484950515253545556575859","published":"2026-12-31","from":"2026-12-31","to":null,"hours":null,"places":[{"street":"вул. Котляревського","houses":["15","16"]},{"street":"вул. Соборності","houses":["25","27","28/13","32"]}]}]}""")
        val n = b.notices.single()
        assertEquals(UtilityKind.WATER, n.kind)
        assertFalse(n.wholeCity)
        assertTrue(Utilities.touches(n, HomeAddress("вул. Соборності", "28")))
        assertFalse(Utilities.touches(n, HomeAddress("вул. Соборності", "26")))
        assertEquals(listOf(n), Utilities.current(b, null, day))
        assertTrue(Utilities.current(b, null, day.plusDays(1)).isEmpty())
    }

    @Test
    fun seenNoticeStaysSeen() {
        assertEquals(listOf("a", "b"), Utilities.remember(listOf("a"), listOf("b", "a")))
        assertEquals(200, Utilities.remember(List(200) { "$it" }, listOf("new")).size)
        assertTrue("new" in Utilities.remember(List(200) { "$it" }, listOf("new")))
    }
}

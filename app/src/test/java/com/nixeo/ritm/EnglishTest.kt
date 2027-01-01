package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EnglishTest {
    private val cyrillic = Regex("[А-Яа-яЁёІіЇїЄєҐґ]")
    private fun check(name: String, texts: List<String>) {
        val missing = texts.filter { it.isNotEmpty() && English[it] == null }
        assertTrue("$name без английского: $missing", missing.isEmpty())
    }

    @Test
    fun tablesAreTranslated() {
        check("афиша", EventKind.entries.map { it.uk })
        check("новости", NewsTopic.entries.map { it.uk })
        check("заведения", VenueKind.entries.flatMap { listOf(it.uk, it.oneUk) } + Venues.cuisine.values.map { it.second })
        check("товары", Prices.categories.map { it.uk } + Prices.basket.map { it.uk } + Prices.kinds.values.flatten().map { it.uk })
        check("маршруты", PoltavaRoutes.all.map { it.nameUk })
        check("фото", Season.entries.map { it.uk })
        check("что нового", WhatsNew.releases.flatMap { r -> r.items.map { it.uk } })
    }

    /** Закрытые списки (телефоны, справочник, помощь) и обычные надписи проверяем по исходникам. */
    @Test
    fun sourcesHaveNoBilingualLeftovers() {
        val dir = File("src/main/java/com/nixeo/ritm")
        val q = """"((?:[^"\\]|\\.)*)""""
        val phones = Regex("""Phone\($q, $q, $q(?:, $q, $q)?\)""").findAll(File(dir, "CityServices.kt").readText()).toList()
        assertTrue(phones.size > 10)
        check("телефоны", phones.flatMap { listOf(it.groupValues[2], it.groupValues[5]) })
        check("справочник", Regex("""[A-Z]+\("[a-z_]+", $q, $q\)""").findAll(File(dir, "CityServices.kt").readText()).map { it.groupValues[2] }.toList())
        val help = Regex("""Question\($q, $q,\s*$q,\s*$q\)""").findAll(File(dir, "PortalUi.kt").readText()).toList()
        assertEquals(8, help.size)
        check("помощь", help.flatMap { listOf(it.groupValues[2], it.groupValues[4]) })
        val two = Regex("""\btr?\(\s*$q\s*,\s*$q\s*\)""")
        val left = dir.walk().filter { it.extension == "kt" }.flatMap { f -> two.findAll(f.readText()).map { f.name + ": " + it.value } }.toList()
        assertTrue("две надписи без английской: $left", left.isEmpty())
    }

    @Test
    fun unitsAndDates() {
        assertEquals("36.90 UAH per l", AppLanguage.EN.units("36,90 грн за л"))
        assertEquals("500 g", AppLanguage.EN.units("500 г"))
        assertEquals("1.2 km", AppLanguage.EN.units("1,2 км"))
        assertEquals("36,90 грн за л", AppLanguage.UK.units("36,90 грн за л"))
        assertEquals("Mon-Fri 09:00-18:00; Sun closed", openingHours("Mo-Fr 09:00-18:00; Su off", AppLanguage.EN))
        assertEquals("SE", ForecastRepository.windSide(135, AppLanguage.EN))
        assertEquals(AppLanguage.EN, AppLanguage.fromSystem("en"))
        assertEquals(AppLanguage.UK, AppLanguage.fromSystem("pl"))
        assertFalse(cyrillic.containsMatchIn(AppLanguage.EN.tr("сайт «Ритму»", "сайт «Ритму»")))
    }
}

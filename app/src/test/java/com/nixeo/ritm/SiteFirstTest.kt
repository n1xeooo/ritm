package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Какой раздел сайта отдаёт то же, что источник. */
class SiteFirstTest {
    @Test
    fun knownSourcesGoThroughTheSite() {
        assertEquals("news/kolo", SiteFirst.route("https://kolo.news/rss"))
        assertEquals("gps/online", SiteFirst.route("https://gps.poltava.ua/online.json?time=1"))
        assertEquals("cinema", SiteFirst.route(MultiplexRepository.pageUrl(AppLanguage.UK)))
        assertNull(SiteFirst.route(MultiplexRepository.pageUrl(AppLanguage.RU))) // на сайте только украинская страница
        assertNull(SiteFirst.route("https://example.com/"))
    }

    @Test
    fun shopPagesKeepBranchAndPage() {
        assertEquals("search/silpo?q=%D1%87%D0%B0%D0%B9&branch=2&page=3", SiteFirst.route(Prices.searchUrl(Shop.SILPO, "чай", 3, 2)))
        assertEquals("search/metro?q=%D1%87%D0%B0%D0%B9&page=2", SiteFirst.route(Prices.searchUrl(Shop.METRO, "чай", 2)))
        assertEquals("goods/silpo?id=moloko-253&branch=1&page=1", SiteFirst.route(Prices.sectionUrl(Shop.SILPO, "moloko-253", 1, 1)))
        assertEquals("goods/metro?id=milk-metro&page=4", SiteFirst.route(Prices.sectionUrl(Shop.METRO, "milk-metro", 4)))
        val atb = Prices.sectionUrl(Shop.ATB, "398-moloko", 2)
        assertEquals("goods/atb?id=398-moloko&branch=2&page=2", SiteFirst.route(atb, mapOf("Cookie" to "nstore_id=960")))
        assertNull(SiteFirst.route(atb)) // без магазина ответ был бы не тот
    }

    @Test
    fun atbRowsFromTheSite() {
        val text = "#pages\t3\n/product/moloko\tМолоко 0,84 кг Ферма 2,5%\t48.90\t69.90\t/шт\tФерма\thttps://src.zakaz.atb/x.jpg\t0\n" +
            "/product/syr\tСир &quot;Гауда&quot;\t399.00\t\t/кг\t\t\t1\n" + "зламаний рядок"
        assertEquals(3, Prices.pages(Shop.ATB, text))
        val (milk, cheese) = Prices.read(Shop.ATB, text)
        assertEquals(48.90, milk.price, 0.001)
        assertEquals(69.90, milk.old!!, 0.001)
        assertTrue(milk.available)
        assertFalse(milk.kilo)
        assertEquals("Сир \"Гауда\"", cheese.title)
        assertTrue(cheese.kilo)
        assertFalse(cheese.available)
        assertNull(cheese.old)
    }
}

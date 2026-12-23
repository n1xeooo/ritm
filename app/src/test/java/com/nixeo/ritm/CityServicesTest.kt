package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

class CityServicesTest {
    private fun ms(s: String) = OffsetDateTime.parse(s).toInstant().toEpochMilli()
    private fun product(title: String, price: Double, shop: Shop = Shop.SILPO, brand: String = "", bundle: Int = 1) =
        Product(shop, title, price, "https://x/$title", brand = brand, bundle = bundle)

    @Test
    fun amountReadsPackages() {
        assertEquals(0.9, Prices.amountOf("Молоко 2,5% 900г", "кг")!!, 1e-9)
        assertEquals(4.5, Prices.amountOf("Вода 6х0,75л", "л")!!, 1e-9)
        assertEquals(1.0, Prices.amountOf("Яйця курячі С1 10 шт", "10 шт")!!, 1e-9)
        assertEquals(1.0, Prices.amountOf("Олія 920 г", "л", 0.92)!!, 1e-9)
        assertEquals(0.06, Prices.amountOf("Чай (30 ф/п x 2 г) Lipton", "кг")!!, 1e-9)
        assertEquals(0.05, Prices.amountOf("Чай чорний Lipton 2г*25шт", "кг")!!, 1e-9)
        assertNull(Prices.amountOf("Молоко 2,5%", "л"))
        // METRO: цена за упаковку из шести, если множителя в названии нет.
        assertEquals(4.5, Prices.priced(product("Вода 0,75л", 90.0, bundle = 6), "л", 1.0).amount!!, 1e-9)
        assertEquals(4.5, Prices.priced(product("Вода 6х0,75л", 90.0, bundle = 6), "л", 1.0).amount!!, 1e-9)
    }

    @Test
    fun sameProductIsFoundAcrossShops() {
        val a = Prices.priced(product("Молоко «Яготинське» 2,6% 900г", 50.0, brand = "Яготинське"), "л", 1.0)
        val b = Prices.priced(product("Молоко пастеризоване Яготинське 2,6% 900 г", 47.0, Shop.ATB, "Яготинське"), "л", 1.0)
        val other = Prices.priced(product("Молоко Яготинське 3,2% 900 г", 47.0, Shop.ATB, "Яготинське"), "л", 1.0)
        assertEquals(a.key, b.key)
        assertFalse(a.key == other.key)
    }

    @Test
    fun atbCardIsParsed() {
        val html = """<article class="catalog-item"><img src="https://img/1.jpg" class="catalog-item__img">
            <div class="catalog-item__title"><a href="/product/moloko">Молоко &quot;Своя лінія&quot; 900 г</a></div>
            <data value="41.90" class="product-price__top"></data><data value="50.00" class="product-price__bottom"></data>
            <span class="product-price__unit">/шт</span></article><article class="catalog-item catalog-item--not-available">
            <div class="catalog-item__title"><a href="/product/kava">Кaвa Nescafe 100 г</a></div><data value="90.00" class="product-price__top"></data></article>
            <a href="/catalog/398-moloko?page=2">2</a>"""
        val (p, gone) = Prices.read(Shop.ATB, html)
        // Раскупленное остаётся в списке, а латинские «двойники» букв заменены.
        assertTrue(p.available)
        assertFalse(gone.available)
        assertEquals("Кава Nescafe 100 г", gone.title)
        assertEquals(2, Prices.pages(Shop.ATB, html))
        assertEquals("Молоко \"Своя лінія\" 900 г", p.title)
        assertEquals(41.9, p.price, 1e-9)
        assertEquals(50.0, p.old!!, 1e-9)
        assertEquals("https://www.atbmarket.com/product/moloko", p.url)
        assertFalse(p.kilo)
    }

    @Test
    fun searchGuessesAndRanks() {
        assertEquals("Молоко", GoodsSearch.complete("молоко").word)
        assertEquals("Картопля", GoodsSearch.complete("картошка").word)
        assertEquals("Шоколад", GoodsSearch.complete("шокалад").word)
        assertFalse(GoodsSearch.complete("абракадабра").known)
        val stems = GoodsSearch.stems("яблука", open = false)
        assertEquals(3, GoodsSearch.rank(product("Яблуко Голден", 30.0), stems))
        assertEquals(0, GoodsSearch.rank(product("Банан", 30.0), stems))
        assertEquals(listOf("303-shokolad"), GoodsSearch.atbSections("шоколад"))
        assertTrue(GoodsTables.atb.size > 90)
    }

    @Test
    fun brandTypedInOtherAlphabetIsFound() {
        val lipton = product("Чай чорний Lipton Yellow Label", 60.0, brand = "Lipton")
        val graff = product("Чай чорний Graff", 50.0, brand = "Graff")
        val raw = mapOf(Shop.SILPO to listOf(graff, lipton))
        assertEquals(listOf(lipton.url), Prices.sift(raw, GoodsSearch.stems("чай ліптон", open = true), false).first.getValue(Shop.SILPO).map { it.url })
        assertEquals(GoodsSearch.sound("нескафе"), GoodsSearch.sound("nescafe"))
        // Слов запроса нет нигде — показываем ответ магазина, но не сравниваем его.
        val near = Prices.sift(raw, GoodsSearch.stems("щось інше", open = true), false)
        assertEquals(2, near.first.getValue(Shop.SILPO).size)
        assertTrue(near.first.getValue(Shop.SILPO).none { it.fits })
    }

    @Test
    fun categoryFlagsNeighboursInsteadOfHiding() {
        val milk = Prices.categories.first { it.id == "moloko" }
        assertTrue(milk.accepts("Молоко 2,5%"))
        assertFalse(milk.accepts("Молоко згущене"))
        assertTrue(milk.named("Молоко згущене"))
    }

    @Test
    fun eventsAreParsedAndMerged() {
        fun page(name: String, url: String, price: Int) = """<script type="application/ld+json">{"@type":"MusicEvent","name":"$name","url":"$url",
            "startDate":"2027-01-08T20:00:00+02:00","image":{"url":"https://i/1.jpg"},"location":{"name":"Театр"},"offers":{"lowPrice":"$price"}}</script>"""
        val a = EventsRepository.parse(page("ТНМК «Новий вертеп»", "https://a/1", 500), "A")
        val b = EventsRepository.parse(page("ТНМК. Новий вертеп", "https://b/1", 400), "B")
        val e = EventsRepository.merge(a + b).single()
        assertEquals(ms("2027-01-08T20:00:00+02:00"), e.atMs)
        assertEquals(400, e.price)
        assertEquals(listOf("A", "B"), e.links.map { it.first })
        assertTrue(EventsRepository.parse(page("X", "javascript:alert(1)", 1), "A").isEmpty())
    }

    @Test
    fun rssKeepsUkrainianAndFixesKoloTime() {
        val now = ms("2026-12-23T21:00:00+02:00")
        val rss = """<rss><channel><item><title>Графік відключень світла</title><link>https://kolo.news/1</link><category>Суспільство</category>
            <pubDate>Wed, 23 Dec 2026 20:13:00 +0300</pubDate></item>
            <item><title>Only English</title><link>https://kolo.news/2</link><pubDate>Wed, 23 Dec 2026 20:13:00 +0300</pubDate></item></channel></rss>"""
        val item = NewsFeed.parseRss(rss, NewsFeed.KOLO, now).single()
        assertEquals(NewsTopic.LIGHT, item.topic)
        // «Хвиля»: английский заголовок ленты заменяется украинским с главной.
        val titles = NewsFeed.parseTitles("""<a href="/2"><div><img></div></a><a href="https://kolo.news/2"><h3>Дамбу відремонтували на дорозі</h3></a>""", "https://kolo.news/")
        assertEquals(listOf("Графік відключень світла", "Дамбу відремонтували на дорозі"), NewsFeed.parseRss(rss, "x", now, titles).map { it.item.title })
        assertEquals(Instant.parse("2026-12-23T18:13:00Z").toEpochMilli(), item.item.publishedAtMs)
    }

    @Test
    fun statsCountHoursAndRankQueues() {
        val d1 = LocalDate.of(2026, 12, 21)
        val d2 = d1.plusDays(1)
        fun off(n: Int) = List(48) { it < n }
        val history = mapOf(d1 to ALL_QUEUES.associateWith { off(if (it == "1.1") 4 else 8) }, d2 to mapOf("1.1" to off(8)))
        assertEquals(history, history.mapValues { LightHistory.decode(LightHistory.encode(it.value)) })
        val s = lightStats(history, listOf(d1, d2, d2.plusDays(1)), "1.1")!!
        assertEquals(3f, s.average, 1e-6f)
        assertEquals(d2 to 4f, s.worst)
        assertEquals(2, s.known)
        assertNull(s.days.last().second)
        assertEquals(1f, s.byHour[0], 1e-6f)
        assertEquals(0.5f, s.byHour[3], 1e-6f)
        assertEquals("1.1" to 2f, s.ranking.first())
        assertNull(lightStats(emptyMap(), listOf(d1), "1.1"))
    }

    @Test
    fun scheduleForAnotherDateIsRejected() {
        assertTrue(PoeSchedule.isFor("на 8 грудня 2026 року", LocalDate.of(2026, 12, 8)))
        assertFalse(PoeSchedule.isFor("на 8 грудня 2026 року", LocalDate.of(2026, 12, 9)))
    }

    @Test
    fun directoryFormatsPhonesAndHours() {
        assertEquals("(0532) 52-25-26", formatPhone("0532522526"))
        assertEquals("0 800 205 035", formatPhone("0800205035"))
        assertEquals("097 202 02 07", formatPhone("0972020207"))
        assertEquals("Пн-Пт 08:00-18:00; Нд зачинено", openingHours("Mo-Fr 08:00-18:00; Su off", AppLanguage.UK))
    }
}

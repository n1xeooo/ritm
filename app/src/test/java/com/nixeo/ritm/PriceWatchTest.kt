package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceWatchTest {
    private val milk = BasketItem("Молоко")
    private val day = 20_000L

    private fun history(vararg days: Map<Shop, Double>, item: BasketItem = milk): Map<Shop, PriceLine> =
        days.foldIndexed(emptyMap()) { i, h, p -> PriceHistory.add(h, item, p, day + i, replace = true) }

    @Test
    fun noticesRealDrop() {
        val d = PriceHistory.drop(history(mapOf(Shop.ATB to 42.0, Shop.SILPO to 45.0), mapOf(Shop.ATB to 42.0, Shop.SILPO to 36.0)), day + 1)!!
        assertEquals(42.0, d.was, 1e-9)
        assertEquals(36.0, d.now, 1e-9)
        assertEquals(Shop.SILPO, d.shop)
        // Копейки и первый день — не новость.
        assertNull(PriceHistory.drop(history(mapOf(Shop.ATB to 42.0), mapOf(Shop.ATB to 41.5)), day + 1))
        assertNull(PriceHistory.drop(history(mapOf(Shop.ATB to 42.0)), day))
    }

    @Test
    fun silentShopIsNotADrop() {
        // АТБ день молчал и вернулся с той же ценой.
        val h = history(mapOf(Shop.ATB to 36.0, Shop.METRO to 50.0), mapOf(Shop.METRO to 50.0), mapOf(Shop.ATB to 36.0, Shop.METRO to 50.0))
        assertNull(PriceHistory.drop(h, day + 2))
        assertEquals(listOf(36.0, 36.0, 36.0), PriceHistory.daily(h).map { it.second })
        // Магазин ответил впервые.
        assertNull(PriceHistory.drop(history(mapOf(Shop.METRO to 50.0), mapOf(Shop.METRO to 50.0, Shop.ATB to 36.0)), day + 1))
        // Качели: эта цена уже была позавчера.
        assertNull(PriceHistory.drop(history(mapOf(Shop.ATB to 36.0), mapOf(Shop.ATB to 42.0), mapOf(Shop.ATB to 36.0)), day + 2))
    }

    @Test
    fun anotherPickStartsOver() {
        val other = milk.copy(pick = mapOf(Shop.ATB to "https://a/b"))
        val h = PriceHistory.add(history(mapOf(Shop.ATB to 42.0)), other, mapOf(Shop.ATB to 20.0), day + 1, replace = true)
        assertNull(PriceHistory.drop(h, day + 1))
        assertEquals(1, PriceHistory.daily(h).size)
    }

    @Test
    fun screenKeepsFirstPriceOfDayAndMonthIsTrimmed() {
        val h = history(mapOf(Shop.ATB to 42.0))
        assertEquals(42.0, PriceHistory.add(h, milk, mapOf(Shop.ATB to 30.0), day, replace = false).getValue(Shop.ATB).days.getValue(day), 1e-9)
        assertTrue(PriceHistory.add(h, milk, emptyMap(), day + PriceHistory.KEEP_DAYS, replace = true).isEmpty())
    }

    @Test
    fun comparesOnlyTheSameProduct() {
        fun p(url: String, price: Double, amount: Double, key: String? = null) = Product(Shop.ATB, "x", price, url, unit = "л", amount = amount, key = key)
        assertEquals(41.0, PriceHistory.price(milk, p("a", 36.9, 0.9))!!, 1e-9)
        val coffee = BasketItem("q:a", "jacobs", "Jacobs", "k", 0.25, "кг", pick = mapOf(Shop.SILPO to "a"))
        assertEquals(200.0, PriceHistory.price(coffee, p("a", 200.0, 0.25))!!, 1e-9)
        assertEquals(190.0, PriceHistory.price(coffee, p("b", 190.0, 0.25, "k"))!!, 1e-9)
        assertNull(PriceHistory.price(coffee, p("c", 90.0, 0.1)))
        assertNull(PriceHistory.price(milk, p("a", 36.9, 0.9).copy(available = false)))
    }

    @Test
    fun savedHistoryComesBack() {
        val h = mapOf("Молоко" to history(mapOf(Shop.ATB to 42.5), mapOf(Shop.ATB to 40.0, Shop.METRO to 39.0)))
        val back = PriceHistory.decode(PriceHistory.encode(h)).getValue("Молоко")
        assertEquals(PriceHistory.daily(h.getValue("Молоко")), PriceHistory.daily(back))
        assertTrue(PriceHistory.decode("зламано").isEmpty())
    }

    @Test
    fun messageNamesProductPriceAndShop() {
        val one = PriceWorker.message(listOf(milk to PriceDrop(42.0, 36.0, Shop.ATB)), AppLanguage.UK)
        assertEquals("Подешевшало: Молоко" to "36,00 грн за 1 л, було 42,00 · АТБ", one)
        val two = PriceWorker.message(listOf(milk to PriceDrop(42.0, 39.0, Shop.ATB), BasketItem("Цукор") to PriceDrop(40.0, 20.0, Shop.METRO)), AppLanguage.UK)
        assertTrue(two.second.startsWith("Цукор"))
    }

    @Test
    fun lightCardShrinksOnlyOnQuietDays() {
        val on = List(SLOTS_PER_DAY) { SlotState.ON }
        val out = on.toMutableList().also { it[40] = SlotState.OUT }
        assertTrue(quietDays(on, null))
        assertTrue(quietDays(on, on))
        assertFalse(quietDays(out, null))
        assertFalse(quietDays(on, out))
        assertFalse(quietDays(on.toMutableList().also { it[3] = SlotState.MAYBE }, null))
    }
}

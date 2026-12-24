package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BasketTest {
    private fun p(shop: Shop, title: String, price: Double, amount: Double?, unit: String = "л", key: String? = null, there: Boolean = true, kilo: Boolean = false) =
        Product(shop, title, price, "$shop/$title", unit = unit, amount = amount, key = key, available = there, kilo = kilo)

    private fun group(unit: String, vararg list: Pair<Shop, List<Product>?>) = PriceGroup(unit, 5.0).apply { list.forEach { (s, l) -> shops[s] = l } }

    private val milk = group("л",
        Shop.SILPO to listOf(p(Shop.SILPO, "Молоко мале", 10.0, 0.2), p(Shop.SILPO, "Молоко 900", 36.9, 0.9), p(Shop.SILPO, "Молоко дороге", 60.0, 1.0)),
        Shop.ATB to null
    )
    private val item = BasketItem("Молоко")

    @Test
    fun takesNearSizeNotTheTinyOne() {
        // 200 г дешевле за литр не бывает «литром молока»: берём 900 г.
        assertEquals("Молоко 900", (Basket.choose(item, milk, Shop.SILPO) as Choice.Take).product.title)
        assertEquals(Choice.Failed, Basket.choose(item, milk, Shop.ATB))
        assertEquals(Choice.Wait, Basket.choose(item, milk, Shop.METRO))
        assertEquals(Choice.Wait, Basket.choose(item, null, Shop.METRO))
        val mine = item.copy(pick = mapOf(Shop.SILPO to "SILPO/Молоко мале"))
        val got = Basket.choose(mine, milk, Shop.SILPO) as Choice.Take
        assertEquals("Молоко мале", got.product.title)
        assertTrue(got.other)
    }

    @Test
    fun sameProductIsRecognisedByKey() {
        val g = group("кг", Shop.METRO to listOf(p(Shop.METRO, "Кава інша", 100.0, 0.25, "кг"), p(Shop.METRO, "Jacobs", 200.0, 0.25, "кг", key = "jacobs")))
        val r = BasketItem("q:x", "Jacobs", "Кава Jacobs", "jacobs", 0.25, "кг")
        assertEquals("Jacobs", (Basket.choose(r, g, Shop.METRO) as Choice.Take).product.title)
    }

    @Test
    fun weighedGoodsCostByNeededAmount() {
        assertEquals(12.0, Basket.cost(BasketItem("Хліб", qty = 2), p(Shop.ATB, "Хліб ваговий", 12.0, 1.0, "кг", kilo = true)), 1e-9)
        assertEquals(73.8, Basket.cost(item.copy(qty = 2), p(Shop.ATB, "Молоко", 36.9, 0.9)), 1e-9)
    }

    @Test
    fun totalComparesOnlyWhatIsEverywhere() {
        fun row(id: String, vararg price: Double?) = BasketRow(BasketItem(id), Shop.entries.mapIndexed { i, s -> price[i]?.let { Choice.Take(p(s, id, it, 1.0)) } ?: Choice.None })
        val t = Basket.total(listOf(row("Молоко", 40.0, 45.0, 50.0), row("Олія", 90.0, 80.0, 85.0), row("Цукор", 30.0, null, 10.0)))
        assertEquals(listOf(160.0, 125.0, 145.0), t.sums)
        assertEquals(listOf(3, 2, 3), t.found)
        assertEquals(2, t.common)
        assertEquals(1, t.winner) // 130, 125, 135
        assertEquals(10.0, t.difference, 1e-9)
        assertEquals(40.0 + 80.0 + 10.0, t.mixed, 1e-9)
        assertEquals(-1, Basket.total(emptyList()).winner)
    }

    @Test
    fun savedListComesBack() {
        val list = listOf(item.copy(qty = 3), BasketItem("q:u", "йогурт", "Йогурт «Чудо», 270г", "k", 0.27, "кг", 2, mapOf(Shop.ATB to "https://a/b")))
        assertEquals(list, Basket.decode(Basket.encode(list)))
        assertEquals(emptyList<BasketItem>(), Basket.decode("зламано"))
        assertEquals(emptyList<BasketItem>(), Basket.decode("[{\"id\":\"Невідоме\"}]"))
    }
}

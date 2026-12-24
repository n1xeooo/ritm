package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Test

class CardOrderTest {
    @Test
    fun normalizeKeepsSavedOrderAndAddsMissing() {
        // Недостающее встаёт на своё обычное место, убранные и неизвестные плитки выкидываются.
        val saved = listOf("transport", "old", "services", "grid", "services")
        assertEquals(listOf("alert", "services"), CardOrder.normalize(OrderArea.CITY, saved))
        // Обновились с 1.3.4d, где порядок меняли: фото — сверху, остальное как было.
        assertEquals(
            listOf("welcome", "hero", "city_now", "prices", "phones"),
            CardOrder.normalize(OrderArea.HOME, listOf("currency", "hero", "city_now", "news"))
        )
        assertEquals(OrderArea.NOW.defaults, CardOrder.normalize(OrderArea.NOW, emptyList()))
    }

    @Test
    fun hidingKeepsLightCardAndAtLeastOneTile() {
        assertEquals(setOf("phones"), CardOrder.cleanHidden(OrderArea.HOME, listOf("hero", "phones", "currency", "")))
        assertEquals(setOf("alert"), CardOrder.cleanHidden(OrderArea.CITY, listOf("services", "alert")))
        // Последнюю видимую плитку спрятать нельзя.
        assertEquals(setOf("weather", "air", "alert"), CardOrder.cleanHidden(OrderArea.NOW, OrderArea.NOW.defaults))
    }

    @Test
    fun skyFollowsWeatherAndSeason() {
        assertEquals(Fall.RAIN, fallFor(SkyMode.AUTO, 61, 12))
        assertEquals(Fall.SNOW, fallFor(SkyMode.AUTO, 73, 3))
        assertEquals(Fall.SNOW, fallFor(SkyMode.AUTO, null, 1))
        assertEquals(Fall.NONE, fallFor(SkyMode.AUTO, 3, 7))
        assertEquals(Fall.NONE, fallFor(SkyMode.OFF, 73, 1))
    }

    @Test
    fun branchesMergePrefersAvailableThenCheaper() {
        fun p(url: String, price: Double, there: Boolean) = Product(Shop.SILPO, "Молоко", price, url, available = there)
        val got = Prices.mergeBranches(listOf(
            listOf(p("a", 50.0, true), p("b", 10.0, false)),
            listOf(p("a", 45.0, true), p("b", 30.0, true), p("c", 5.0, false)),
            listOf(p("a", 40.0, false))
        ))
        assertEquals(listOf("a" to 45.0, "b" to 30.0, "c" to 5.0), got.map { it.url to it.price })
    }

    @Test
    fun moveShiftsOneStepAndStopsAtEdges() {
        val order = listOf("hero", "city_now", "currency")
        assertEquals(listOf("city_now", "hero", "currency"), CardOrder.move(order, "city_now", -1))
        assertEquals(order, CardOrder.move(order, "hero", -1))
        assertEquals(order, CardOrder.move(order, "currency", +1))
        assertEquals(listOf("hero", "currency", "city_now"), CardOrder.move(order, "city_now", +1))
    }
}

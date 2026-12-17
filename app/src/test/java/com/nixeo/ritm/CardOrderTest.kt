package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Test

class CardOrderTest {
    @Test
    fun normalizeKeepsSavedOrderAndAddsMissing() {
        // «cinema» и неизвестная «old» не сохранены/лишние: неизвестное выкидывается, недостающее — в конец.
        val saved = listOf("transport", "old", "alert", "transport")
        assertEquals(
            listOf("transport", "alert", "grid", "places", "shelters", "cinema"),
            CardOrder.normalize(OrderArea.CITY, saved)
        )
        assertEquals(OrderArea.NOW.defaults, CardOrder.normalize(OrderArea.NOW, emptyList()))
    }

    @Test
    fun moveShiftsOneStepAndStopsAtEdges() {
        val order = OrderArea.HOME.defaults
        assertEquals(listOf("city_now", "hero", "currency", "news"), CardOrder.move(order, "city_now", -1))
        assertEquals(order, CardOrder.move(order, "hero", -1))
        assertEquals(order, CardOrder.move(order, "news", +1))
        assertEquals(listOf("hero", "city_now", "news", "currency"), CardOrder.move(order, "currency", +1))
    }
}

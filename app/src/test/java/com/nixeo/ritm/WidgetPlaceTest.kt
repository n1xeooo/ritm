package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetPlaceTest {
    @Test
    fun queueIsNotRepeated() {
        assertEquals("Моя 3.1", widgetPlace("Моя 3.1", "3.1", "Черга"))
        assertEquals("Дім · 5.2", widgetPlace("Дім", "5.2", "Черга"))
        assertEquals("Черга 5.2", widgetPlace(null, "5.2", "Черга"))
    }
}

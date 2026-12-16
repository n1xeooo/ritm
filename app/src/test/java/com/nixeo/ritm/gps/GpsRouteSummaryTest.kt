package com.nixeo.ritm.gps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsRouteSummaryTest {

    // Реальный ответ online.json: массив сводок по маршрутам (ночью все online = 0)
    private val summaries = """
[{"route":"1","type":"trol","online":0},{"route":"15","type":"trol","online":0},{"route":"21","type":"bus","online":0},{"route":null,"type":null,"online":0},{"route":"new","type":"bus","online":0}]
""".trimIndent()

    @Test
    fun parsesRouteSummaryArray() {
        val routes = GpsOnlineParser.parseRouteSummaries(summaries)
        // записи с route = null отбрасываются
        assertEquals(listOf("1", "15", "21", "new"), routes.map { it.route })
        assertEquals("trol", routes.first().type)
        assertEquals(0, routes.sumOf { it.online })
    }

    @Test
    fun arrayDoesNotThrowInVehicleParser() {
        // раньше здесь было исключение JSONArray → JSONObject
        val cars = GpsOnlineParser.parse(summaries, nowEpochSec = 1797370000L)
        assertTrue(cars.isEmpty())
    }
}

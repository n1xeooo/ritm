package com.nixeo.ritm.gps

import com.nixeo.ritm.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class GpsHelpersTest {

    @Test
    fun filtersCarsByQueryAndMovement() {
        val cars = listOf(
            GpsOnlineParser.Car("155_pt", "155", 1, LatLng(49.58, 34.55), 25.0, 90.0, 100L),
            GpsOnlineParser.Car("158_pt", "158", 2, LatLng(49.59, 34.54), 0.5, 0.0, 100L),
            GpsOnlineParser.Car("212_bus", "212", 3, LatLng(49.57, 34.53), 18.0, 180.0, 100L)
        )

        assertEquals(listOf(1, 3), GpsOnlineParser.filterCars(cars, "", onlyMoving = true).map { it.carId })
        assertEquals(listOf(2), GpsOnlineParser.filterCars(cars, "158", onlyMoving = false).map { it.carId })
    }

    @Test
    fun sortsRoutesWithOnlineFirstAndNumericOrder() {
        val routes = listOf(
            GpsOnlineParser.RouteSummary("15", "trol", 0),
            GpsOnlineParser.RouteSummary("2", "trol", 3),
            GpsOnlineParser.RouteSummary("10", "bus", 5),
            GpsOnlineParser.RouteSummary("1", "trol", 0)
        )

        val sorted = GpsOnlineParser.filterAndSortRoutes(routes, "")
        assertEquals(listOf("10", "2", "1", "15"), sorted.map { it.route })
    }

    @Test
    fun formatsCompassDirections() {
        assertEquals("С · 0°", GpsOnlineParser.compassLabel(0.0, AppLanguage.RU))
        assertEquals("Сх · 90°", GpsOnlineParser.compassLabel(90.0, AppLanguage.UK))
        assertEquals("ЮЗ · 225°", GpsOnlineParser.compassLabel(225.0, AppLanguage.RU))
    }
}

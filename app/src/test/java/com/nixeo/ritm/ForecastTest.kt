package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ForecastTest {
    private val body = """{"current":{"temperature_2m":1.7,"apparent_temperature":-1.6,"weather_code":3,"is_day":0,"wind_speed_10m":2.36,
        "wind_direction_10m":144,"relative_humidity_2m":92,"surface_pressure":1006.1},
        "hourly":{"time":["2026-12-24T00:00","2026-12-24T01:00"],"temperature_2m":[1.7,null],"weather_code":[3,3],"precipitation_probability":[null,5],"is_day":[0,0]},
        "daily":{"time":["2026-12-24","2026-12-25"],"weather_code":[71,3],"temperature_2m_max":[2.1,null],"temperature_2m_min":[-3.0,-4.0],
        "precipitation_sum":[1.2,0],"sunrise":["2026-12-24T07:31","2026-12-25T07:32"],"sunset":["2026-12-24T15:39","2026-12-25T15:40"]}}"""

    @Test
    fun parsesAndSkipsEmptyTail() {
        val f = ForecastRepository.parse(body, 5L)!!
        assertEquals(755, f.now.pressureMm)
        assertNull(f.now.gusts)
        assertEquals(1, f.hours.size)
        assertNull(f.hours[0].rainChance)
        assertEquals(false, f.hours[0].day)
        assertEquals(listOf(LocalDate.of(2026, 12, 24)), f.days.map { it.date })
        assertEquals(7, f.days[0].sunrise!!.hour)
        assertNull(f.days[0].uv)
        assertNull(ForecastRepository.parse("<html>", 5L))
    }

    @Test
    fun windSides() {
        assertEquals("Пн", ForecastRepository.windSide(0, AppLanguage.UK))
        assertEquals("Пн", ForecastRepository.windSide(350, AppLanguage.UK))
        assertEquals("ПдСх", ForecastRepository.windSide(144, AppLanguage.UK))
    }
}

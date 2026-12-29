package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ответы Open-Meteo (current) — погода и европейский индекс качества воздуха. */
class WeatherParserTest {

    @Test
    fun parsesWeatherAndAir() {
        val weather = """{"current":{"time":"2026-12-16T15:00","temperature_2m":-3.4,"apparent_temperature":-7.9,"weather_code":3,"wind_speed_10m":12.5}}"""
        val air = """{"current":{"time":"2026-12-16T15:00","european_aqi":52}}"""
        val w = WeatherRepository.parse(weather, air, 1L)!!
        assertEquals(-3.4, w.tempC, 1e-9)
        assertEquals(-7.9, w.feelsC!!, 1e-9)
        assertEquals(3, w.code)
        assertEquals(52, w.aqi)
    }

    @Test
    fun airIsOptional() {
        val weather = """{"current":{"temperature_2m":1.0,"weather_code":0}}"""
        val w = WeatherRepository.parse(weather, null, 1L)!!
        assertNull(w.aqi)
        assertNull(w.feelsC)
    }

    /** С сайта «Ритма» ветер приходит в м/с. */
    @Test
    fun windFromSiteIsConverted() {
        val w = WeatherRepository.parse("""{"current_units":{"wind_speed_10m":"m/s"},"current":{"temperature_2m":1.0,"wind_speed_10m":5.0}}""", null, 1L)!!
        org.junit.Assert.assertEquals(18.0, w.windKmh!!, 0.001)
    }
}

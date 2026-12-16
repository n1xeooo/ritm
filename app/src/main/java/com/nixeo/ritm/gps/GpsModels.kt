package com.nixeo.ritm.gps

/** Чистые модели транспорта. Не зависят от формата ответа gps.poltava.ua. */

data class LatLng(val lat: Double, val lon: Double)

enum class VehicleKind(val label: String) {
    TROLLEYBUS("Троллейбус"),
    BUS("Автобус"),
    MINIBUS("Маршрутка"),
    OTHER("Транспорт")
}

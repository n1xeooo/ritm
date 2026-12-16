package com.nixeo.ritm.gps

import com.nixeo.ritm.AppLanguage
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.math.roundToInt

/**
 * Разбор ответов gps.poltava.ua.
 *
 * Два известных формата:
 *  1) Сводка по маршрутам (массив): [{"route":"15","type":"trol","online":0}, ...]
 *     Это то, что реально вернул online.json.
 *  2) Список машин: {"rows":[{"CarName":"155_pt","X":49.59,"Y":34.53,"Timestamp":...,"speed":0,"Dir":0}, ...]}
 *     X = широта, Y = долгота, X=Y=10000 — нет GPS-фикса, Timestamp — Unix-секунды.
 *
 * Номера маршрута в формате 2 нет: принадлежность к маршруту придётся брать из других файлов.
 */
object GpsOnlineParser {

    private const val NO_FIX = 10000.0
    private val POLTAVA_LAT = 49.3..49.8
    private val POLTAVA_LON = 34.3..34.8

    data class Car(
        val carName: String,
        val boardNumber: String,
        val carId: Int,
        val position: LatLng,
        val speedKmh: Double,
        val headingDeg: Double?,
        val reportedAtEpochSec: Long
    )

    data class RouteSummary(
        val route: String,
        val type: String,
        val online: Int
    )

    /** Возвращает машины с валидированными координатами. Для массива сводок и неизвестного формата — пусто. */
    fun parse(json: String, nowEpochSec: Long, maxAgeSec: Long = 15 * 60): List<Car> {
        val root = JSONTokener(json).nextValue() as? JSONObject ?: return emptyList()
        val rows = root.optJSONArray("rows") ?: return emptyList()
        val out = ArrayList<Car>(rows.length())
        for (i in 0 until rows.length()) {
            val o = rows.optJSONObject(i) ?: continue

            val lat = o.optDouble("X", NO_FIX)
            val lon = o.optDouble("Y", NO_FIX)
            if (lat >= NO_FIX || lon >= NO_FIX) continue
            if (lat !in POLTAVA_LAT || lon !in POLTAVA_LON) continue

            val ts = o.optDouble("Timestamp", 0.0).toLong()
            if (ts <= 0L || nowEpochSec - ts > maxAgeSec) continue

            val name = o.optString("CarName")
            out += Car(
                carName = name,
                boardNumber = name.substringBefore('_'),
                carId = o.optInt("CarId"),
                position = LatLng(lat, lon),
                speedKmh = o.optDouble("speed", 0.0),
                headingDeg = if (o.has("Dir")) o.optDouble("Dir") else null,
                reportedAtEpochSec = ts
            )
        }
        return out
    }

    /** Сводка по маршрутам. Для объекта с машинами и неизвестного формата — пусто. */
    fun parseRouteSummaries(json: String): List<RouteSummary> {
        val arr = JSONTokener(json).nextValue() as? JSONArray ?: return emptyList()
        val out = ArrayList<RouteSummary>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val route = o.optString("route", "")
            if (route.isBlank() || route == "null") continue
            out += RouteSummary(
                route = route,
                type = o.optString("type", ""),
                online = o.optInt("online", 0)
            )
        }
        return out
    }

    fun vehicleKindOf(type: String): VehicleKind = when (type.lowercase()) {
        "trol", "trolley", "trolleybus" -> VehicleKind.TROLLEYBUS
        "bus", "autobus" -> VehicleKind.BUS
        "mini", "minibus", "marsh" -> VehicleKind.MINIBUS
        else -> VehicleKind.OTHER
    }

    fun vehicleKindLabel(kind: VehicleKind, lang: AppLanguage): String = when (kind) {
        VehicleKind.TROLLEYBUS -> lang.tr(kind.label, "Тролейбус", "Trolleybus", "Oberleitungsbus", "トロリーバス", "ترولي باص", "טרוליבוס")
        VehicleKind.BUS -> lang.tr(kind.label, "Автобус", "Bus", "Bus", "バス", "حافلة", "אוטובוס")
        VehicleKind.MINIBUS -> lang.tr(kind.label, "Маршрутка", "Minibus", "Kleinbus", "ミニバス", "حافلة صغيرة", "מונית שירות")
        VehicleKind.OTHER -> lang.tr(kind.label, "Транспорт", "Vehicle", "Fahrzeug", "車両", "مركبة", "רכב")
    }

    fun compassLabel(headingDeg: Double?, lang: AppLanguage): String? {
        val deg = headingDeg ?: return null
        val norm = ((deg % 360.0) + 360.0) % 360.0
        val idx = ((norm / 45.0).roundToInt()) % 8
        val dirs = when (lang) {
            AppLanguage.UK -> listOf("Пн", "ПнСх", "Сх", "ПдСх", "Пд", "ПдЗх", "Зх", "ПнЗх")
            AppLanguage.RU -> listOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
            AppLanguage.DE -> listOf("N", "NO", "O", "SO", "S", "SW", "W", "NW")
            AppLanguage.JA -> listOf("北", "北東", "東", "南東", "南", "南西", "西", "北西")
            AppLanguage.AR -> listOf("شمال", "شمال شرق", "شرق", "جنوب شرق", "جنوب", "جنوب غرب", "غرب", "شمال غرب")
            AppLanguage.HE -> listOf("צפון", "צפון־מזרח", "מזרח", "דרום־מזרח", "דרום", "דרום־מערב", "מערב", "צפון־מערב")
            AppLanguage.EN -> listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        }
        return "${dirs[idx]} · ${norm.roundToInt()}°"
    }

    fun filterCars(cars: List<Car>, query: String, onlyMoving: Boolean): List<Car> {
        val q = query.trim().lowercase()
        return cars.filter { car ->
            val matchesMovement = !onlyMoving || car.speedKmh > 2.0
            val matchesQuery = q.isEmpty() ||
                car.boardNumber.lowercase().contains(q) ||
                car.carName.lowercase().contains(q)
            matchesMovement && matchesQuery
        }
    }

    fun filterAndSortRoutes(routes: List<RouteSummary>, query: String): List<RouteSummary> {
        val q = query.trim().lowercase()
        return routes
            .filter { q.isEmpty() || it.route.lowercase().contains(q) || it.type.lowercase().contains(q) }
            .sortedWith(
                compareByDescending<RouteSummary> { it.online > 0 }
                    .thenByDescending { it.online }
                    .thenBy { it.route.filter(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE }
                    .thenBy { it.route }
            )
    }
}


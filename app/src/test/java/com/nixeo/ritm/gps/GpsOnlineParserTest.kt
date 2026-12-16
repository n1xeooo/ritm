package com.nixeo.ritm.gps

import org.junit.Assert.assertEquals
import org.junit.Test

class GpsOnlineParserTest {

    // Образец из gps.poltava.ua/online.json (9 записей)
    private val sample = """
{"rows":[{"CarName":"123_pt","CarId":98,"X":10000,"Y":10000,"pX":10000,"pY":10000,"Dir":0,"speed":0,"Timestamp":1797367985,"iconid":2241,"inzone":"f","online":"f","color":"blue"},{"CarName":"160_pt","CarId":114,"X":10000,"Y":10000,"pX":10000,"pY":10000,"Dir":0,"speed":0,"Timestamp":1797365850,"iconid":2241,"inzone":"f","online":"f","color":"blue"},{"CarName":"158_pt","CarId":38,"X":10000,"Y":10000,"pX":10000,"pY":10000,"Dir":134,"speed":0,"Timestamp":1797345414,"iconid":2241,"inzone":"f","online":"f","color":"blue"},{"CarName":"155_pt","CarId":11,"X":49.599283300000003,"Y":34.531246600000003,"pX":49.599276600000003,"pY":34.531248300000001,"Dir":0,"speed":0,"Timestamp":1797368812,"iconid":2241,"inzone":"t","online":"t","color":"blue"},{"CarName":"153_pt","CarId":76,"X":49.575446599999999,"Y":34.536785000000002,"pX":49.57573,"pY":34.536791600000001,"Dir":184,"speed":20,"Timestamp":1797140326,"iconid":2241,"inzone":"f","online":"f","color":"blue"},{"CarName":"135_pt","CarId":25,"X":10000,"Y":10000,"pX":10000,"pY":10000,"Dir":0,"speed":0,"Timestamp":1797367319,"iconid":2241,"inzone":"f","online":"f","color":"blue"},{"CarName":"132_pt","CarId":92,"X":10000,"Y":10000,"pX":10000,"pY":10000,"Dir":214,"speed":0,"Timestamp":1797368544,"iconid":2241,"inzone":"f","online":"t","color":"blue"},{"CarName":"142_pt","CarId":16,"X":10000,"Y":10000,"pX":10000,"pY":10000,"Dir":154,"speed":0,"Timestamp":1797269227,"iconid":2241,"inzone":"f","online":"f","color":"blue"},{"CarName":"166_pt","CarId":34,"X":10000,"Y":10000,"pX":10000,"pY":10000,"Dir":0,"speed":0,"Timestamp":1797367966.01,"iconid":2241,"inzone":"f","online":"f","color":"blue"}]}
""".trimIndent()

    @Test
    fun keepsOnlyFreshCarsWithRealFix() {
        // now ≈ метка времени из URL запроса (1797369498904 мс)
        val cars = GpsOnlineParser.parse(sample, nowEpochSec = 1797369498L)

        assertEquals(listOf("155_pt"), cars.map { it.carName })
        val car = cars.single()
        assertEquals("155", car.boardNumber)
        assertEquals(11, car.carId)
        assertEquals(49.5992833, car.position.lat, 1e-6)
        assertEquals(34.5312466, car.position.lon, 1e-6)
        assertEquals(0.0, car.speedKmh, 1e-9)
    }

    @Test
    fun staleCarWithFixIsDropped() {
        // 153_pt имеет координаты, но метка времени двумя днями старше
        val cars = GpsOnlineParser.parse(sample, nowEpochSec = 1797369498L, maxAgeSec = Long.MAX_VALUE)
        assertEquals(setOf("155_pt", "153_pt"), cars.map { it.carName }.toSet())
    }
}

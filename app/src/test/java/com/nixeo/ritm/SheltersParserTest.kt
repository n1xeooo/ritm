package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Разбор страницы online.poltava.ua/map/near: данные лежат в потоке Next.js
 * self.__next_f.push([1,"…"]) как экранированный JSON с ключами "shelters" и "invincibility".
 */
class SheltersParserTest {

    private fun page(flight: String): String {
        // Экранируем так же, как Next.js: строка JSON внутри JS-строки.
        val escaped = flight.replace("\\", "\\\\").replace("\"", "\\\"")
        return "<html><body><script>self.__next_f.push([1,\"$escaped\"])</script></body></html>"
    }

    private val flight = """9:["${'$'}","${'$'}L10",null,{"shelters":[
        {"id":"125039","addr":"Вулиця Володимира В'язуна 31 А","settlement":"Полтава","district":"Шевченківський",
         "capacity":500,"type":"Вбудовано в інші споруди (будинки)","lowMobility":false,
         "access":"Постійно відчинене для населення","readiness":"Рекомендоване до укриття",
         "lat":49.567605,"lng":34.536411,"photos":["a.jpg"],"kind":"Найпростіше укриття","institution":"Початкова школа № 44"},
        {"id":"2","addr":"вул. Шкільна 1","settlement":"Розсошенці","capacity":0,"lowMobility":true,
         "access":"Відчинене для населення лише у разі оповіщення","readiness":"Готова",
         "lat":49.6,"lng":34.5,"kind":"Сховище","institution":"Ліцей [корпус 2]"},
        {"id":"3","addr":"вул. Тестова 3","settlement":"Полтава","access":"Постійно відчинене для населення",
         "readiness":"Не рекомендоване до укриття","lat":49.58,"lng":34.55,"kind":"Сховище","institution":""}
      ],"invincibility":[
        {"name":"Ліцей №38","address":"місто Полтава , вул. Юліана Матвійчука 74","hours":"00:00-24:00","capacity":300,
         "amenities":"Пандус, обігрів, генератор","lat":49.593082,"lng":34.536465,"id":"02d4"}
      ]}]"""

    @Test
    fun parsesSheltersAndInvincibilityPoints() {
        val list = SheltersRepository.parse(page(flight))
        assertEquals(4, list.size)

        val school = list.first { it.id == "125039" }
        assertEquals("Початкова школа № 44", school.title)
        assertEquals("Вулиця Володимира В'язуна 31 А", school.address)
        assertEquals(500, school.capacity)
        assertEquals(49.567605, school.lat, 1e-9)
        assertEquals(ShelterStatus.OPEN, school.status)
        assertFalse(school.point)

        val village = list.first { it.id == "2" }
        assertEquals("с. Розсошенці, вул. Шкільна 1", village.address)
        assertEquals(null, village.capacity)
        assertTrue(village.lowMobility)
        assertEquals("Ліцей [корпус 2]", village.title) // скобки внутри строки не ломают разбор массива
        assertEquals(ShelterStatus.LIMITED, village.status)

        assertEquals(ShelterStatus.NOT_READY, list.first { it.id == "3" }.status)

        val point = list.first { it.point }
        assertEquals("p_02d4", point.id)
        assertEquals("вул. Юліана Матвійчука 74", point.address)
        assertEquals("00:00-24:00", point.access)
        assertTrue(point.lowMobility) // есть пандус
    }

    @Test
    fun emptyPageGivesEmptyList() {
        assertTrue(SheltersRepository.parse("<html></html>").isEmpty())
    }
}

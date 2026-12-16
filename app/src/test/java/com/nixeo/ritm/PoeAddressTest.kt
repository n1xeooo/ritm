package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ответы сервиса «Пошук відключення за адресою» АТ «Полтаваобленерго» (формат снят с сайта 16.12.2026). */
class PoeAddressTest {

    @Test
    fun queueFromResult() {
        val body = """[{"accident_date":"16.12.2026 14:17","fn_accident_message":"не зареєстровано перерв в електропостачанні",
            "gav_message":"Залучено до ГПВ (черга 3-1).","gp_qnum_1":"3","gp_qnum_2":"1","message_type":0,"planned_message":null}]"""
        val r = PoeAddressRepository.parseResult(body)
        assertEquals(PoeAddressRepository.Result.Queue("3.1", "не зареєстровано перерв в електропостачанні"), r)
    }

    @Test
    fun severalConnectionsAndNoSchedule() {
        val several = """[{"fn_accident_message":"Увага! За вказаною адресою зареєстровано декілька підключень","gav_message":"","gp_qnum_1":"","gp_qnum_2":""}]"""
        assertEquals(PoeAddressRepository.Result.SeveralConnections, PoeAddressRepository.parseResult(several))

        val none = """[{"fn_accident_message":"не зареєстровано перерв","gav_message":"Залучено до АЧР.","gp_qnum_1":"","gp_qnum_2":""}]"""
        assertEquals(PoeAddressRepository.Result.NoSchedule("Залучено до АЧР."), PoeAddressRepository.parseResult(none))
    }

    @Test
    fun itemsSkipPlaceholders() {
        val body = """[{"instance_id":1227174,"instance_name":"вул. Соборності "},{"instance_id":13145,"instance_name":"_"}]"""
        val items = PoeAddressRepository.parseItems(body)
        assertEquals(listOf(PoeAddressRepository.Item("1227174", "вул. Соборності")), items)
    }

    @Test
    fun russianSpellingFindsUkrainianStreet() {
        val all = listOf(
            PoeAddressRepository.Item("1", "вул. Соборності"),
            PoeAddressRepository.Item("2", "вул. Європейська"),
            PoeAddressRepository.Item("3", "вул. Нова Соборна")
        )
        val found = PoeAddressRepository.filterStreets(all, "Соборности")
        assertEquals("1", found.first().id)
        assertTrue(PoeAddressRepository.filterStreets(all, "Европей").any { it.id == "2" })
    }
}

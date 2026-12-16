package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Test

/** Разбор расписания Multiplex на фрагменте реальной разметки страницы «Экватор». */
class MultiplexParserTest {

    private val html = """
        <div class="info">
            <a href="/ru/movie/356405#16122026" title="Мстители: Восхождение доктора Дума" class="title"><span class="age">12&#43;</span> Мстители: Восхождение доктора Дума</a>
            <div    data-length="2"  class="sessions "><a 
                    class="ns " 
                    data-id="0000000019-122474" 
                    data-session-id="122474"
                    data-name="Мстители: Восхождение доктора Дума" 
                    data-moviehref="/ru/movie/356405" 
                    data-attributes='[{"Id":4,"ShortName":"3D","Typ":"format","ua_SiteName":"3D"},]' 
                    data-anchor="16122026" 
                    href="https://new.multiplex.ua/order/cinema/0000000019/session/122474"
                >
                    <p class="time"><span>19:30</span></p>
                    <p class="tag">3D SDH </p>
            </a><a 
                    class="ns " 
                    data-session-id="121704"
                    data-name="Мстители: Восхождение доктора Дума" 
                    data-moviehref="/ru/movie/356405" 
                    data-anchor="16122026" 
                    href="https://new.multiplex.ua/order/cinema/0000000019/session/121704"
                >
                    <p class="time"><span>9:15</span></p>
                    <p class="tag">3D InVi SDH </p>
            </a></div>
        </div>
        <a class="ns" data-session-id="1" data-name="Дюна: Часть третья" data-moviehref="/ru/movie/356700"
           data-anchor="17122026" href="https://new.multiplex.ua/order/cinema/0000000019/session/1">
           <p class="time"><span>10:00</span></p><p class="tag">SDH</p></a>
    """.trimIndent()

    @Test
    fun parsesTitlesDatesTimesAndFormats() {
        val days = MultiplexRepository.parse(html, AppLanguage.RU)

        assertEquals(listOf("2026-12-16", "2026-12-17"), days.keys.toList())
        val avengers = days.getValue("2026-12-16").single()
        assertEquals("Мстители: Восхождение доктора Дума", avengers.title)
        // Сеансы отсортированы по времени, формат без лишних пробелов.
        assertEquals(listOf("9:15", "19:30"), avengers.sessions.map { it.time })
        assertEquals("3D InVi SDH", avengers.sessions.first().format)
        assertEquals(
            "https://new.multiplex.ua/order/cinema/0000000019/session/121704",
            avengers.sessions.first().bookingUrl
        )
        assertEquals("Дюна: Часть третья", days.getValue("2026-12-17").single().title)
    }

    @Test
    fun usesLocalizedFallbackWhenNameIsMissing() {
        val noName = """<a data-session-id="5" data-moviehref="/movie/42" data-anchor="18122026"
            href="https://new.multiplex.ua/order/cinema/0000000019/session/5"><p class="time"><span>12:00</span></p></a>"""
        assertEquals("Фільм 42", MultiplexRepository.parse(noName, AppLanguage.UK).getValue("2026-12-18").single().title)
        assertEquals("Фильм 42", MultiplexRepository.parse(noName, AppLanguage.RU).getValue("2026-12-18").single().title)
    }
}

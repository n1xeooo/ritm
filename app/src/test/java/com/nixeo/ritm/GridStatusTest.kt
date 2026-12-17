package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridStatusTest {
    private val html = """
        <div class="tgme_widget_message_wrap"><div class="tgme_widget_message">
          <div class="tgme_widget_message_text js-message_text" dir="auto">❗️ Інформація про обмеження споживання<br/><br/>Завтра у більшості областей діятимуть графіки погодинних відключень.</div>
          <a class="tgme_widget_message_date" href="https://t.me/Ukrenergo/100"><time datetime="2026-12-16T17:23:23+00:00">17:23</time></a>
        </div></div>
        <div class="tgme_widget_message_wrap"><div class="tgme_widget_message">
          <div class="tgme_widget_message_text js-message_text" dir="auto">Через зниження напруги у Полтавській області запроваджені аварійні відключення.</div>
          <a class="tgme_widget_message_date" href="https://t.me/Ukrenergo/101"><time datetime="2026-12-17T08:23:41+00:00">08:23</time></a>
        </div></div>
    """.trimIndent()

    @Test
    fun parsesPostsNewestFirstWithLineBreaks() {
        val posts = GridStatus.parse(html)
        assertEquals(2, posts.size)
        assertEquals("https://t.me/Ukrenergo/101", posts[0].url)
        assertTrue(posts[1].text.startsWith("❗️ Інформація про обмеження споживання\n"))
        assertTrue(posts[0].atMs > posts[1].atMs)
    }

    @Test
    fun levelIsTheMostAlarmingRecentPost() {
        val posts = GridStatus.parse(html)
        val now = posts[0].atMs + 3600_000L
        assertEquals(GridLevel.EMERGENCY, GridStatus.level(posts, now))
        assertEquals(GridLevel.SCHEDULES, GridStatus.level(listOf(posts[1]), posts[1].atMs))
    }

    @Test
    fun recognisesTypicalWordings() {
        assertEquals(GridLevel.OK, GridStatus.levelOf("Завтра застосування відключень не прогнозується"))
        assertEquals(GridLevel.ATTACK, GridStatus.levelOf("Ворог продовжує атакувати енергетичну інфраструктуру"))
        assertEquals(GridLevel.SCHEDULES, GridStatus.levelOf("У більшості областей діятимуть графіки погодинних відключень. Причина — наслідки ворожих атак"))
        assertEquals(GridLevel.UNKNOWN, GridStatus.levelOf("Вітаємо енергетиків зі святом"))
        // Аварийные в другом городе — не повод для красного статуса в Полтаве.
        assertEquals(GridLevel.UNKNOWN, GridStatus.levelOf("У м. Харків вимушено запроваджені аварійні відключення"))
        assertEquals(GridLevel.EMERGENCY, GridStatus.levelOf("Аварійні відключення застосовуються у більшості областей"))
    }

    @Test
    fun keepsOnlyPoltavaAndNationwidePosts() {
        assertTrue(GridStatus.isRelevant("Через зниження напруги у Полтавській області запроваджені аварійні відключення"))
        assertTrue(GridStatus.isRelevant("Завтра у більшості областей діятимуть графіки погодинних відключень"))
        assertTrue(GridStatus.isRelevant("Завтра застосування відключень не прогнозується")) // без областей — общее
        assertFalse(GridStatus.isRelevant("У м. Харків вимушено запроваджені аварійні відключення"))
        assertFalse(GridStatus.isRelevant("Знеструмлена частина споживачів у Вінницькій, Харківській та Херсонській областях"))
        assertTrue(GridStatus.isRelevant("Знеструмлено споживачів у Харківській та Полтавській областях"))
        assertTrue(GridStatus.isRelevant("Рівень споживання зростає")) // «рівень» — не Рівненщина
        assertFalse(GridStatus.isRelevant("Росіяни атакували ремонтну бригаду «Укренерго» на півдні України"))
    }

    @Test
    fun detectsPoltavaMentions() {
        assertTrue(GridStatus.mentionsPoltava("у Полтавській області"))
        assertFalse(GridStatus.mentionsPoltava("у Харківській області"))
    }

    @Test
    fun keepsOnlyPostsFromLast32Hours() {
        val now = 1_800_000_000_000L
        val h = 3600_000L
        val posts = listOf(
            GridPost("Завтра у більшості областей діятимуть графіки погодинних відключень", now - 2 * h, ""),
            GridPost("Графіки погодинних відключень у більшості областей", now - 31 * h, ""),
            GridPost("Аварійні відключення у більшості областей", now - 33 * h, ""),
            GridPost("Без дати", 0L, "")
        )
        val kept = GridStatus.relevantOnly(posts, now)
        assertEquals(2, kept.size)
        assertEquals(GridLevel.SCHEDULES, GridStatus.level(posts, now)) // аварийное старше 32 ч не считается
    }
}

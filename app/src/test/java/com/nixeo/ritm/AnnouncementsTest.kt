package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementsTest {
    private val html = """
        <div class="tgme_widget_message service_message" data-post="wf2364/1"><div class="tgme_widget_message_text">Channel created</div></div>
        <div class="tgme_widget_message" data-post="wf2364/5"><div class="tgme_widget_message_text">Привіт<br>світ</div></div>
        <div class="tgme_widget_message" data-post="wf2364/6"><div class="tgme_widget_message_photo_wrap"></div></div>
        <div class="tgme_widget_message" data-post="wf2364/7"><div class="tgme_widget_message_text">Третій</div></div>
    """

    @Test
    fun parsesPostsInOrder() {
        val posts = Announcements.parse(html)
        assertEquals(listOf(5L, 6L, 7L), posts.map { it.id })
        assertEquals("Привіт\nсвіт", posts[0].text)
        assertEquals("", posts[1].text)
        assertEquals("https://t.me/wf2364/7", posts[2].url)
    }

    @Test
    fun firstRunNotifiesNothingThenOnlyNew() {
        val posts = Announcements.parse(html)
        assertTrue(Announcements.newPosts(posts, -1).isEmpty())
        assertEquals(listOf(6L, 7L), Announcements.newPosts(posts, 5).map { it.id })
        assertTrue(Announcements.newPosts(posts, 7).isEmpty())
    }
}

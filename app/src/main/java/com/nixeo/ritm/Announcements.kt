package com.nixeo.ritm

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jsoup.Jsoup

/** Пост канала объявлений: номер, текст (может быть пустым — только фото) и ссылка. */
data class AnnouncementPost(val id: Long, val text: String, val url: String)

/**
 * Объявления автора: каждый новый пост публичного Telegram-канала приходит уведомлением.
 * Читается публичная страница t.me/s/… (без входа и без токенов): писать туда могут только админы канала.
 * Проверка — вместе с обновлением графика (раз в минуту со службой «Ритм на зв'язку», иначе реже)
 * и при открытии приложения. Посты, вышедшие до первой проверки, не присылаются.
 */
object Announcements {
    const val CHANNEL = "wf2364"
    /** Как часто проверять канал (в фоне через службу и пока приложение открыто). */
    const val POLL_MS = 10_000L
    private const val PREVIEW_URL = "https://t.me/s/$CHANNEL"
    private const val KEY_LAST_ID = "announce_last_id"
    private const val NOTIFICATION_BASE = 7100
    private val lock = Mutex()

    fun parse(html: String): List<AnnouncementPost> =
        Jsoup.parse(html).select("div.tgme_widget_message[data-post]").mapNotNull { el ->
            // Служебные сообщения Telegram («Channel created», смена фото) — не объявления.
            if (el.hasClass("service_message")) return@mapNotNull null
            val id = el.attr("data-post").substringAfter('/').toLongOrNull() ?: return@mapNotNull null
            val textEl = el.selectFirst("div.tgme_widget_message_text")
            textEl?.select("br")?.append("\\n")
            val text = textEl?.text().orEmpty().replace("\\n", "\n").lines().joinToString("\n") { it.trim() }
                .replace(Regex("\n{3,}"), "\n\n").trim()
            AnnouncementPost(id, text, "https://t.me/$CHANNEL/$id")
        }.sortedBy { it.id }

    /** Новые посты после последнего увиденного. При первом запуске только запоминает, что уже есть. */
    internal fun newPosts(posts: List<AnnouncementPost>, lastSeen: Long): List<AnnouncementPost> =
        if (lastSeen < 0) emptyList() else posts.filter { it.id > lastSeen }

    suspend fun check(context: Context, storage: RitmStorage) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { lock.withLock {
        val html = runCatching { httpRequest(PREVIEW_URL, accept = "text/html", readTimeoutMs = 12_000) }.getOrNull() ?: return@withLock
        val posts = parse(html)
        val lastSeen = storage.prefs.getLong(KEY_LAST_ID, -1L)
        if (posts.isEmpty()) {
            // Канал пока пуст — первый пост потом должен прийти уведомлением.
            if (lastSeen < 0) storage.prefs.edit().putLong(KEY_LAST_ID, 0L).apply()
            return@withLock
        }
        val fresh = newPosts(posts, lastSeen)
        storage.prefs.edit().putLong(KEY_LAST_ID, maxOf(lastSeen, posts.maxOf { it.id })).apply()
        if (fresh.isEmpty()) return@withLock

        val strings = stringsFor(storage.language)
        val l = strings.lang
        val title = "📢 " + l.tr("Ритм", "Ритм", "Rytm")
        if (fresh.size > 3) {
            // Много сразу — одно уведомление, по нажатию открывается канал.
            RitmNotifications.showAnnouncement(
                context, NOTIFICATION_BASE, title,
                l.tr("${fresh.size} новых объявлений", "${fresh.size} нових оголошень", "New announcements: ${fresh.size}") + "\n" + fresh.last().text.ifBlank { "" },
                null, strings
            )
        } else fresh.forEach { p ->
            RitmNotifications.showAnnouncement(
                context, NOTIFICATION_BASE + (p.id % 1000).toInt(), title,
                p.text.ifBlank { l.tr("Новое объявление", "Нове оголошення", "New announcement") }, null, strings
            )
        }
    } }
}

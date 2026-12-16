package com.nixeo.ritm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime

/** Новость: дата публикации берётся из самой статьи (meta article:published_time). */
data class NewsItem(
    val url: String,
    val title: String,
    val source: String,
    val publishedAtMs: Long,
    val imageUrl: String?
)

private class NewsSource(
    val name: String,
    val listUrl: String,
    /** Достаёт ссылки на статьи из страницы раздела. */
    val pickLinks: (Document) -> List<String>
)

/** Новости Полтавы: два источника, сортировка от новых к старым. */
object NewsRepository {

    private val suspilneArticle = Regex("""https://suspilne\.media/poltava/\d+-[^?#]+/?""")

    private val sources = listOf(
        NewsSource(
            name = "Суспільне Полтава",
            listUrl = "https://suspilne.media/poltava/",
            pickLinks = { doc ->
                doc.select("a[href]").map { it.absUrl("href") }.filter { suspilneArticle.matches(it) }
            }
        ),
        NewsSource(
            name = "UKR.NET",
            listUrl = "https://www.ukr.net/news/poltava.html",
            pickLinks = { doc ->
                doc.select("a[href]")
                    .filter { it.text().length >= 30 }
                    .map { it.absUrl("href") }
                    .filter { it.startsWith("http") && !it.contains("ukr.net") }
            }
        )
    )

    private const val CACHE_MS = 10 * 60 * 1000L
    private const val MAX_AGE_MS = 3 * 24 * 60 * 60 * 1000L
    private const val MAX_ITEMS = 20

    private val mutex = Mutex()
    private var cache: List<NewsItem> = emptyList()
    private var cachedAt = 0L

    /** Возвращает свежие новости; при ошибке сети отдаёт последний успешный результат. */
    suspend fun load(force: Boolean): List<NewsItem> = mutex.withLock {
        val now = System.currentTimeMillis()
        if (!force && cache.isNotEmpty() && now - cachedAt < CACHE_MS) return@withLock cache
        val fresh = runCatching { fetchAll(now) }.getOrDefault(emptyList())
        if (fresh.isNotEmpty()) {
            cache = fresh
            cachedAt = now
        }
        cache
    }

    private suspend fun fetchAll(now: Long): List<NewsItem> = coroutineScope {
        val links = sources.map { src ->
            async(Dispatchers.IO) {
                runCatching { src.pickLinks(parseDoc(src.listUrl)) }.getOrDefault(emptyList())
                    .take(12)
                    .map { src to it }
            }
        }.awaitAll().flatten().distinctBy { it.second }

        links.map { (src, url) ->
            async(Dispatchers.IO) { runCatching { articleItem(src, url) }.getOrNull() }
        }.awaitAll()
            .filterNotNull()
            .filter { now - it.publishedAtMs <= MAX_AGE_MS && it.publishedAtMs <= now + 60 * 60 * 1000L }
            .distinctBy { it.url }
            .sortedByDescending { it.publishedAtMs }
            .take(MAX_ITEMS)
    }

    private fun articleItem(src: NewsSource, url: String): NewsItem? {
        val doc = parseDoc(url)
        val published = listOf(
            "meta[property=article:published_time]",
            "meta[property=og:published_time]",
            "meta[itemprop=datePublished]",
            "meta[name=pubdate]"
        ).firstNotNullOfOrNull { sel ->
            doc.selectFirst(sel)?.attr("content")?.takeIf { it.isNotBlank() }
        } ?: return null
        val ms = parseInstantMs(published) ?: return null

        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?.takeIf { it.isNotBlank() } ?: doc.title().trim()
        if (title.isBlank()) return null

        val siteName = doc.selectFirst("meta[property=og:site_name]")?.attr("content")?.trim()
            ?.takeIf { it.isNotBlank() }
        return NewsItem(
            url = url,
            title = title,
            source = if (src.name == "UKR.NET") (siteName ?: src.name) else src.name,
            publishedAtMs = ms,
            imageUrl = doc.selectFirst("meta[property=og:image]")?.attr("content")?.takeIf { it.isNotBlank() }
        )
    }

    private fun parseDoc(url: String): Document {
        val html = httpGet(url) ?: throw IllegalStateException("Нет ответа: $url")
        return Jsoup.parse(html, url)
    }

    private fun httpGet(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) RitmApp/1.0")
            setRequestProperty("Accept-Language", "uk,ru;q=0.8")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseInstantMs(raw: String): Long? {
        val value = raw.trim()
        return runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { ZonedDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
    }
}

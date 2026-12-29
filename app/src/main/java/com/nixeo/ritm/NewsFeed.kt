package com.nixeo.ritm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Рубрика — по категории издания, а если она ни о чём не говорит, по словам заголовка. Первая подошедшая. */
enum class NewsTopic(val ru: String, val uk: String, pattern: String?) {
    LIGHT("Свет", "Світло", "світл|відключен|вимкнен|енерг|блекаут|електро"),
    SPORT("Спорт", "Спорт", "спорт|футбол|чемпіон|турнір|матч|ворскл"),
    EVENTS("События", "Події", "кримінал|ситуац|поліці|дтп|аварі|пожеж|обстріл|атак|дрон|суд[іуо]?(?![а-яіїєґ])|затрим"),
    MONEY("Деньги", "Гроші", "бізнес|економік|гаман|тариф|цін[иа]|бюджет|пенсі"),
    CULTURE("Культура", "Культура", "культур|афіш|театр|концерт|музе|фестивал|виставк|історі"),
    HEALTH("Здоровье", "Здоров'я", "здоров|лікар|медиц|вакцин"),
    SOCIETY("Общество", "Суспільство", null);

    private val rx = pattern?.let { Regex(it) }

    companion object {
        fun of(title: String, categories: String): NewsTopic =
            entries.firstOrNull { it.rx?.containsMatchIn(categories.lowercase()) == true }
                ?: entries.firstOrNull { it.rx?.containsMatchIn(title.lowercase()) == true } ?: SOCIETY
    }
}

data class FeedItem(val item: NewsItem, val topic: NewsTopic)

/** Полная лента новостей: четыре полтавских издания за неделю. Для уведомлений — короткий [NewsRepository]. */
object NewsFeed {
    private const val HOUR = 3_600_000L
    private const val CACHE_MS = 5 * 60_000L
    const val KOLO = "Коло"
    const val HVYLIA = "Полтавська хвиля"
    private const val HVYLIA_SITE = "https://poltavawave.com.ua/"
    private val rss = listOf(
        KOLO to "https://kolo.news/rss",
        HVYLIA to "${HVYLIA_SITE}rss/",
        "0532.ua" to "https://www.0532.ua/rss"
    )

    @Volatile private var cache: List<FeedItem> = emptyList()
    @Volatile private var cachedAt = 0L

    /** null — не ответило ни одно издание. */
    suspend fun load(force: Boolean = false): List<FeedItem>? {
        val now = System.currentTimeMillis()
        if (!force && cache.isNotEmpty() && now - cachedAt < CACHE_MS) return cache
        val parts = coroutineScope {
            (rss.map { (name, url) -> async { runCatching { if (name == HVYLIA) hvylia(url, now) else parseRss(fetchText(url), name, now) }.getOrNull() } } +
                async { runCatching { parseSuspilne(fetchText("https://suspilne.media/poltava/"), now) }.getOrNull() }).awaitAll()
        }
        if (parts.all { it == null }) return cache.ifEmpty { null }
        cache = parts.filterNotNull().flatten().sortedByDescending { it.item.publishedAtMs }
            .distinctBy { PoeAddressRepository.normalize(it.item.title) }.take(200)
        cachedAt = now
        return cache
    }

    private val fullText = Regex("""<(content:encoded|yandex:full-text)>[\s\S]*?</\1>""")
    private val cyrillic = Regex("[а-яіїєґ]")

    /** На сайте «Ритма» лента «Хвилі» уже с украинскими заголовками; напрямую их приходится собирать с главной. */
    private suspend fun hvylia(url: String, now: Long): List<FeedItem> =
        withContext(Dispatchers.IO) { SiteFirst.section("news/hvylia") }?.let { parseRss(it, HVYLIA, now) }?.takeIf { it.isNotEmpty() }
            ?: parseRss(fetchText(url), HVYLIA, now, hvyliaTitles())

    /** В RSS «Хвилі» заголовки на английском, украинские — только на главной сайта. */
    private suspend fun hvyliaTitles(): Map<String, String> =
        runCatching { parseTitles(fetchText(HVYLIA_SITE), HVYLIA_SITE) }.getOrDefault(emptyMap())

    /** Адрес статьи → заголовок ссылки на неё. */
    internal fun parseTitles(html: String, site: String): Map<String, String> =
        Jsoup.parse(html, site).select("a[href]").mapNotNull { a ->
            val title = a.text().trim()
            if (title.length < 15 || !cyrillic.containsMatchIn(title.lowercase())) null else a.absUrl("href") to title
        }.toMap()

    /** [titles] — заголовки взамен тех, что в ленте, по адресу статьи. */
    internal fun parseRss(text: String, source: String, now: Long, titles: Map<String, String> = emptyMap()): List<FeedItem> =
        // Полные тексты статей не нужны, а весят больше всего остального.
        Jsoup.parse(text.replace(fullText, ""), "", Parser.xmlParser()).getElementsByTag("item").mapNotNull { i ->
            fun tag(n: String): Element? = i.getElementsByTag(n).firstOrNull()
            val url = safeUrl(tag("link")?.text()) ?: return@mapNotNull null
            val title = titles[url] ?: Parser.unescapeEntities(tag("title")?.text().orEmpty(), false).trim()
            val categories = i.getElementsByTag("category").map { it.text().trim() }
            val at = time(tag("pubDate")?.text().orEmpty(), source) ?: return@mapNotNull null
            if (title.isEmpty() || url.endsWith("/404/") || !cyrillic.containsMatchIn(title.lowercase()) || "Реклама" in categories) return@mapNotNull null
            if (at > now + HOUR || now - at > 7 * 24 * HOUR) return@mapNotNull null
            val image = safeUrl((tag("media:content") ?: tag("enclosure"))?.attr("url"))
            FeedItem(NewsItem(url, title, source, at, image), NewsTopic.of(title, categories.joinToString(" ")))
        }

    internal fun parseSuspilne(html: String, now: Long): List<FeedItem> =
        Jsoup.parse(html).select("article.c-article-card").mapNotNull { a ->
            val link = a.selectFirst("a.c-article-card__headline") ?: return@mapNotNull null
            val url = link.attr("href").takeIf { it.startsWith("https://suspilne.media/poltava/") } ?: return@mapNotNull null
            val title = link.selectFirst(".c-article-card__headline-inner")?.text()?.trim().orEmpty().ifEmpty { return@mapNotNull null }
            val at = runCatching { OffsetDateTime.parse(a.selectFirst("time[datetime]")!!.attr("datetime")).toInstant().toEpochMilli() }
                .getOrNull() ?: return@mapNotNull null
            if (now - at > 72 * HOUR) return@mapNotNull null
            FeedItem(NewsItem(url, title, "Суспільне", at, safeUrl(a.selectFirst("img")?.attr("src"))), NewsTopic.of(title, ""))
        }.distinctBy { it.item.url }

    private fun time(raw: String, source: String): Long? = runCatching {
        val t = ZonedDateTime.parse(raw.trim(), DateTimeFormatter.RFC_1123_DATE_TIME)
        // «Коло» круглый год пишет летний пояс, хотя само время в ленте — киевское.
        (if (source == KOLO) t.withZoneSameLocal(KYIV_ZONE) else t).toInstant().toEpochMilli()
    }.getOrNull()
}

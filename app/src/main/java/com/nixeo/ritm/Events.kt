package com.nixeo.ritm

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.parser.Parser
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import kotlin.math.abs
import kotlin.math.roundToInt

enum class EventKind(val ru: String, val uk: String) {
    MUSIC("Концерты", "Концерти"), THEATER("Театр", "Театр"), COMEDY("Юмор", "Гумор"),
    KIDS("Детям", "Дітям"), SCREENING("Показы", "Покази"), FESTIVAL("Фестивали", "Фестивалі"), OTHER("Другое", "Інше")
}

data class CityEvent(
    val atMs: Long,
    val title: String,
    val kind: EventKind,
    val venue: String,
    val image: String?,
    /** Минимальная цена в гривнах; 0 — не указана. */
    val price: Int,
    /** Продавец → ссылка: одно событие могут продавать несколько сайтов. */
    val links: List<Pair<String, String>>
)

/** Афиша Полтавы из разметки schema.org на трёх билетных сайтах. */
object EventsRepository {
    private val sources = listOf(
        "Internet-bilet" to "https://poltava.internet-bilet.ua/",
        "Karabas" to "https://poltava.karabas.com/",
        "Concert.ua" to "https://concert.ua/uk/catalog/poltava/all-categories"
    )
    private const val CACHE_MS = 60 * 60_000L
    private const val HOUR = 3_600_000L

    @Volatile private var cache: List<CityEvent> = emptyList()
    @Volatile private var cachedAt = 0L

    /** null — не ответил ни один сайт. */
    suspend fun load(force: Boolean = false): List<CityEvent>? {
        val now = System.currentTimeMillis()
        if (!force && cache.isNotEmpty() && now - cachedAt < CACHE_MS) return cache
        val parts = coroutineScope {
            sources.map { (name, url) -> async { runCatching { parse(fetchText(url), name) }.getOrNull() } }.awaitAll()
        }
        if (parts.all { it == null }) return cache.ifEmpty { null }
        cache = merge(parts.filterNotNull().flatten())
        // Кто-то не ответил — спросим снова раньше, чем через час.
        cachedAt = if (parts.any { it == null }) now - CACHE_MS + 5 * 60_000L else now
        return cache
    }

    private val ldJson = Regex("""<script[^>]*ld\+json[^>]*>([\s\S]*?)</script>""")
    private val control = Regex("""[\u0000-\u001f]+""")
    private val concertImage = Regex("""^(https://storage\.concert\.ua/.*\.(?:jpe?g|png|webp)):.*$""", RegexOption.IGNORE_CASE)

    internal fun parse(html: String, seller: String): List<CityEvent> = ldJson.findAll(html).flatMap { m ->
        val text = m.groupValues[1].replace(control, " ").trim()
        runCatching {
            if (text.startsWith("[")) JSONArray(text).objects()
            else JSONObject(text).let { o -> o.optJSONArray("@graph")?.objects() ?: listOf(o) }
        }.getOrDefault(emptyList())
    }.mapNotNull { e -> runCatching { event(e, seller) }.getOrNull() }.toList()

    private fun event(e: JSONObject, seller: String): CityEvent? {
        val at = time(e.optString("startDate")) ?: return null
        val url = safeUrl(e.optString("url")) ?: return null
        val title = plain(e.optString("name")).ifBlank { return null }
        if (e.optString("eventStatus").let { "Cancelled" in it || "Postponed" in it }) return null
        val image = when (val i = first(e.opt("image"))) { is JSONObject -> i.optString("url"); is String -> i; else -> null }
        val offer = first(e.opt("offers")) as? JSONObject
        val price = offer?.let { it.optDouble("lowPrice", 0.0).takeIf { p -> p > 0 } ?: it.optDouble("price", 0.0) } ?: 0.0
        return CityEvent(
            atMs = at, title = title,
            kind = when ((first(e.opt("@type")) as? String).orEmpty()) {
                "MusicEvent" -> EventKind.MUSIC
                "TheaterEvent" -> EventKind.THEATER
                "ComedyEvent" -> EventKind.COMEDY
                "ChildrensEvent" -> EventKind.KIDS
                "ScreeningEvent" -> EventKind.SCREENING
                "Festival" -> EventKind.FESTIVAL
                else -> EventKind.OTHER
            },
            venue = plain((first(e.opt("location")) as? JSONObject)?.optString("name").orEmpty()),
            image = safeUrl(image?.replace(concertImage, "$1")),
            price = if (price.isNaN()) 0 else price.roundToInt(),
            links = listOf(seller to url)
        )
    }

    /** Одно и то же событие на нескольких сайтах — одна карточка с несколькими ссылками. */
    internal fun merge(list: List<CityEvent>): List<CityEvent> {
        val out = mutableListOf<CityEvent>()
        for (e in list.sortedBy { it.atMs }) {
            val w = words(e.title)
            val i = out.indexOfFirst { o ->
                if (abs(o.atMs - e.atMs) > HOUR) return@indexOfFirst false
                val v = words(o.title)
                val hit = w.count { it in v }
                hit > 0 && hit >= minOf(w.size, v.size) * 0.6
            }
            if (i < 0) { out += e; continue }
            val o = out[i]
            out[i] = o.copy(
                links = if (o.links.any { it.first == e.links[0].first }) o.links else o.links + e.links,
                image = o.image ?: e.image,
                price = listOf(o.price, e.price).filter { it > 0 }.minOrNull() ?: 0,
                kind = if (o.kind == EventKind.OTHER) e.kind else o.kind
            )
        }
        return out
    }

    private val word = Regex("""[\p{L}\d]{3,}""")
    private fun words(s: String): Set<String> = word.findAll(PoeAddressRepository.normalize(s)).map { it.value }.toSet()
    private fun plain(s: String): String = Parser.unescapeEntities(s, false).replace(Regex("<[^>]+>"), "").trim()
    private fun first(v: Any?): Any? = if (v is JSONArray) v.opt(0) else v
    private fun time(s: String): Long? =
        runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDateTime.parse(s).atZone(KYIV_ZONE).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(s).atStartOfDay(KYIV_ZONE).toInstant().toEpochMilli() }.getOrNull()
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

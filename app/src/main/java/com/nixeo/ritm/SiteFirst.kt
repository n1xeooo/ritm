package com.nixeo.ritm

import android.os.SystemClock
import android.util.Log

/**
 * Все данные приложение сначала берёт у сайта «Ритма»: он скачивает источник один раз на всех.
 * Сайт не ответил — телефон обращается к источнику сам. Чего на сайте нет, запрашивается напрямую, как раньше.
 */
object SiteFirst {
    private const val API = "https://ritm-poltava.pages.dev/api/"

    /** Сайт недоступен — минуту к нему не стучимся, иначе каждая картинка каталога ждала бы его отдельно. */
    private const val REST_MS = 60_000L
    @Volatile private var restUntil = 0L

    private val exact = mapOf(
        "https://kolo.news/rss" to "news/kolo",
        "https://www.0532.ua/rss" to "news/0532",
        "https://suspilne.media/poltava/" to "news/suspilne",
        "https://poltava.internet-bilet.ua/" to "events/ibilet",
        "https://poltava.karabas.com/" to "events/karabas",
        "https://concert.ua/uk/catalog/poltava/all-categories" to "events/concert",
        "https://multiplex.ua/cinema/poltava/ekvator" to "cinema",
        "https://online.poltava.ua/map/near" to "shelters",
        "https://gps.poltava.ua/online.json" to "gps/online"
    )
    private val silpoRx = Regex("""https://sf-ecom-api\.silpo\.ua/v1/uk/branches/([0-9a-f-]+)/products\?.*?&offset=(\d+)(?:&includeChildCategories=true&category=([a-z0-9-]+)|&search=(.+))""")
    private val metroSectionRx = Regex("""https://stores-api\.zakaz\.ua/stores/\d+/categories/([a-z0-9-]+)/products/\?per_page=100&page=(\d+)""")
    private val metroSearchRx = Regex("""https://stores-api\.zakaz\.ua/stores/\d+/products/search/\?q=([^&]+)&per_page=100&page=(\d+)""")
    private val atbRx = Regex("""https://www\.atbmarket\.com/catalog/([a-z0-9-]+)(?:\?page=(\d+))?""")

    /** Магазины АТБ на сайте, по порядку: у приложения из них два. */
    private val atbStores = listOf("442", "310", "960", "630")

    /** Адрес источника → раздел сайта с тем же содержимым; null — на сайте такого нет. */
    internal fun route(url: String, headers: Map<String, String> = emptyMap()): String? {
        exact[url.substringBefore("?time=")]?.let { return it }
        silpoRx.matchEntire(url)?.let { m ->
            val (store, offset, category, words) = m.destructured
            val branch = Prices.SILPO_BRANCHES.indexOf(store).takeIf { it >= 0 } ?: return null
            val page = offset.toInt() / 100 + 1
            return if (category.isNotEmpty()) "goods/silpo?id=$category&branch=$branch&page=$page" else "search/silpo?q=$words&branch=$branch&page=$page"
        }
        metroSectionRx.matchEntire(url)?.let { m -> return "goods/metro?id=${m.groupValues[1]}&page=${m.groupValues[2]}" }
        metroSearchRx.matchEntire(url)?.let { m -> return "search/metro?q=${m.groupValues[1]}&page=${m.groupValues[2]}" }
        atbRx.matchEntire(url)?.let { m ->
            val branch = atbStores.indexOf(headers["Cookie"]?.substringAfter("nstore_id=")).takeIf { it >= 0 } ?: return null
            return "goods/atb?id=${m.groupValues[1]}&branch=$branch&page=${m.groupValues[2].ifEmpty { "1" }}"
        }
        return null
    }

    /** Ответ сайта; null — раздела нет или сайт не ответил, пора к источнику. Вызывать не из главного потока. */
    fun get(url: String, headers: Map<String, String> = emptyMap(), readTimeoutMs: Int = 12_000): String? =
        route(url, headers)?.let { section(it, readTimeoutMs) }

    /** Раздел сайта по имени: «news/hvylia». */
    fun section(path: String, readTimeoutMs: Int = 12_000): String? {
        if (SystemClock.elapsedRealtime() < restUntil) return null
        return try {
            httpRequest(API + path, accept = "*/*", readTimeoutMs = readTimeoutMs)?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            restUntil = SystemClock.elapsedRealtime() + REST_MS
            Log.w("Ritm", "Сайт «Ритма» не ответил: $path: $e")
            null
        }
    }
}

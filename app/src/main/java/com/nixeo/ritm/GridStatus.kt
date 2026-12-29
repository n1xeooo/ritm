package com.nixeo.ritm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

/** Одно сообщение Укренерго: текст, время (мс) и ссылка на пост. */
data class GridPost(val text: String, val atMs: Long, val url: String)

/** Общая картина по последним сообщениям; порядок — по тревожности. */
enum class GridLevel { UNKNOWN, OK, SCHEDULES, ATTACK, EMERGENCY }

/**
 * Состояние энергосистемы от НЭК «Укренерго» — по публичной странице их Telegram-канала
 * (t.me/s/Ukrenergo открывается без входа). Отсюда же — короткий итог: стабильно, графики
 * или аварийные отключения. Это не официальный API: если разметка изменится, карточка
 * просто покажет последние сохранённые сообщения.
 */
object GridStatus {
    const val CHANNEL_URL = "https://t.me/Ukrenergo"
    private const val PREVIEW_URL = "https://t.me/s/Ukrenergo"
    /** Та же страница через сайт «Ритма»: он скачивает её один раз на всех. */
    private const val SHARED_URL = "https://ritm-poltava.pages.dev/api/grid"
    private const val CACHE_KEY = "grid_posts"
    private const val MAX_POSTS = 10
    /** Показываем сообщения не старше 32 часов: вчерашний вечер и сегодня, без «кучи суток». */
    const val MAX_AGE_MS = 32 * 3600 * 1000L

    /** Разбор HTML страницы канала: сообщения от новых к старым. */
    fun parse(html: String): List<GridPost> {
        val doc = Jsoup.parse(html)
        return doc.select("div.tgme_widget_message_wrap").mapNotNull { wrap ->
            val textEl = wrap.selectFirst("div.tgme_widget_message_text") ?: return@mapNotNull null
            // <br> → перенос строки, остальное — обычный текст.
            textEl.select("br").append("\\n")
            val text = textEl.text().replace("\\n", "\n").lines().joinToString("\n") { it.trim() }
                .replace(Regex("\n{3,}"), "\n\n").trim()
            if (text.isBlank()) return@mapNotNull null
            val time = wrap.selectFirst("time[datetime]")?.attr("datetime").orEmpty()
            val atMs = runCatching { java.time.OffsetDateTime.parse(time).toInstant().toEpochMilli() }.getOrDefault(0L)
            val url = wrap.selectFirst("a.tgme_widget_message_date")?.attr("href").orEmpty().ifBlank { CHANNEL_URL }
            GridPost(text, atMs, url)
        }.sortedByDescending { it.atMs }
    }

    /**
     * Касается ли сообщение Полтавы: упоминает Полтавщину, говорит про всю страну или вообще
     * не называет областей (общее сообщение). Сообщения только про другие области отбрасываются.
     */
    fun isRelevant(text: String): Boolean {
        val t = text.lowercase()
        return mentionsPoltava(t) || isNationwide(t) || REGIONS.none { it in t }
    }

    /** Только свежие (не старше [MAX_AGE_MS]) сообщения про Полтавщину и всю страну. */
    fun relevantOnly(posts: List<GridPost>, nowMs: Long = System.currentTimeMillis()): List<GridPost> =
        recentOnly(posts, nowMs).filter { isRelevant(it.text) }.take(MAX_POSTS)

    /** Сообщения не старше [MAX_AGE_MS]. */
    fun recentOnly(posts: List<GridPost>, nowMs: Long = System.currentTimeMillis()): List<GridPost> =
        posts.filter { it.atMs > 0 && nowMs - it.atMs < MAX_AGE_MS }

    /** Корни названий областей, крупных городов и частей страны (кроме Полтавы и центра). */
    private val REGIONS = listOf(
        "вінниц", "волин", "дніпропетров", "дніпрі", "донец", "донеччин", "житомир", "закарпат", "запоріз", "франків", "київ", "києв",
        "кіровоград", "кропивниц", "луган", "львів", "миколаїв", "одес", "рівненськ", "рівному", "сумськ", "сумщин", "суми", "тернопіл",
        "харків", "херсон", "хмельниц", "черкас", "чернівец", "чернігів", "крим", "кременчу",
        // Части страны: «на півдні України» — не про Полтаву.
        "на півдні", "півдня україни", "на сході", "сходу україни", "на півночі", "на заході", "прифронтов"
    )

    /**
     * Итог по свежим сообщениям про Полтавщину (за последние 32 часа): самое тревожное из них.
     * Аварийные — только пока действуют ([emergencyNow]): утренние не должны висеть красным, когда уже вернулись графики.
     */
    fun level(posts: List<GridPost>, nowMs: Long = System.currentTimeMillis()): GridLevel {
        val recent = recentOnly(posts, nowMs)
        if (recent.isEmpty()) return GridLevel.UNKNOWN
        val levels = recent.map { levelOf(it.text) }
        if (emergencyNow(recent, nowMs)) return GridLevel.EMERGENCY
        return levels.filter { it != GridLevel.EMERGENCY }.maxByOrNull { it.ordinal } ?: GridLevel.UNKNOWN
    }

    fun levelOf(text: String): GridLevel {
        val all = text.lowercase()
        if ("аварійн" !in all) return levelWithoutEmergency(all)
        // В одном сообщении бывает «у більшості регіонів — графіки» и «у Києві — аварійні»:
        // важно, о ком говорит именно та фраза, где названы аварийные.
        val (emergency, rest) = all.split(sentenceEnd).filter { it.isNotBlank() }.partition { "аварійн" in it }
        val ours = emergency.filter { isOurs(it, all) }
        return when {
            // «Аварійні … скасовано / припинено» — отбой аварийных, а не новые.
            ours.any { s -> cancelWords.any { it in s } } -> GridLevel.OK
            ours.isNotEmpty() -> GridLevel.EMERGENCY
            // Аварийные у других: про Полтаву можно судить, только если остальной текст — про графики или стабильность.
            else -> rest.joinToString(". ").takeIf { isRelevant(it) }?.let(::levelWithoutEmergency)
                ?.takeIf { it == GridLevel.SCHEDULES || it == GridLevel.OK } ?: GridLevel.UNKNOWN
        }
    }

    private val sentenceEnd = Regex("[.!?\\n]+")
    private val cancelWords = listOf("скасов", "припин", "завершен", "не застосов")

    /** Фраза про Полтавщину или всю страну; без названий мест — о том же, о чём всё сообщение. */
    private fun isOurs(sentence: String, all: String): Boolean =
        mentionsPoltava(sentence) || isNationwide(sentence) ||
            (REGIONS.none { it in sentence } && (mentionsPoltava(all) || (isNationwide(all) && REGIONS.none { it in all })))

    private fun levelWithoutEmergency(t: String): GridLevel {
        return when {
            // Сообщение про графики — это главное, даже если атаки названы причиной.
            "графік" in t && ("погодинн" in t || "відключен" in t) || "обмеження споживання" in t -> GridLevel.SCHEDULES
            "атак" in t || "обстріл" in t -> GridLevel.ATTACK
            "не прогнозується" in t || "не застосов" in t || "без відключень" in t || "стабільн" in t -> GridLevel.OK
            else -> GridLevel.UNKNOWN
        }
    }

    /**
     * Действуют ли сейчас аварийные отключения: смотрим самое свежее сообщение за [EMERGENCY_WINDOW_MS]
     * с понятным итогом. Аварийные — пока Укренерго не написал о другом (графики, стабильно, отмена).
     */
    fun emergencyNow(posts: List<GridPost>, nowMs: Long = System.currentTimeMillis()): Boolean =
        posts.filter { it.atMs > 0 && nowMs - it.atMs < EMERGENCY_WINDOW_MS }
            .sortedByDescending { it.atMs }
            .firstOrNull { levelOf(it.text) != GridLevel.UNKNOWN }
            ?.let { levelOf(it.text) == GridLevel.EMERGENCY } ?: false

    private const val EMERGENCY_WINDOW_MS = 12 * 3600 * 1000L

    /** Сообщение про всю страну или большинство областей. */
    private fun isNationwide(t: String): Boolean = listOf(
        "більшості областей", "більшості регіонів", "всіх областях", "усіх областях", "всій україні", "усій україні",
        "всіх регіонах", "усіх регіонах", "всій країні", "усій країні", "по всій території"
    ).any { it in t }

    /** Упоминается ли Полтавщина. */
    fun mentionsPoltava(text: String): Boolean = "полтав" in text.lowercase()

    suspend fun fetch(): List<GridPost>? = withContext(Dispatchers.IO) {
        // Сайт не ответил — берём сам канал.
        load(SHARED_URL) ?: load(PREVIEW_URL)
    }

    private fun load(url: String): List<GridPost>? =
        runCatching { httpRequest(url, accept = "text/html", readTimeoutMs = 12_000)?.let(::parse) }
            .getOrNull()?.takeIf { it.isNotEmpty() }?.let { relevantOnly(it) }

    fun cached(storage: RitmStorage): List<GridPost> = runCatching {
        val arr = JSONArray(storage.prefs.getString(CACHE_KEY, "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            GridPost(o.getString("t"), o.getLong("at"), o.optString("u", CHANNEL_URL))
        }.let { relevantOnly(it) }
    }.getOrDefault(emptyList())

    fun save(storage: RitmStorage, posts: List<GridPost>) {
        val arr = JSONArray()
        posts.forEach { arr.put(JSONObject().put("t", it.text).put("at", it.atMs).put("u", it.url)) }
        storage.prefs.edit().putString(CACHE_KEY, arr.toString()).apply()
    }
}

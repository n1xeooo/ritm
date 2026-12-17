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
    private const val CACHE_KEY = "grid_posts"
    private const val MAX_POSTS = 6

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
        }.sortedByDescending { it.atMs }.take(MAX_POSTS)
    }

    /** Итог по свежим сообщениям (за последние сутки): самое тревожное из них. */
    fun level(posts: List<GridPost>, nowMs: Long = System.currentTimeMillis()): GridLevel {
        val recent = posts.filter { nowMs - it.atMs < 24 * 3600 * 1000L }.ifEmpty { posts.take(1) }
        if (recent.isEmpty()) return GridLevel.UNKNOWN
        return recent.map { levelOf(it.text) }.maxBy { it.ordinal }
    }

    fun levelOf(text: String): GridLevel {
        val t = text.lowercase()
        return when {
            // Аварийные — только если касаются Полтавщины или всей страны: про Харьков в Полтаве пугать незачем.
            "аварійн" in t && (mentionsPoltava(t) || isNationwide(t)) -> GridLevel.EMERGENCY
            "аварійн" in t -> GridLevel.UNKNOWN
            "атак" in t || "обстріл" in t -> GridLevel.ATTACK
            "графік" in t && ("погодинн" in t || "відключен" in t) || "обмеження споживання" in t -> GridLevel.SCHEDULES
            "не прогнозується" in t || "не застосов" in t || "без відключень" in t || "стабільн" in t -> GridLevel.OK
            else -> GridLevel.UNKNOWN
        }
    }

    /** Сообщение про всю страну или большинство областей. */
    private fun isNationwide(t: String): Boolean =
        listOf("більшості областей", "всіх областях", "усіх областях", "всій україні", "усій україні", "всіх регіонах", "усіх регіонах").any { it in t }

    /** Упоминается ли Полтавщина. */
    fun mentionsPoltava(text: String): Boolean = "полтав" in text.lowercase()

    suspend fun fetch(): List<GridPost>? = withContext(Dispatchers.IO) {
        runCatching { httpRequest(PREVIEW_URL, accept = "text/html", readTimeoutMs = 12_000) }
            .getOrNull()?.let { parse(it) }?.takeIf { it.isNotEmpty() }
    }

    fun cached(storage: RitmStorage): List<GridPost> = runCatching {
        val arr = JSONArray(storage.prefs.getString(CACHE_KEY, "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            GridPost(o.getString("t"), o.getLong("at"), o.optString("u", CHANNEL_URL))
        }
    }.getOrDefault(emptyList())

    fun save(storage: RitmStorage, posts: List<GridPost>) {
        val arr = JSONArray()
        posts.forEach { arr.put(JSONObject().put("t", it.text).put("at", it.atMs).put("u", it.url)) }
        storage.prefs.edit().putString(CACHE_KEY, arr.toString()).apply()
    }
}

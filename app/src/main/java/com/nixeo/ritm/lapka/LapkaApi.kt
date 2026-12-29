package com.nixeo.ritm.lapka

import com.nixeo.ritm.KYIV_ZONE
import com.nixeo.ritm.httpRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate

sealed class LapkaApiResponse {
    data class Data(val body: String, val etag: String?) : LapkaApiResponse()
    object NotModified : LapkaApiResponse()
}

class LapkaApiException(
    val httpCode: Int,
    val apiCode: String?,
    message: String,
    val retryAfterSec: Long? = null
) : Exception(message)

/**
 * Несколько ключей «Лапки» по очереди. Исчерпанный ключ откладывается до времени из Retry-After
 * (или на час), пока остальные работают; если исчерпаны все — пробуем тот, что «освободится» раньше.
 */
object LapkaKeys {
    private val exhaustedUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun split(raw: String?): List<String> =
        raw.orEmpty().split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun order(keys: List<String>): List<String> {
        val now = System.currentTimeMillis()
        val (ready, resting) = keys.partition { (exhaustedUntil[it] ?: 0L) <= now }
        return ready + resting.sortedBy { exhaustedUntil[it] ?: 0L }
    }

    fun markExhausted(key: String, retryAfterSec: Long?) {
        val sec = (retryAfterSec ?: 3600L).coerceIn(60L, 24 * 3600L)
        exhaustedUntil[key] = System.currentTimeMillis() + sec * 1000L
    }

    /** 429 или ошибка про лимит/квоту — ключ временно исчерпан. */
    fun isQuotaError(e: LapkaApiException): Boolean {
        if (e.httpCode == 429) return true
        val text = ((e.apiCode ?: "") + " " + (e.message ?: "")).lowercase()
        return e.httpCode in setOf(402, 403) && listOf("limit", "quota", "ліміт", "лимит").any { it in text }
    }

    internal fun resetForTests() = exhaustedUntil.clear()
}

/**
 * На сайте «Ритма» главным источником выбрано облэнерго. Это не сбой: в [answer] обычно лежит общая копия
 * его графика (разбирает PoeSchedule.fromSite), а без неё приложение идёт к облэнерго само.
 */
class SiteUsesOblenergoException(val answer: String) : Exception("На сайті обрано обленерго")

/**
 * Графики «Лапки Світла» через сайт «Ритма»: он спрашивает «Лапку» один раз на всех и хранит ключ у себя.
 * Один ответ — сразу все очереди области, поэтому несколько мест обновляются одним запросом.
 * Последний запасной путь — «Лапка» напрямую ключами [apiKeys] (через запятую): [getQueueDirect].
 */
class LapkaApi(private val apiKeys: String) {
    /** [etag] — отметка сохранённого графика: если очередь не изменилась, вернётся [LapkaApiResponse.NotModified]. */
    suspend fun getQueue(queueId: String, etag: String? = null, force: Boolean = false): LapkaApiResponse = withContext(Dispatchers.IO) {
        val body = queueJson(region(force), queueId, LocalDate.now(KYIV_ZONE).toString())
        val tag = "${body.length}-${body.hashCode()}"
        if (tag == etag) LapkaApiResponse.NotModified else LapkaApiResponse.Data(body, tag)
    }

    /** Прямо к «Лапке»: у исчерпанного ключа запрос сразу повторяется со следующим. */
    suspend fun getQueueDirect(queueId: String, etag: String? = null): LapkaApiResponse {
        var lastError: LapkaApiException? = null
        for (key in LapkaKeys.order(LapkaKeys.split(apiKeys))) {
            try {
                return requestQueue(key, queueId, etag)
            } catch (e: LapkaApiException) {
                if (!LapkaKeys.isQuotaError(e)) throw e
                LapkaKeys.markExhausted(key, e.retryAfterSec)
                lastError = e
            }
        }
        throw lastError ?: LapkaApiException(0, "missing_api_key", "У збірці немає ключів «Лапки»")
    }

    private suspend fun requestQueue(apiKey: String, queueId: String, etag: String?): LapkaApiResponse =
        withContext(Dispatchers.IO) {
            require(queueId.matches(Regex("\\d{1,2}(?:\\.\\d{1,2})?"))) {
                "Invalid queue number: $queueId"
            }
            val url = java.net.URL("$DIRECT_URL/v1/regions/$DEFAULT_REGION_SLUG/queues/$queueId")
            val connection = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("User-Agent", "Ritm-Android")
                if (!etag.isNullOrBlank()) setRequestProperty("If-None-Match", etag)
            }

            try {
                val code = connection.responseCode
                if (code == java.net.HttpURLConnection.HTTP_NOT_MODIFIED) {
                    LapkaApiResponse.NotModified
                } else {
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.use { it.bufferedReader(Charsets.UTF_8).readText() }.orEmpty()

                    if (code !in 200..299) {
                        val apiError = parseApiError(body)
                        val retryAfter = connection.getHeaderField("Retry-After")
                        val details = buildString {
                            append(apiError.second ?: "HTTP $code")
                            if (!retryAfter.isNullOrBlank()) append(" (повтори через $retryAfter сек.)")
                        }
                        // Когда ключ снова заработает: Retry-After, иначе X-RateLimit-Reset (эпоха в секундах, полночь по Киеву).
                        val resetIn = connection.getHeaderField("X-RateLimit-Reset")?.trim()?.toLongOrNull()
                            ?.let { it - System.currentTimeMillis() / 1000 }?.takeIf { it > 0 }
                        throw LapkaApiException(code, apiError.first, details, retryAfter?.trim()?.toLongOrNull() ?: resetIn)
                    }

                    LapkaApiResponse.Data(
                        body = body,
                        etag = connection.getHeaderField("ETag")
                    )
                }
            } finally {
                connection.disconnect()
            }
        }

    private fun parseApiError(body: String): Pair<String?, String?> {
        return try {
            val error = JSONObject(body).optJSONObject("error")
            error?.optString("code")?.takeIf { it.isNotBlank() && it != "null" } to
                error?.optString("message")?.takeIf { it.isNotBlank() && it != "null" }
        } catch (_: Exception) {
            null to body.takeIf { it.isNotBlank() }
        }
    }

    private suspend fun region(force: Boolean): String = lock.withLock {
        val now = System.nanoTime()
        shared?.takeIf { now - it.second < if (force) FORCE_NS else SHARE_NS }?.let { return@withLock it.first }
        var answer = download()
        if (answer.isFailure && System.nanoTime() - now < QUICK_FAIL_NS) {
            // Сеть могла моргнуть (сменился Wi-Fi, телефон только включился): одна быстрая повторная попытка.
            kotlinx.coroutines.delay(1_500)
            answer = download()
        }
        val fresh = answer.getOrThrow()
        shared = fresh to System.nanoTime()
        fresh
    }

    private fun download(): Result<String> =
        runCatching { httpRequest(URL) ?: throw java.io.IOException("Сайт «Ритму» не віддав графік") }

    companion object {
        const val URL = "https://ritm-poltava.pages.dev/api/light?shared=1"
        private const val DIRECT_URL = "https://api.lapka.help"
        const val HOME_URL = "https://lapka.help"
        const val DEFAULT_REGION_SLUG = "poltava"

        // Экран, служба и все места вместе — один запрос к сайту в минуту; «Оновити зараз» — чаще.
        private const val SHARE_NS = 50_000_000_000L
        private const val FORCE_NS = 5_000_000_000L
        /** Долгое ожидание второй раз не повторяем: пора спрашивать запасной источник. */
        private const val QUICK_FAIL_NS = 4_000_000_000L
        private val lock = Mutex()
        @Volatile private var shared: Pair<String, Long>? = null

        /** Из ответа по области — одна очередь в том виде, который разбирает [LapkaQueueSchedule.fromJson]. */
        internal fun queueJson(region: String, queueId: String, todayIso: String): String {
            val root = JSONObject(region)
            if (root.optBoolean("off")) throw SiteUsesOblenergoException(region)
            // Сразу после полуночи в общей копии может быть ещё вчерашний день.
            check(root.optString("todayDateIso") == todayIso) { "Графік не на сьогодні" }
            val operators = root.getJSONArray("operators")
            val operator = (0 until operators.length()).map { operators.getJSONObject(it) }.first { it.optString("code") == "oblenergo" }
            val queues = operator.getJSONArray("queues")
            val queue = (0 until queues.length()).map { queues.getJSONObject(it) }.first { it.optString("id") == queueId }
            root.remove("operators")
            root.remove("operatorsSummary")
            operator.remove("queues")
            return JSONObject().put("region", root).put("operator", operator).put("queue", queue).put("liveStatus", JSONObject()).toString()
        }
    }
}

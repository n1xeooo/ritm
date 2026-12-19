package com.nixeo.ritm.lapka

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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

/** Minimal REST client: no Retrofit/OkHttp dependency is required. */
class LapkaApi(
    private val apiKeyProvider: () -> String?,
    private val regionSlug: String = DEFAULT_REGION_SLUG,
    private val operatorKey: String? = null
) {
    /**
     * Запрос очереди. Ключей может быть несколько (через запятую): если у текущего кончился суточный
     * лимит, он откладывается, и тот же запрос сразу повторяется со следующим ключом.
     */
    suspend fun getQueue(queueId: String, etag: String? = null): LapkaApiResponse {
        val keys = LapkaKeys.split(apiKeyProvider())
        if (keys.isEmpty()) throw LapkaApiException(0, "missing_api_key", "Добавь API-ключ «Лапки Світла» в настройках Ritm.")
        var lastError: LapkaApiException? = null
        for (key in LapkaKeys.order(keys)) {
            try {
                return requestQueue(key, queueId, etag)
            } catch (e: LapkaApiException) {
                if (!LapkaKeys.isQuotaError(e)) throw e
                LapkaKeys.markExhausted(key, e.retryAfterSec)
                lastError = e
            }
        }
        throw lastError!!
    }

    private suspend fun requestQueue(apiKey: String, queueId: String, etag: String?): LapkaApiResponse =
        withContext(Dispatchers.IO) {
            require(queueId.matches(Regex("\\d{1,2}(?:\\.\\d{1,2})?"))) {
                "Invalid queue number: $queueId"
            }
            require(regionSlug.matches(Regex("[a-z0-9-]+"))) { "Invalid region slug" }


            val operatorQuery = operatorKey?.takeIf { it.isNotBlank() }?.let {
                "?operator=${URLEncoder.encode(it, "UTF-8")}"
            }.orEmpty()
            val url = URL("$BASE_URL/v1/regions/$regionSlug/queues/$queueId$operatorQuery")
            val connection = (url.openConnection() as HttpURLConnection).apply {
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
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    LapkaApiResponse.NotModified
                } else {
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.use { it.readFullyAsText() }.orEmpty()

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

    private fun InputStream.readFullyAsText(): String =
        BufferedReader(InputStreamReader(this, Charsets.UTF_8)).use { it.readText() }

    companion object {
        const val BASE_URL = "https://api.lapka.help"
        const val DEFAULT_REGION_SLUG = "poltava"
    }
}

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

/**
 * Графики «Лапки Світла» через сайт «Ритма»: он спрашивает «Лапку» один раз на всех и хранит ключ у себя.
 * Один ответ — сразу все очереди области, поэтому несколько мест обновляются одним запросом.
 */
class LapkaApi {

    /** [etag] — отметка сохранённого графика: если очередь не изменилась, вернётся [LapkaApiResponse.NotModified]. */
    suspend fun getQueue(queueId: String, etag: String? = null): LapkaApiResponse = withContext(Dispatchers.IO) {
        val body = queueJson(region(), queueId, LocalDate.now(KYIV_ZONE).toString())
        val tag = "${body.length}-${body.hashCode()}"
        if (tag == etag) LapkaApiResponse.NotModified else LapkaApiResponse.Data(body, tag)
    }

    private suspend fun region(): String = lock.withLock {
        val now = System.nanoTime()
        shared?.takeIf { now - it.second < SHARE_NS }?.let { return@withLock it.first }
        val fresh = httpRequest(URL) ?: throw java.io.IOException("Сайт «Ритму» не віддав графік")
        shared = fresh to now
        fresh
    }

    companion object {
        const val URL = "https://ritm-poltava.pages.dev/api/light"
        const val HOME_URL = "https://lapka.help"
        const val DEFAULT_REGION_SLUG = "poltava"

        // Места обновляются подряд — им хватает одного скачанного ответа.
        private const val SHARE_NS = 10_000_000_000L
        private val lock = Mutex()
        @Volatile private var shared: Pair<String, Long>? = null

        /** Из ответа по области — одна очередь в том виде, который разбирает [LapkaQueueSchedule.fromJson]. */
        internal fun queueJson(region: String, queueId: String, todayIso: String): String {
            val root = JSONObject(region)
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

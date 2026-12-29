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
 * На сайте «Ритма» главным источником выбрано облэнерго. Это не сбой: в [answer] обычно лежит общая копия
 * его графика (разбирает PoeSchedule.fromSite), а без неё приложение идёт к облэнерго само.
 */
class SiteUsesOblenergoException(val answer: String) : Exception("На сайті обрано обленерго")

/**
 * Графики «Лапки Світла» через сайт «Ритма»: он спрашивает «Лапку» один раз на всех и хранит ключ у себя.
 * Один ответ — сразу все очереди области, поэтому несколько мест обновляются одним запросом.
 */
class LapkaApi {
    /** [etag] — отметка сохранённого графика: если очередь не изменилась, вернётся [LapkaApiResponse.NotModified]. */
    suspend fun getQueue(queueId: String, etag: String? = null, force: Boolean = false): LapkaApiResponse = withContext(Dispatchers.IO) {
        val body = queueJson(region(force), queueId, LocalDate.now(KYIV_ZONE).toString())
        val tag = "${body.length}-${body.hashCode()}"
        if (tag == etag) LapkaApiResponse.NotModified else LapkaApiResponse.Data(body, tag)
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

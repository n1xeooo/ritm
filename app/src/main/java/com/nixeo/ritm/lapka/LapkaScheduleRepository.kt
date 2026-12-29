package com.nixeo.ritm.lapka

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Result returned by the repository. */
data class LapkaLoadResult(
    val schedule: LapkaQueueSchedule,
    /** True when the displayed body came from local cache (including a 304 response). */
    val fromCache: Boolean,
    /** Time when this body was last successfully downloaded, in epoch milliseconds. */
    val lastSuccessfulAtMs: Long,
    /** Time of the most recent refresh attempt, in epoch milliseconds. */
    val lastCheckedAtMs: Long,
    /** Non-null when refresh failed and the repository had to fall back to cached data. */
    val refreshError: String? = null,
    val notModified: Boolean = false
)

/**
 * Small local cache for the last valid Lapka response per queue.
 * Keep one instance for the app and call refresh() no more often than needed
 * (Lapka's published guidance recommends a five-minute polling interval).
 */
class LapkaScheduleRepository(
    context: Context,
    private val api: LapkaApi
) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun getCached(queueId: String): LapkaLoadResult? = withContext(Dispatchers.IO) {
        readCached(queueId)?.let { cached ->
            LapkaLoadResult(
                schedule = cached.schedule,
                fromCache = true,
                lastSuccessfulAtMs = cached.savedAt,
                lastCheckedAtMs = cached.checkedAt
            )
        }
    }

    /**
     * Fetches fresh data; if the network fails, returns the last valid cached schedule.
     * [direct] — спросить «Лапку» напрямую, а не общую копию на сайте «Ритма».
     */
    suspend fun refresh(queueId: String, direct: Boolean = false, force: Boolean = false): LapkaLoadResult = withContext(Dispatchers.IO) {
        val cached = readCached(queueId)
        val now = System.currentTimeMillis()

        try {
            when (val response = ask(queueId, cached?.etag, direct, force)) {
                is LapkaApiResponse.Data -> saveAndReturn(queueId, response.body, response.etag, now)
                LapkaApiResponse.NotModified -> {
                    if (cached != null) {
                        preferences.edit().putLong(checkedAtKey(queueId), now).apply()
                        LapkaLoadResult(
                            schedule = cached.schedule,
                            fromCache = true,
                            lastSuccessfulAtMs = cached.savedAt,
                            lastCheckedAtMs = now,
                            notModified = true
                        )
                    } else {
                        // Defensive retry: a 304 is useless when the local body is missing.
                        when (val retry = ask(queueId, null, direct, force)) {
                            is LapkaApiResponse.Data -> saveAndReturn(queueId, retry.body, retry.etag, now)
                            LapkaApiResponse.NotModified -> throw IllegalStateException(
                                "API returned 304, but there is no cached schedule."
                            )
                        }
                    }
                }
            }
        } catch (off: SiteUsesOblenergoException) {
            throw off
        } catch (error: Exception) {
            if (cached != null) {
                // Время проверки не трогаем: иначе старый график минуту считался бы только что проверенным.
                LapkaLoadResult(
                    schedule = cached.schedule,
                    fromCache = true,
                    lastSuccessfulAtMs = cached.savedAt,
                    lastCheckedAtMs = now,
                    refreshError = error.message ?: "Не удалось обновить расписание"
                )
            } else {
                throw error
            }
        }
    }

    private suspend fun ask(queueId: String, etag: String?, direct: Boolean, force: Boolean): LapkaApiResponse =
        if (direct) api.getQueueDirect(queueId, etag) else api.getQueue(queueId, etag, force)

    fun clearCached(queueId: String) {
        preferences.edit()
            .remove(bodyKey(queueId))
            .remove(etagKey(queueId))
            .remove(savedAtKey(queueId))
            .remove(checkedAtKey(queueId))
            .apply()
    }

    private fun saveAndReturn(
        queueId: String,
        body: String,
        etag: String?,
        now: Long
    ): LapkaLoadResult {
        val schedule = LapkaQueueSchedule.fromJson(body)
        require(schedule.queueId == queueId) {
            "API returned queue ${schedule.queueId}, but Ritm requested $queueId."
        }
        require(schedule.regionSlug == LapkaApi.DEFAULT_REGION_SLUG) {
            "API returned region ${schedule.regionSlug}, expected ${LapkaApi.DEFAULT_REGION_SLUG}."
        }

        preferences.edit()
            .putString(bodyKey(queueId), body)
            .putString(etagKey(queueId), etag)
            .putLong(savedAtKey(queueId), now)
            .putLong(checkedAtKey(queueId), now)
            .apply()

        return LapkaLoadResult(
            schedule = schedule,
            fromCache = false,
            lastSuccessfulAtMs = now,
            lastCheckedAtMs = now
        )
    }

    private fun readCached(queueId: String): CachedSchedule? {
        val body = preferences.getString(bodyKey(queueId), null) ?: return null
        return try {
            val schedule = LapkaQueueSchedule.fromJson(body)
            CachedSchedule(
                schedule = schedule,
                etag = preferences.getString(etagKey(queueId), null),
                savedAt = preferences.getLong(savedAtKey(queueId), 0L),
                checkedAt = preferences.getLong(checkedAtKey(queueId), 0L)
            )
        } catch (_: Exception) {
            clearCached(queueId)
            null
        }
    }

    private data class CachedSchedule(
        val schedule: LapkaQueueSchedule,
        val etag: String?,
        val savedAt: Long,
        val checkedAt: Long
    )

    private fun safeQueueKey(queueId: String): String = queueId.replace('.', '_')
    private fun bodyKey(queueId: String) = "body_${safeQueueKey(queueId)}"
    private fun etagKey(queueId: String) = "etag_${safeQueueKey(queueId)}"
    private fun savedAtKey(queueId: String) = "saved_${safeQueueKey(queueId)}"
    private fun checkedAtKey(queueId: String) = "checked_${safeQueueKey(queueId)}"

    companion object {
        private const val PREFS_NAME = "ritm_lapka_schedule_cache"
    }
}

package com.nixeo.ritm.gps

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * Опрос живых машин. Запускается из корутины экрана и останавливается вместе с ним.
 * Если запрос падает, последние успешные данные остаются на экране, а ошибка показывается отдельно.
 */
class GpsRealtimeRepository(
    private val fetch: suspend () -> String,
    private val pollIntervalMs: Long = 5_000L
) {
    data class State(
        val cars: List<GpsOnlineParser.Car> = emptyList(),
        val routes: List<GpsOnlineParser.RouteSummary> = emptyList(),
        /** Момент (мс) последнего успешного ответа. */
        val updatedAtMs: Long? = null,
        val error: String? = null,
        val loading: Boolean = true,
        val paused: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun setPaused(paused: Boolean) {
        _state.value = _state.value.copy(paused = paused)
    }

    suspend fun refreshOnce() {
        try {
            val body = fetch()
            val nowMs = System.currentTimeMillis()
            _state.value = _state.value.copy(
                cars = GpsOnlineParser.parse(body, nowEpochSec = nowMs / 1000),
                routes = GpsOnlineParser.parseRouteSummaries(body),
                updatedAtMs = nowMs,
                error = null,
                loading = false
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                error = e.message ?: "ошибка сети",
                loading = false
            )
        }
    }

    suspend fun run() {
        while (currentCoroutineContext().isActive) {
            if (!_state.value.paused) {
                refreshOnce()
            }
            delay(pollIntervalMs)
        }
    }
}


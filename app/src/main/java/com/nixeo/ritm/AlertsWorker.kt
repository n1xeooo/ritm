package com.nixeo.ritm

import android.content.Context
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Одна проверка тревог для всех: приложение на экране, живая служба в фоне и запасная задача WorkManager.
 * Уведомляет о начале тревоги, смене уровня и отбое — сравнивая с сохранённым состоянием,
 * поэтому одно и то же событие не приходит дважды, кто бы его ни заметил первым.
 * Раз в минуту спрашиваем сайт «Ритма» ([UkraineAlarm]); не ответил — сразу следом сервер, который опрашивает API,
 * а в следующую минуту снова начинаем с сайта.
 */
object AlertsWatch {
    private val lock = Mutex()
    private var askedMs: Long? = null
    private var okMs: Long? = null
    private var last: Pair<AlertState, AppLanguage>? = null

    /** Экран, служба и запасная задача спрашивают каждый сам — вместе всё равно выходит один запрос в минуту. */
    private const val MIN_GAP_MS = 55_000L
    /** Столько без ответа — и «тревоги нет» говорить уже нельзя. */
    private const val STALE_MS = 5 * 60_000L

    /**
     * Состояние тревоги; null — узнать не удалось, остаётся прежнее. Если ответов нет давно, а тревоги не было, —
     * [AlertState.NONE]: на экране «нет данных», а не «спокойно». Известную тревогу без отбоя не гасим.
     */
    suspend fun check(context: Context, storage: RitmStorage = RitmStorage(context)): AlertState? = lock.withLock {
        val lang = storage.language
        val now = SystemClock.elapsedRealtime()
        val recent = last?.takeIf { it.second == lang }?.first
        // Неудачный запрос тоже считается: лимит API общий, второй подряд только потратил бы его.
        if (askedMs?.let { now - it < MIN_GAP_MS } == true) return@withLock if (stale(now)) unknown(storage, lang) else recent
        askedMs = now
        val fresh = fetch(lang) ?: return@withLock if (stale(SystemClock.elapsedRealtime())) unknown(storage, lang) else null
        okMs = SystemClock.elapsedRealtime()
        last = fresh to lang
        val wasActive = storage.lastAlertActive
        val wasLevel = storage.lastAlertLevel
        val wasKind = storage.lastAlertKind
        val wasPlace = storage.lastAlertPlace
        storage.lastAlertActive = fresh.active
        storage.lastAlertLevel = if (fresh.active) fresh.level.name else null
        if (fresh.active) {
            storage.lastAlertKind = fresh.kindCode
            storage.lastAlertPlace = fresh.place
        }
        if (storage.notifyAlerts) {
            when {
                fresh.active && !wasActive -> RitmNotifications.showAlert(
                    context, ALERT_NOTIFICATION_ID, AlertTexts.startTitle(fresh, lang), AlertTexts.startText(fresh, lang)
                )
                fresh.active && wasLevel != fresh.level.name -> RitmNotifications.showAlert(
                    context, ALERT_NOTIFICATION_ID, AlertTexts.levelTitle(fresh, lang), AlertTexts.levelText(fresh, lang)
                )
                !fresh.active && wasActive -> RitmNotifications.showAlert(
                    context, ALERT_NOTIFICATION_ID, AlertTexts.endTitle(lang), AlertTexts.endText(wasKind, wasPlace, lang), end = true
                )
            }
        }
        fresh
    }

    private fun stale(now: Long) = okMs.let { it == null || now - it >= STALE_MS }

    private fun unknown(storage: RitmStorage, lang: AppLanguage): AlertState? =
        if (storage.lastAlertActive) null else AlertState.NONE.copy(text = lang.tr("нет данных", "немає даних", "no data"))

    private suspend fun fetch(lang: AppLanguage): AlertState? = withContext(Dispatchers.IO) {
        fun ask(url: String): AlertState? {
            // Свежесть ответа — по часам сервера: спешат часы телефона — и тревоги пропали бы совсем.
            var now = java.time.Instant.now()
            val body = runCatching { httpRequest(url, readTimeoutMs = 8_000) { now = java.time.Instant.ofEpochMilli(it) } }.getOrNull()
            return body?.let { UkraineAlarm.parse(it, lang, now) }
        }
        ask(UkraineAlarm.URL) ?: ask(UkraineAlarm.RESERVE) ?: UkraineAlarm.askDirectly(lang)
    }
}

/** Запасная проверка, если живую службу выключили или Android её остановил: раз в ~15 минут. */
class AlertsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val storage = RitmStorage(applicationContext)
        if (!storage.notifyAlerts || !storage.backgroundAlerts) return Result.success()
        AlertsWatch.check(applicationContext, storage)
        return Result.success()
    }

    companion object {
        private const val NAME = "ritm_alerts_background"

        fun configure(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<AlertsWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

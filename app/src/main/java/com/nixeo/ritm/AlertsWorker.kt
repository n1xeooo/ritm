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
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Одна проверка тревог для всех: приложение на экране, живая служба в фоне и запасная задача WorkManager.
 * Уведомляет о начале тревоги, смене уровня и отбое — сравнивая с сохранённым состоянием,
 * поэтому одно и то же событие не приходит дважды, кто бы его ни заметил первым.
 * Основной источник — «Повітряна тривога» через сервер «Ритма» ([UkraineAlarm]), запасной — отчёт alerts.in.ua.
 */
object AlertsWatch {
    private val lock = Mutex()
    @Volatile private var modifiedHeader: String? = null
    private class CachedAlert(val state: AlertState, val lang: AppLanguage)
    @Volatile private var lastState: CachedAlert? = null
    /** Когда основной источник ответил в последний раз (часы с запуска телефона — их не переводят). */
    @Volatile private var primaryOkMs: Long? = null

    /** Свежее состояние тревоги; null — узнать не удалось, остаётся прежнее. */
    suspend fun check(context: Context, storage: RitmStorage = RitmStorage(context)): AlertState? = lock.withLock {
        val lang = storage.language
        val fresh = fetch(lang) ?: return@withLock null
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

    private suspend fun fetch(lang: AppLanguage): AlertState? {
        val primary = withContext(Dispatchers.IO) {
            runCatching { httpRequest(UkraineAlarm.URL) }.getOrNull()?.let { UkraineAlarm.parse(it, lang) }
        }
        val now = SystemClock.elapsedRealtime()
        if (primary != null) {
            primaryOkMs = now
            return primary
        }
        return if (UkraineAlarm.useFallback(primaryOkMs, now)) fetchReport(lang) else null
    }

    /** Запасной отчёт. Запрос условный (If-Modified-Since): пока он не менялся, сервер отвечает пустым 304. */
    private suspend fun fetchReport(lang: AppLanguage): AlertState? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(AlertsRepository.SOURCE_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", "RitmApp/1.0 (Android)")
                setRequestProperty("Accept", "text/markdown, text/plain;q=0.9, */*;q=0.8")
                val cached = lastState
                if (cached != null && cached.lang == lang) modifiedHeader?.let { setRequestProperty("If-Modified-Since", it) }
            }
            try {
                when (conn.responseCode) {
                    HttpURLConnection.HTTP_NOT_MODIFIED -> lastState?.state
                    in 200..299 -> {
                        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        AlertsRepository.parse(body, lang)?.also {
                            modifiedHeader = conn.getHeaderField("Last-Modified")
                            lastState = CachedAlert(it, lang)
                        }
                    }
                    else -> null
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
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

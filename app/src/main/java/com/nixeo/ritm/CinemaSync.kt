package com.nixeo.ritm

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Общая логика расписания кино для приложения и фонового обновления:
 * загрузка на языке приложения, сохранение на устройстве и уведомление о новых сеансах.
 */
object CinemaSync {

    /** Сохранённое расписание на текущем языке, только с сегодняшнего дня. */
    fun cached(storage: RitmStorage): Map<String, List<CinemaMovie>> =
        upcoming(storage.loadCinemaCache(storage.language).orEmpty())

    /** Загружает расписание; null — сайт недоступен или разметка не распознана. */
    suspend fun refresh(
        context: Context,
        storage: RitmStorage,
        force: Boolean = false
    ): Map<String, List<CinemaMovie>>? {
        val lang = storage.language
        val data = MultiplexRepository.load(lang, force) ?: return null
        val days = upcoming(data)
        storage.saveCinemaCache(lang, days)
        notifyAboutNewSessions(context, storage, days, lang)
        return days
    }

    private fun upcoming(days: Map<String, List<CinemaMovie>>): Map<String, List<CinemaMovie>> {
        val today = LocalDate.now(KYIV_ZONE).toString()
        return days.filterKeys { it >= today }.toSortedMap()
    }

    /**
     * Сравнивает сеансы с уже виденными. Ключ — ссылка на покупку: она одинакова на обоих языках,
     * поэтому смена языка не выдаёт старые сеансы за новые. Первая загрузка только запоминает сеансы.
     */
    private fun notifyAboutNewSessions(
        context: Context,
        storage: RitmStorage,
        days: Map<String, List<CinemaMovie>>,
        lang: AppLanguage
    ) {
        val movies = days.values.flatten()
        val keys = movies.flatMap { movie -> movie.sessions.map { it.bookingUrl } }.toSet()
        if (keys.isEmpty()) return
        val previous = storage.lastCinemaKeys
        storage.lastCinemaKeys = keys
        if (previous.isEmpty() || !storage.notifyCinema) return

        val fresh = keys - previous
        if (fresh.isEmpty()) return
        val title = movies.firstOrNull { movie -> movie.sessions.any { it.bookingUrl in fresh } }?.title ?: return
        RitmNotifications.showCity(
            context,
            CINEMA_NOTIFICATION_ID,
            lang.tr("Новые сеансы в кино", "Нові сеанси в кіно", "New cinema showtimes", "Neue Kinovorstellungen", "映画の新しい上映回", "عروض سينما جديدة", "הקרנות חדשות בקולנוע"),
            lang.tr(
                "Multiplex Экватор: $title. Новых сеансов: ${fresh.size}",
                "Multiplex Екватор: $title. Нових сеансів: ${fresh.size}",
                "Multiplex Ekvator: $title. New showtimes: ${fresh.size}",
                "Multiplex Ekwator: $title. Neue Vorstellungen: ${fresh.size}",
                "Multiplex エクヴァトル：$title。新しい上映回: ${fresh.size}",
                "Multiplex إكفاتور: $title. عروض جديدة: ${fresh.size}",
                "Multiplex אקווטור: $title. הקרנות חדשות: ${fresh.size}"
            )
        )
    }
}

/**
 * Ежедневное фоновое обновление городских данных: расписание кино и список укрытий.
 * Запускается раз в сутки около 08:00 по Киеву, когда есть сеть; при сбое повторяет попытку.
 */
class CityDailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val storage = RitmStorage(applicationContext)
        // Укрытия меняются редко: обновляются, только если кэш старше суток; ошибка не мешает кино.
        runCatching { SheltersSync.refresh(storage) }
        val data = CinemaSync.refresh(applicationContext, storage, force = true)
        return if (data != null) Result.success() else Result.retry()
    }

    companion object {
        private const val NAME = "ritm_city_daily"
        private const val RUN_HOUR = 8

        fun schedule(context: Context) {
            val now = ZonedDateTime.now(KYIV_ZONE)
            var next = now.withHour(RUN_HOUR).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delayMinutes = Duration.between(now, next).toMinutes()

            val request = PeriodicWorkRequestBuilder<CityDailyWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

package com.nixeo.ritm

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Проверка тревог, когда приложение закрыто. Push-сервера нет, поэтому это периодическая
 * фоновая задача WorkManager: не чаще раза в 15 минут, точное время выбирает Android.
 * Уведомляет только о начале тревоги (переход «нет → есть»). Пока приложение открыто,
 * тревоги проверяются чаще в RitmViewModel, а общий флаг lastAlertActive не даёт уведомить дважды.
 */
class AlertsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val storage = RitmStorage(applicationContext)
        if (!storage.notifyAlerts || !storage.backgroundAlerts) return Result.success()
        val state = AlertsRepository.load(storage.language) ?: return Result.success()

        val wasActive = storage.lastAlertActive
        storage.lastAlertActive = state.active
        if (state.active && !wasActive) {
            val lang = storage.language
            RitmNotifications.showAlert(
                applicationContext,
                ALERT_NOTIFICATION_ID,
                lang.tr("Тревога в Полтаве", "Тривога у Полтаві", "Alert in Poltava", "Alarm in Poltawa", "ポルタヴァで警報", "إنذار في بولتافا", "אזעקה בפולטבה"),
                AlertTexts.notification(state, lang)
            )
        }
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

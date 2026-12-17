package com.nixeo.ritm

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Фоновое обновление графика. Android сам решает точное время запуска (не чаще 15 минут). */
class RitmSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val storage = RitmStorage(applicationContext)
        // Основная очередь и места с включёнными уведомлениями (иначе об изменениях их графика не узнать).
        // Итог — по основной: сбой одного места не мешает перепланировать напоминания.
        val queues = (listOf(storage.selectedQueue) + storage.notifyQueues()).distinct()
        val result = ScheduleRepository.syncQueues(applicationContext, storage, queues)
        if (result.ok) {
            RitmReminderScheduler.reschedule(
                context = applicationContext,
                versions = result.versions,
                queue = storage.selectedQueue,
                enabled = storage.notifyEnabled,
                leadMinutes = storage.leadMinutes,
                quietHoursEnabled = storage.quietHoursEnabled,
                quietStartHour = storage.quietStartHour,
                quietEndHour = storage.quietEndHour
            )
        }
        // Каждый шаг отдельно: сбой одного (календарь, сводка) не отменяет остальные.
        runCatching { RitmWidgetProvider.refreshAll(applicationContext) }
        runCatching { TomorrowSummary.maybeNotify(applicationContext, storage) }
        runCatching { MorningSummary.maybeNotify(applicationContext, storage) }
        runCatching { CalendarExport.syncIfEnabled(applicationContext, storage) }
        runCatching { HomeSensor.checkAndNotify(applicationContext, storage) }
        runCatching { HomeSensor.backupCheck(applicationContext, storage) }
        // Новая версия приложения — сам не чаще раза в 6 часов; сбой проверки не мешает графику.
        runCatching { UpdateChecker.checkInBackground(applicationContext, storage) }
        return Result.success()
    }

    companion object {
        private const val NAME = "ritm_schedule_sync"
        private const val ONE_TIME_NAME = "ritm_schedule_sync_now"

        fun configure(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) {
                wm.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<RitmSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun syncNow(context: Context) {
            val wm = WorkManager.getInstance(context.applicationContext)
            val request = OneTimeWorkRequestBuilder<RitmSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniqueWork(ONE_TIME_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}


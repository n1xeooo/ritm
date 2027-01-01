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
import kotlinx.coroutines.sync.withLock

/** Фоновое обновление графика. Android сам решает точное время запуска (не чаще 15 минут). */
class RitmSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        runOnce(applicationContext)
        return Result.success()
    }

    companion object {
        private val runLock = kotlinx.coroutines.sync.Mutex()

        /**
         * Одно фоновое обновление: график, напоминания, виджеты, сводки, датчик, проверка версии.
         * Его делает и эта задача (раз в ~15 мин), и живая служба (каждые 5 мин) — не одновременно.
         */
        suspend fun runOnce(context: Context) {
            runLock.withLock { syncAll(context) }
        }

        private suspend fun syncAll(context: Context) {
            val storage = RitmStorage(context)
            // Основная очередь и места с включёнными уведомлениями (иначе об изменениях их графика не узнать).
            // Итог — по основной: сбой одного места не мешает перепланировать напоминания.
            val queues = (listOf(storage.selectedQueue) + storage.notifyQueues()).distinct()
            val result = ScheduleRepository.syncQueues(context, storage, queues)
            if (result.ok) {
                RitmReminderScheduler.reschedule(
                    context = context,
                    versions = result.versions,
                    queue = storage.selectedQueue,
                    enabled = storage.notifyEnabled,
                    leadMinutes = storage.leadMinutes,
                    quietHoursEnabled = storage.quietHoursEnabled,
                    quietStartHour = storage.quietStartHour,
                    quietEndHour = storage.quietEndHour
                )
            }
            // Каждый шаг отдельно: сбой одного (сводка, датчик) не отменяет остальные.
            runCatching { RitmWidgetProvider.refreshAll(context) }
            runCatching { TomorrowSummary.maybeNotify(context, storage) }
            runCatching { MorningSummary.maybeNotify(context, storage) }
            runCatching { HomeSensor.checkAndNotify(context, storage) }
            runCatching { HomeSensor.backupCheck(context, storage) }
            runCatching { Announcements.check(context, storage) }
            runCatching { Utilities.check(context) }
            // Новая версия приложения — запасной путь, если служба остановлена; сбой проверки не мешает графику.
            runCatching { UpdateChecker.checkInBackground(context, storage) }
        }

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


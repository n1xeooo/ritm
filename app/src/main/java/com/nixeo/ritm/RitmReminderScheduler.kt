package com.nixeo.ritm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.zip.CRC32

/**
 * Напоминания перед переключением света для выбранной очереди.
 * Пересоздаются при каждом обновлении графика, смене очереди или настроек.
 */
object RitmReminderScheduler {
    const val ACTION_REMINDER = "com.nixeo.ritm.ACTION_REMINDER"
    const val EXTRA_QUEUE = "queue"
    const val EXTRA_STATE = "next_state"
    const val EXTRA_LEAD = "lead"
    const val EXTRA_TIME = "time"

    private const val PREFS = "ritm_alarms"
    private const val KEY_CODES = "codes"
    private val dateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    data class PlannedReminder(
        val code: Int,
        val fireAtMillis: Long,
        val queue: String,
        val nextState: SlotState,
        val leadMinutes: Int,
        val changeTimeLabel: String
    )

    fun canScheduleExactAlarms(context: Context): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    fun isHourInQuietRange(hour: Int, startHour: Int, endHour: Int): Boolean {
        return if (startHour == endHour) {
            false
        } else if (startHour < endHour) {
            hour in startHour until endHour
        } else {
            hour >= startHour || hour < endHour
        }
    }

    fun collectPlannedReminders(
        versions: List<ScheduleVersion>,
        queue: String,
        leadMinutes: Int,
        nowMs: Long,
        quietHoursEnabled: Boolean = false,
        quietStartHour: Int = 23,
        quietEndHour: Int = 7
    ): List<PlannedReminder> {
        if (queue !in ALL_QUEUES) return emptyList()
        val lead = leadMinutes.coerceIn(1, 180)

        val latestByDate = versions
            .filter { queue in it.availableQueues }
            .groupBy { it.dateLabel }
            .mapNotNull { (label, dayVersions) ->
                val date = runCatching { LocalDate.parse(label, dateFmt) }.getOrNull() ?: return@mapNotNull null
                val best = dayVersions.maxByOrNull { it.updatedAtEpochMillis } ?: return@mapNotNull null
                val slots = best.queues[queue]?.takeIf { it.size == SLOTS_PER_DAY } ?: return@mapNotNull null
                date to slots
            }
            .toMap()

        val planned = mutableListOf<PlannedReminder>()
        for ((date, slots) in latestByDate.toSortedMap()) {
            val prevDayLastSlot = latestByDate[date.minusDays(1)]?.lastOrNull()

            for (slot in 0 until SLOTS_PER_DAY) {
                val before = if (slot == 0) prevDayLastSlot else slots[slot - 1]
                val after = slots[slot]
                if (before == null || before == after || before == SlotState.MAYBE || after == SlotState.MAYBE) {
                    continue
                }

                val changeAt = LocalDateTime.of(date, LocalTime.MIDNIGHT).plusMinutes(slot * 30L)
                val fireZoned = changeAt.minusMinutes(lead.toLong()).atZone(KYIV_ZONE)
                val fireAt = fireZoned.toInstant().toEpochMilli()
                if (fireAt <= nowMs + 5_000L) continue

                if (quietHoursEnabled) {
                    val fireHour = Instant.ofEpochMilli(fireAt).atZone(KYIV_ZONE).hour
                    if (isHourInQuietRange(fireHour, quietStartHour, quietEndHour)) continue
                }

                planned += PlannedReminder(
                    code = codeFor(date, queue, slot),
                    fireAtMillis = fireAt,
                    queue = queue,
                    nextState = after,
                    leadMinutes = lead,
                    changeTimeLabel = slotToTime(slot)
                )
            }
        }
        return planned
    }

    fun reschedule(
        context: Context,
        versions: List<ScheduleVersion>,
        queue: String,
        enabled: Boolean,
        leadMinutes: Int,
        quietHoursEnabled: Boolean = RitmStorage(context).quietHoursEnabled,
        quietStartHour: Int = RitmStorage(context).quietStartHour,
        quietEndHour: Int = RitmStorage(context).quietEndHour,
        /** Места, для которых пользователь включил уведомления, — напоминания и по ним. */
        extraQueues: List<String> = RitmStorage(context).loadFavorites().filter { it.notify }.map { it.queue }
    ) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        cancelPrevious(app, am, prefs.getStringSet(KEY_CODES, emptySet()).orEmpty())
        prefs.edit().remove(KEY_CODES).apply()
        if (!enabled) return

        val planned = (listOf(queue) + extraQueues).distinct().filter { it in ALL_QUEUES }.flatMap { q ->
            collectPlannedReminders(
                versions = versions,
                queue = q,
                leadMinutes = leadMinutes,
                nowMs = System.currentTimeMillis(),
                quietHoursEnabled = quietHoursEnabled,
                quietStartHour = quietStartHour,
                quietEndHour = quietEndHour
            )
        }

        val codes = HashSet<String>(planned.size)
        for (item in planned) {
            val intent = Intent(app, RitmReminderReceiver::class.java).apply {
                action = ACTION_REMINDER
                putExtra(EXTRA_QUEUE, item.queue)
                putExtra(EXTRA_STATE, item.nextState.code)
                putExtra(EXTRA_LEAD, item.leadMinutes)
                putExtra(EXTRA_TIME, item.changeTimeLabel)
            }
            val pi = PendingIntent.getBroadcast(
                app, item.code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarm(am, item.fireAtMillis, pi)
            codes += item.code.toString()
        }
        prefs.edit().putStringSet(KEY_CODES, codes).apply()
    }

    private fun cancelPrevious(app: Context, am: AlarmManager, codes: Set<String>) {
        for (raw in codes) {
            val code = raw.toIntOrNull() ?: continue
            val pi = PendingIntent.getBroadcast(
                app, code,
                Intent(app, RitmReminderReceiver::class.java).setAction(ACTION_REMINDER),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: continue
            am.cancel(pi)
            pi.cancel()
        }
    }

    @SuppressLint("NewApi")
    private fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent) {
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exactAllowed) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun codeFor(date: LocalDate, queue: String, slot: Int): Int {
        val crc = CRC32().apply { update("$date|$queue|$slot".toByteArray(Charsets.UTF_8)) }.value
        return (crc and 0x7FFFFFFFL).toInt()
    }
}

class RitmReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != RitmReminderScheduler.ACTION_REMINDER) return
        val queue = intent.getStringExtra(RitmReminderScheduler.EXTRA_QUEUE) ?: return
        val state = SlotState.fromCode(intent.getIntExtra(RitmReminderScheduler.EXTRA_STATE, SlotState.MAYBE.code))
        if (state == SlotState.MAYBE) return
        val lead = intent.getIntExtra(RitmReminderScheduler.EXTRA_LEAD, 15)
        val time = intent.getStringExtra(RitmReminderScheduler.EXTRA_TIME).orEmpty()

        val storage = RitmStorage(context)
        val strings = stringsFor(storage.language)
        val placeSuffix = storage.labelForQueue(queue)?.let { " · $it" }.orEmpty()

        RitmNotifications.showReminder(
            context = context,
            id = "reminder_${queue}_$time".hashCode(),
            title = "${strings.queueTitle} $queue$placeSuffix",
            text = reminderText(state, lead, time, strings.lang),
            strings = strings
        )
        RitmWidgetProvider.refreshAll(context)
        // Телефон-датчик после перезагрузки снова начинает следить за светом.
        if (HomeSensor.isSensor(storage)) PowerSensorService.start(context)
    }
}

/** Текст напоминания перед переключением: [state] — состояние, которое наступит в [time]. */
internal fun reminderText(state: SlotState, lead: Int, time: String, lang: AppLanguage): String =
    if (state == SlotState.OUT) {
        lang.tr(
            "Через $lead мин отключение света (в $time)", "Через $lead хв вимкнення світла (о $time)",
            "Power goes off in $lead min (at $time)", "Strom geht in $lead Min. aus (um $time)",
            "$lead 分後に停電（$time）", "تنقطع الكهرباء بعد $lead د (الساعة $time)",
            "החשמל ייפסק בעוד $lead דק׳ (ב‑$time)"
        )
    } else {
        lang.tr(
            "Через $lead мин свет включат (в $time)", "Через $lead хв світло увімкнуть (о $time)",
            "Power comes back in $lead min (at $time)", "Strom kommt in $lead Min. zurück (um $time)",
            "$lead 分後に復旧（$time）", "تعود الكهرباء بعد $lead د (الساعة $time)",
            "החשמל יחזור בעוד $lead דק׳ (ב‑$time)"
        )
    }

class RitmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) return
        val storage = RitmStorage(context)
        RitmReminderScheduler.reschedule(
            context = context,
            versions = storage.loadVersions(),
            queue = storage.selectedQueue,
            enabled = storage.notifyEnabled,
            leadMinutes = storage.leadMinutes,
            quietHoursEnabled = storage.quietHoursEnabled,
            quietStartHour = storage.quietStartHour,
            quietEndHour = storage.quietEndHour
        )
        RitmWidgetProvider.refreshAll(context)
        // Телефон-датчик после перезагрузки или обновления должен работать сам, без открытия приложения.
        if (HomeSensor.isSensor(storage)) PowerSensorService.start(context)
        // Основной телефон — снова держать живую связь с датчиком (если подключён и включено).
        SensorWatchService.sync(context)
    }
}


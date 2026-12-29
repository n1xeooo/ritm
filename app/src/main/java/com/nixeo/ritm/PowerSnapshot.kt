package com.nixeo.ritm

import java.time.LocalDate

/**
 * Состояние света «прямо сейчас» для мест вне приложения: виджета и плитки в шторке.
 * Считается из сохранённого графика, без сети.
 */
data class PowerSnapshot(
    val queue: String,
    val placeLabel: String?,
    /** null — графика на сегодня нет. */
    val state: SlotState?,
    val nextState: SlotState?,
    /** «Включение в 22:00» (с «(завтра)», если переключение после полуночи); null — графика нет. */
    val targetText: String?,
    /** Время следующего переключения «HH:mm». */
    val nextChangeTime: String?,
    /** Миллисекунд до переключения; 0 — неизвестно. */
    val msToChange: Long,
    val todaySlots: List<SlotState>?,
    /** График на завтра — для «Далі» после полуночи; null — его ещё нет. */
    val tomorrowSlots: List<SlotState>? = null,
    val isEmergency: Boolean,
    /** «14:20» — время последнего обновления, если оно было давно (данные могут устареть); иначе null. */
    val staleSince: String? = null
) {
    val hasSchedule: Boolean get() = state != null

    companion object {
        /** Через сколько без обновления график считается возможно устаревшим. */
        const val STALE_AFTER_MS = 3 * 3600 * 1000L

        /** «14:20» (или «15.12 14:20», если не сегодня) — если с обновления прошло больше 3 часов. */
        fun staleLabel(lastSyncAtMs: Long, nowMs: Long = System.currentTimeMillis()): String? {
            if (lastSyncAtMs <= 0L || nowMs - lastSyncAtMs < STALE_AFTER_MS) return null
            val at = java.time.Instant.ofEpochMilli(lastSyncAtMs).atZone(KYIV_ZONE)
            val time = "%02d:%02d".format(at.hour, at.minute)
            return if (at.toLocalDate() == LocalDate.now(KYIV_ZONE)) time
            else "%02d.%02d %s".format(at.dayOfMonth, at.monthValue, time)
        }

        fun load(storage: RitmStorage, strings: RitmStrings): PowerSnapshot {
            val queue = storage.selectedQueue
            val versions = storage.loadVersions()
            val today = LocalDate.now(KYIV_ZONE)
            val todayVersion = latestFor(versions, queue, today)
            val todaySlots = todayVersion?.queues?.get(queue)
            val tomorrowSlots = latestFor(versions, queue, today.plusDays(1))?.queues?.get(queue)
            val label = storage.labelForQueue(queue)?.takeIf { it.isNotBlank() }

            if (todaySlots == null) {
                return PowerSnapshot(queue, label, null, null, null, null, 0L, null, null, false)
            }
            val a = analyzeContinuity(todaySlots, tomorrowSlots, nowKyiv())
            val target = buildString {
                append(
                    when (a.nextState) {
                        SlotState.OUT -> strings.untilOutAt(a.nextChangeTime)
                        SlotState.ON -> strings.untilOnAt(a.nextChangeTime)
                        else -> a.noOutageText(strings.lang, short = true) ?: strings.untilChangeAt(a.nextChangeTime)
                    }.replaceFirstChar { it.uppercase() }
                )
                if (a.crossesMidnight && a.nextState != null) append(" (${strings.tomorrowSuffix})")
            }
            return PowerSnapshot(
                queue = queue,
                placeLabel = label,
                state = a.currentState,
                nextState = a.nextState,
                targetText = target,
                nextChangeTime = a.nextChangeTime,
                msToChange = a.secondsToNextChange * 1000L,
                todaySlots = todaySlots,
                tomorrowSlots = tomorrowSlots,
                isEmergency = todayVersion.isEmergency,
                staleSince = staleLabel(storage.lastSyncAtMs)
            )
        }
    }
}

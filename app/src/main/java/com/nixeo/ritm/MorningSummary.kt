package com.nixeo.ritm

import android.content.Context
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Утренняя сводка на сегодня — пара к вечерней сводке на завтра:
 * «Сегодня: 2 отключения, 6 ч без света» + «Ближайшее в 10:00: 10:00–13:00, 18:00–21:00».
 * Считаются только отключения, которые ещё не закончились.
 */
object MorningSummary {
    /** Окно отправки по Киеву: с 7:00 до 10:00. */
    private const val FROM_HOUR = 7
    private const val UNTIL_HOUR = 10
    private const val NOTIFICATION_ID = 4202
    private val dateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /** Текст сводки начиная со слота [fromSlot]; null — в графике нет ни одного известного слота. */
    fun build(slots: List<SlotState>, fromSlot: Int, queue: String, placeLabel: String?, strings: RitmStrings): ScheduleChangeNotice? {
        if (slots.size != SLOTS_PER_DAY || slots.all { it == SlotState.MAYBE }) return null
        val l = strings.lang
        val outages = runsOf(slots).filter { it.state == SlotState.OUT && it.endSlot > fromSlot }
        val place = placeLabel?.takeIf { it.isNotBlank() } ?: "${strings.mid(strings.queueTitle)} $queue"
        if (outages.isEmpty()) {
            return ScheduleChangeNotice(
                l.tr("Сегодня отключений больше нет", "Сьогодні вимкнень більше немає", "No more outages today") + " · $place",
                l.tr("По графику свет будет до конца дня.", "За графіком світло буде до кінця дня.", "The schedule shows power on until the end of the day.")
            )
        }
        // Если отключение уже идёт — считаем только оставшуюся часть.
        val minutes = outages.sumOf { (it.endSlot - maxOf(it.startSlot, fromSlot)) * 30 }
        val n = outages.size
        val title = l.tr("Сегодня отключений: $n, ${strings.formatDuration(minutes)} без света",
            "Сьогодні вимкнень: $n, ${strings.formatDuration(minutes)} без світла", "Outages today: $n, ${strings.formatDuration(minutes)} without power") + " · $place"
        val first = outages.first()
        val lead = if (first.startSlot <= fromSlot) l.tr("Сейчас света нет. ", "Зараз світла немає. ", "The power is off now. ")
        else l.tr("Ближайшее в ${first.startText}. ", "Найближче о ${first.startText}. ", "Next one at ${first.startText}. ")
        val list = outages.take(4).joinToString(", ") { timeRange(it.startText, it.endText) } +
            if (outages.size > 4) ", …" else ""
        return ScheduleChangeNotice(title, lead + list)
    }

    /** Один раз за утро, если включено, сейчас 7–10 по Киеву, не тихие часы и график на сегодня есть. */
    fun maybeNotify(context: Context, storage: RitmStorage = RitmStorage(context)) {
        if (!storage.notifyMorningSummary || storage.demoMode) return
        val now = nowKyiv()
        if (now.hour !in FROM_HOUR until UNTIL_HOUR) return
        if (storage.quietHoursEnabled &&
            RitmReminderScheduler.isHourInQuietRange(now.hour, storage.quietStartHour, storage.quietEndHour)
        ) return
        val today = LocalDate.now(KYIV_ZONE).format(dateFmt)
        if (storage.lastMorningSummaryDate == today) return
        val queue = storage.selectedQueue
        val slots = latestFor(storage.loadVersions(), queue, LocalDate.now(KYIV_ZONE))?.queues?.get(queue) ?: return

        val strings = stringsFor(storage.language)
        val notice = build(slots, currentSlotIndex(now), queue, storage.labelForQueue(queue), strings) ?: return
        RitmNotifications.showChange(context, NOTIFICATION_ID, notice.title, notice.text, strings)
        storage.lastMorningSummaryDate = today
    }
}

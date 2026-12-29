package com.nixeo.ritm

import android.content.Context
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Вечерняя сводка на завтра: одно уведомление с итогом дня вместо того, чтобы открывать приложение.
 * «Завтра: 3 отключения, 9 ч без света» + «Первое в 06:00: 06:00–09:00, 13:00–16:00, …».
 */
object TomorrowSummary {
    /** Окно отправки по Киеву: с 19:00 до 23:00. Раньше — график на завтра часто ещё не вышел. */
    private const val FROM_HOUR = 19
    private const val UNTIL_HOUR = 23
    private const val NOTIFICATION_ID = 4201
    private val dateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    /** Текст сводки; null — в графике нет ни одного известного слота. */
    fun build(slots: List<SlotState>, queue: String, placeLabel: String?, strings: RitmStrings): ScheduleChangeNotice? {
        if (slots.size != SLOTS_PER_DAY || slots.all { it == SlotState.MAYBE }) return null
        val l = strings.lang
        val outages = runsOf(slots).filter { it.state == SlotState.OUT }
        val outMinutes = outages.sumOf { it.durationMinutes }
        val place = placeLabel?.takeIf { it.isNotBlank() } ?: "${strings.mid(strings.queueTitle)} $queue"

        val title = if (outages.isEmpty()) {
            l.tr("Завтра без отключений", "Завтра без вимкнень", "No outages tomorrow", "Morgen keine Abschaltungen",
                "明日は停電なし", "لا انقطاعات غدًا", "מחר בלי הפסקות") + " · $place"
        } else {
            val n = outages.size
            val d = strings.formatDuration(outMinutes)
            l.tr("Завтра отключений: $n, $d без света", "Завтра вимкнень: $n, $d без світла",
                "Tomorrow: $n outages, $d without power", "Morgen: $n Abschaltungen, $d ohne Strom",
                "明日: 停電 $n 回、計 $d", "غدًا: $n انقطاعات، $d بلا كهرباء", "מחר: $n הפסקות, $d בלי חשמל") + " · $place"
        }
        val text = if (outages.isEmpty()) {
            l.tr("По графику свет будет весь день.", "За графіком світло буде весь день.",
                "Power is scheduled all day.", "Laut Plan den ganzen Tag Strom.", "終日通電の予定です。",
                "الكهرباء مجدولة طوال اليوم.", "לפי הלו״ז יהיה חשמל כל היום.")
        } else {
            val first = outages.first().startText
            val list = outages.take(4).joinToString(", ") { timeRange(it.startText, it.endText) } +
                if (outages.size > 4) ", …" else ""
            l.tr("Первое в $first. ", "Перше о $first. ", "First at $first. ", "Erste um $first. ",
                "最初は $first。", "الأول الساعة $first. ", "הראשונה ב‑$first. ") + list
        }
        return ScheduleChangeNotice(title, text)
    }

    /**
     * Отправляет сводку один раз за вечер, если включено, сейчас подходящее время,
     * не тихие часы и график на завтра уже есть. Вызывается из фоновой синхронизации и из приложения.
     */
    fun maybeNotify(context: Context, storage: RitmStorage = RitmStorage(context)) {
        if (!storage.notifyTomorrowSummary || storage.demoMode) return
        val hour = nowKyiv().hour
        if (hour !in FROM_HOUR until UNTIL_HOUR) return
        if (storage.quietHoursEnabled &&
            RitmReminderScheduler.isHourInQuietRange(hour, storage.quietStartHour, storage.quietEndHour)
        ) return

        val tomorrow = LocalDate.now(KYIV_ZONE).plusDays(1).format(dateFmt)
        if (storage.lastSummaryForDate == tomorrow) return
        val queue = storage.selectedQueue
        val slots = storage.loadVersions()
            .filter { it.dateLabel == tomorrow && queue in it.availableQueues }
            .maxByOrNull { it.updatedAtEpochMillis }
            ?.queues?.get(queue) ?: return

        val strings = stringsFor(storage.language)
        val notice = build(slots, queue, storage.labelForQueue(queue), strings) ?: return
        RitmNotifications.showChange(context, NOTIFICATION_ID, notice.title, notice.text, strings)
        storage.lastSummaryForDate = tomorrow
    }
}

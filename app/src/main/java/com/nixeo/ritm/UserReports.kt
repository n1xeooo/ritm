package com.nixeo.ritm

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Отметки пользователя «у меня сейчас свет есть / нет» — сверка графика с реальностью.
 * Хранятся только на телефоне. Из них считается, насколько график по этой очереди точен:
 * дают ли свет раньше или позже, бывают ли отключения вне графика.
 */
enum class ReportKind {
    /** Совпало с графиком. */
    MATCH,
    /** Переключение случилось раньше графика (например, свет дали до объявленного времени). */
    EARLY,
    /** Переключение запаздывает: по графику уже должно было смениться, а на деле — нет. */
    LATE,
    /** Расхождение без ближайшего переключения: внеплановое отключение или включение. */
    UNPLANNED
}

data class PowerReport(
    val atMs: Long,
    val queue: String,
    val state: SlotState,
    val kind: ReportKind,
    /** Для EARLY — на сколько минут раньше, для LATE — на сколько уже опаздывает; иначе 0. */
    val deltaMinutes: Int
)

/** Итог по отметкам очереди. */
data class ReportSummary(
    val total: Int,
    val matches: Int,
    val early: Int,
    val late: Int,
    val unplanned: Int,
    /** Средний сдвиг переключений в минутах: >0 — раньше графика, <0 — позже. null — сдвигов не было. */
    val avgShiftMinutes: Int?
)

object UserReports {
    /** Окно, в котором расхождение считается сдвигом ближайшего переключения, а не внеплановым. */
    private const val SHIFT_WINDOW_MIN = 180
    private const val KEEP_DAYS = 30L

    /**
     * Классифицирует отметку относительно графика.
     * [scheduled] — состояние по графику сейчас; [next] — следующее и [minutesToChange] до него;
     * [previous] — состояние до текущего отрезка и [minutesSinceChange] — сколько прошло с переключения.
     */
    fun classify(
        reported: SlotState,
        scheduled: SlotState,
        next: SlotState?,
        minutesToChange: Int,
        previous: SlotState?,
        minutesSinceChange: Int
    ): Pair<ReportKind, Int> = when {
        reported == scheduled -> ReportKind.MATCH to 0
        reported == next && minutesToChange <= SHIFT_WINDOW_MIN -> ReportKind.EARLY to minutesToChange
        reported == previous && minutesSinceChange <= SHIFT_WINDOW_MIN -> ReportKind.LATE to minutesSinceChange
        else -> ReportKind.UNPLANNED to 0
    }

    fun summary(reports: List<PowerReport>): ReportSummary? {
        if (reports.isEmpty()) return null
        val shifts = reports.mapNotNull {
            when (it.kind) {
                ReportKind.EARLY -> it.deltaMinutes
                ReportKind.LATE -> -it.deltaMinutes
                else -> null
            }
        }
        return ReportSummary(
            total = reports.size,
            matches = reports.count { it.kind == ReportKind.MATCH },
            early = reports.count { it.kind == ReportKind.EARLY },
            late = reports.count { it.kind == ReportKind.LATE },
            unplanned = reports.count { it.kind == ReportKind.UNPLANNED },
            avgShiftMinutes = shifts.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        )
    }

    /** Короткая фраза о последней отметке для главной карточки. */
    fun describe(report: PowerReport, strings: RitmStrings): String {
        val d = strings.formatDuration(report.deltaMinutes)
        val on = report.state == SlotState.ON
        val l = strings.lang
        return when (report.kind) {
            ReportKind.MATCH -> l.tr("Совпадает с графиком — спасибо!", "Збігається з графіком — дякуємо!",
                "Matches the schedule — thanks!", "Passt zum Plan — danke!", "スケジュール通りです。ありがとう！",
                "مطابق للجدول — شكرًا!", "תואם ללו״ז — תודה!")
            ReportKind.EARLY -> if (on) l.tr("Свет дали на $d раньше графика", "Світло дали на $d раніше за графіком",
                "Power came back $d early", "Strom kam $d früher", "予定より $d 早く復旧",
                "عادت الكهرباء قبل الموعد بـ $d", "החשמל חזר $d מוקדם")
            else l.tr("Свет отключили на $d раньше графика", "Світло вимкнули на $d раніше за графіком",
                "Power went off $d early", "Strom ging $d früher weg", "予定より $d 早く停電",
                "انقطعت الكهرباء قبل الموعد بـ $d", "החשמל נפסק $d מוקדם")
            ReportKind.LATE -> if (on) l.tr("Свет ещё не отключили — опоздание $d", "Світло ще не вимкнули — запізнення $d",
                "Still on — $d behind schedule", "Noch Strom — $d Verspätung", "まだ通電中 — $d 遅れ",
                "لم تنقطع بعد — تأخير $d", "עדיין יש חשמל — איחור של $d")
            else l.tr("Свет ещё не дали — опоздание $d", "Світло ще не дали — запізнення $d",
                "Still off — $d behind schedule", "Noch kein Strom — $d Verspätung", "まだ停電中 — $d 遅れ",
                "لم تعد بعد — تأخير $d", "עדיין אין חשמל — איחור של $d")
            ReportKind.UNPLANNED -> if (on) l.tr("Свет есть вне графика", "Світло є поза графіком",
                "Power on outside the schedule", "Strom außerhalb des Plans", "予定外の通電",
                "كهرباء خارج الجدول", "יש חשמל מחוץ ללו״ז")
            else l.tr("Отключение вне графика", "Вимкнення поза графіком",
                "Unscheduled outage", "Ungeplante Abschaltung", "予定外の停電",
                "انقطاع خارج الجدول", "הפסקה לא מתוכננת")
        }
    }

    fun load(storage: RitmStorage): List<PowerReport> = runCatching {
        val arr = JSONArray(storage.prefs.getString(KEY, "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PowerReport(
                atMs = o.getLong("at"),
                queue = o.getString("q"),
                state = SlotState.fromCode(o.getInt("s")),
                kind = runCatching { ReportKind.valueOf(o.getString("k")) }.getOrDefault(ReportKind.UNPLANNED),
                deltaMinutes = o.optInt("d", 0)
            )
        }
    }.getOrDefault(emptyList())

    fun add(storage: RitmStorage, report: PowerReport): List<PowerReport> {
        val cutoff = System.currentTimeMillis() - KEEP_DAYS * 24 * 3600 * 1000L
        val updated = (load(storage) + report).filter { it.atMs >= cutoff }.takeLast(500)
        val arr = JSONArray()
        updated.forEach {
            arr.put(
                JSONObject()
                    .put("at", it.atMs).put("q", it.queue).put("s", it.state.code)
                    .put("k", it.kind.name).put("d", it.deltaMinutes)
            )
        }
        storage.prefs.edit().putString(KEY, arr.toString()).apply()
        return updated
    }

    private const val KEY = "power_reports"
}

package com.nixeo.ritm

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val SHORT_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")

fun nowKyiv(): LocalTime = LocalTime.now(KYIV_ZONE)

/**
 * «18:00–22:00». Если включён язык с письмом справа налево, диапазон оборачивается в изоляцию
 * слева направо (LRI … PDI): иначе в арабском и иврите он переворачивается в «22:00–18:00».
 * Управляющие символы записаны кодами, чтобы их было видно в исходнике.
 */
fun timeRange(from: String, to: String): String =
    if (AppLanguage.available.any { it.isRtl }) "\u2066$from–$to\u2069" else "$from–$to"

/** Слот -> время "HH:mm". 48 = 24:00. */
fun slotToTime(slot: Int): String {
    val c = slot.coerceIn(0, SLOTS_PER_DAY)
    return "%02d:%02d".format(c / 2, (c % 2) * 30)
}

fun currentSlotIndex(now: LocalTime = nowKyiv()): Int =
    (now.hour * 2 + if (now.minute >= 30) 1 else 0).coerceIn(0, SLOTS_PER_DAY - 1)

/** Слоты всегда приводим к 48: если данных меньше, остальное считаем неизвестным. */
fun normalizeSlots(slots: List<SlotState>): List<SlotState> =
    if (slots.size == SLOTS_PER_DAY) slots else List(SLOTS_PER_DAY) { SlotState.MAYBE }

/** Все непрерывные отрезки дня (любого состояния). */
fun runsOf(slots: List<SlotState>): List<OutageInterval> {
    val safe = normalizeSlots(slots)
    val out = ArrayList<OutageInterval>()
    var i = 0
    while (i < SLOTS_PER_DAY) {
        val state = safe[i]
        var j = i + 1
        while (j < SLOTS_PER_DAY && safe[j] == state) j++
        out += OutageInterval(i, j, state)
        i = j
    }
    return out
}

/**
 * Сквозной расчёт состояния с переходом через полночь, если известен график на завтра.
 */
fun analyzeContinuity(
    todaySlots: List<SlotState>,
    tomorrowSlots: List<SlotState>?,
    now: LocalTime = nowKyiv()
): ContinuityAnalytics {
    val safeToday = normalizeSlots(todaySlots)
    val cur = currentSlotIndex(now)
    val curState = safeToday[cur]

    var curStart = cur
    while (curStart > 0 && safeToday[curStart - 1] == curState) {
        curStart--
    }

    var nextToday = cur + 1
    while (nextToday < SLOTS_PER_DAY && safeToday[nextToday] == curState) {
        nextToday++
    }

    val nowSec = now.hour * 3600 + now.minute * 60 + now.second
    var crossesMidnight = false
    var nextState: SlotState? = null
    var secondsToNextChange = (nextToday * 1800 - nowSec).coerceAtLeast(0)
    var nextChangeTime = slotToTime(nextToday)
    var intervalTotalMinutes = (nextToday - curStart) * 30

    if (nextToday < SLOTS_PER_DAY) {
        nextState = safeToday[nextToday]
    } else if (tomorrowSlots != null) {
        val safeTomorrow = normalizeSlots(tomorrowSlots)
        var tNext = 0
        while (tNext < SLOTS_PER_DAY && safeTomorrow[tNext] == curState) {
            tNext++
        }
        crossesMidnight = true
        if (tNext < SLOTS_PER_DAY) {
            nextState = safeTomorrow[tNext]
            secondsToNextChange = ((SLOTS_PER_DAY + tNext) * 1800 - nowSec).coerceAtLeast(0)
            nextChangeTime = slotToTime(tNext)
            intervalTotalMinutes = (SLOTS_PER_DAY + tNext - curStart) * 30
        } else {
            nextState = null
            secondsToNextChange = ((SLOTS_PER_DAY * 2) * 1800 - nowSec).coerceAtLeast(0)
            nextChangeTime = "24:00"
            intervalTotalMinutes = (SLOTS_PER_DAY * 2 - curStart) * 30
        }
    }

    val runs = runsOf(safeToday)
    val onCount = safeToday.count { it == SlotState.ON }
    val outCount = safeToday.count { it == SlotState.OUT }
    val maybeCount = safeToday.count { it == SlotState.MAYBE }
    val knownCount = onCount + outCount
    val uptime = if (knownCount > 0) (onCount * 100f / knownCount).roundToInt() else 0

    return ContinuityAnalytics(
        currentState = curState,
        nextState = nextState,
        secondsToNextChange = secondsToNextChange,
        nextChangeTime = nextChangeTime,
        crossesMidnight = crossesMidnight,
        currentIntervalTotalMinutes = intervalTotalMinutes.coerceAtLeast(30),
        hoursOut = outCount * 0.5f,
        hoursOn = onCount * 0.5f,
        hoursMaybe = maybeCount * 0.5f,
        longestOnMinutes = runs.filter { it.state == SlotState.ON }.maxOfOrNull { it.durationMinutes } ?: 0,
        longestOutMinutes = runs.filter { it.state == SlotState.OUT }.maxOfOrNull { it.durationMinutes } ?: 0,
        uptimePercent = uptime,
        outageIntervals = runs.filter { it.state == SlotState.OUT }
    )
}

fun computeWeeklyStats(
    versions: List<ScheduleVersion>,
    queue: String,
    today: LocalDate = LocalDate.now(KYIV_ZONE),
    daysBack: Int = 7
): WeeklyStats? {
    val stats = mutableListOf<DailyPowerStat>()
    for (offset in (daysBack - 1) downTo 0) {
        val date = today.minusDays(offset.toLong())
        val version = latestFor(versions, queue, date) ?: continue
        val slots = normalizeSlots(version.queues[queue] ?: continue)
        stats += DailyPowerStat(
            dateLabel = version.dateLabel,
            shortDate = date.format(SHORT_DATE_FMT),
            hoursOn = slots.count { it == SlotState.ON } * 0.5f,
            hoursOut = slots.count { it == SlotState.OUT } * 0.5f,
            hoursMaybe = slots.count { it == SlotState.MAYBE } * 0.5f
        )
    }
    if (stats.isEmpty()) return null

    val avgOn = stats.map { it.hoursOn }.average().toFloat()
    val avgOut = stats.map { it.hoursOut }.average().toFloat()
    val totalKnown = stats.sumOf { (it.hoursOn + it.hoursOut).toDouble() }
    val totalOn = stats.sumOf { it.hoursOn.toDouble() }
    val uptime = if (totalKnown > 0.0) ((totalOn / totalKnown) * 100.0).roundToInt() else 0
    return WeeklyStats(
        days = stats,
        avgHoursOn = avgOn,
        avgHoursOut = avgOut,
        uptimePercent = uptime
    )
}

fun formatScheduleShareText(
    queue: String,
    placeLabel: String?,
    dateLabel: String,
    slots: List<SlotState>,
    isEmergency: Boolean,
    strings: RitmStrings
): String {
    val runs = runsOf(slots)
    val safe = normalizeSlots(slots)
    val hoursOn = safe.count { it == SlotState.ON } * 0.5f
    val hoursOut = safe.count { it == SlotState.OUT } * 0.5f
    val titleSuffix = placeLabel?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()

    return buildString {
        appendLine("⚡ ${strings.appName} · ${strings.mid(strings.queueTitle)} $queue$titleSuffix")
        appendLine("📅 $dateLabel")
        if (isEmergency) {
            appendLine("⚠️ ${strings.emergencyBannerTitle}")
        }
        appendLine()
        for (run in runs) {
            val icon = when (run.state) {
                SlotState.ON -> "🟢"
                SlotState.OUT -> "🔴"
                SlotState.MAYBE -> "🟡"
            }
            val dur = strings.formatDuration(run.durationMinutes)
            appendLine("$icon ${timeRange(run.startText, run.endText)} · ${strings.mid(strings.stateLabel(run.state))} ($dur)")
        }
        appendLine()
        append("💡 ${strings.hoursOnTitle}: ${"%.1f".format(hoursOn)} | 🔌 ${strings.hoursOutTitle}: ${"%.1f".format(hoursOut)}")
    }
}

fun formatRelativeUpdated(
    epochMs: Long,
    nowMs: Long,
    fallbackLabel: String,
    strings: RitmStrings
): String {
    if (epochMs <= 0L) {
        return if (fallbackLabel.isNotBlank()) strings.updatedAtPrefix(fallbackLabel) else ""
    }
    val diffMin = ((nowMs - epochMs) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMin < 1L -> strings.updatedAgoJustNow
        diffMin < 60L -> strings.updatedAgoMin(diffMin)
        diffMin < 24 * 60L -> strings.updatedAgoHours(diffMin / 60L)
        fallbackLabel.isNotBlank() -> strings.updatedAtPrefix(fallbackLabel)
        else -> strings.updatedAgoHours(diffMin / 60L)
    }
}

/**
 * Предстоящий отрезок после текущего: когда начнётся, какое состояние и сколько продлится.
 * [tomorrow] — начинается завтра; [openEnded] — тянется до конца известных данных
 * (график дальше ещё не опубликован), поэтому длительность — минимум.
 */
data class UpcomingRun(
    val startText: String,
    val state: SlotState,
    val durationMinutes: Int,
    val tomorrow: Boolean,
    val openEnded: Boolean
)

/**
 * Следующие [count] отрезков после текущего, сквозь полночь, если известен график на завтра.
 * Текущий отрезок пропускается: его конец и так показан крупно.
 */
fun upcomingRuns(
    todaySlots: List<SlotState>,
    tomorrowSlots: List<SlotState>?,
    nowSlot: Int,
    count: Int = 2
): List<UpcomingRun> {
    val all = normalizeSlots(todaySlots) + (tomorrowSlots?.let { normalizeSlots(it) } ?: emptyList())
    val start = nowSlot.coerceIn(0, SLOTS_PER_DAY - 1)
    var i = start
    while (i < all.size && all[i] == all[start]) i++

    val out = mutableListOf<UpcomingRun>()
    while (i < all.size && out.size < count) {
        val runStart = i
        val state = all[i]
        while (i < all.size && all[i] == state) i++
        out += UpcomingRun(
            startText = slotToTime(runStart % SLOTS_PER_DAY),
            state = state,
            durationMinutes = (i - runStart) * 30,
            tomorrow = runStart >= SLOTS_PER_DAY,
            openEnded = i >= all.size
        )
    }
    return out
}

private fun SlotState.shortLabel(): String = when (this) {
    SlotState.ON -> "свет есть"
    SlotState.OUT -> "света нет"
    SlotState.MAYBE -> "неизвестно"
}

fun describeQueueChangesLocalized(
    previous: ScheduleVersion?,
    current: ScheduleVersion,
    queue: String,
    strings: RitmStrings
): List<String> {
    val after = current.queues[queue]?.takeIf { it.size == SLOTS_PER_DAY } ?: return emptyList()
    val before = previous?.queues?.get(queue)?.takeIf { it.size == SLOTS_PER_DAY }
        ?: return listOf(strings.noChanges)

    val out = mutableListOf<String>()
    var i = 0
    while (i < SLOTS_PER_DAY) {
        if (before[i] == after[i]) {
            i++
            continue
        }
        val start = i
        val from = before[i]
        val to = after[i]
        while (i < SLOTS_PER_DAY && before[i] == from && after[i] == to) i++
        out += "${timeRange(slotToTime(start), slotToTime(i))}: ${strings.stateShortLabel(from)} → ${strings.stateShortLabel(to)}"
    }
    return out.ifEmpty { listOf(strings.noChanges) }
}

/** Ни одного отключения сегодня, а на завтра его нет или график ещё не опубликован. */
internal fun quietDays(today: List<SlotState>, tomorrow: List<SlotState>?): Boolean =
    today.isNotEmpty() && today.all { it == SlotState.ON } && tomorrow.orEmpty().all { it == SlotState.ON }

/**
 * Свет есть, и отключений впереди не видно: «зміна о 24:00» тут неправда — в полночь просто кончается график.
 * null — случай другой. [short] — для виджетов, где мало места.
 */
internal fun ContinuityAnalytics.noOutageText(lang: AppLanguage, short: Boolean = false): String? = when {
    nextState != null || currentState != SlotState.ON -> null
    short -> lang.tr("отключений больше нет", "вимкнень більше немає", "no more outages")
    crossesMidnight -> lang.tr("отключений нет до конца завтра", "вимкнень немає до кінця завтра", "no outages until the end of tomorrow")
    else -> lang.tr("отключений сегодня больше нет", "вимкнень сьогодні більше немає", "no more outages today")
}

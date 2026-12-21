package com.nixeo.ritm.lapka

import com.nixeo.ritm.LAPKA_SOURCE_NAME
import com.nixeo.ritm.ScheduleVersion
import com.nixeo.ritm.SlotState
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.TimeZone

object LapkaScheduleMapper {

    private val kyivZone: ZoneId = ZoneId.of("Europe/Kyiv")
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    private val localDateTimeFormatters = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE_TIME,
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US),
        DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss", Locale.US),
        DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.US),
        DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm:ss", Locale.US),
        DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm", Locale.US),
        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.US),
        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US),
        DateTimeFormatter.ofPattern("dd/MM/yyyy, HH:mm", Locale.US)
    )

    private val offsetNoColonFormatters = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US),
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)
    )

    private val timeOnlyFormatters = listOf(
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US),
        DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    )

    fun toScheduleVersions(
        result: LapkaLoadResult,
        existingVersions: List<ScheduleVersion> = emptyList()
    ): List<ScheduleVersion> {
        val schedule = result.schedule
        val commonParsedEpoch = parseUpdatedAtEpoch(schedule.updatedAt, schedule.today.dateIso)

        val sourceLabel = if (schedule.isEmergency) {
            "Аварийные отключения"
        } else {
            LAPKA_SOURCE_NAME
        }

        val versions = mutableListOf<ScheduleVersion>()

        versions += mapDay(
            day = schedule.today,
            dayKey = "today",
            queueId = schedule.queueId,
            sourceLabel = sourceLabel,
            parsedEpochMs = parseUpdatedAtEpoch(schedule.today.updatedAt, schedule.today.dateIso) ?: commonParsedEpoch,
            fallbackEpochMs = result.lastSuccessfulAtMs,
            existingVersions = existingVersions,
            forceMaybe = false, // при авариях шкала графика всё равно видна; предупреждение — баннером
            isEmergency = schedule.isEmergency,
            regionName = schedule.regionName,
            operatorName = schedule.operatorName
        )

        schedule.tomorrow?.let { tomorrow ->
            versions += mapDay(
                day = tomorrow,
                dayKey = "tomorrow",
                queueId = schedule.queueId,
                sourceLabel = LAPKA_SOURCE_NAME,
                parsedEpochMs = parseUpdatedAtEpoch(tomorrow.updatedAt, tomorrow.dateIso) ?: commonParsedEpoch,
                fallbackEpochMs = result.lastSuccessfulAtMs,
                existingVersions = existingVersions,
                forceMaybe = false,
                isEmergency = false,
                regionName = schedule.regionName,
                operatorName = schedule.operatorName
            )
        }

        return versions
    }

    private fun mapDay(
        day: LapkaDaySchedule,
        dayKey: String,
        queueId: String,
        sourceLabel: String,
        parsedEpochMs: Long?,
        fallbackEpochMs: Long,
        existingVersions: List<ScheduleVersion>,
        forceMaybe: Boolean,
        isEmergency: Boolean,
        regionName: String,
        operatorName: String
    ): ScheduleVersion {
        val rawSlots = day.halfHourSlots.map { state ->
            if (forceMaybe) SlotState.MAYBE else state.toSlotState()
        }
        val normalizedSlots = when {
            rawSlots.size == 48 -> rawSlots
            rawSlots.size > 48 -> rawSlots.take(48)
            else -> rawSlots + List(48 - rawSlots.size) { SlotState.MAYBE }
        }

        val dateLabel = formatDateLabel(day.dateIso)
        val existingMatch = existingVersions.firstOrNull { existing ->
            !existing.isDemo &&
                existing.dayKey == dayKey &&
                existing.dateLabel == dateLabel &&
                existing.queues[queueId] == normalizedSlots
        }

        // Время версии: из источника; если его нет (сайт облэнерго) — когда эту версию впервые увидели:
        // у неизменившегося графика время сохраняется, у нового — момент обнаружения.
        // Старое время оставляем, только если эта версия и так последняя за день. Иначе (график вернулся
        // к прежнему виду, а позже сохранена другая версия, например из «Лапки») — сейчас, чтобы показать
        // именно только что полученный график, а не устаревший.
        val latestExisting = existingVersions
            // По дате, а не по dayKey: вчерашний «завтра» — это сегодняшний день, и главный экран выбирает по дате.
            .filter { !it.isDemo && it.dateLabel == dateLabel && (queueId in it.queues || queueId in it.availableQueues) }
            .maxByOrNull { it.updatedAtEpochMillis }
        val nowMs = System.currentTimeMillis()
        val keepOld = existingMatch?.takeIf { it.updatedAtEpochMillis > 0L && it === latestExisting }?.updatedAtEpochMillis
        val siteEpochMs = when {
            // Время из источника не бывает в будущем (у «Лапки» встречался сдвиг часового пояса).
            parsedEpochMs != null -> minOf(parsedEpochMs, nowMs)
            keepOld != null -> minOf(keepOld, nowMs)
            // Только что полученный график — всегда позже любой сохранённой версии этого дня,
            // даже если у старой версии время по ошибке «из будущего»: показываться должен он.
            fallbackEpochMs > 0L -> maxOf(fallbackEpochMs, (latestExisting?.updatedAtEpochMillis ?: 0L) + 1)
            else -> null
        }

        val updatedTimeLabel = if (siteEpochMs != null) {
            Instant.ofEpochMilli(siteEpochMs)
                .atZone(kyivZone)
                .format(timeFormatter)
        } else {
            ""
        }

        return ScheduleVersion(
            id = "schedule_${queueId}_${dayKey}_${day.dateIso}",
            dayKey = dayKey,
            dateLabel = dateLabel,
            updatedAt = updatedTimeLabel,
            source = sourceLabel,
            queues = mapOf(queueId to normalizedSlots),
            availableQueues = setOf(queueId),
            updatedAtEpochMillis = siteEpochMs ?: fallbackEpochMs,
            isEmergency = isEmergency,
            regionName = regionName,
            operatorName = operatorName,
            isDemo = false
        )
    }

    private fun LapkaPowerState.toSlotState(): SlotState = when (this) {
        LapkaPowerState.ON -> SlotState.ON
        LapkaPowerState.OFF -> SlotState.OUT
        LapkaPowerState.PARTIAL,
        LapkaPowerState.UNKNOWN -> SlotState.MAYBE
    }

    private fun parseUpdatedAtEpoch(raw: String?, fallbackDateIso: String): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: return null

        text.toLongOrNull()?.let { numeric ->
            return if (numeric < 10_000_000_000L) numeric * 1000L else numeric
        }

        val normalized = normalizeIsoLike(text)

        runCatching { OffsetDateTime.parse(normalized).toInstant().toEpochMilli() }
            .getOrNull()
            ?.let { return it }

        runCatching { ZonedDateTime.parse(normalized).toInstant().toEpochMilli() }
            .getOrNull()
            ?.let { return it }

        runCatching { Instant.parse(normalized).toEpochMilli() }
            .getOrNull()
            ?.let { return it }

        for (formatter in offsetNoColonFormatters) {
            runCatching { OffsetDateTime.parse(normalized, formatter).toInstant().toEpochMilli() }
                .getOrNull()
                ?.let { return it }
        }

        for (formatter in localDateTimeFormatters) {
            runCatching {
                LocalDateTime.parse(text, formatter).atZone(kyivZone).toInstant().toEpochMilli()
            }.getOrNull()?.let { return it }
        }

        val baseDate = runCatching { LocalDate.parse(fallbackDateIso) }.getOrNull() ?: LocalDate.now(kyivZone)
        for (formatter in timeOnlyFormatters) {
            runCatching {
                LocalTime.parse(text, formatter).atDate(baseDate).atZone(kyivZone).toInstant().toEpochMilli()
            }.getOrNull()?.let { return it }
        }

        return null
    }

    private fun normalizeIsoLike(input: String): String {
        var value = input.replaceFirst(Regex("^(\\d{4}-\\d{2}-\\d{2})\\s+(\\d{2}:\\d{2}.*)$"), "$1T$2")
        if (value.matches(Regex(".*[+-]\\d{2}$"))) {
            value += ":00"
        }
        return value
    }

    private fun formatDateLabel(dateIso: String): String {
        return try {
            val tz = TimeZone.getTimeZone("Europe/Kyiv")
            val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                isLenient = false
                timeZone = tz
            }
            val formatter = SimpleDateFormat("dd.MM.yyyy", Locale.US).apply {
                timeZone = tz
            }
            val parsed = parser.parse(dateIso) ?: return dateIso
            formatter.format(parsed)
        } catch (_: Exception) {
            dateIso
        }
    }
}
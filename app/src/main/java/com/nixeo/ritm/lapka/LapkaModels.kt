package com.nixeo.ritm.lapka

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * These models describe the fields used by Ritm from Lapka Svitla Developer API v1.
 * UNKNOWN is deliberately separate from ON: missing/emergency data must never look like power is on.
 */
enum class LapkaPowerState {
    ON,
    OFF,
    PARTIAL,
    UNKNOWN
}

data class LapkaOutageInterval(
    val start: String,
    val end: String,
    val durationMinutes: Int
)

data class LapkaDaySchedule(
    val dateIso: String,
    /** 24 hourly values from Lapka's todaySlots/tomorrowSlots. */
    val hourlySlots: List<LapkaPowerState>,
    /** Expanded 48 half-hour values for a timeline similar to Ritm's existing 48-slot view. */
    val halfHourSlots: List<LapkaPowerState>,
    val intervals: List<LapkaOutageInterval>,
    val outageMinutes: Int?,
    val updatedAt: String? = null
)

data class LapkaQueueSchedule(
    val regionSlug: String,
    val regionName: String,
    val regionMode: String,
    val regionStatus: String,
    val emergencyScope: String,
    val operatorName: String,
    val operatorKey: String,
    val operatorHasEmergency: Boolean,
    val queueId: String,
    val currentPower: LapkaPowerState,
    val isEmergency: Boolean,
    val kyivTime: String,
    val nextChangeAt: String?,
    val currentInterval: LapkaOutageInterval?,
    val today: LapkaDaySchedule,
    /** null means that tomorrow's schedule has not been published yet. */
    val tomorrow: LapkaDaySchedule?,
    val updatedAt: String?
) {
    companion object {
        private val genericTimestampKeys = listOf(
            "updatedAt",
            "updated_at",
            "scheduleUpdatedAt",
            "schedule_updated_at",
            "sourceUpdatedAt",
            "source_updated_at",
            "publishedAt",
            "published_at",
            "lastUpdatedAt",
            "last_updated_at",
            "lastUpdated",
            "last_updated",
            "changedAt",
            "changed_at",
            "lastChangeAt",
            "last_change_at",
            "modifiedAt",
            "modified_at",
            "syncedAt",
            "synced_at",
            "lastSyncAt",
            "last_sync_at",
            "fetchedAt",
            "fetched_at",
            "generatedAt",
            "generated_at"
        )

        fun fromJson(json: String): LapkaQueueSchedule {
            val root = JSONObject(json)
            val region = root.getJSONObject("region")
            val operator = root.getJSONObject("operator")
            val queue = root.getJSONObject("queue")
            val live = root.getJSONObject("liveStatus")

            val regionSlug = region.optString("slug", region.optString("appSlug", "poltava"))
            val todayDate = region.optString("todayDateIso", "")
            if (todayDate.isBlank()) {
                throw IllegalArgumentException("Lapka API returned no todayDateIso")
            }

            val commonUpdatedAt = findTimestamp(queue)
                ?: findTimestamp(operator)
                ?: findTimestamp(region)
                ?: findTimestamp(root)

            val todayUpdatedAt = findTimestamp(
                queue,
                listOf(
                    "todayUpdatedAt", "today_updated_at",
                    "todayPublishedAt", "today_published_at",
                    "todayChangedAt", "today_changed_at"
                )
            ) ?: commonUpdatedAt

            val tomorrowUpdatedAt = findTimestamp(
                queue,
                listOf(
                    "tomorrowUpdatedAt", "tomorrow_updated_at",
                    "tomorrowPublishedAt", "tomorrow_published_at",
                    "tomorrowChangedAt", "tomorrow_changed_at"
                )
            ) ?: commonUpdatedAt

            val todaySlots = queue.optJSONArray("todaySlots")
                ?: throw IllegalArgumentException("Lapka API returned no todaySlots")
            val today = parseDay(
                dateIso = todayDate,
                slots = todaySlots,
                intervals = queue.optJSONArray("todayIntervals"),
                outageMinutes = queue.optInt("todayOffMinutes", -1).takeIf { it >= 0 },
                updatedAt = todayUpdatedAt
            )

            val tomorrowSlots = if (queue.has("tomorrowSlots") && !queue.isNull("tomorrowSlots")) {
                queue.optJSONArray("tomorrowSlots")
                    ?: throw IllegalArgumentException("Invalid tomorrowSlots in Lapka response")
            } else {
                null
            }
            val tomorrow = tomorrowSlots?.let {
                parseDay(
                    dateIso = nextDateIso(todayDate),
                    slots = it,
                    intervals = queue.optJSONArray("tomorrowIntervals"),
                    outageMinutes = if (queue.has("tomorrowOffMinutes") && !queue.isNull("tomorrowOffMinutes")) {
                        queue.optInt("tomorrowOffMinutes", -1).takeIf { value -> value >= 0 }
                    } else null,
                    updatedAt = tomorrowUpdatedAt
                )
            }

            val emergencyScope = region.optString("emergencyScope", "none")
            val regionStatus = region.optString("status", "unknown")
            val operatorHasEmergency = operator.optBoolean("hasEmergency", false)
            val isEmergency = operatorHasEmergency || emergencyScope != "none" || regionStatus == "emergency"

            val currentPower = when {
                isEmergency -> LapkaPowerState.UNKNOWN
                !live.has("isOffNow") || live.isNull("isOffNow") -> LapkaPowerState.UNKNOWN
                live.optBoolean("isOffNow", false) -> LapkaPowerState.OFF
                else -> LapkaPowerState.ON
            }

            return LapkaQueueSchedule(
                regionSlug = regionSlug,
                regionName = region.optString("name", "Полтавська область"),
                regionMode = region.optString("mode", "unknown"),
                regionStatus = regionStatus,
                emergencyScope = emergencyScope,
                operatorName = operator.optString("name", ""),
                operatorKey = operator.optString("key", ""),
                operatorHasEmergency = operatorHasEmergency,
                queueId = queue.optString("id", ""),
                currentPower = currentPower,
                isEmergency = isEmergency,
                kyivTime = live.optString("kyivTime", ""),
                nextChangeAt = live.optString("nextChangeAt").takeIf { it.isNotBlank() && it != "null" },
                currentInterval = parseInterval(live.optJSONObject("currentInterval")),
                today = today,
                tomorrow = tomorrow,
                updatedAt = commonUpdatedAt
            )
        }

        private fun findTimestamp(
            obj: JSONObject,
            explicitKeys: List<String>? = null,
            depth: Int = 0
        ): String? {
            if (explicitKeys != null) {
                for (key in explicitKeys) {
                    extractNonBlankString(obj, key)?.let { return it }
                }
                return null
            }

            for (key in genericTimestampKeys) {
                extractNonBlankString(obj, key)?.let { return it }
            }

            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val lower = key.lowercase(Locale.US)
                if (lower == "kyivtime" || lower == "nextchangeat" || lower == "todaydateiso") continue
                if (
                    lower.contains("update") ||
                    lower.contains("publish") ||
                    lower.contains("modif") ||
                    lower.contains("chang") ||
                    lower.contains("sync")
                ) {
                    extractNonBlankString(obj, key)?.let { return it }
                }
            }

            if (depth < 2) {
                val nestedKeys = obj.keys()
                while (nestedKeys.hasNext()) {
                    val key = nestedKeys.next()
                    if (key == "liveStatus") continue
                    val nested = obj.optJSONObject(key) ?: continue
                    findTimestamp(nested, null, depth + 1)?.let { return it }
                }
            }

            return null
        }

        private fun extractNonBlankString(obj: JSONObject, key: String): String? {
            if (!obj.has(key) || obj.isNull(key)) return null
            val raw = obj.opt(key) ?: return null
            val text = when (raw) {
                is Number -> raw.toLong().toString()
                is String -> raw.trim()
                else -> return null
            }
            return text.takeIf { it.isNotEmpty() && it != "null" }
        }

        private fun parseDay(
            dateIso: String,
            slots: JSONArray,
            intervals: JSONArray?,
            outageMinutes: Int?,
            updatedAt: String?
        ): LapkaDaySchedule {
            if (slots.length() != 24) {
                throw IllegalArgumentException("Expected 24 hourly slots, received ${slots.length()}")
            }

            val hourly = (0 until slots.length()).map { index ->
                when (slots.optString(index)) {
                    "on" -> LapkaPowerState.ON
                    "off" -> LapkaPowerState.OFF
                    "first-half-off", "second-half-off" -> LapkaPowerState.PARTIAL
                    else -> throw IllegalArgumentException("Unknown Lapka slot value at index $index")
                }
            }

            val halfHours = ArrayList<LapkaPowerState>(48)
            for (index in 0 until slots.length()) {
                when (slots.optString(index)) {
                    "on" -> {
                        halfHours += LapkaPowerState.ON
                        halfHours += LapkaPowerState.ON
                    }
                    "off" -> {
                        halfHours += LapkaPowerState.OFF
                        halfHours += LapkaPowerState.OFF
                    }
                    "first-half-off" -> {
                        halfHours += LapkaPowerState.OFF
                        halfHours += LapkaPowerState.ON
                    }
                    "second-half-off" -> {
                        halfHours += LapkaPowerState.ON
                        halfHours += LapkaPowerState.OFF
                    }
                    else -> throw IllegalArgumentException("Unknown Lapka slot value at index $index")
                }
            }

            val parsedIntervals = buildList {
                if (intervals != null) {
                    for (index in 0 until intervals.length()) {
                        val item = intervals.optJSONObject(index) ?: continue
                        add(
                            LapkaOutageInterval(
                                start = item.optString("start"),
                                end = item.optString("end"),
                                durationMinutes = item.optInt("durationMinutes", 0)
                            )
                        )
                    }
                }
            }

            return LapkaDaySchedule(
                dateIso = dateIso,
                hourlySlots = hourly,
                halfHourSlots = halfHours,
                intervals = parsedIntervals,
                outageMinutes = outageMinutes,
                updatedAt = updatedAt
            )
        }

        private fun parseInterval(json: JSONObject?): LapkaOutageInterval? {
            if (json == null) return null
            return LapkaOutageInterval(
                start = json.optString("start"),
                end = json.optString("end"),
                durationMinutes = json.optInt("durationMinutes", 0)
            )
        }

        private fun nextDateIso(dateIso: String): String {
            return try {
                val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("Europe/Kyiv")
                }
                val parsed = format.parse(dateIso) ?: return dateIso
                val calendar = Calendar.getInstance(TimeZone.getTimeZone("Europe/Kyiv")).apply {
                    time = parsed
                    add(Calendar.DAY_OF_MONTH, 1)
                }
                format.format(calendar.time)
            } catch (_: Exception) {
                dateIso
            }
        }
    }
}
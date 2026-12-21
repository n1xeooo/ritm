package com.nixeo.ritm

import com.nixeo.ritm.lapka.LapkaDaySchedule
import com.nixeo.ritm.lapka.LapkaOutageInterval
import com.nixeo.ritm.lapka.LapkaPowerState
import com.nixeo.ritm.lapka.LapkaQueueSchedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * График почасовых отключений прямо с сайта АТ «Полтаваобленерго» (poe.pl.ua) — без ключа и без
 * суточного лимита, поэтому его можно проверять часто. Тот же запрос, что делает страница
 * «Графік погодинних відключень» (динамический, с учётом объёма ГПВ по часам): GET /customs/dynamicgpv-info.php →
 * HTML-таблица на сегодня, где у каждой очереди 48 получасовых ячеек с подписью вида
 * «4.2: 15:30–16:00 — «Вимкнено», електроенергія відсутня». Дату страница не принимает: завтра — из «Лапки».
 *
 * Ячейки «Час, необхідний для перемикань» считаются светом — так их считает и сам облэнерго
 * в списке «Періоди відключень за чергами», и «Лапка».
 */
object PoeSchedule {
    private const val URL_GPV = "https://www.poe.pl.ua/customs/dynamicgpv-info.php"
    private const val CACHE_MS = 50_000L

    /** День графика: для каждой очереди 48 получасов, true — света нет. */
    data class Day(val date: LocalDate, val queues: Map<String, List<Boolean>>)

    private val lock = Mutex()
    private val cache = HashMap<LocalDate, Pair<Long, Day?>>()
    private val cellRx = Regex("""title="(\d\.\d): (\d{2}):(\d{2})–\d{2}:\d{2} — ([^"]+)"""")

    /**
     * График на дату. Один запрос отдаёт все очереди, поэтому ответ минуту держится в памяти:
     * синхронизация основной очереди и мест не ходит на сайт по разу на каждое место.
     * null — сайт не ответил или графика на эту дату нет.
     */
    suspend fun day(date: LocalDate, force: Boolean = false): Day? = lock.withLock {
        val now = System.currentTimeMillis()
        if (!force) cache[date]?.let { (at, day) -> if (now - at < CACHE_MS) return@withLock day }
        val fresh = fetch(date)
        cache[date] = now to fresh
        fresh
    }

    private suspend fun fetch(date: LocalDate): Day? = withContext(Dispatchers.IO) {
        // Динамическая страница облэнерго — только на сегодня (дату не принимает); завтра берётся из «Лапки».
        if (date != LocalDate.now(KYIV_ZONE)) return@withContext null
        runCatching {
            val conn = (URL(URL_GPV).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "RitmApp/1.0 (Android)")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                // Сразу после полуночи страница ещё может показывать вчерашний день — такой график не берём.
                if (!mentionsDate(html, date)) return@runCatching null
                parse(html, date)
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private val monthsGenitive = listOf("січня", "лютого", "березня", "квітня", "травня", "червня",
        "липня", "серпня", "вересня", "жовтня", "листопада", "грудня")

    /** Есть ли на странице дата вида «21 грудня 2026». */
    internal fun mentionsDate(html: String, date: LocalDate): Boolean =
        "${date.dayOfMonth} ${monthsGenitive[date.monthValue - 1]} ${date.year}" in html

    /** Разбор таблицы; на странице она дважды (широкая и для телефона) — берём первые 48 ячеек очереди. */
    internal fun parse(html: String, date: LocalDate): Day? {
        val cells = HashMap<String, Array<Boolean?>>()
        for (m in cellRx.findAll(html)) {
            val queue = m.groupValues[1]
            val slot = (m.groupValues[2].toInt() * 60 + m.groupValues[3].toInt()) / 30
            if (slot !in 0 until 48) continue
            val row = cells.getOrPut(queue) { arrayOfNulls(48) }
            if (row[slot] == null) row[slot] = m.groupValues[4].contains("Вимкнено")
        }
        val complete = cells.filterValues { row -> row.all { it != null } }
            .mapValues { (_, row) -> row.map { it == true } }
        return if (complete.isEmpty()) null else Day(date, complete)
    }

    /** Расписание очереди в том же виде, что у «Лапки» — дальше его обрабатывает общий код. */
    fun toSchedule(queue: String, today: Day, tomorrow: Day?, now: ZonedDateTime): LapkaQueueSchedule? {
        val halves = today.queues[queue] ?: return null
        val nextHalves = tomorrow?.queues?.get(queue)
        val idx = ((now.hour * 60 + now.minute) / 30).coerceIn(0, 47)
        val offNow = halves[idx]

        // Ближайшая смена состояния: сегодня, а если до конца дня без изменений — в начале завтра.
        val change = (idx + 1 until 48).firstOrNull { halves[it] != offNow }
            ?.let { today.date.atStartOfDay(KYIV_ZONE).plusMinutes(it * 30L) }
            ?: nextHalves?.indexOfFirst { it != offNow }?.takeIf { it >= 0 }
                ?.let { today.date.plusDays(1).atStartOfDay(KYIV_ZONE).plusMinutes(it * 30L) }

        val todayDay = day(today.date, halves)
        return LapkaQueueSchedule(
            regionSlug = "poltava",
            regionName = "Полтавська область",
            regionMode = "scheduled",
            regionStatus = "scheduled",
            emergencyScope = "none",
            operatorName = "АТ «Полтаваобленерго»",
            operatorKey = "poltavska_oblast_oblenergo",
            operatorHasEmergency = false,
            queueId = queue,
            currentPower = if (offNow) LapkaPowerState.OFF else LapkaPowerState.ON,
            isEmergency = false,
            kyivTime = "%02d:%02d".format(now.hour, now.minute),
            nextChangeAt = change?.toOffsetDateTime()?.toString(),
            currentInterval = if (offNow) todayDay.intervals.firstOrNull { inside(it, idx) } else null,
            today = todayDay,
            tomorrow = nextHalves?.let { day(tomorrow.date, it) },
            updatedAt = null
        )
    }

    private fun inside(interval: LapkaOutageInterval, slot: Int): Boolean {
        val start = minutes(interval.start) / 30
        val end = minutes(interval.end) / 30
        return slot in start until end
    }

    private fun minutes(hhmm: String): Int = hhmm.split(':').let { it[0].toInt() * 60 + it[1].toInt() }

    private fun day(date: LocalDate, halves: List<Boolean>): LapkaDaySchedule {
        val hourly = (0 until 24).map { h ->
            val a = halves[h * 2]
            val b = halves[h * 2 + 1]
            when {
                a && b -> LapkaPowerState.OFF
                !a && !b -> LapkaPowerState.ON
                else -> LapkaPowerState.PARTIAL
            }
        }
        val intervals = mutableListOf<LapkaOutageInterval>()
        var i = 0
        while (i < 48) {
            if (!halves[i]) { i++; continue }
            val start = i
            while (i < 48 && halves[i]) i++
            intervals += LapkaOutageInterval(slotTime(start), slotTime(i), (i - start) * 30)
        }
        return LapkaDaySchedule(
            dateIso = date.toString(),
            hourlySlots = hourly,
            halfHourSlots = halves.map { if (it) LapkaPowerState.OFF else LapkaPowerState.ON },
            intervals = intervals,
            outageMinutes = halves.count { it } * 30,
            updatedAt = null
        )
    }

    private fun slotTime(slot: Int): String = "%02d:%02d".format(slot / 2, (slot % 2) * 30)
}

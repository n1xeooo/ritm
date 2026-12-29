package com.nixeo.ritm

import com.nixeo.ritm.lapka.LapkaDaySchedule
import com.nixeo.ritm.lapka.LapkaOutageInterval
import com.nixeo.ritm.lapka.LapkaPowerState
import com.nixeo.ritm.lapka.LapkaQueueSchedule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * График почасовых отключений прямо с сайта АТ «Полтаваобленерго» (poe.pl.ua) — без ключа и без
 * суточного лимита, поэтому его можно проверять часто. Тот же запрос, что делает страница
 * «Графік погодинних відключень»: POST /customs/newgpv-info.php с датой → HTML-таблица, где у каждой
 * очереди 48 получасовых ячеек с подписью вида «4.2: 15:30–16:00 — «Вимкнено», електроенергія відсутня».
 * Пустой ответ — графика на эту дату ещё нет (завтрашний публикуют вечером). А фраза «застосування графіка…
 * не прогнозується» без таблицы — отключений в этот день не будет: свет все 24 часа.
 *
 * Ячейки «Час, необхідний для перемикань» считаются светом — так их считает и сам облэнерго
 * в списке «Періоди відключень за чергами», и «Лапка».
 */
object PoeSchedule {
    private const val URL_GPV = "https://www.poe.pl.ua/customs/newgpv-info.php"
    private const val CACHE_MS = 50_000L

    /** День графика: для каждой очереди 48 получасов, true — света нет. */
    data class Day(val date: LocalDate, val queues: Map<String, List<Boolean>>)

    private val lock = Mutex()
    private val cache = HashMap<LocalDate, Pair<Long, Day?>>()
    private val cellRx = Regex("""title="(\d\.\d): (\d{2}):(\d{2})–\d{2}:\d{2} — ([^"]+)"""")
    private val dateFormat = DateTimeFormatter.ofPattern("dd-MM-yyyy")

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

    /** Почему сайт не отдал график в последний раз (для диагностики в настройках); null — всё в порядке. */
    @Volatile var lastError: String? = null

    /** HTML-таблица на дату; исключение, если сайт не ответил. */
    private fun request(date: LocalDate): String {
        val payload = JSONObject().put("date_in", date.format(dateFormat)).toString()
        val conn = (URL(URL_GPV).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 20_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("User-Agent", "RitmApp/1.0 (Android)")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        try {
            conn.outputStream.use { it.write(("seldate=" + URLEncoder.encode(payload, "UTF-8")).toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Прошедший день для статистики: мимо кэша и диагностики. null — графика нет, исключение — сайт не ответил. */
    suspend fun archive(date: LocalDate): Day? = withContext(Dispatchers.IO) {
        val html = request(date)
        // «Не прогнозується», написанное уже в сам день, стёрло утренний график: сколько света не было, неизвестно.
        if (isFor(html, date) && !cancelledDuring(html, date)) parse(html, date) else null
    }

    private val months = listOf("січня", "лютого", "березня", "квітня", "травня", "червня", "липня", "серпня", "вересня", "жовтня", "листопада", "грудня")
    private val statedRx = Regex("""(\d{1,2})\s+(""" + months.joinToString("|") + """)\s+(\d{4})""")

    /** Сайт мог отдать таблицу за другую дату — тогда это не наш график. */
    internal fun isFor(html: String, date: LocalDate): Boolean {
        val (d, m, y) = statedRx.find(html)?.destructured ?: return true
        return d.toInt() == date.dayOfMonth && months.indexOf(m) + 1 == date.monthValue && y.toInt() == date.year
    }

    private suspend fun fetch(date: LocalDate): Day? = withContext(Dispatchers.IO) {
        runCatching {
            val body = request(date)
            (if (isFor(body, date)) parse(body, date) else null).also { if (it == null && date == LocalDate.now(KYIV_ZONE)) lastError = "порожня відповідь (${body.length} Б)" else if (it != null) lastError = null }
        }.onFailure { lastError = it.javaClass.simpleName + (it.message?.let { m -> ": " + m.take(80) } ?: "") }.getOrNull()
    }

    private val noOutagesRx = Regex("застосування графіка[^.]*не прогнозується", RegexOption.IGNORE_CASE)

    private val updatedRx = Regex("Оновлено:\\s*" + statedRx.pattern)

    /** Отключения отменили не накануне, а посреди дня [date] (по строке «Оновлено: 27 грудня 2026 20:41»). */
    internal fun cancelledDuring(html: String, date: LocalDate): Boolean {
        if (!noOutagesRx.containsMatchIn(html)) return false
        val (d, m, y) = updatedRx.find(html)?.destructured ?: return true // не знаем когда — не выдумываем
        return !LocalDate.of(y.toInt(), months.indexOf(m) + 1, d.toInt()).isBefore(date)
    }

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
        return when {
            complete.isNotEmpty() -> Day(date, complete)
            cells.isEmpty() && noOutagesRx.containsMatchIn(html) -> Day(date, ALL_QUEUES.associateWith { List(48) { false } })
            else -> null
        }
    }

    private const val SITE_MAX_AGE_MS = 30 * 60_000L

    /**
     * Общая копия таблицы с сайта «Ритма»: {"off":true,"iso":сегодня,"at":когда получена,"days":[{"4.2":"48 знаков"},{…}|null]},
     * 1 — света нет. null — копии нет, она вчерашняя или старая: тогда спрашиваем облэнерго сами.
     */
    internal fun fromSite(json: String, today: LocalDate, now: java.time.Instant): Pair<Day, Day?>? = runCatching {
        val root = JSONObject(json)
        val days = root.optJSONArray("days") ?: return null
        val at = java.time.Instant.parse(root.getString("at"))
        if (root.getString("iso") != today.toString() || at.isBefore(now.minusMillis(SITE_MAX_AGE_MS))) return null
        fun day(i: Int, date: LocalDate): Day? {
            val rows = days.optJSONObject(i) ?: return null
            val queues = rows.keys().asSequence().toList()
                .associateWith { rows.getString(it) }
                .filterValues { row -> row.length == 48 && row.all { it == '0' || it == '1' } }
                .mapValues { (_, row) -> row.map { it == '1' } }
            return if (queues.isEmpty()) null else Day(date, queues)
        }
        day(0, today)?.let { it to day(1, today.plusDays(1)) }
    }.getOrNull()

    /** Когда облэнерго долго молчит, сервер кладёт в ту же копию график «Лапки» — подпись должна быть честной. */
    internal fun siteCopyIsLapka(json: String): Boolean =
        runCatching { JSONObject(json).optString("source") == "lapka" }.getOrDefault(false)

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

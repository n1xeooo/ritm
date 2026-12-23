package com.nixeo.ritm

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate

/** Архив графиков облэнерго для статистики: прошлые дни не меняются, поэтому каждый скачивается один раз. */
class LightHistory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ritm_light_history", Context.MODE_PRIVATE)

    /** Сохранённые дни: дата → очередь → 48 получасов (true — света нет). */
    fun saved(): Map<LocalDate, Map<String, List<Boolean>>> = prefs.all.mapNotNull { (key, value) ->
        runCatching { LocalDate.parse(key) to decode(value as String) }.getOrNull()
    }.toMap()

    /**
     * Догружает недостающие дни, начиная с последних; [onDay] — после каждого дня (null — графика на дату нет).
     * Возвращает false, если часть дней не загрузилась.
     */
    suspend fun load(days: List<LocalDate>, onDay: (LocalDate, Map<String, List<Boolean>>?) -> Unit): Boolean = coroutineScope {
        val queue = java.util.concurrent.ConcurrentLinkedQueue(days.sortedDescending())
        val results = List(3) {
            async {
                var ok = true
                while (true) {
                    val date = queue.poll() ?: break
                    runCatching { PoeSchedule.archive(date) }.onSuccess { day ->
                        if (day != null) prefs.edit().putString(date.toString(), encode(day.queues)).apply()
                        onDay(date, day?.queues)
                    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; ok = false }
                }
                ok
            }
        }.awaitAll()
        val cut = LocalDate.now(KYIV_ZONE).minusDays(KEEP_DAYS)
        prefs.all.keys.filter { k -> runCatching { LocalDate.parse(k) < cut }.getOrDefault(true) }
            .takeIf { it.isNotEmpty() }?.let { old -> prefs.edit().apply { old.forEach(::remove) }.apply() }
        results.all { it }
    }

    companion object {
        private const val KEEP_DAYS = 31L
        internal fun encode(queues: Map<String, List<Boolean>>): String =
            queues.entries.joinToString(";") { (q, s) -> q + "=" + s.joinToString("") { if (it) "1" else "0" } }
        internal fun decode(s: String): Map<String, List<Boolean>> = s.split(';').associate { row ->
            val (q, bits) = row.split('=')
            require(bits.length == SLOTS_PER_DAY)
            q to bits.map { it == '1' }
        }
    }
}

/** Итоги за период по одной очереди и сравнение всех очередей. */
data class LightStats(
    val days: List<Pair<LocalDate, Float?>>,
    val average: Float,
    val worst: Pair<LocalDate, Float>,
    val total: Float,
    val known: Int,
    /** Доля дней (0..1), когда в этот час не было света. */
    val byHour: List<Float>,
    /** Очередь → часов без света в среднем за день; сначала те, где света больше. */
    val ranking: List<Pair<String, Float>>
)

fun lightStats(history: Map<LocalDate, Map<String, List<Boolean>>>, dates: List<LocalDate>, queue: String): LightStats? {
    fun off(d: LocalDate, q: String): Float? = history[d]?.get(q)?.let { s -> s.count { it } / 2f }
    val days = dates.map { it to off(it, queue) }
    val known = days.mapNotNull { (d, v) -> v?.let { d to it } }
    if (known.isEmpty()) return null
    val slots = known.map { (d, _) -> history.getValue(d).getValue(queue) }
    // Очереди сравниваем только по дням, где есть график всех: иначе средние были бы за разные дни.
    val full = dates.filter { d -> ALL_QUEUES.all { q -> history[d]?.containsKey(q) == true } }
    return LightStats(
        days = days,
        average = known.map { it.second }.average().toFloat(),
        worst = known.maxBy { it.second },
        total = known.sumOf { it.second.toDouble() }.toFloat(),
        known = known.size,
        byHour = List(24) { h -> slots.sumOf { s -> (if (s[h * 2]) 1 else 0) + (if (s[h * 2 + 1]) 1 else 0) } / 2f / slots.size },
        ranking = if (full.isEmpty()) emptyList() else
            ALL_QUEUES.map { q -> q to full.map { off(it, q)!! }.average().toFloat() }.sortedBy { it.second }
    )
}

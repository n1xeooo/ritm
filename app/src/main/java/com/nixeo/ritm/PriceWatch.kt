package com.nixeo.ritm

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.TreeMap
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Цены одного товара набора в одном магазине: день → цена. [pick] — что выбрано вручную; сменили — история заново. */
class PriceLine(val pick: String, val days: TreeMap<Long, Double> = TreeMap())

/** Подешевело: было → стало и где. */
class PriceDrop(val was: Double, val now: Double, val shop: Shop)

/** История цен «Моего набора» за месяц и поиск того, что подешевело. */
object PriceHistory {
    const val KEEP_DAYS = 31L
    /** Сколько дней верим последней цене магазина, который не ответил или не показал товар. */
    private const val CARRY_DAYS = 7L

    /** Цена за нужное количество; null — в магазине другой товар или его нет, такую цену не сравниваем. */
    fun price(item: BasketItem, p: Product): Double? = when {
        !p.available -> null
        item.query.isEmpty() -> p.per?.times(item.want ?: 1.0)
        p.url in item.pick.values || (item.key != null && p.key == item.key) -> if (p.kilo) p.price * (item.want ?: 1.0) else p.price
        else -> null
    }

    fun prices(r: BasketRow): Map<Shop, Double> = Shop.entries.mapNotNull { s -> r.taken(s.ordinal)?.let { price(r.item, it) }?.let { s to it } }.toMap()

    /** Дописывает сегодняшние цены. [replace] = false — первая запись дня остаётся: иначе открытый экран «съел» бы завтрашнее уведомление. */
    fun add(old: Map<Shop, PriceLine>, item: BasketItem, prices: Map<Shop, Double>, today: Long, replace: Boolean): Map<Shop, PriceLine> =
        Shop.entries.mapNotNull { s ->
            val pick = item.pick[s].orEmpty()
            val line = PriceLine(pick, TreeMap(old[s]?.takeIf { it.pick == pick }?.days.orEmpty()))
            prices[s]?.let { if (replace || today !in line.days) line.days[today] = it }
            line.days.headMap(today - KEEP_DAYS + 1).clear()
            if (line.days.isEmpty()) null else s to line
        }.toMap()

    /**
     * Подешевело ли сегодня. Сравниваем только магазины, у которых цена уже была: новый или
     * «оживший» магазин — не скидка. «Было» — самая низкая цена последних трёх дней, чтобы не писать о качелях.
     */
    fun drop(lines: Map<Shop, PriceLine>, today: Long): PriceDrop? {
        val known = lines.mapNotNull { (s, l) ->
            val last = l.days.lowerKey(today)?.takeIf { today - it <= CARRY_DAYS } ?: return@mapNotNull null
            Triple(s, l.days.subMap(last - 2, today).values.min(), l.days[today] ?: l.days.getValue(last))
        }
        val was = known.minOfOrNull { it.second } ?: return null
        val now = known.minBy { it.third }
        return PriceDrop(was, now.third, now.first).takeIf { was - now.third >= maxOf(1.0, was * 0.05) - 1e-9 }
    }

    /** Самая низкая цена по дням — для графика. */
    fun daily(lines: Map<Shop, PriceLine>): List<Pair<Long, Double>> = lines.values.flatMap { it.days.keys }.distinct().sorted().map { day ->
        day to lines.values.mapNotNull { l -> l.days.floorEntry(day)?.takeIf { day - it.key <= CARRY_DAYS }?.value }.min()
    }

    // ---------- Хранение ----------

    private const val KEY = "items"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("ritm_price_history", Context.MODE_PRIVATE)
    fun today(): Long = LocalDate.now(KYIV_ZONE).toEpochDay()

    fun encode(all: Map<String, Map<Shop, PriceLine>>): String = JSONObject().apply {
        all.forEach { (id, lines) ->
            put(id, JSONObject().apply {
                lines.forEach { (s, l) -> put(s.name, JSONObject().put("pick", l.pick).put("days", JSONObject().apply { l.days.forEach { (d, p) -> put(d.toString(), p) } })) }
            })
        }
    }.toString()

    fun decode(text: String?): Map<String, Map<Shop, PriceLine>> = runCatching {
        val all = JSONObject(text ?: return emptyMap())
        all.keys().asSequence().associateWith { id ->
            val lines = all.getJSONObject(id)
            Shop.entries.mapNotNull { s ->
                val o = lines.optJSONObject(s.name) ?: return@mapNotNull null
                val days = o.getJSONObject("days")
                s to PriceLine(o.optString("pick"), days.keys().asSequence().associateTo(TreeMap()) { it.toLong() to days.getDouble(it) })
            }.toMap()
        }
    }.getOrDefault(emptyMap())

    fun load(context: Context): Map<String, Map<Shop, PriceLine>> = decode(prefs(context).getString(KEY, null))

    /** Запоминает цены набора; убранные товары исчезают сами, когда их цены устареют. */
    @Synchronized
    fun record(context: Context, rows: List<BasketRow>, replace: Boolean): Map<String, Map<Shop, PriceLine>> {
        val today = today()
        val old = load(context)
        val fresh = rows.associate { it.item.id to add(old[it.item.id].orEmpty(), it.item, prices(it), today, replace) }
        val kept = old.filterKeys { it !in fresh }.filterValues { lines -> lines.values.any { l -> l.days.lastKey() > today - KEEP_DAYS } }
        val all = (kept + fresh).filterValues { it.isNotEmpty() }
        prefs(context).edit().putString(KEY, encode(all)).apply()
        return all
    }

    private const val NOTIFIED = "notified"
    /** true — сегодня ещё не уведомляли. */
    fun firstToday(context: Context): Boolean {
        val today = today()
        if (prefs(context).getLong(NOTIFIED, 0L) == today) return false
        prefs(context).edit().putLong(NOTIFIED, today).apply()
        return true
    }
}

/** Раз в день утром: цены «Моего набора» и одно уведомление, если что-то подешевело. */
class PriceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val storage = RitmStorage(applicationContext)
        val items = storage.basketItems
        if (!storage.notifyPrices || items.isEmpty()) return Result.success()
        // Каталоги живут в главном потоке — там же, где их читает экран.
        val rows = withContext(Dispatchers.Main) {
            val groups = items.associate { it.id to Basket.load(it) }
            withTimeoutOrNull(5 * 60_000L) { while (groups.values.any { it.busy }) delay(500) }
            items.map { r -> BasketRow(r, Shop.entries.map { Basket.choose(r, groups[r.id], it) }) }
        }
        if (rows.all { PriceHistory.prices(it).isEmpty() }) return if (runAttemptCount < 3) Result.retry() else Result.success()
        val all = PriceHistory.record(applicationContext, rows, replace = true)
        val today = PriceHistory.today()
        val drops = items.mapNotNull { item -> all[item.id]?.let { PriceHistory.drop(it, today) }?.let { item to it } }
        if (drops.isNotEmpty() && PriceHistory.firstToday(applicationContext)) {
            val (title, text) = message(drops, storage.language)
            RitmNotifications.showPrices(applicationContext, title, text)
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "ritm_prices_daily"
        private const val RUN_HOUR = 9

        /** Заголовок и текст; сначала то, что подешевело сильнее. */
        internal fun message(drops: List<Pair<BasketItem, PriceDrop>>, lang: AppLanguage): Pair<String, String> {
            val sorted = drops.sortedByDescending { (_, d) -> 1 - d.now / d.was }
            fun name(item: BasketItem) = item.row?.let { lang.tr(it.ru, it.uk) } ?: item.name
            fun price(item: BasketItem, d: PriceDrop) = lang.units(money(d.now) + " грн" + item.row?.let { " за ${it.text}" }.orEmpty()) + ", " +
                lang.tr("было", "було", "was") + " " + lang.units(money(d.was)) + " · ${d.shop.title}"
            val one = sorted.singleOrNull()
            if (one != null) return lang.tr("Подешевело: ", "Подешевшало: ", "Cheaper now: ") + name(one.first) to price(one.first, one.second)
            return lang.tr("В вашем наборе подешевело: ${sorted.size}", "У вашому наборі подешевшало: ${sorted.size}", "Cheaper now in your basket: ${sorted.size}") to
                sorted.joinToString("\n") { (item, d) -> name(item) + " — " + price(item, d) }
        }

        fun sync(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!enabled) { wm.cancelUniqueWork(NAME); return }
            val now = ZonedDateTime.now(KYIV_ZONE)
            var next = now.withHour(RUN_HOUR).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            // Разброс полтора часа — чтобы все телефоны не пришли на сайт одновременно.
            val wait = Duration.between(now, next).toMinutes() + Random.nextLong(90)
            wm.enqueueUniquePeriodicWork(
                NAME, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PriceWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(wait, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                    .build()
            )
        }
    }
}

/** Самая низкая цена товара по дням; нажатие на график показывает цену того дня. */
@Composable
internal fun PriceMonth(points: List<Pair<Long, Double>>, drop: PriceDrop?, per: String?) {
    if (points.size < 2) return
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    var chosen by remember(points) { mutableStateOf<Int?>(null) }
    val low = points.minOf { it.second }
    val high = points.maxOf { it.second }
    val first = points.first().first
    val last = points.last().first
    val dates = remember(lang) { DateTimeFormatter.ofPattern("d MMMM", lang.locale) }
    fun date(day: Long) = LocalDate.ofEpochDay(day).format(dates)
    val title = chosen?.let { date(points[it].first) } ?: (lang.tr("Цена с ", "Ціна з ", "Price since ") + date(first))
    val value = lang.units(
        when {
            chosen != null -> money(points[chosen!!].second)
            high - low < 0.005 -> money(low)
            else -> money(low) + "–" + money(high)
        } + " грн" + per?.let { " за $it" }.orEmpty()
    )
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).semantics(mergeDescendants = true) { contentDescription = "$title: $value" }) {
        Row {
            Text(title, color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(value, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(6.dp))
        val ink = c.textSecondary
        Canvas(
            Modifier.fillMaxWidth().height(44.dp).pointerInput(points) {
                detectTapGestures { at ->
                    val day = first + (at.x / size.width * (last - first))
                    val near = points.indices.minBy { kotlin.math.abs(points[it].first - day) }
                    chosen = near.takeIf { it != chosen }
                }
            }
        ) {
            val edge = 5.dp.toPx()
            fun x(day: Long) = edge + (size.width - edge * 2) * (day - first) / (last - first)
            fun y(v: Double) = if (high - low < 0.005) size.height / 2 else (edge + (size.height - edge * 2) * ((high - v) / (high - low))).toFloat()
            // Ступеньками: цена держится, пока магазин её не сменит.
            val line = Path().apply {
                moveTo(x(first), y(points[0].second))
                points.drop(1).forEachIndexed { i, (day, v) -> lineTo(x(day), y(points[i].second)); lineTo(x(day), y(v)) }
            }
            drawPath(line, c.accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val (day, v) = points[chosen ?: points.lastIndex]
            if (chosen != null) drawLine(ink.copy(alpha = 0.5f), Offset(x(day), 0f), Offset(x(day), size.height), 1.dp.toPx())
            drawCircle(c.accent, 4.dp.toPx(), Offset(x(day), y(v)))
        }
        if (drop != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                lang.tr("Подешевело: ", "Подешевшало: ", "Cheaper now: ") + lang.units("${money(drop.was)} → ${money(drop.now)} грн") + " · ${drop.shop.title}",
                color = c.ok, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
        }
    }
}

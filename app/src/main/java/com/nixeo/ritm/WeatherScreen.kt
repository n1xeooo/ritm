package com.nixeo.ritm

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class ForecastNow(
    val temp: Double, val feels: Double?, val code: Int, val day: Boolean,
    val wind: Double?, val windFrom: Int?, val gusts: Double?, val humidity: Int?, val pressureMm: Int?
)

data class ForecastHour(val time: LocalDateTime, val temp: Double, val code: Int, val rainChance: Int?, val day: Boolean)

data class ForecastDay(
    val date: LocalDate, val code: Int, val max: Double, val min: Double, val rainMm: Double?, val rainChance: Int?,
    val wind: Double?, val gusts: Double?, val sunrise: LocalDateTime?, val sunset: LocalDateTime?, val uv: Double?
)

data class Forecast(val now: ForecastNow, val hours: List<ForecastHour>, val days: List<ForecastDay>, val fetchedAtMs: Long)

/** Подробный прогноз Open-Meteo на 10 дней. Последний ответ лежит в кэше на диске — без света и сети он тоже нужен. */
object ForecastRepository {
    private const val CACHE_MS = 20 * 60_000L
    private const val URL = "https://api.open-meteo.com/v1/forecast?latitude=${WeatherRepository.LAT}&longitude=${WeatherRepository.LON}" +
        "&current=temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m,wind_direction_10m,wind_gusts_10m,relative_humidity_2m,surface_pressure" +
        "&hourly=temperature_2m,weather_code,precipitation_probability,is_day" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max,sunrise,sunset,uv_index_max" +
        "&forecast_days=10&wind_speed_unit=ms&timezone=Europe%2FKyiv"

    private fun file(context: Context) = File(context.cacheDir, "forecast.json")

    fun saved(context: Context): Forecast? = runCatching {
        file(context).takeIf { it.exists() }?.let { parse(it.readText(), it.lastModified()) }
    }.getOrNull()

    /** Свежий прогноз; null — сеть не ответила (тогда остаётся [saved]). */
    suspend fun load(context: Context, force: Boolean): Forecast? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force) saved(context)?.takeIf { now - it.fetchedAtMs in 0 until CACHE_MS }?.let { return@withContext it }
        // Сайт годится, только если там есть всё, что показывает экран: УФ-индекс и порывы по дням.
        val body = SiteFirst.section("weather")?.takeIf { "uv_index_max" in it && "wind_gusts_10m_max" in it }
            ?: runCatching { httpRequest(URL) }.getOrNull() ?: return@withContext null
        parse(body, now)?.also { runCatching { file(context).writeText(body) } }
    }

    internal fun parse(body: String, fetchedAtMs: Long): Forecast? = runCatching {
        val o = JSONObject(body)
        val c = o.getJSONObject("current")
        val now = ForecastNow(
            temp = c.getDouble("temperature_2m"), feels = c.num("apparent_temperature"), code = c.optInt("weather_code", -1),
            day = c.optInt("is_day", 1) == 1, wind = c.num("wind_speed_10m"), windFrom = c.num("wind_direction_10m")?.roundToInt(),
            gusts = c.num("wind_gusts_10m"), humidity = c.num("relative_humidity_2m")?.roundToInt(),
            pressureMm = c.num("surface_pressure")?.let { (it * 0.750062).roundToInt() }
        )
        val h = o.getJSONObject("hourly")
        val ht = h.getJSONArray("time")
        // Часы и дни без температуры (хвост прогноза) пропускаем.
        val hours = (0 until ht.length()).mapNotNull { i ->
            ForecastHour(
                LocalDateTime.parse(ht.getString(i)), h.at("temperature_2m", i) ?: return@mapNotNull null,
                h.at("weather_code", i)?.toInt() ?: -1, h.at("precipitation_probability", i)?.roundToInt(), h.at("is_day", i) != 0.0
            )
        }
        val d = o.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val days = (0 until dt.length()).mapNotNull { i ->
            ForecastDay(
                LocalDate.parse(dt.getString(i)), d.at("weather_code", i)?.toInt() ?: -1,
                d.at("temperature_2m_max", i) ?: return@mapNotNull null, d.at("temperature_2m_min", i) ?: return@mapNotNull null,
                d.at("precipitation_sum", i), d.at("precipitation_probability_max", i)?.roundToInt(),
                d.at("wind_speed_10m_max", i), d.at("wind_gusts_10m_max", i), d.time("sunrise", i), d.time("sunset", i), d.at("uv_index_max", i)
            )
        }
        Forecast(now, hours, days, fetchedAtMs).takeIf { days.isNotEmpty() }
    }.getOrNull()

    private fun JSONObject.num(key: String): Double? = optDouble(key, Double.NaN).takeUnless { it.isNaN() }
    private fun JSONObject.at(key: String, i: Int): Double? = optJSONArray(key)?.let { a: JSONArray -> a.optDouble(i, Double.NaN) }?.takeUnless { it.isNaN() }
    private fun JSONObject.time(key: String, i: Int): LocalDateTime? = runCatching { LocalDateTime.parse(getJSONArray(key).getString(i)) }.getOrNull()

    /** Откуда дует: градусы → сторона света. */
    fun windSide(deg: Int, lang: AppLanguage): String {
        val ru = listOf("С", "СВ", "В", "ЮВ", "Ю", "ЮЗ", "З", "СЗ")
        val uk = listOf("Пн", "ПнСх", "Сх", "ПдСх", "Пд", "ПдЗх", "Зх", "ПнЗх")
        val en = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val i = Math.floorMod((deg / 45.0).roundToInt(), 8)
        return lang.tr(ru[i], uk[i], en[i])
    }
}

private val HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherScreen(aqi: Int?) {
    val context = LocalContext.current
    val lang = LocalRitmStrings.current.lang
    var data by remember { mutableStateOf<Forecast?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var openDay by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(attempt) {
        loading = true
        if (data == null) data = withContext(Dispatchers.IO) { ForecastRepository.saved(context) }
        val fresh = ForecastRepository.load(context, force = attempt > 0)
        failed = fresh == null
        if (fresh != null) data = fresh
        loading = false
    }
    val now = LocalDateTime.now(KYIV_ZONE)
    PullToRefreshBox(isRefreshing = loading && attempt > 0, onRefresh = { attempt++ }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            // В старом сохранённом прогнозе прошедшие дни не показываем.
            val f = data?.let { d -> d.copy(days = d.days.filter { it.date >= now.toLocalDate() }) }?.takeIf { it.days.isNotEmpty() }
            if (f == null) {
                item(key = "state") {
                    if (loading) ServiceState(lang.tr("Загружаю прогноз…", "Завантажую прогноз…", "Loading the forecast…"))
                    else ServiceState(lang.tr("Прогноз не загрузился.", "Прогноз не завантажився.", "Couldn't load the forecast."), onRetry = { attempt++ })
                }
                return@LazyColumn
            }
            // Плашка — в одном элементе с карточкой: отдельный элемент список вставил бы выше экрана.
            item(key = "now") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (failed && !loading) {
                        ServiceState(lang.tr("Нет связи — показан сохранённый прогноз.", "Немає зв'язку — показано збережений прогноз.", "No connection, showing the saved forecast."), onRetry = { attempt++ })
                    }
                    NowCard(f.now, f.days.first(), aqi, lang)
                }
            }
            item(key = "hours") {
                val from = now.withMinute(0).withSecond(0).withNano(0)
                GlassCard(Modifier.fillMaxWidth()) {
                    SectionHeader(RitmIcon.CLOCK, lang.tr("Ближайшие 24 часа", "Найближчі 24 години", "Next 24 hours"))
                    Spacer(Modifier.height(10.dp))
                    // «Зараз» — по текущему замеру, как в карточке выше: почасовой прогноз может с ним расходиться.
                    HourStrip(f.hours.filter { it.time >= from }.take(24).map { if (it.time == from) it.copy(code = f.now.code) else it }, from, lang)
                }
            }
            item(key = "days_title") { SectionHeader(RitmIcon.CALENDAR, lang.tr("По дням", "За днями", "By day")) }
            val low = f.days.minOf { it.min }
            val high = f.days.maxOf { it.max }
            items(f.days, key = { it.date.toString() }) { d ->
                val id = d.date.toString()
                DayCard(d, f.hours.filter { it.time.toLocalDate() == d.date }, low, high, now.toLocalDate(), openDay == id, lang) {
                    openDay = if (openDay == id) null else id
                }
            }
            item(key = "source") {
                val at = Instant.ofEpochMilli(f.fetchedAtMs).atZone(KYIV_ZONE)
                    .format(DateTimeFormatter.ofPattern(if (System.currentTimeMillis() - f.fetchedAtMs < 12 * 3600_000L) "HH:mm" else "dd.MM HH:mm"))
                ServiceNote(lang.tr("Обновлено $at · данные Open-Meteo", "Оновлено $at · дані Open-Meteo", "Updated $at · data from Open-Meteo"))
            }
        }
    }
}

@Composable
private fun NowCard(n: ForecastNow, today: ForecastDay, aqi: Int?, lang: AppLanguage) {
    val c = LocalRitmColors.current
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(formatTemp(n.temp), color = c.textPrimary, fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold)
                Text(WeatherRepository.describe(n.code, lang), color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                n.feels?.let { Text(lang.tr("Ощущается как ", "Відчувається як ", "Feels like ") + formatTemp(it), color = c.textSecondary, fontSize = 14.sp) }
            }
            WeatherGlyph(n.code, n.day, Modifier.size(92.dp))
        }
        Spacer(Modifier.height(14.dp))
        val ms = lang.tr("м/с", "м/с", "m/s")
        val facts = listOfNotNull(
            n.wind?.let { w -> lang.tr("Ветер", "Вітер", "Wind") to "${w.roundToInt()} $ms" + (n.windFrom?.let { ", " + ForecastRepository.windSide(it, lang) } ?: "") },
            n.gusts?.let { lang.tr("Порывы", "Пориви", "Gusts") to "${it.roundToInt()} $ms" },
            n.humidity?.let { lang.tr("Влажность", "Вологість", "Humidity") to "$it%" },
            n.pressureMm?.let { lang.tr("Давление", "Тиск", "Pressure") to "$it " + lang.tr("мм", "мм", "mm") },
            today.sunrise?.let { lang.tr("Восход", "Схід сонця", "Sunrise") to it.format(HOUR_MINUTE) },
            today.sunset?.let { lang.tr("Закат", "Захід сонця", "Sunset") to it.format(HOUR_MINUTE) },
            today.uv?.let { lang.tr("УФ-индекс", "УФ-індекс", "UV index") to "${it.roundToInt()}" },
            aqi?.let { lang.tr("Воздух", "Повітря", "Air") to WeatherRepository.airLabel(it, lang).first }
        )
        FactGrid(facts)
    }
}

/** Показатели по два в ряд. */
@Composable
private fun FactGrid(facts: List<Pair<String, String>>) {
    val c = LocalRitmColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        facts.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (name, value) ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(ritmTint(0.06f))
                            .semantics(mergeDescendants = true) {}.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(name, color = c.textSecondary, fontSize = 12.sp)
                        Text(value, color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HourStrip(hours: List<ForecastHour>, from: LocalDateTime?, lang: AppLanguage) {
    val c = LocalRitmColors.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        hours.forEach { h ->
            val label = if (h.time == from) lang.tr("Сейчас", "Зараз", "Now") else h.time.format(HOUR_MINUTE)
            Column(
                Modifier.widthIn(min = 58.dp).semantics(mergeDescendants = true) {}.padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(label, color = c.textSecondary, fontSize = 12.sp, maxLines = 1)
                Spacer(Modifier.height(6.dp))
                WeatherGlyph(h.code, h.day, Modifier.size(30.dp))
                Spacer(Modifier.height(6.dp))
                Text(formatTemp(h.temp), color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                // Малую вероятность не пишем, но место держим, чтобы колонки не прыгали.
                Text(h.rainChance?.takeIf { it >= 10 }?.let { "$it%" } ?: " ", color = c.accent, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun DayCard(
    d: ForecastDay, hours: List<ForecastHour>, low: Double, high: Double, today: LocalDate, open: Boolean, lang: AppLanguage, onToggle: () -> Unit
) {
    val c = LocalRitmColors.current
    val locale = lang.locale
    val name = when (d.date) {
        today -> lang.tr("Сегодня", "Сьогодні", "Today")
        today.plusDays(1) -> lang.tr("Завтра", "Завтра", "Tomorrow")
        else -> d.date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.titlecase(locale) }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().livePress(RoundedCornerShape(14.dp), onToggle, rim = false),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(d.date.format(DateTimeFormatter.ofPattern("d MMMM", locale)), color = c.textSecondary, fontSize = 12.sp)
            }
            Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                WeatherGlyph(d.code, true, Modifier.size(28.dp))
                d.rainChance?.takeIf { it >= 10 }?.let { Text("$it%", color = c.accent, fontSize = 11.sp) }
            }
            Text(formatTemp(d.min), color = c.textSecondary, fontSize = 15.sp, textAlign = TextAlign.End, modifier = Modifier.width(40.dp))
            TempBar(d.min, d.max, low, high, Modifier.padding(horizontal = 8.dp).width(56.dp).height(6.dp))
            Text(formatTemp(d.max), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(40.dp))
            UnfoldArrow(open, Modifier.size(16.dp))
        }
        Unfold(open) {
            Spacer(Modifier.height(12.dp))
            Text(WeatherRepository.describe(d.code, lang), color = c.textPrimary, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            HourStrip(hours, null, lang)
            Spacer(Modifier.height(10.dp))
            val ms = lang.tr("м/с", "м/с", "m/s")
            FactGrid(
                listOfNotNull(
                    d.rainMm?.let { lang.tr("Осадки", "Опади", "Precipitation") to String.format(locale, "%.1f", it) + lang.tr(" мм", " мм", " mm") },
                    d.wind?.let { w ->
                        lang.tr("Ветер (порывы)", "Вітер (пориви)", "Wind (gusts)") to "${w.roundToInt()}" + (d.gusts?.let { " (${it.roundToInt()})" } ?: "") + " $ms"
                    },
                    if (d.sunrise != null && d.sunset != null) {
                        lang.tr("Солнце", "Сонце", "Sun") to d.sunrise.format(HOUR_MINUTE) + " – " + d.sunset.format(HOUR_MINUTE)
                    } else null,
                    d.uv?.let { lang.tr("УФ-индекс", "УФ-індекс", "UV index") to "${it.roundToInt()}" }
                )
            )
        }
    }
}

/** Где температура дня лежит в пределах всего прогноза. */
@Composable
private fun TempBar(min: Double, max: Double, low: Double, high: Double, modifier: Modifier) {
    val track = ritmTint(0.12f)
    val fill = LocalRitmColors.current.accent
    Canvas(modifier) {
        val span = (high - low).coerceAtLeast(1.0)
        val r = CornerRadius(size.height / 2)
        val x = ((min - low) / span * size.width).toFloat()
        val w = ((max - min) / span * size.width).toFloat().coerceAtLeast(size.height)
        drawRoundRect(track, cornerRadius = r)
        drawRoundRect(fill, Offset(x.coerceAtMost(size.width - w), 0f), Size(w, size.height), r)
    }
}

/** Значок погоды по коду WMO: солнце или луна, облако, дождь, снег, гроза, туман. */
@Composable
fun WeatherGlyph(code: Int, day: Boolean, modifier: Modifier) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val cloud = if (c.light) Color(0xFF8FA6BF) else Color(0xFFB4C4D6)
    val water = Color(0xFF2F8FE0)
    val sun = Color(0xFFF5A524)
    val moon = if (c.light) Color(0xFF6C7FB8) else Color(0xFFCBD5F5)
    val label = WeatherRepository.describe(code, lang)
    Box(modifier.semantics { contentDescription = label }.drawAsPicture {
        val k = size.minDimension / 24f
        scale(k, k, Offset.Zero) {
            when (code) {
                0 -> if (day) sunShape(sun, 12f, 12f, 4.6f) else moonShape(moon, 0f, 0f, 1f)
                1, 2 -> {
                    if (day) sunShape(sun, 15.5f, 8f, 3.4f) else moonShape(moon, 9f, -1f, 0.62f)
                    cloudShape(cloud, 2f)
                }
                45, 48 -> {
                    cloudShape(cloud, -3f)
                    listOf(18.2f to 5f, 21.4f to 7.5f).forEach { (y, x) -> drawLine(cloud, Offset(x, y), Offset(24f - x, y), 1.7f, StrokeCap.Round) }
                }
                in 51..67, in 80..82 -> {
                    cloudShape(cloud, -3f)
                    listOf(8f, 12f, 16f).forEach { x -> drawLine(water, Offset(x + 0.6f, 17.8f), Offset(x - 0.7f, 21.4f), 1.7f, StrokeCap.Round) }
                }
                in 71..77, 85, 86 -> {
                    cloudShape(cloud, -3f)
                    listOf(8f to 18.4f, 12f to 21.2f, 16f to 18.4f).forEach { (x, y) -> drawCircle(water, 1.25f, Offset(x, y)) }
                }
                95, 96, 99 -> {
                    cloudShape(cloud, -3f)
                    drawPath(Path().apply {
                        moveTo(12.8f, 14.6f); lineTo(9.4f, 19.2f); lineTo(11.8f, 19.2f); lineTo(10.8f, 23f); lineTo(14.8f, 17.8f); lineTo(12.4f, 17.8f); close()
                    }, sun)
                }
                else -> cloudShape(cloud, 0f)
            }
        }
    })
}

private fun DrawScope.sunShape(color: Color, x: Float, y: Float, r: Float) {
    drawCircle(color, r, Offset(x, y))
    repeat(8) { i ->
        val a = i * Math.PI / 4
        val dx = cos(a).toFloat()
        val dy = sin(a).toFloat()
        drawLine(color, Offset(x + dx * (r + 1.7f), y + dy * (r + 1.7f)), Offset(x + dx * (r + 3.4f), y + dy * (r + 3.4f)), 1.5f, StrokeCap.Round)
    }
}

private fun DrawScope.moonShape(color: Color, x: Float, y: Float, k: Float) = translate(x, y) {
    scale(k, k, Offset.Zero) {
        drawPath(Path().apply {
            moveTo(14.5f, 3.6f)
            cubicTo(9.6f, 4.2f, 5.6f, 8.2f, 5.6f, 13f)
            cubicTo(5.6f, 17.8f, 9.6f, 21f, 14.2f, 20.6f)
            cubicTo(16.6f, 20.4f, 18.6f, 19.2f, 19.8f, 17.4f)
            cubicTo(15.6f, 18f, 11.8f, 15.4f, 11.6f, 11.2f)
            cubicTo(11.5f, 8.2f, 12.6f, 5.4f, 14.5f, 3.6f)
            close()
        }, color)
    }
}

private fun DrawScope.cloudShape(color: Color, dy: Float) {
    drawCircle(color, 3.8f, Offset(7f, 14.2f + dy))
    drawCircle(color, 5.2f, Offset(12f, 11.8f + dy))
    drawCircle(color, 3.9f, Offset(17f, 14.1f + dy))
    drawRoundRect(color, Offset(6f, 12.6f + dy), Size(12f, 5.4f), CornerRadius(2.6f))
}

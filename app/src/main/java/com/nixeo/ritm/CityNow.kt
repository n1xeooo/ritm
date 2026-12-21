package com.nixeo.ritm

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nixeo.ritm.gps.GpsRealtimeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

/** Погода и воздух в Полтаве сейчас. aqi — европейский индекс качества воздуха (0–100+), null — нет данных. */
data class CityWeather(
    val tempC: Double,
    val feelsC: Double?,
    val code: Int,
    val windKmh: Double?,
    val aqi: Int?,
    val fetchedAtMs: Long
)

/**
 * Open-Meteo: бесплатный открытый API без ключа (open-meteo.com, данные под CC BY 4.0).
 * Погода — api.open-meteo.com, воздух — air-quality-api.open-meteo.com. Кэш — 20 минут.
 */
object WeatherRepository {
    private const val LAT = "49.5883"
    private const val LON = "34.5514"
    private const val CACHE_MS = 20 * 60 * 1000L

    @Volatile private var cache: CityWeather? = null

    suspend fun load(): CityWeather? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        cache?.takeIf { now - it.fetchedAtMs < CACHE_MS }?.let { return@withContext it }

        val weatherBody = runCatching {
            httpRequest(
                "https://api.open-meteo.com/v1/forecast?latitude=$LAT&longitude=$LON" +
                    "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m&timezone=Europe%2FKyiv"
            )
        }.getOrNull() ?: return@withContext cache
        val airBody = runCatching {
            httpRequest(
                "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$LAT&longitude=$LON" +
                    "&current=european_aqi&timezone=Europe%2FKyiv"
            )
        }.getOrNull()

        parse(weatherBody, airBody, now)?.also { cache = it } ?: cache
    }

    internal fun parse(weatherBody: String, airBody: String?, now: Long): CityWeather? {
        val cur = runCatching { JSONObject(weatherBody).getJSONObject("current") }.getOrNull() ?: return null
        val temp = cur.optDouble("temperature_2m", Double.NaN)
        if (temp.isNaN()) return null
        val aqi = airBody?.let { body ->
            runCatching { JSONObject(body).getJSONObject("current").optDouble("european_aqi", Double.NaN) }
                .getOrNull()?.takeUnless { it.isNaN() }?.roundToInt()
        }
        return CityWeather(
            tempC = temp,
            feelsC = cur.optDouble("apparent_temperature", Double.NaN).takeUnless { it.isNaN() },
            code = cur.optInt("weather_code", -1),
            windKmh = cur.optDouble("wind_speed_10m", Double.NaN).takeUnless { it.isNaN() },
            aqi = aqi,
            fetchedAtMs = now
        )
    }

    /** Код погоды WMO → короткое описание. */
    fun describe(code: Int, lang: AppLanguage): String {
        fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
        return when (code) {
            0 -> t("Ясно", "Ясно", "Clear", "Klar", "晴れ", "صافٍ", "בהיר")
            1 -> t("Преимущественно ясно", "Переважно ясно", "Mostly clear", "Überwiegend klar", "おおむね晴れ", "صافٍ في الغالب", "בהיר ברובו")
            2 -> t("Переменная облачность", "Мінлива хмарність", "Partly cloudy", "Teilweise bewölkt", "晴れ時々曇り", "غائم جزئيًا", "מעונן חלקית")
            3 -> t("Пасмурно", "Хмарно", "Overcast", "Bedeckt", "曇り", "غائم", "מעונן")
            45, 48 -> t("Туман", "Туман", "Fog", "Nebel", "霧", "ضباب", "ערפל")
            51, 53, 55, 56, 57 -> t("Морось", "Мряка", "Drizzle", "Nieselregen", "霧雨", "رذاذ", "טפטוף")
            61, 63, 65, 66, 67 -> t("Дождь", "Дощ", "Rain", "Regen", "雨", "مطر", "גשם")
            71, 73, 75, 77 -> t("Снег", "Сніг", "Snow", "Schnee", "雪", "ثلج", "שלג")
            80, 81, 82 -> t("Ливень", "Злива", "Showers", "Schauer", "にわか雨", "زخات", "ממטרים")
            85, 86 -> t("Снегопад", "Снігопад", "Snowfall", "Schneefall", "降雪", "تساقط ثلوج", "שלג כבד")
            95, 96, 99 -> t("Гроза", "Гроза", "Thunderstorm", "Gewitter", "雷雨", "عاصفة رعدية", "סופת רעמים")
            else -> ""
        }
    }

    /** Европейский индекс качества воздуха → оценка и цвет. */
    fun airLabel(aqi: Int, lang: AppLanguage): Pair<String, Color> {
        fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
        return when {
            aqi <= 20 -> t("Отличный", "Відмінне", "Excellent", "Sehr gut", "とても良い", "ممتاز", "מצוין") to Color(0xFF16A34A)
            aqi <= 40 -> t("Хороший", "Добре", "Good", "Gut", "良い", "جيد", "טוב") to Color(0xFF65A30D)
            aqi <= 60 -> t("Умеренный", "Помірне", "Moderate", "Mäßig", "普通", "متوسط", "בינוני") to Color(0xFFCA8A04)
            aqi <= 80 -> t("Плохой", "Погане", "Poor", "Schlecht", "悪い", "سيئ", "גרוע") to Color(0xFFEA580C)
            aqi <= 100 -> t("Очень плохой", "Дуже погане", "Very poor", "Sehr schlecht", "とても悪い", "سيئ جدًا", "גרוע מאוד") to Color(0xFFDC2626)
            else -> t("Опасный", "Небезпечне", "Hazardous", "Gefährlich", "危険", "خطير", "מסוכן") to Color(0xFF9333EA)
        }
    }
}

private fun formatTemp(t: Double): String {
    val r = t.roundToInt()
    return when {
        r > 0 -> "+$r°"
        r < 0 -> "−${-r}°"
        else -> "0°"
    }
}

/**
 * «Полтава сейчас» на главной: четыре плитки — погода, воздух, тревога, транспорт.
 * Тревога ведёт на вкладку «Город», транспорт — сразу к выбору маршрута.
 */
@Composable
fun CityNowCard(
    weather: CityWeather?,
    alert: AlertState,
    gpsRepository: GpsRealtimeRepository,
    onOpenCity: () -> Unit,
    onOpenTransport: () -> Unit,
    order: List<String> = OrderArea.NOW.defaults
) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)

    // Сводка «на линии» — только пока главная открыта и приложение на экране.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(gpsRepository, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { gpsRepository.run() }
    }
    val gps by gpsRepository.state.collectAsState()
    val onLine = remember(gps.routes) { PoltavaRoutes.lines(gps.routes).sumOf { it.online } }

    // Aura: заголовок раздела с подписью, ниже — стеклянные плитки со значком в цветном квадрате.
    Column(Modifier.fillMaxWidth()) {
        AuraSectionTitle(
            t("Полтава сейчас", "Полтава зараз", "Poltava now", "Poltawa jetzt", "ポルタヴァの今", "بولتافا الآن", "פולטבה עכשיו"),
            lang.tr("Погода, воздух, тревога и транспорт", "Погода, повітря, тривога й транспорт")
        )
        Spacer(Modifier.height(10.dp))
        // Плитки — по две в ряд, в порядке из настроек («Порядок плиток»).
        val alertColor = when {
            !alert.configured -> null
            !alert.active -> c.ok
            alert.level == AlertLevel.YELLOW -> c.warning
            else -> c.danger
        }
        val air = weather?.aqi?.let { WeatherRepository.airLabel(it, lang) }
        val tile: @Composable (String, Modifier) -> Unit = { id, mod ->
            when (id) {
                // Пока данных нет совсем — скелет-заглушка, а не «—» и «нет данных», похожие на ошибку.
                "weather" -> NowTile(
                    title = t("Погода", "Погода", "Weather", "Wetter", "天気", "الطقس", "מזג אוויר"),
                    value = weather?.let { formatTemp(it.tempC) } ?: "",
                    detail = weather?.let { w ->
                        listOfNotNull(
                            WeatherRepository.describe(w.code, lang).takeIf { it.isNotEmpty() },
                            w.feelsC?.let { t("ощущ. ", "відч. ", "feels ", "gefühlt ", "体感 ", "الإحساس ", "מורגש ") + formatTemp(it) }
                        ).joinToString(" · ")
                    }.orEmpty(),
                    loading = weather == null,
                    tone = CardTone.BLUE, icon = RitmIcon.DROP,
                    modifier = mod
                )
                "air" -> NowTile(
                    title = t("Воздух", "Повітря", "Air", "Luft", "空気", "الهواء", "אוויר"),
                    value = air?.first ?: "—",
                    valueColor = air?.second,
                    detail = weather?.aqi?.let { t("индекс ", "індекс ", "index ", "Index ", "指数 ", "المؤشر ", "מדד ") + it } ?: t("датчики молчат", "датчики мовчать", "no sensor data", "keine Messdaten", "センサーデータなし", "لا بيانات من المستشعرات", "אין נתוני חיישנים"),
                    loading = weather == null,
                    tone = CardTone.LAVENDER, icon = RitmIcon.CHART,
                    modifier = mod
                )
                "alert" -> NowTile(
                    title = t("Тревога", "Тривога", "Alert", "Alarm", "警報", "الإنذار", "אזעקה"),
                    value = when {
                        !alert.configured -> "—"
                        alert.active -> t("Тревога!", "Тривога!", "Alert!", "Alarm!", "警報！", "إنذار!", "אזעקה!")
                        else -> t("Нет", "Немає", "None", "Keiner", "なし", "لا يوجد", "אין")
                    },
                    valueColor = alertColor,
                    detail = if (alert.active) {
                        AlertTexts.kind(alert.kindCode, lang) + (alert.since?.let { t(" · с ", " · з ", " · since ", " · seit ", " · 開始 ", " · منذ ", " · מאז ") + it } ?: "")
                    } else {
                        t("в Полтаве спокойно", "у Полтаві спокійно", "all quiet in Poltava", "ruhig in Poltawa", "ポルタヴァは平穏", "الهدوء يعمّ بولتافا", "שקט בפולטבה")
                    },
                    onClick = onOpenCity,
                    tone = if (alert.active) CardTone.SALMON else CardTone.LIME, icon = RitmIcon.WARNING,
                    modifier = mod
                )
                "transport" -> NowTile(
                    title = t("Транспорт", "Транспорт", "Transport", "Verkehr", "交通", "المواصلات", "תחבורה"),
                    value = "$onLine",
                    detail = t("на линии · карта", "на лінії · мапа", "in service · map", "in Betrieb · Karte", "運行中 · 地図", "في الخدمة · الخريطة", "בשירות · מפה"),
                    loading = gps.routes.isEmpty(),
                    onClick = onOpenTransport,
                    tone = CardTone.BLUE, icon = RitmIcon.BUS,
                    modifier = mod
                )
            }
        }
        order.chunked(2).forEachIndexed { row, pair ->
            if (row > 0) Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { id -> androidx.compose.runtime.key(id) { tile(id, Modifier.weight(1f)) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun NowTile(
    title: String,
    value: String,
    detail: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    loading: Boolean = false,
    tone: CardTone = CardTone.PLAIN,
    icon: RitmIcon = RitmIcon.STAR,
    onClick: (() -> Unit)? = null
) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val spoken = if (loading) "$title: ${lang.tr("загрузка", "завантаження", "loading", "lädt", "読み込み中", "جارٍ التحميل", "טוען")}" else "$title: $value. $detail"
    val shape = RoundedCornerShape(24.dp)
    // Aura: стеклянная плитка с тонкой кромкой, цвет — только у квадратика со значком.
    val glass = if (c.light) androidx.compose.ui.graphics.SolidColor(c.surface)
    else androidx.compose.ui.graphics.Brush.verticalGradient(listOf(c.surface.copy(alpha = 0.92f), c.surface.copy(alpha = 0.75f)))
    Column(
        modifier
            .fillMaxHeight()
            .heightIn(min = 120.dp)
            .then(if (onClick != null) Modifier.livePress(shape, onClick, rim = false) else Modifier.clip(shape))
            .background(glass)
            .border(1.dp, if (c.light) Color(0x1A5A5EE0) else Color.White.copy(alpha = 0.07f), shape)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(tone.brush),
                contentAlignment = Alignment.Center
            ) { RitmIconView(icon, Color.White, Modifier.size(18.dp)) }
            Spacer(Modifier.width(10.dp))
            Text(title, color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            if (onClick != null) {
                RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(14.dp).rotate(-90f))
            }
        }
        Spacer(Modifier.height(12.dp))
        if (loading) {
            // Скелет: мягко пульсирующие плашки на месте значения и подписи.
            val pulse = rememberInfiniteTransition(label = "tileSkeleton")
            val a by pulse.animateFloat(
                initialValue = 0.06f,
                targetValue = 0.14f,
                animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
                label = "tileSkeletonAlpha"
            )
            Spacer(Modifier.height(6.dp))
            Box(Modifier.width(56.dp).height(20.dp).clip(RoundedCornerShape(6.dp)).background(ritmTint(a)))
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(0.8f).height(12.dp).clip(RoundedCornerShape(4.dp)).background(ritmTint(a)))
        } else {
            Text(
                value,
                // На цветной плитке свой цвет значения не нужен — читается хуже, чем цвет текста.
                color = valueColor ?: c.textPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(detail, color = c.textSecondary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

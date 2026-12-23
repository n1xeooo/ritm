package com.nixeo.ritm

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Вкладки. Числа — прежние (их помнят ярлыки и состояние), порядок внизу экрана задаёт [order]. */
object Tabs {
    const val HOME = 0
    const val MORE = 1
    /** Настройки открываются из «Ще», своей кнопки внизу у них нет. */
    const val SETTINGS = 2
    const val NEWS = 3
    const val PRICES = 4
    const val LIGHT = 5
    val order = listOf(HOME, NEWS, PRICES, LIGHT, MORE)
    /** Место на экране слева направо: по нему выбирается сторона анимации. */
    fun place(tab: Int): Int = order.indexOf(tab).let { if (it < 0) order.size else it }

    fun title(tab: Int, lang: AppLanguage): String? = when (tab) {
        MORE -> lang.tr("Все разделы", "Усі розділи")
        SETTINGS -> lang.tr("Настройки", "Налаштування")
        NEWS -> lang.tr("Новости Полтавы", "Новини Полтави")
        PRICES -> lang.tr("Цены на продукты", "Ціни на продукти")
        LIGHT -> lang.tr("Свет", "Світло")
        else -> null
    }
}

/** Кнопка-«пилюля» в заголовке карточки: ведёт в раздел целиком. */
@Composable
fun MorePill(text: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Row(
        Modifier.livePress(CircleShape, onClick, glow = c.accent, glowAlpha = 0.2f, rim = false)
            .background(c.accent.copy(alpha = 0.12f)).border(1.dp, c.accent.copy(alpha = 0.45f), CircleShape)
            .padding(start = 13.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.width(3.dp))
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.accent, Modifier.size(14.dp).rotate(-90f))
    }
}

@Composable
fun CardHead(icon: RitmIcon, title: String, more: String, onMore: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { SectionHeader(icon, title) }
        MorePill(more, onMore)
    }
}

/** Погода и точка тревоги в шапке: видны на любой вкладке. */
@Composable
fun WeatherPill(weather: CityWeather?, alert: AlertState, onClick: () -> Unit) {
    if (weather == null) return
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val spoken = WeatherRepository.describe(weather.code, lang) + ", " + formatTemp(weather.tempC) + ". " +
        if (alert.active) lang.tr("Тревога", "Тривога") else lang.tr("Тревоги нет", "Тривоги немає")
    Row(
        Modifier.livePress(RoundedCornerShape(14.dp), onClick, rim = false).background(ritmTint(0.06f))
            .semantics(mergeDescendants = true) { contentDescription = spoken }.padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        WeatherGlyph(weather.code, isDaylight(), Modifier.size(20.dp))
        Text(formatTemp(weather.tempC), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        if (alert.configured) Box(Modifier.size(9.dp).clip(CircleShape).background(if (alert.active) c.danger else c.ok))
    }
}

private fun isDaylight(): Boolean = LocalTime.now(KYIV_ZONE).hour in 7..17

/** Фото города по временам года — с Викисклада; автора и лицензию нужно показывать рядом. */
private enum class Season(val photo: Int, val ru: String, val uk: String, val author: String, val license: String, val page: Int) {
    WINTER(R.drawable.city_winter, "Деревья в инее в центре Полтавы", "Дерева в інеї в центрі Полтави", "Alina Kvasha", "CC BY-SA 4.0", 92618134),
    SPRING(R.drawable.city_spring, "Фонтан в Петровском парке", "Фонтан у Петровському парку", "Batsv", "CC BY-SA 3.0", 25913701),
    SUMMER(R.drawable.city_summer, "Крестовоздвиженский монастырь", "Хрестовоздвиженський монастир", "Alexostrov", "CC BY-SA 3.0", 21355599),
    AUTUMN(R.drawable.city_autumn, "Осень в полтавском дендропарке", "Осінь у Полтавському дендропарку", "Lahgo", "CC BY-SA 4.0", 59454882)
}

internal fun seasonIndex(month: Int): Int = (month % 12) / 3

/** Верх главной: приветствие поверх фото Полтавы и погода. Нажатие на фото показывает следующее время года. */
@Composable
fun WelcomeCard(weather: CityWeather?, onOpenWeather: () -> Unit) {
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val c = LocalRitmColors.current
    var now by remember { mutableStateOf(LocalDateTime.now(KYIV_ZONE)) }
    TickWhileVisible(60_000L) { now = LocalDateTime.now(KYIV_ZONE) }
    var step by rememberSaveable { mutableStateOf(0) }
    val season = Season.entries[(seasonIndex(now.monthValue) + step) % 4]
    val hello = when (now.hour) {
        in 0..4 -> lang.tr("Доброй ночи,", "Доброї ночі,")
        in 5..10 -> lang.tr("Доброе утро,", "Доброго ранку,")
        in 11..17 -> lang.tr("Добрый день,", "Добрий день,")
        else -> lang.tr("Добрый вечер,", "Добрий вечір,")
    }
    val locale = Locale.forLanguageTag(if (lang == AppLanguage.RU) "ru" else "uk")
    val date = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale)).replaceFirstChar { it.titlecase(locale) }
    val shadow = TextStyle(fontFamily = FixelFamily, shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), 10f))
    Box(
        Modifier.fillMaxWidth().height(204.dp)
            .livePress(RoundedCornerShape(28.dp), { step++ }, rim = false, growDp = 2f)
    ) {
        Image(painterResource(season.photo), lang.tr(season.ru, season.uk), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        // Затемнение сверху и снизу, чтобы текст читался на любом снимке.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xB3071422), 0.55f to Color(0x33071422), 1f to Color(0x99071422))))
        Column(Modifier.align(Alignment.TopStart).padding(18.dp)) {
            Text(date, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, style = shadow)
            Spacer(Modifier.height(2.dp))
            Text(buildAnnotatedString {
                append(hello + "\n")
                withStyle(SpanStyle(color = Color(0xFF7DD3FC))) { append(lang.tr("Полтава", "Полтаво")) }
            }, color = Color.White, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, style = shadow)
        }
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 12.dp, end = 14.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (weather != null) Row(
                Modifier.livePress(RoundedCornerShape(18.dp), onOpenWeather, rim = false)
                    .background(if (c.light) Color(0xF2FFFFFF) else Color(0xE60B1018)).padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WeatherGlyph(weather.code, isDaylight(), Modifier.size(28.dp))
                Spacer(Modifier.width(9.dp))
                Text(formatTemp(weather.tempC), color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(9.dp))
                Column(Modifier.widthIn(max = 130.dp)) {
                    Text(WeatherRepository.describe(weather.code, lang), color = c.textPrimary, fontSize = 13.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    weather.aqi?.let { Text(lang.tr("воздух: ", "повітря: ") + WeatherRepository.airLabel(it, lang).first.lowercase(), color = c.textSecondary, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1) }
                }
                Spacer(Modifier.width(4.dp))
                RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(14.dp).rotate(-90f))
            } else Spacer(Modifier.width(1.dp))
            Text(
                "Фото: ${season.author}\n${season.license}", color = Color.White.copy(alpha = 0.85f), fontSize = 9.sp, lineHeight = 11.sp, style = shadow,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.livePress(RoundedCornerShape(8.dp), { openLink(context, "https://commons.wikimedia.org/?curid=${season.page}") }, rim = false).padding(4.dp)
            )
        }
    }
}

/** Циферблат на 24 часа: полночь вверху, отрезки со светом и без, точка — «сейчас». */
@Composable
fun LightDial(slots: List<SlotState>, tomorrow: List<SlotState>?, updated: String) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    var now by remember { mutableStateOf(nowKyiv()) }
    TickWhileVisible(1_000L) { now = nowKyiv() }
    val a = analyzeContinuity(slots, tomorrow, now)
    val runs = remember(slots) { runsOf(slots) }
    fun color(s: SlotState) = when (s) { SlotState.ON -> c.ok; SlotState.OUT -> c.danger; SlotState.MAYBE -> c.warning }
    val until = when (a.nextState) {
        SlotState.OUT -> strings.untilOutAt(a.nextChangeTime)
        SlotState.ON -> strings.untilOnAt(a.nextChangeTime)
        else -> strings.untilChangeAt(a.nextChangeTime)
    }.replaceFirstChar { it.uppercase() } + if (a.crossesMidnight && a.nextState != null) " (${strings.tomorrowSuffix})" else ""
    val track = ritmTint(0.08f)
    val tick = c.textSecondary
    GlassCard(Modifier.fillMaxWidth(), raised = true) {
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.widthIn(max = 290.dp).fillMaxWidth(0.86f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                // Шкала времени идёт по часовой стрелке в любом языке.
                Canvas(Modifier.fillMaxSize().padding(20.dp)) {
                    val w = 20.dp.toPx()
                    val r = (size.minDimension - w) / 2
                    val box = Offset(center.x - r, center.y - r)
                    val arc = Size(r * 2, r * 2)
                    val at = now.toSecondOfDay() / 86_400f * 360f
                    drawCircle(track, r, style = Stroke(w))
                    runs.forEach { run ->
                        val from = run.startSlot * 360f / SLOTS_PER_DAY + 0.8f
                        val to = run.endSlot * 360f / SLOTS_PER_DAY - 0.8f
                        val cut = at.coerceIn(from, to)
                        if (cut > from) drawArc(c.muted(color(run.state)), from - 90f, cut - from, false, box, arc, style = Stroke(w))
                        if (to > cut) drawArc(color(run.state), cut - 90f, to - cut, false, box, arc, style = Stroke(w))
                    }
                    for (h in 0..23) {
                        val big = h % 6 == 0
                        val angle = Math.toRadians(h * 15.0 - 90)
                        val d = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                        val outer = r - w / 2 - 6.dp.toPx()
                        drawLine(tick.copy(alpha = if (big) 0.9f else 0.35f), center + d * outer, center + d * (outer - (if (big) 8 else 5).dp.toPx()), 1.8.dp.toPx(), StrokeCap.Round)
                    }
                    val dot = Math.toRadians(at - 90.0)
                    val p = center + Offset(cos(dot).toFloat(), sin(dot).toFloat()) * r
                    drawCircle(if (c.light) Color.White else Color(0xFF0B1018), 14.dp.toPx(), p)
                    drawCircle(Color(0xFFFBBF24), 10.dp.toPx(), p)
                }
                listOf("0" to Alignment.TopCenter, "6" to Alignment.CenterEnd, "12" to Alignment.BottomCenter, "18" to Alignment.CenterStart).forEach { (t, where) ->
                    Text(t, color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.align(where))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val left = heroCountdown(a.secondsToNextChange)
                    // «10:17:50» длиннее «2:17:50» — мельче, чтобы не задеть деления.
                    SteadyDigits(left, c.textPrimary, TextStyle(fontFamily = FixelFamily, fontSize = (if (left.length > 7) 27 else 31).sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold))
                    Text(
                        when (a.nextState) {
                            SlotState.OUT -> lang.tr("до отключения", "до вимкнення")
                            SlotState.ON -> lang.tr("до включения", "до увімкнення")
                            else -> lang.tr("до изменения", "до зміни")
                        }, color = c.textSecondary, fontSize = 13.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(strings.stateLabel(a.currentState), color = color(a.currentState), fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold)
        Text(until, color = c.textPrimary, fontSize = 16.sp)
        Outs(lang.tr("Сегодня", "Сьогодні"), runs, a.hoursOut, currentSlotIndex(now))
        if (tomorrow != null) {
            val next = remember(tomorrow) { runsOf(tomorrow) }
            Outs(lang.tr("Завтра", "Завтра"), next, tomorrow.count { it == SlotState.OUT } * 0.5f, -1)
        }
        if (updated.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(updated, color = c.textSecondary, fontSize = 12.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Outs(day: String, runs: List<OutageInterval>, hours: Float, nowSlot: Int) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val outs = runs.filter { it.state == SlotState.OUT }
    Spacer(Modifier.height(12.dp))
    Text(
        if (outs.isEmpty()) "$day — " + lang.tr("свет весь день", "світло весь день") else "$day " + lang.tr("без света ", "без світла ") + compactHours(hours, lang),
        color = c.textSecondary, fontSize = 13.sp
    )
    if (outs.isEmpty()) return
    Spacer(Modifier.height(6.dp))
    fun time(slot: Int) = "%02d:%02d".format(slot * 24 / SLOTS_PER_DAY, slot * 1440 / SLOTS_PER_DAY % 60)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        outs.forEach { o ->
            val past = o.endSlot <= nowSlot
            Text(
                "${time(o.startSlot)}–${time(o.endSlot)}", color = c.danger.copy(alpha = if (past) 0.45f else 1f), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(c.danger.copy(alpha = if (past) 0.06f else 0.15f)).padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }
}

/** «Де дешевше» на главной: пять товаров, самая низкая цена в каждом магазине. */
@Composable
fun HomePricesCard(onOpen: () -> Unit) {
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val c = LocalRitmColors.current
    val rows = remember { listOf("moloko", "yaitsia", "khlib", "oliia", "tsukor").map { id -> Prices.basket.first { it.category == id } } }
    var saved by remember { mutableStateOf(HomePrices.load(context)) }
    var live by remember { mutableStateOf(false) }
    // Каталоги тянем не чаще двух раз в сутки: ради пяти строк на главной незачем тратить трафик каждый запуск.
    var groups by remember { mutableStateOf<List<PriceGroup>?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        live = !saved.fresh()
        if (live) groups = rows.map { Prices.category(it.category) }
    }
    val got = groups
    if (live && got != null && got.all { !it.busy && it.shops.size == Shop.entries.size }) {
        val now = HomePrices(rows.mapIndexed { i, row -> Shop.entries.map { s -> Prices.best(got[i], s, row)?.per?.times(row.count) } }, System.currentTimeMillis())
        androidx.compose.runtime.LaunchedEffect(Unit) {
            // Магазин не ответил — не портим сохранённую таблицу пустотой.
            if (now.cells.flatten().count { it != null } >= saved.cells.flatten().count { it != null }) { now.save(context); saved = now }
            live = false
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        CardHead(RitmIcon.CART, lang.tr("Где дешевле", "Де дешевше"), lang.tr("Все цены", "Усі ціни"), onOpen)
        Spacer(Modifier.height(8.dp))
        PriceCells(rows, saved.cells, waiting = live)
        Spacer(Modifier.height(4.dp))
        Text(lang.tr("Самая низкая цена в гривнах за указанное количество.", "Найнижча ціна в гривнях за вказану кількість."), color = c.textSecondary, fontSize = 11.sp)
    }
}

/** Последние цены для главной: строки × магазины. */
class HomePrices(val cells: List<List<Double?>>, private val at: Long) {
    fun fresh(now: Long = System.currentTimeMillis()): Boolean = cells.isNotEmpty() && now - at in 0 until 12 * 3_600_000L

    fun encode(): String = "$at|" + cells.joinToString(";") { r -> r.joinToString(",") { it?.toString() ?: "-" } }
    fun save(context: android.content.Context) = RitmStorage(context).prefs.edit().putString(KEY, encode()).apply()

    companion object {
        private const val KEY = "home_prices"
        fun decode(text: String?): HomePrices = runCatching {
            val (at, body) = text!!.split('|')
            val rows = body.split(';').map { r -> r.split(',').map { it.toDoubleOrNull() } }
            require(rows.all { it.size == Shop.entries.size })
            HomePrices(rows, at.toLong())
        }.getOrElse { HomePrices(emptyList(), 0L) }

        fun load(context: android.content.Context): HomePrices = decode(RitmStorage(context).prefs.getString(KEY, null))
    }
}

private class Question(val ru: String, val uk: String, val answerRu: String, val answerUk: String)

private val questions = listOf(
    Question("Какая у меня очередь?", "Яка в мене черга?",
        "Нажмите на очередь вверху экрана → «Другая очередь…» → поиск по адресу. Если в доме несколько подключений, точную очередь подскажет поиск по лицевому счёту на сайте Полтаваоблэнерго.",
        "Натисніть на чергу вгорі екрана → «Інша черга…» → пошук за адресою. Якщо в будинку кілька підключень, точну чергу підкаже пошук за особовим рахунком на сайті Полтаваобленерго."),
    Question("Почему света нет, хотя по графику он есть?", "Чому світла немає, хоча за графіком воно є?",
        "Возможна авария или аварийные отключения — тогда графики не действуют. Посмотрите карточку «Укрэнерго» на вкладке «Свет» и позвоните в Полтаваоблэнерго: 0 800 205 035.",
        "Можлива аварія або аварійні відключення — тоді графіки не діють. Перегляньте картку «Укренерго» на вкладці «Світло» й зателефонуйте до Полтаваобленерго: 0 800 205 035."),
    Question("Когда появляется график на завтра?", "Коли з'являється графік на завтра?",
        "Облэнерго обычно публикует его вечером. «Ритм» проверяет сам и может прислать сводку: «Настройки → Уведомления».",
        "Обленерго зазвичай публікує його ввечері. «Ритм» перевіряє сам і може надіслати зведення: «Налаштування → Сповіщення»."),
    Question("Почему уведомления опаздывают или не приходят?", "Чому сповіщення запізнюються або не надходять?",
        "Чаще всего Android ограничивает приложение в фоне. Разрешите «Ритму» работать без ограничений батареи и не закрывайте уведомление «Ритм на связи».",
        "Найчастіше Android обмежує застосунок у фоні. Дозвольте «Ритму» працювати без обмежень батареї й не вимикайте сповіщення «Ритм на зв'язку»."),
    Question("Что такое датчик света?", "Що таке датчик світла?",
        "Старый телефон лежит дома на зарядке и сообщает, есть ли свет на самом деле. Подключается в «Настройки → Уведомления».",
        "Старий телефон лежить удома на зарядці й повідомляє, чи є світло насправді. Підключається в «Налаштування → Сповіщення»."),
    Question("Как спрятать лишние плитки?", "Як сховати зайві плитки?",
        "Нажмите карандаш вверху: крестик прячет плитку, синяя кнопка перетаскивает её. «Сбросить» возвращает всё как было.",
        "Натисніть олівець угорі: хрестик ховає плитку, синя кнопка перетягує її. «Скинути» повертає все як було."),
    Question("Есть ли версия для iPhone?", "Чи є версія для iPhone?",
        "Нет, приложение только для Android 9 и новее.", "Ні, застосунок лише для Android 9 і новіших."),
    Question("Что «Ритм» знает обо мне?", "Що «Ритм» знає про мене?",
        "Учётных записей и аналитики нет. Очередь, места и настройки хранятся только в телефоне. Адрес для поиска очереди отправляется облэнерго, слова поиска товаров — магазинам.",
        "Облікових записів і аналітики немає. Черга, місця й налаштування зберігаються лише в телефоні. Адреса для пошуку черги надсилається обленерго, слова пошуку товарів — магазинам.")
)

/** «Допомога»: частые вопросы, ответ раскрывается по нажатию. */
@Composable
fun HelpScreen() {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    var open by rememberSaveable { mutableStateOf(0) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(questions.indices.toList()) { i ->
            val q = questions[i]
            GlassCard(Modifier.fillMaxWidth().livePress(RoundedCornerShape(24.dp), { open = if (open == i) -1 else i }, rim = false, growDp = 2f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(lang.tr(q.ru, q.uk), color = c.textPrimary, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(18.dp).rotate(if (open == i) 180f else 0f))
                }
                if (open == i) {
                    Spacer(Modifier.height(8.dp))
                    Text(lang.tr(q.answerRu, q.answerUk), color = c.textSecondary, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}

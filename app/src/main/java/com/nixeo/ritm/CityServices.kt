package com.nixeo.ritm

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
private fun rowFill(): Color = if (LocalRitmColors.current.light) Color.White.copy(alpha = 0.7f) else ritmTint(0.06f)

// ---------- Афиша ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(cinema: @Composable () -> Unit) {
    val lang = LocalRitmStrings.current.lang
    var events by remember { mutableStateOf<List<CityEvent>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }
    var kind by rememberSaveable { mutableStateOf<EventKind?>(null) }
    LaunchedEffect(attempt) {
        loading = true
        events = EventsRepository.load(force = attempt > 0)
        loading = false
    }
    val upcoming = events.orEmpty().filter { it.atMs > System.currentTimeMillis() - 3_600_000L }
    val list = upcoming.filter { kind == null || it.kind == kind }
    PullToRefreshBox(isRefreshing = loading && attempt > 0, onRefresh = { attempt++ }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            item(key = "cinema") { cinema() }
            item(key = "kinds") {
                Text(
                    lang.tr("Концерты, театр, события", "Концерти, театр, події", "Concerts, theatre, events"), color = LocalRitmColors.current.textPrimary, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
                ChipScroll {
                    Chip(lang.tr("Всё", "Усе", "All"), kind == null, { kind = null })
                    EventKind.entries.filter { k -> upcoming.any { it.kind == k } }.forEach { k -> Chip(lang.tr(k.ru, k.uk), kind == k, { kind = k }) }
                }
            }
            when {
                list.isNotEmpty() -> items(list, key = { it.links[0].second + it.atMs }) { EventCard(it, lang) }
                loading -> item(key = "state") { ServiceState(lang.tr("Загружаю афишу…", "Завантажую афішу…", "Loading events…")) }
                events == null -> item(key = "state") { ServiceState(lang.tr("Афиша не загрузилась.", "Афіша не завантажилася.", "Couldn't load events."), onRetry = { attempt++ }) }
                else -> item(key = "state") { ServiceState(lang.tr("Событий пока нет.", "Подій поки немає.", "No events yet.")) }
            }
            item(key = "note") {
                ServiceNote(lang.tr("Данные Concert.ua, Karabas и Internet-bilet. Время и цену проверяйте на сайте продавца.", "Дані Concert.ua, Karabas та Internet-bilet. Час і ціну перевіряйте на сайті продавця.", "Data from Concert.ua, Karabas and Internet-bilet. Check the time and price on the seller's site."))
            }
        }
    }
}

@Composable
private fun EventCard(e: CityEvent, lang: AppLanguage) {
    val c = LocalRitmColors.current
    val context = LocalContext.current
    val locale = lang.locale
    val at = Instant.ofEpochMilli(e.atMs).atZone(KYIV_ZONE)
    val time = at.format(DateTimeFormatter.ofPattern(if (at.year == LocalDate.now(KYIV_ZONE).year) "EE, d MMMM, HH:mm" else "EE, d MMMM yyyy, HH:mm", locale))
    Row(
        Modifier.fillMaxWidth().livePress(RoundedCornerShape(18.dp), { openLink(context, e.links[0].second) }, rim = false).background(rowFill()).padding(10.dp)
    ) {
        NetImage(e.image, Modifier.size(width = 92.dp, height = 104.dp), RitmIcon.TICKET, 104.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(time.replaceFirstChar { it.uppercase() }, color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(e.title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (e.venue.isNotEmpty()) Text(e.venue, color = c.textSecondary, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (e.price > 0) Text(lang.tr("от ${e.price} грн", "від ${e.price} грн", "from ${e.price} UAH"), color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (e.links.size > 1) {
                Spacer(Modifier.height(6.dp))
                ChipScroll { e.links.forEach { (name, url) -> Chip(name, false, { openLink(context, url) }) } }
            } else Text(e.links[0].first, color = c.textSecondary, fontSize = 12.sp)
        }
    }
}

// ---------- Новости ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsFeedScreen(onOpen: (NewsItem) -> Unit) {
    val lang = LocalRitmStrings.current.lang
    var feed by remember { mutableStateOf<List<FeedItem>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }
    var topic by rememberSaveable { mutableStateOf<NewsTopic?>(null) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(attempt) {
        loading = true
        feed = NewsFeed.load(force = attempt > 0)
        loading = false
    }
    val all = feed.orEmpty()
    val need = PoeAddressRepository.normalize(query)
    val list = remember(feed, topic, source, need) {
        all.filter { (topic == null || it.topic == topic) && (source == null || it.item.source == source) && (need.isEmpty() || need in PoeAddressRepository.normalize(it.item.title)) }
    }
    val now = System.currentTimeMillis()
    PullToRefreshBox(isRefreshing = loading && attempt > 0, onRefresh = { attempt++ }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            item(key = "search") { ServiceSearch(query, { query = it }, lang.tr("Поиск в новостях", "Пошук у новинах", "Search news"), lang.tr("Например, вода", "Наприклад, вода", "E.g. вода")) }
            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipScroll {
                        Chip(lang.tr("Все", "Усі", "All"), topic == null, { topic = null })
                        NewsTopic.entries.filter { t -> all.any { it.topic == t } }.forEach { t -> Chip(lang.tr(t.ru, t.uk), topic == t, { topic = t }) }
                    }
                    val sources = all.map { it.item.source }.distinct().sorted()
                    if (sources.size > 1) ChipScroll {
                        Chip(lang.tr("Все издания", "Усі видання", "All outlets"), source == null, { source = null })
                        sources.forEach { s -> Chip(s, source == s, { source = s }) }
                    }
                }
            }
            when {
                list.isNotEmpty() -> items(list, key = { it.item.url }) { FeedRow(it.item, now, lang, onOpen) }
                loading -> item(key = "state") { ServiceState(lang.tr("Загружаю новости…", "Завантажую новини…", "Loading news…")) }
                feed == null -> item(key = "state") { ServiceState(lang.tr("Новости не загрузились.", "Новини не завантажилися.", "Couldn't load the news."), onRetry = { attempt++ }) }
                else -> item(key = "state") { ServiceState(lang.tr("По этим условиям новостей нет. Смените рубрику или запрос.", "За цими умовами новин немає. Змініть рубрику або запит.", "No news matches. Change the topic or the search.")) }
            }
        }
    }
}

@Composable
private fun FeedRow(n: NewsItem, now: Long, lang: AppLanguage, onOpen: (NewsItem) -> Unit) {
    val c = LocalRitmColors.current
    Row(
        Modifier.fillMaxWidth().livePress(RoundedCornerShape(16.dp), { onOpen(n) }, rim = false).background(rowFill()).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(n.title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text("${n.source} · ${newsTimeLabel(n.publishedAtMs, now, lang)}", color = c.textSecondary, fontSize = 12.sp)
        }
        if (n.imageUrl != null) {
            Spacer(Modifier.width(10.dp))
            NetImage(n.imageUrl, Modifier.size(84.dp), RitmIcon.NEWS, 84.dp)
        }
    }
}

// ---------- Справочник ----------

private class Phone(val ru: String, val uk: String, val number: String, val noteRu: String = "", val noteUk: String = "")

/** Телефоны проверены 23.12.2026 на сайтах служб и в справочнике «Полтави Цифрової» (как на портале). */
private val emergencyPhones = listOf(
    Phone("Единый номер помощи", "Єдиний номер допомоги", "112", "круглосуточно", "цілодобово"),
    Phone("Спасатели", "Рятувальники", "101", "пожар, чрезвычайная ситуация", "пожежа, надзвичайна ситуація"),
    Phone("Полиция", "Поліція", "102"), Phone("Скорая помощь", "Швидка допомога", "103"),
    Phone("Аварийная газовая служба", "Аварійна газова служба", "104", "запах газа, утечка", "запах газу, витік")
)
private val utilityPhones = listOf(
    Phone("Полтаваоблэнерго", "Полтаваобленерго", "0800205035", "колл-центр, бесплатно, круглосуточно", "кол-центр, безкоштовно, цілодобово"),
    Phone("Полтаваоблэнерго", "Полтаваобленерго", "0972020207", "колл-центр", "кол-центр"),
    Phone("Полтаваоблэнерго", "Полтаваобленерго", "0503059910", "колл-центр", "кол-центр"),
    Phone("Полтававодоканал", "Полтававодоканал", "0504955700", "сообщить об аварии", "повідомити про аварію"),
    Phone("Полтаватеплоэнерго", "Полтаватеплоенерго", "0501091450", "аварийно-диспетчерская", "аварійно-диспетчерська"),
    Phone("Полтавагаз", "Полтавагаз", "0800204104", "консультации, бесплатно", "консультації, безкоштовно")
)
private val cityPhones = listOf(
    Phone("Городская горячая линия", "Міська гаряча лінія", "1580", "обращения и справка", "звернення й довідка"),
    Phone("Справка городского совета", "Довідка міської ради", "0532522526"),
    Phone("ЦНАП", "ЦНАП", "0532641500", "ул. Соборности, 45А", "вул. Соборності, 45А"),
    Phone("Правительственная горячая линия", "Урядова гаряча лінія", "1545"),
    Phone("Lifeline Ukraine", "Lifeline Ukraine", "7333", "психологическая поддержка, круглосуточно", "психологічна підтримка, цілодобово")
)

internal fun formatPhone(n: String): String = when {
    n.length < 6 -> n
    n.startsWith("0532") -> "(0532) ${n.substring(4, 6)}-${n.substring(6, 8)}-${n.substring(8)}"
    n.startsWith("0800") -> "0 800 ${n.substring(4, 7)} ${n.substring(7)}"
    else -> "${n.substring(0, 3)} ${n.substring(3, 6)} ${n.substring(6, 8)} ${n.substring(8)}"
}

/** Набор номера: только открывает «Телефон», звонит человек сам. */
internal fun dial(context: Context, number: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number.filter { it.isDigit() || it == '+' }))) }
}

private enum class PlaceKind(val key: String, val ru: String, val uk: String) {
    HOSPITAL("hospital", "Больницы", "Лікарні"), CLINIC("clinic", "Поликлиники и клиники", "Поліклініки й клініки"),
    PHARMACY("pharmacy", "Аптеки", "Аптеки"), POST("post_office", "Почта", "Пошта"), LIBRARY("library", "Библиотеки", "Бібліотеки"),
    POLICE("police", "Полиция", "Поліція"), THEATRE("theatre", "Театры", "Театри"), TOWNHALL("townhall", "Органы власти", "Органи влади")
}
private class Place(val kind: PlaceKind, val name: String, val address: String, val hours: String, val phone: String, val lat: Double, val lon: Double) {
    val searchable = PoeAddressRepository.normalize("$name $address")
}

private fun loadPlaces(context: Context): List<Place> = runCatching {
    val kinds = PlaceKind.entries.associateBy { it.key }
    JSONObject(context.assets.open("places.json").bufferedReader().use { it.readText() }).getJSONArray("list").objects().mapNotNull { p ->
        Place(kinds[p.optString("k")] ?: return@mapNotNull null, p.optString("n"), p.optString("a"), p.optString("h"), p.optString("p"), p.getDouble("la"), p.getDouble("lo"))
    }
}.getOrDefault(emptyList())

private val osmDays = mapOf(
    "Mo" to ("Пн" to "Пн"), "Tu" to ("Вт" to "Вт"), "We" to ("Ср" to "Ср"), "Th" to ("Чт" to "Чт"), "Fr" to ("Пт" to "Пт"),
    "Sa" to ("Сб" to "Сб"), "Su" to ("Вс" to "Нд"), "PH" to ("праздники" to "свята"), "off" to ("закрыто" to "зачинено")
)
internal fun openingHours(h: String, lang: AppLanguage): String =
    if (h == "24/7") lang.tr("Круглосуточно", "Цілодобово", "Open 24 hours")
    else Regex("""\b(Mo|Tu|We|Th|Fr|Sa|Su|PH|off)\b""").replace(h) { m -> osmDays.getValue(m.value).let { lang.tr(it.first, it.second) } }

@Composable
fun DirectoryScreen() {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val places by produceState<List<Place>?>(null) { value = withContext(Dispatchers.IO) { loadPlaces(context) } }
    var kind by rememberSaveable { mutableStateOf(PlaceKind.HOSPITAL) }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by remember(kind, query) { mutableIntStateOf(40) }
    val need = PoeAddressRepository.normalize(query)
    val list = remember(places, kind, need) { places.orEmpty().filter { if (need.isEmpty()) it.kind == kind else need in it.searchable } }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "sos") { PhoneCard(lang.tr("Экстренные", "Екстрені", "Emergency"), emergencyPhones, c.danger) }
        item(key = "utility") { PhoneCard(lang.tr("Свет, вода, тепло, газ", "Світло, вода, тепло, газ", "Power, water, heating, gas"), utilityPhones, c.accent) }
        item(key = "city") { PhoneCard(lang.tr("Город", "Місто", "City"), cityPhones, c.accent) }
        item(key = "search") {
            Text(lang.tr("Заведения города", "Заклади міста", "City places"), color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
            ServiceSearch(query, { query = it }, lang.tr("Название или улица", "Назва або вулиця", "Name or street"), lang.tr("Соборности", "Соборності", "Соборності"))
        }
        item(key = "kinds") { ChipScroll { PlaceKind.entries.forEach { k -> Chip(lang.tr(k.ru, k.uk), need.isEmpty() && k == kind, { kind = k; query = "" }) } } }
        if (places != null && list.isEmpty()) item(key = "none") { ServiceState(lang.tr("Ничего не нашлось. Попробуйте другое название или улицу.", "Нічого не знайдено. Спробуйте іншу назву чи вулицю.", "Nothing found. Try another name or street.")) }
        items(list.take(shown)) { p ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(rowFill()).padding(12.dp)) {
                Text(p.name, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
                val about = listOfNotNull(
                    lang.tr(p.kind.ru, p.kind.uk).takeIf { need.isNotEmpty() }, p.address.ifEmpty { null }, p.hours.ifEmpty { null }?.let { openingHours(it, lang) }
                ).joinToString(" · ")
                if (about.isNotEmpty()) Text(about, color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(lang.tr("На карте", "На мапі", "On the map"), true, {
                        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(p.name)})"))
                        // Нет приложения карт — откроем OpenStreetMap в браузере.
                        runCatching { context.startActivity(geo) }.onFailure { openLink(context, "https://www.openstreetmap.org/?mlat=${p.lat}&mlon=${p.lon}#map=18/${p.lat}/${p.lon}") }
                    })
                    val phone = p.phone.split(';', ',').first().trim()
                    if (phone.isNotEmpty()) Chip(phone, false, { dial(context, phone) })
                }
            }
        }
        if (list.size > shown) item(key = "more") {
            Chip(lang.tr("Показать ещё (${list.size - shown})", "Показати ще (${list.size - shown})", "Show more (${list.size - shown})"), true, { shown += 40 }, Modifier.fillMaxWidth())
        }
        item(key = "note") {
            ServiceNote(lang.tr(
                "Телефоны проверены 23.12.2026. Заведения: © участники OpenStreetMap (ODbL), часы работы могут быть неактуальны.",
                "Телефони перевірено 23.12.2026. Заклади: © учасники OpenStreetMap (ODbL), години роботи можуть бути неактуальні.", "Phone numbers checked on 23.12.2026. Places: © OpenStreetMap contributors (ODbL), opening hours may be out of date."
            ))
        }
    }
}

/** «Важливі телефони» на главной. */
@Composable
fun HomePhonesCard(onOpen: () -> Unit) {
    val lang = LocalRitmStrings.current.lang
    val c = LocalRitmColors.current
    PhoneCard(
        lang.tr("Важные телефоны", "Важливі телефони", "Important phone numbers"), listOf(emergencyPhones[0], utilityPhones[0], utilityPhones[3], cityPhones[0]), c.accent,
        head = { CardHead(RitmIcon.PHONE, lang.tr("Важные телефоны", "Важливі телефони", "Important phone numbers"), lang.tr("Справочник", "Довідник", "Directory"), onOpen) }
    )
}

@Composable
private fun PhoneCard(title: String, phones: List<Phone>, color: Color, head: (@Composable () -> Unit)? = null) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    GlassCard(Modifier.fillMaxWidth()) {
        if (head != null) head() else SectionHeader(RitmIcon.PHONE, title)
        Spacer(Modifier.height(4.dp))
        phones.forEach { p ->
            Row(
                Modifier.fillMaxWidth().livePress(RoundedCornerShape(12.dp), { dial(context, p.number) }, rim = false).padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(lang.tr(p.ru, p.uk), color = c.textPrimary, fontSize = 15.sp)
                    val note = lang.tr(p.noteRu, p.noteUk)
                    if (note.isNotEmpty()) Text(note, color = c.textSecondary, fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                Text(formatPhone(p.number), color = color, fontSize = if (p.number.length < 6) 18.sp else 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ---------- Статистика света ----------

private fun hoursText(v: Float): String = "%.1f".format(Locale.US, v).removeSuffix(".0").replace('.', ',')

@Composable
fun LightStatsScreen(queue: String, placeLabel: String?) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val history = remember { LightHistory(context) }
    val days = remember { mutableStateMapOf<LocalDate, Map<String, List<Boolean>>?>() }
    var period by rememberSaveable { mutableIntStateOf(14) }
    var attempt by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    val today = LocalDate.now(KYIV_ZONE)
    val dates = remember(period, today) { (period downTo 1).map { today.minusDays(it.toLong()) } }
    LaunchedEffect(period, attempt) {
        loading = true
        if (days.isEmpty()) days.putAll(withContext(Dispatchers.IO) { history.saved() })
        failed = !history.load(dates.filter { it !in days }) { d, q -> days[d] = q }
        loading = false
    }
    val known = days.mapNotNull { (d, q) -> q?.let { d to it } }.toMap()
    val stats = lightStats(known, dates, queue)
    val h = lang.tr("ч", "год", "h")
    val short = DateTimeFormatter.ofPattern("dd.MM")

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "period") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7, 14, 30).forEach { n -> Chip(lang.tr("$n дней", "$n днів", "$n days"), period == n, { period = n }, Modifier.weight(1f)) }
            }
        }
        if (loading) item(key = "loading") { ServiceNote(lang.tr("Загружаю архив: ${dates.count { it in days }} из $period", "Завантажую архів: ${dates.count { it in days }} із $period", "Loading the archive: ${dates.count { it in days }} of $period")) }
        else if (failed) item(key = "failed") { ServiceState(lang.tr("Часть дней не загрузилась.", "Частина днів не завантажилася.", "Some days didn't load."), onRetry = { attempt++ }) }
        if (stats == null) {
            if (!loading && !failed) item(key = "empty") { ServiceState(lang.tr("За этот период графиков нет.", "За цей період графіків немає.", "No schedules for this period.")) }
            return@LazyColumn
        }
        item(key = "summary") {
            GlassCard(Modifier.fillMaxWidth(), raised = true) {
                Text((placeLabel?.takeIf { it.isNotBlank() }?.let { "$it · " } ?: "") + lang.tr("очередь $queue", "черга $queue", "group $queue"), color = c.textSecondary, fontSize = 13.sp)
                Text("${lang.units(hoursText(stats.average))} $h", color = c.textPrimary, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text(lang.tr("без света в среднем за день", "без світла в середньому за день", "without power per day on average"), color = c.textSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text(lang.tr("Самый тяжёлый день: ", "Найважчий день: ", "Worst day: ") + "${stats.worst.first.format(short)} — ${lang.units(hoursText(stats.worst.second))} $h", color = c.textPrimary, fontSize = 14.sp)
                Text(lang.tr("Всего без света: ", "Усього без світла: ", "Total without power: ") + "${lang.units(hoursText(stats.total))} $h · " + lang.tr("дней с данными: ${stats.known}", "днів із даними: ${stats.known}", "days with data: ${stats.known}"), color = c.textPrimary, fontSize = 14.sp)
            }
        }
        item(key = "days") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.CHART, lang.tr("Часов без света по дням", "Годин без світла за днями", "Hours without power by day"))
                Spacer(Modifier.height(12.dp))
                val top = maxOf(4f, stats.worst.second)
                Bars(stats.days.map { (d, v) -> Bar(v?.div(top), v?.takeIf { period <= 14 }?.let { lang.units(hoursText(it)) }.orEmpty(), "${d.format(short)}: " + (v?.let { "${lang.units(hoursText(it))} $h" } ?: lang.tr("нет данных", "немає даних", "no data"))) }, c.danger)
                BarAxis(if (period == 7) stats.days.map { it.first.format(short) } else listOf(dates.first().format(short), dates[dates.size / 2].format(short), dates.last().format(short)))
            }
        }
        item(key = "hours") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.CLOCK, lang.tr("Когда отключают чаще всего", "Коли вимикають найчастіше", "When power is cut most often"))
                Spacer(Modifier.height(12.dp))
                Bars(stats.byHour.mapIndexed { i, v -> Bar(v, "", "%02d:00–%02d:00: %d%%".format(i, i + 1, (v * 100).toInt())) }, c.warning)
                BarAxis(listOf("00", "06", "12", "18", "24"))
                Spacer(Modifier.height(6.dp))
                val peak = stats.byHour.indices.maxBy { stats.byHour[it] }
                val share = (stats.byHour[peak] * 100).toInt()
                ServiceNote(if (share == 0) lang.tr("За этот период отключений не было.", "За цей період вимкнень не було.", "No outages in this period.") else lang.tr("Чаще всего — ", "Найчастіше — ", "Most often: ") + "%02d:00–%02d:00".format(peak, peak + 1) + lang.tr(": $share% дней.", ": $share% днів.", " ($share% of days)."))
            }
        }
        if (stats.ranking.isNotEmpty()) item(key = "ranking") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.BULB, lang.tr("Сравнение очередей", "Порівняння черг", "Compare groups"))
                Spacer(Modifier.height(8.dp))
                val most = stats.ranking.maxOf { it.second }.coerceAtLeast(0.5f)
                stats.ranking.forEach { (q, v) ->
                    val mine = q == queue
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(q, color = if (mine) c.accent else c.textPrimary, fontSize = 14.sp, fontWeight = if (mine) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.width(36.dp))
                        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(ritmTint(0.06f))) {
                            Box(Modifier.fillMaxWidth(v / most).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(if (mine) c.accent else c.textSecondary.copy(alpha = 0.45f)))
                        }
                        Text("${lang.units(hoursText(v))} $h", color = c.textPrimary, fontSize = 13.sp, fontWeight = if (mine) FontWeight.Bold else FontWeight.Normal, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(66.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                ServiceNote(lang.tr("В среднем без света за день. Сверху — очереди, где света больше.", "У середньому без світла за день. Згори — черги, де світла більше.", "Average time without power per day. Groups with more power are at the top."))
            }
        }
        item(key = "note") {
            ServiceNote(lang.tr("Посчитано по графикам Полтаваоблэнерго, а не по фактическим отключениям. Аварии сюда не входят.", "Пораховано за графіками Полтаваобленерго, а не за фактичними вимкненнями. Аварії сюди не входять.", "Calculated from Poltavaoblenergo schedules, not actual outages. Breakdowns aren't included."))
        }
    }
}

/** share — доля высоты 0..1 (null — нет данных), label — подпись над столбиком, spoken — для чтения вслух. */
private class Bar(val share: Float?, val label: String, val spoken: String)

@Composable
private fun Bars(bars: List<Bar>, color: Color) {
    val c = LocalRitmColors.current
    Row(Modifier.fillMaxWidth().height(118.dp), horizontalArrangement = Arrangement.spacedBy(if (bars.size > 14) 2.dp else 4.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEach { b ->
            Column(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = b.spoken }, verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                if (b.label.isNotEmpty()) Text(b.label, color = c.textSecondary, fontSize = 9.sp, maxLines = 1, softWrap = false)
                // Нулевой день — тонкая полоска, чтобы не путать с днём без данных.
                Box(Modifier.fillMaxWidth().height(((b.share ?: 0f) * 90f).coerceAtLeast(2f).dp).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    .background(if (b.share == null) ritmTint(0.06f) else color.copy(alpha = 0.8f)))
            }
        }
    }
}

@Composable
private fun BarAxis(labels: List<String>) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEach { Text(it, color = LocalRitmColors.current.textSecondary, fontSize = 10.sp) }
    }
}

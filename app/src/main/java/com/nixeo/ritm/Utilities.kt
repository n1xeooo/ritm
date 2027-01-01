package com.nixeo.ritm

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class UtilityKind(val code: String) {
    WATER("water"), HOT_WATER("hotwater"), HEAT("heat"), GAS("gas");

    fun title(lang: AppLanguage): String = when (this) {
        WATER -> lang.tr("Вода", "Вода", "Water")
        HOT_WATER -> lang.tr("Горячая вода", "Гаряча вода", "Hot water")
        HEAT -> lang.tr("Отопление", "Опалення", "Heating")
        GAS -> lang.tr("Газ", "Газ", "Gas")
    }
}

/** Улица из объявления; домов нет — вся улица. */
data class UtilityPlace(val street: String, val houses: List<String>)

/** Объявление службы. Срок окончания называют не всегда, поэтому пишем «объявлено на…», а не «воды нет». */
data class UtilityNotice(
    val id: String, val kind: UtilityKind, val text: String, val url: String?,
    val from: LocalDate, val to: LocalDate?, val hours: String?, val places: List<UtilityPlace>,
    /** Улицы в тексте есть, но сайт их не разобрал: ищем свою прямо в тексте. */
    val unparsed: Boolean = false
) {
    val end: LocalDate get() = to ?: from
    val wholeCity: Boolean get() = places.isEmpty() && !unparsed
}

/** Мой адрес: хранится только в телефоне. */
data class HomeAddress(val street: String, val house: String) {
    val text: String get() = if (house.isEmpty()) street else "$street, $house"
}

class UtilityBoard(val notices: List<UtilityNotice>, val failed: Set<String>)

object Utilities {
    // ---------- Сверка адреса ----------

    private val types = listOf(
        "пров" to Regex("^(провулок|пров|переулок|пер)[. ]"), "просп" to Regex("^(проспект|просп|пр-т|пр-кт)[. ]"),
        "бульв" to Regex("^(бульвар|бульв|б-р)[. ]"), "площа" to Regex("^(площа|площадь|пл)[. ]"),
        "узвиз" to Regex("^(узвиз|спуск)[. ]"), "шосе" to Regex("^(шосе|шоссе)[. ]"), "майдан" to Regex("^майдан[. ]"),
        "тупик" to Regex("^(тупик|туп)[. ]"), "пройизд" to Regex("^(произд|проезд)[. ]"), "вул" to Regex("^(вулиця|вул|улица|ул)[. ]")
    )

    /** Тип улицы (если назван) и слова названия: «бульв. Б.Хмельницького» → бульв, [б, хмельницького]. */
    internal fun street(s: String): Pair<String?, List<String>> {
        val t = PoeAddressRepository.normalize(s).replace(Regex("^(м|г)\\. *полтава,? *"), "").trim()
        val type = types.firstOrNull { it.second.containsMatchIn(t) }
        val rest = if (type == null) t else type.second.replaceFirst(t, "")
        return type?.first to rest.split(Regex("[^\\p{L}\\p{N}-]+")).filter { it.isNotEmpty() }
    }

    /** Та же улица: инициал подходит к имени, имя может быть опущено; переулок — не улица. */
    internal fun sameStreet(a: String, b: String): Boolean {
        val (ta, wa) = street(a)
        val (tb, wb) = street(b)
        if (ta != null && tb != null && ta != tb) return false
        val (few, many) = if (wa.count { it.length > 1 } <= wb.count { it.length > 1 }) wa to wb else wb to wa
        val full = few.filter { it.length > 1 }
        if (full.isEmpty() || !many.containsAll(full)) return false
        val left = many - full.toSet()
        return few.filter { it.length == 1 }.all { i -> left.isEmpty() || left.any { it.startsWith(i) } }
    }

    private fun house(s: String): String = PoeAddressRepository.normalize(s).replace(Regex("^(буд|будинок|дом|д)[. ]+"), "").replace(Regex("[ .\"«»-]"), "")

    /** «28» находит «28/13», «8а» — «8-А», «12» — «10-16»; «8» не находит «8А». */
    internal fun sameHouse(mine: String, listed: String): Boolean {
        val m = house(mine)
        Regex("^\\s*(\\d+)\\s*[-–—]\\s*(\\d+)\\s*$").find(listed)?.let { r ->
            val n = m.takeWhile { it.isDigit() }.toIntOrNull() ?: return false
            return n in r.groupValues[1].toInt()..r.groupValues[2].toInt()
        }
        val l = house(listed.substringBefore('('))
        return m == l || m == l.substringBefore('/') || l == m.substringBefore('/')
    }

    fun touches(n: UtilityNotice, home: HomeAddress): Boolean {
        if (n.wholeCity) return true
        if (n.unparsed) {
            val key = street(home.street).second.maxByOrNull { it.length } ?: return false
            return key in PoeAddressRepository.normalize(n.text)
        }
        return n.places.any { p -> sameStreet(p.street, home.street) && (home.house.isEmpty() || p.houses.isEmpty() || p.houses.any { sameHouse(home.house, it) }) }
    }

    // ---------- Данные ----------

    internal fun parse(text: String): UtilityBoard {
        val o = JSONObject(text)
        fun day(x: JSONObject, name: String) = runCatching { LocalDate.parse(x.optString(name)) }.getOrNull()
        val list = o.getJSONArray("items").objects().mapNotNull { x ->
            val kind = UtilityKind.entries.firstOrNull { it.code == x.optString("kind") } ?: return@mapNotNull null
            UtilityNotice(
                id = x.optString("id").ifEmpty { return@mapNotNull null }, kind = kind,
                text = x.optString("text").trim(), url = safeUrl(x.optString("url")),
                from = day(x, "from") ?: day(x, "published") ?: return@mapNotNull null, to = day(x, "to"),
                hours = x.optString("hours").takeUnless { it.isBlank() || it == "null" },
                places = x.optJSONArray("places")?.objects().orEmpty().mapNotNull { p ->
                    val houses = p.optJSONArray("houses")
                    UtilityPlace(p.optString("street").trim().ifEmpty { return@mapNotNull null }, (0 until (houses?.length() ?: 0)).map { houses!!.optString(it).trim() }.filter { it.isNotEmpty() })
                },
                unparsed = x.optBoolean("unparsed")
            )
        }
        val failed = o.optJSONArray("failed")
        return UtilityBoard(list, (0 until (failed?.length() ?: 0)).map { failed!!.optString(it) }.toSet())
    }

    /** Действующие и будущие; свои — первыми, дальше по дате. */
    fun current(board: UtilityBoard?, home: HomeAddress?, today: LocalDate): List<UtilityNotice> =
        board?.notices.orEmpty().filter { it.end >= today }.sortedWith(compareByDescending<UtilityNotice> { home != null && touches(it, home) }.thenBy { it.from })

    fun day(n: UtilityNotice, lang: AppLanguage, today: LocalDate): String {
        val f = DateTimeFormatter.ofPattern("d MMMM", lang.locale)
        val days = when {
            n.end == today && n.from <= today -> lang.tr("Сегодня", "Сьогодні", "Today")
            n.from == today.plusDays(1) && n.end == n.from -> lang.tr("Завтра", "Завтра", "Tomorrow")
            n.end == n.from -> n.from.format(f)
            else -> n.from.format(f) + " – " + n.end.format(f)
        }
        return n.hours?.let { "$days, $it" } ?: days
    }

    fun where(n: UtilityNotice, lang: AppLanguage): String = when {
        n.wholeCity -> lang.tr("Весь город", "Усе місто", "The whole city")
        else -> n.places.joinToString("; ") { p -> if (p.houses.isEmpty()) p.street else p.street + ", " + p.houses.joinToString(", ") }
    }

    // ---------- Хранение и обновление ----------

    private const val PERIOD_MS = 15 * 60_000L
    private const val NOTIFICATION_BASE = 47_000
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("ritm_utilities", Context.MODE_PRIVATE)

    /** Последние объявления; читает и экран, и карточка главной. */
    var board by mutableStateOf<UtilityBoard?>(null)
        private set
    var home by mutableStateOf<HomeAddress?>(null)
        private set
    var notify by mutableStateOf(true)
        private set
    private var loaded = false
    private var checkedAt = 0L
    /** Последняя попытка удалась: иначе «объявлений нет» было бы неправдой. */
    private var answered = false
    private val lock = Mutex()

    @Synchronized
    fun restore(context: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(context)
        home = p.getString("street", null)?.takeIf { it.isNotBlank() }?.let { HomeAddress(it, p.getString("house", null).orEmpty()) }
        notify = p.getBoolean("notify", true)
        board = p.getString("board", null)?.let { runCatching { parse(it) }.getOrNull() }
    }

    fun saveHome(context: Context, address: HomeAddress?) {
        home = address
        // Что уже на экране, уведомлением не повторяем.
        val seen = if (address == null) emptyList() else board?.notices.orEmpty().filter { touches(it, address) }.map { it.id }
        prefs(context).edit().putString("street", address?.street).putString("house", address?.house).putString("seen_ids", seen.joinToString("\n")).apply()
    }

    fun saveNotify(context: Context, on: Boolean) {
        notify = on
        prefs(context).edit().putBoolean("notify", on).apply()
    }

    /** Свежие объявления с сайта, не чаще раза в 15 минут; false — сайт не ответил. Новое по моему адресу — уведомление. */
    suspend fun check(context: Context, force: Boolean = false): Boolean = lock.withLock {
        restore(context)
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && checkedAt > 0 && now - checkedAt < PERIOD_MS) return@withLock answered
        checkedAt = now
        val text = withContext(Dispatchers.IO) { SiteFirst.section("outages") }
        val fresh = text?.let { runCatching { parse(it) }.getOrNull() }
        answered = fresh != null
        if (fresh == null) {
            checkedAt = now - PERIOD_MS + 2 * 60_000L // не ответил — снова через две минуты
            return@withLock false
        }
        board = fresh
        prefs(context).edit().putString("board", text).apply()
        announce(context, fresh)
        true
    }

    /** Последние 200: копии сайта расходятся на минуты, и пропавшее на миг объявление не должно прийти ещё раз. */
    internal fun remember(seen: List<String>, new: List<String>): List<String> = (seen + new).distinct().takeLast(200)

    private fun announce(context: Context, fresh: UtilityBoard) {
        val address = home ?: return
        val today = LocalDate.now(KYIV_ZONE)
        val seen = prefs(context).getString("seen_ids", null).orEmpty().split('\n').filter { it.isNotEmpty() }
        val mine = fresh.notices.filter { it.end >= today && it.id !in seen && touches(it, address) }
        // Выключили уведомления — всё равно помечаем виденным, чтобы после включения не пришла вся пачка.
        prefs(context).edit().putString("seen_ids", remember(seen, mine.map { it.id }).joinToString("\n")).apply()
        if (!notify) return
        val lang = RitmStorage(context).language
        mine.forEach { n ->
            val place = if (n.wholeCity) where(n, lang) else address.text
            RitmNotifications.showUtility(context, NOTIFICATION_BASE + Math.floorMod(n.id.hashCode(), 900), n.kind.title(lang) + ": " + place, day(n, lang, today) + ". " + n.text)
        }
    }
}

/** Строка под плитками «Полтава зараз» — только когда есть объявления на сегодня или по моему адресу. */
@Composable
fun UtilitiesLine(onOpen: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { Utilities.restore(context) }
    TickWhileVisible(60_000L) { scope.launch { Utilities.check(context) } }
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val today = LocalDate.now(KYIV_ZONE)
    val home = Utilities.home
    val all = Utilities.current(Utilities.board, home, today)
    val mine = if (home == null) emptyList() else all.filter { Utilities.touches(it, home) }
    val now = all.filter { it.from <= today }
    if (mine.isEmpty() && now.isEmpty()) return
    val first = mine.firstOrNull() ?: now.singleOrNull()
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).livePress(androidx.compose.foundation.shape.RoundedCornerShape(18.dp), onOpen, rim = false).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    mine.isNotEmpty() -> mine.map { it.kind.title(lang) }.distinct().joinToString(", ") + lang.tr(": отключение по вашему адресу", ": вимкнення за вашою адресою", ": outage at your address")
                    else -> lang.tr("Вода, тепло, газ: объявлений сегодня — ${now.size}", "Вода, тепло, газ: оголошень сьогодні — ${now.size}", "Water, heating, gas: ${now.size} notices today")
                },
                color = if (mine.isNotEmpty()) c.warning else c.textPrimary, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold
            )
            if (first != null) Text(Utilities.day(first, lang, today) + if (mine.isEmpty()) " · " + first.kind.title(lang) else "", color = c.textSecondary, fontSize = 13.sp)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp).rotate(-90f))
    }
}

/** «Вода, тепло, газ»: мой адрес и все действующие объявления. */
@Composable
fun UtilitiesScreen() {
    val context = LocalContext.current
    val lang = LocalRitmStrings.current.lang
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    suspend fun load(force: Boolean) {
        busy = true
        failed = !Utilities.check(context, force)
        busy = false
    }
    LaunchedEffect(Unit) { load(false) }
    val today = LocalDate.now(KYIV_ZONE)
    val home = Utilities.home
    val board = Utilities.board
    val list = remember(board, home, today) { Utilities.current(board, home, today) }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "home") { AddressCard() }
        when {
            board == null && busy -> item(key = "wait") { ServiceState(lang.tr("Загружаю объявления…", "Завантажую оголошення…", "Loading notices…")) }
            failed -> item(key = "failed") {
                ServiceState(
                    if (board == null) lang.tr("Объявления не загрузились.", "Оголошення не завантажилися.", "The notices didn't load.")
                    else lang.tr("Не удалось обновить, показываю сохранённые объявления.", "Не вдалося оновити, показую збережені оголошення.", "Couldn't refresh, showing saved notices."),
                    onRetry = { scope.launch { load(true) } }
                )
            }
        }
        if (board != null && board.failed.isNotEmpty()) item(key = "partly") {
            val names = UtilityKind.entries.filter { it.code in board.failed }.joinToString(", ") { it.title(lang) }
            if (names.isNotEmpty()) ServiceState(lang.tr("Источник не отвечает: ", "Джерело не відповідає: ", "Source not responding: ") + names)
        }
        if (board != null && !failed && !busy && list.isEmpty()) item(key = "none") {
            ServiceState(lang.tr("Действующих объявлений нет.", "Чинних оголошень немає.", "No current notices."))
        }
        items(list, key = { it.id }) { n -> NoticeCard(n, home != null && Utilities.touches(n, home), today) }
        item(key = "note") {
            ServiceNote(lang.tr(
                "Источники: Полтававодоканал, Полтаватеплоэнерго, Полтавагаз через сайт горсовета. Службы сообщают не обо всех отключениях и редко пишут, когда всё восстановили.",
                "Джерела: Полтававодоканал, Полтаватеплоенерго, Полтавагаз через сайт міськради. Служби повідомляють не про всі вимкнення й рідко пишуть, коли все відновили.",
                "Sources: Poltava water utility, Poltavateploenergo, Poltavagaz via the city council website. Not every outage is announced, and the end is rarely reported."
            ))
        }
    }
}

@Composable
private fun NoticeCard(n: UtilityNotice, mine: Boolean, today: LocalDate) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    GlassCard(Modifier.fillMaxWidth(), raised = mine) {
        if (mine) {
            Text(
                if (n.wholeCity) lang.tr("Касается всех", "Стосується всіх", "Affects everyone") else lang.tr("Ваш адрес", "Ваша адреса", "Your address"),
                color = c.warning, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
        }
        Text(n.kind.title(lang), color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(Utilities.day(n, lang, today), color = c.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        // Улицы разобраны — показываем их; иначе и для всего города важен сам текст.
        Text(if (n.places.isNotEmpty()) Utilities.where(n, lang) else n.text, color = c.textPrimary, fontSize = 15.sp, lineHeight = 20.sp)
        if (n.url != null) {
            Spacer(Modifier.height(10.dp))
            Chip(lang.tr("Объявление на сайте", "Оголошення на сайті", "Open the notice"), false, { openLink(context, n.url) })
        }
    }
}

@Composable
private fun AddressCard() {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val home = Utilities.home
    var editing by rememberSaveable { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth(), raised = true) {
        if (home != null && !editing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(lang.tr("Ваш адрес", "Ваша адреса", "Your address"), color = c.textSecondary, fontSize = 13.sp)
                    Text(home.text, color = c.textPrimary, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                Chip(lang.tr("Изменить", "Змінити", "Change"), false, { editing = true })
            }
            Spacer(Modifier.height(6.dp))
            SettingSwitch(
                RitmIcon.BELL, lang.tr("Уведомлять об отключениях", "Сповіщати про вимкнення", "Notify me about outages"),
                lang.tr("Вода, тепло и газ по этому адресу", "Вода, тепло й газ за цією адресою", "Water, heating and gas at this address"),
                Utilities.notify, { Utilities.saveNotify(context, it) }
            )
            return@GlassCard
        }
        var street by rememberSaveable { mutableStateOf(home?.street.orEmpty()) }
        var house by rememberSaveable { mutableStateOf(home?.house.orEmpty()) }
        var streets by remember { mutableStateOf<List<PoeAddressRepository.Item>>(emptyList()) }
        // Список улиц облэнерго — подсказка; без него улицу можно просто вписать.
        LaunchedEffect(street.isNotEmpty()) { if (street.isNotEmpty() && streets.isEmpty()) streets = PoeAddressRepository.streets().orEmpty() }
        SectionHeader(lang.tr("Ваш адрес", "Ваша адреса", "Your address"))
        ServiceNote(lang.tr("Сообщим, если объявят отключение воды, тепла или газа. Адрес остаётся в телефоне.", "Повідомимо, якщо оголосять вимкнення води, тепла чи газу. Адреса лишається в телефоні.", "We'll tell you when a water, heating or gas outage is announced. The address stays on your phone."))
        Spacer(Modifier.height(10.dp))
        ServiceSearch(street, { street = it }, lang.tr("Улица", "Вулиця", "Street"), "Соборності")
        val hints = remember(street, streets) { if (streets.any { it.name == street }) emptyList() else PoeAddressRepository.filterStreets(streets, Utilities.street(street).second.joinToString(" "), 4) }
        hints.forEach { s ->
            Text(
                s.name, color = c.textPrimary, fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().clickable { street = s.name }.heightIn(min = 44.dp).wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 14.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        ServiceSearch(house, { house = it.take(10) }, lang.tr("Дом", "Будинок", "House"), "15А")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MainButton(lang.tr("Сохранить", "Зберегти", "Save"), {
                if (street.isNotBlank()) {
                    Utilities.saveHome(context, HomeAddress(street.trim(), house.trim()))
                    editing = false
                    focus.clearFocus()
                }
            }, Modifier.weight(1f))
            if (home != null) Chip(lang.tr("Убрать адрес", "Прибрати адресу", "Remove address"), false, { Utilities.saveHome(context, null); street = ""; house = ""; editing = false }, Modifier.weight(1f))
        }
    }
}

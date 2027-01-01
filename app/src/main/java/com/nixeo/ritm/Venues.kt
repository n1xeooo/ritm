package com.nixeo.ritm

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Куда пойти: кафе, рестораны, развлечения и парки из OpenStreetMap (выгрузка портала, `assets/venues.json`). */
enum class VenueKind(val key: String, val ru: String, val uk: String, val oneRu: String, val oneUk: String) {
    CAFE("cafe", "Кафе и кофейни", "Кафе й кав'ярні", "Кафе", "Кафе"),
    RESTAURANT("restaurant", "Рестораны", "Ресторани", "Ресторан", "Ресторан"),
    FAST_FOOD("fast_food", "Быстрая еда", "Швидка їжа", "Быстрая еда", "Швидка їжа"),
    BAR("bar", "Бары и пабы", "Бари й паби", "Бар", "Бар"),
    SWEET("sweet", "Пекарни и сладкое", "Пекарні й солодке", "Пекарня, сладкое", "Пекарня, солодке"),
    FUN("fun", "Развлечения", "Розваги", "Развлечения", "Розваги"),
    MUSEUM("museum", "Музеи, театры, памятники", "Музеї, театри, пам'ятки", "Культура", "Культура"),
    PARK("park", "Парки", "Парки", "Парк", "Парк")
}

class Venue(
    val kind: VenueKind, val name: String, val address: String, val hours: String, val phone: String, val site: String,
    val cuisines: List<String>, val lat: Double, val lon: Double
) {
    /** Сколько о заведении известно: без расстояния сначала показываем те, где есть адрес, часы, телефон. */
    val known = listOf(address, hours, phone, site).count { it.isNotEmpty() }
    val searchable = PoeAddressRepository.normalize(
        listOf(name, address, kind.oneUk, kind.uk, kind.oneRu, kind.ru).joinToString(" ") + " " +
            cuisines.mapNotNull { Venues.cuisine[it] }.joinToString(" ") { it.first + " " + it.second }
    )

    fun km(la: Double, lo: Double): Double {
        val r = Math.PI / 180
        return hypot((lon - lo) * r * cos((lat + la) / 2 * r), (lat - la) * r) * 6371
    }
}

object Venues {
    /** Кухни: русский и украинский. */
    val cuisine: Map<String, Pair<String, String>> = mapOf(
        "pizza" to ("пицца" to "піца"), "coffee_shop" to ("кофе" to "кава"), "coffee" to ("кофе" to "кава"), "sushi" to ("суши" to "суші"),
        "japanese" to ("японская" to "японська"), "ukrainian" to ("украинская" to "українська"), "burger" to ("бургеры" to "бургери"),
        "italian" to ("итальянская" to "італійська"), "georgian" to ("грузинская" to "грузинська"), "kebab" to ("кебаб" to "кебаб"),
        "shawarma" to ("шаурма" to "шаурма"), "chicken" to ("курица" to "курка"), "asian" to ("азиатская" to "азійська"),
        "chinese" to ("китайская" to "китайська"), "regional" to ("местная кухня" to "місцева кухня"), "local" to ("местная кухня" to "місцева кухня"),
        "international" to ("разные кухни" to "різні кухні"), "european" to ("европейская" to "європейська"), "ice_cream" to ("мороженое" to "морозиво"),
        "cake" to ("торты" to "торти"), "dessert" to ("десерты" to "десерти"), "pastry" to ("выпечка" to "випічка"), "bakery" to ("выпечка" to "випічка"),
        "steak_house" to ("стейки" to "стейки"), "barbecue" to ("гриль" to "гриль"), "bbq" to ("гриль" to "гриль"), "grill" to ("гриль" to "гриль"),
        "seafood" to ("рыба и морепродукты" to "риба й морепродукти"), "fish" to ("рыба" to "риба"), "tea" to ("чай" to "чай"),
        "sandwich" to ("сэндвичи" to "сендвічі"), "american" to ("американская" to "американська"), "turkish" to ("турецкая" to "турецька"),
        "breakfast" to ("завтраки" to "сніданки"), "noodle" to ("лапша" to "локшина"), "hot_dog" to ("хот-доги" to "хот-доги"),
        "beer" to ("пиво" to "пиво"), "wine" to ("вино" to "вино"), "donut" to ("пончики" to "пончики"), "crepe" to ("блины" to "млинці"),
        "pancake" to ("блины" to "млинці"), "vegetarian" to ("вегетарианская" to "вегетаріанська"), "mexican" to ("мексиканская" to "мексиканська"),
        "french" to ("французская" to "французька"), "czech" to ("чешская" to "чеська"), "german" to ("немецкая" to "німецька"),
        "korean" to ("корейская" to "корейська"), "caucasian" to ("кавказская" to "кавказька"), "pasta" to ("паста" to "паста"),
        "salad" to ("салаты" to "салати"), "soup" to ("супы" to "супи")
    )

    fun parse(text: String): List<Venue> {
        val kinds = VenueKind.entries.associateBy { it.key }
        return JSONObject(text).getJSONArray("list").objects().mapNotNull { p ->
            val c = p.optJSONArray("c")
            Venue(
                kinds[p.optString("k")] ?: return@mapNotNull null, p.optString("n"), p.optString("a"), p.optString("h"), p.optString("p"),
                safeUrl(p.optString("w")).orEmpty(), (0 until (c?.length() ?: 0)).map { c!!.getString(it) }, p.getDouble("la"), p.getDouble("lo")
            )
        }
    }

    fun load(context: Context): List<Venue> =
        runCatching { parse(context.assets.open("venues.json").bufferedReader().use { it.readText() }) }.getOrDefault(emptyList())

    private val days = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
    private const val D = "(?:Mo|Tu|We|Th|Fr|Sa|Su)"
    private val ruleRx = Regex("""^((?:(?:$D|PH)(?:\s*-\s*$D)?\s*,?\s*)*)(.*)$""")
    private val dayRx = Regex("""($D)(?:\s*-\s*($D))?""")
    private val spanRx = Regex("""(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})\+?""")
    private val splitRx = Regex(""";|,(?=\s*$D\b[^;]*\d:)""")

    /** true / false — открыто или нет; null — часов нет или их не удалось разобрать. */
    fun isOpen(text: String, now: LocalDateTime): Boolean? {
        if (text.isBlank()) return null
        if (text.trim() == "24/7") return true
        val week = arrayOfNulls<List<IntRange>>(7)
        for (rule in text.split(splitRx)) {
            val m = ruleRx.matchEntire(rule.trim()) ?: return null
            val hours = m.groupValues[2].trim()
            val named = dayRx.findAll(m.groupValues[1]).toList()
            // Правило только про праздники: какой сегодня праздник, мы не знаем.
            if (hours.isEmpty() || (named.isEmpty() && "PH" in m.groupValues[1])) continue
            val spans = if (hours.equals("off", true) || hours.equals("closed", true)) emptyList() else hours.split(',').map { s ->
                val (h1, m1, h2, m2) = (spanRx.matchEntire(s.trim()) ?: return null).destructured
                val from = h1.toInt() * 60 + m1.toInt()
                val to = h2.toInt() * 60 + m2.toInt()
                from until if (to <= from) to + 1440 else to
            }
            val set = if (named.isEmpty()) (0..6).toSet() else named.flatMap { d ->
                val a = days.indexOf(d.groupValues[1])
                val b = if (d.groupValues[2].isEmpty()) a else days.indexOf(d.groupValues[2])
                (0..Math.floorMod(b - a, 7)).map { (a + it) % 7 }
            }.toSet()
            set.forEach { week[it] = spans }
        }
        if (week.all { it == null }) return null
        val today = now.dayOfWeek.value - 1
        val minute = now.hour * 60 + now.minute
        // Вчерашняя смена могла ещё не закончиться: «18:00–02:00».
        return week[today].orEmpty().any { minute in it } || week[(today + 6) % 7].orEmpty().any { minute + 1440 in it }
    }
}

@Composable
fun VenuesScreen() {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val all by produceState<List<Venue>?>(null) { value = withContext(Dispatchers.IO) { Venues.load(context) } }
    var kind by rememberSaveable { mutableStateOf(VenueKind.CAFE) }
    var query by rememberSaveable { mutableStateOf("") }
    var openOnly by rememberSaveable { mutableStateOf(false) }
    var me by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var locating by remember { mutableStateOf(false) }
    var noPlace by remember { mutableStateOf(false) }
    val need = PoeAddressRepository.normalize(query)
    var shown by remember(kind, need, openOnly, me) { mutableIntStateOf(24) }
    var now by remember { mutableStateOf(LocalDateTime.now(KYIV_ZONE)) }
    TickWhileVisible(60_000L) { now = LocalDateTime.now(KYIV_ZONE) }

    fun find() {
        locating = true
        noPlace = false
        requestCurrentLocation(context) { loc ->
            locating = false
            if (loc == null) noPlace = true else me = loc.latitude to loc.longitude
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) find() else noPlace = true }

    val list = remember(all, kind, need, openOnly, me, now) {
        val found = all.orEmpty().filter { v -> (if (need.isEmpty()) v.kind == kind else need in v.searchable) && (!openOnly || Venues.isOpen(v.hours, now) == true) }
        me?.let { (la, lo) -> found.sortedBy { it.km(la, lo) } } ?: found.sortedWith(compareByDescending<Venue> { it.known }.thenBy { it.name })
    }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "search") { ServiceSearch(query, { query = it }, lang.tr("Название, улица или кухня", "Назва, вулиця або кухня", "Name, street or cuisine"), lang.tr("Пицца, Соборности, кофе", "Піца, Соборності, кава", "Піца, Соборності, кава")) }
        item(key = "kinds") { ChipScroll { VenueKind.entries.forEach { k -> Chip(lang.tr(k.ru, k.uk), need.isEmpty() && k == kind, { kind = k; query = "" }) } } }
        item(key = "filters") {
            ChipScroll {
                Chip(lang.tr("Открыто сейчас", "Відчинено зараз", "Open now"), openOnly, { openOnly = !openOnly })
                Chip(if (locating) lang.tr("Определяю…", "Визначаю…", "Locating…") else lang.tr("Ближайшие ко мне", "Найближчі до мене", "Nearest to me"), me != null, {
                    when {
                        locating -> Unit
                        me != null -> me = null
                        hasLocationPermission(context) -> find()
                        else -> ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                })
            }
        }
        if (noPlace) item(key = "noplace") {
            ServiceNote(lang.tr("Не удалось определить место. Включите геолокацию и разрешите её «Ритму».", "Не вдалося визначити місце. Увімкніть геолокацію й дозвольте її «Ритму».", "Couldn't find your location. Turn on location and allow Rytm to use it."))
        }
        if (all != null && list.isEmpty()) item(key = "none") {
            ServiceState(
                lang.tr("Ничего не нашлось.", "Нічого не знайдено.", "Nothing found.") + if (openOnly) lang.tr(" Не у всех заведений указаны часы — попробуйте выключить «Открыто сейчас».", " Не в усіх закладів указано години — спробуйте вимкнути «Відчинено зараз».", " Not every place lists its hours: try turning off “Open now”.")
                else lang.tr(" Попробуйте другое название, улицу или кухню.", " Спробуйте іншу назву, вулицю чи кухню.", " Try another name, street or cuisine.")
            )
        }
        items(list.take(shown)) { v -> VenueCard(v, need.isNotEmpty(), me, now) }
        if (list.size > shown) item(key = "more") {
            Chip(lang.tr("Показать ещё (${list.size - shown})", "Показати ще (${list.size - shown})", "Show more (${list.size - shown})"), false, { shown += 24 }, Modifier.fillMaxWidth())
        }
        item(key = "note") {
            ServiceNote(lang.tr(
                "Заведения: © участники OpenStreetMap (ODbL), 24.12.2026. Часы могут быть неактуальны, особенно в праздники и во время отключений. Ваше место никуда не отправляется.",
                "Заклади: © учасники OpenStreetMap (ODbL), 24.12.2026. Години можуть бути неактуальні, особливо у свята й під час відключень. Ваше місце нікуди не надсилається.", "Places: © OpenStreetMap contributors (ODbL), 24.12.2026. Hours may be out of date, especially on holidays and during outages. Your location is never sent anywhere."
            ))
        }
    }
}

@Composable
private fun VenueCard(v: Venue, mixed: Boolean, me: Pair<Double, Double>?, now: LocalDateTime) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    GlassCard(Modifier.fillMaxWidth()) {
        Text(v.name, color = c.textPrimary, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
        val food = v.cuisines.mapNotNull { Venues.cuisine[it] }.map { lang.tr(it.first, it.second) }.distinct()
        val what = (listOfNotNull(lang.tr(v.kind.oneRu, v.kind.oneUk).takeIf { mixed || food.isEmpty() }) + food).joinToString(", ").replaceFirstChar { it.uppercase() }
        val far = me?.let { (la, lo) ->
            val km = v.km(la, lo)
            if (km < 1) lang.units("${(km * 100).roundToInt() * 10} м") else lang.units("%.1f км".format(Locale.US, km).replace('.', ','))
        }
        Text(listOfNotNull(what, far).joinToString(" · "), color = c.textSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        if (v.address.isNotEmpty()) Text(v.address, color = c.textPrimary, fontSize = 15.sp)
        if (v.hours.isNotEmpty()) {
            val open = remember(v, now) { Venues.isOpen(v.hours, now) }
            Text(buildAnnotatedString {
                if (open != null) {
                    withStyle(SpanStyle(color = if (open) c.ok else c.danger, fontWeight = FontWeight.SemiBold)) { append(if (open) lang.tr("Открыто", "Відчинено", "Open") else lang.tr("Закрыто", "Зачинено", "Closed")) }
                    append(" · ")
                }
                append(openingHours(v.hours, lang))
            }, color = c.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Ищем название именно возле точки: откроется карточка заведения с фото и отзывами, а не просто координаты.
            Chip(lang.tr("Google Карты", "Google Карти", "Google Maps"), false, {
                val name = v.name.replace(Regex("""["«»/]"""), " ").replace(Regex("""\s+"""), " ").trim()
                openLink(context, "https://www.google.com/maps/search/${Uri.encode(name)}/@${v.lat},${v.lon},18z?hl=uk")
            })
            val phone = v.phone.split(';', ',').first().trim()
            if (phone.isNotEmpty()) Chip(lang.tr("Телефон", "Телефон", "Phone"), false, { dial(context, phone) })
            if (v.site.isNotEmpty()) Chip(if ("instagram" in v.site) "Instagram" else if ("facebook" in v.site) "Facebook" else lang.tr("Сайт", "Сайт", "Website"), false, { openLink(context, v.site) })
        }
    }
}

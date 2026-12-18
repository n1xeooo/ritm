package com.nixeo.ritm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** Фоновый цикл городских данных (курсы, кино, укрытия и тревоги, когда приложение не на экране). */
const val ALERTS_POLL_MS = 120_000L
/** Пока приложение на экране, статус тревоги обновляется каждые 20 секунд. */
const val ALERTS_FOREGROUND_POLL_MS = 20_000L
const val ALERT_NOTIFICATION_ID = 4101
const val NEWS_NOTIFICATION_ID = 4102
const val CINEMA_NOTIFICATION_ID = 4103
/** Пока приложение открыто, расписание кино проверяется раз в час; в фоне — раз в сутки. */
const val CINEMA_POLL_MS = 60 * 60 * 1000L

/** Состояние тревоги в Полтавской области и районе. configured=false — ключ сервиса не задан. */
data class AlertState(
    val configured: Boolean,
    val active: Boolean,
    /** Одна строка целиком: «Повітряна тривога · Полтавська область · з 11:23». */
    val text: String,
    /** Тип тревоги: «Повітряна тривога», «Загроза артобстрілу»… */
    val kind: String = "",
    /** Где объявлена: «Полтавська область», «Полтавський район»… */
    val place: String = "",
    /** Время начала, HH:MM. */
    val since: String? = null,
    /** Тестовая тревога из настроек, не настоящая. */
    val test: Boolean = false,
    /** Уровень опасности; без уровня в отчёте — красный (правило alerts.in.ua). */
    val level: AlertLevel = AlertLevel.RED,
    /** Код типа тревоги (air_raid, artillery…): тексты строятся на языке приложения при показе. */
    val kindCode: String = ""
) {
    companion object {
        val NONE = AlertState(configured = false, active = false, text = "")
    }
}

data class CurrencyRate(
    val usd: Double,
    val eur: Double,
    val date: String,
    val fetchedAtMs: Long
)

data class NotifyPrefs(
    val light: Boolean,
    val changes: Boolean,
    val alerts: Boolean,
    val news: Boolean,
    val cinema: Boolean
)

internal fun httpRequest(
    url: String,
    method: String = "GET",
    form: String? = null,
    accept: String = "application/json",
    readTimeoutMs: Int = 15_000,
    headers: Map<String, String> = emptyMap()
): String? {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = readTimeoutMs
        requestMethod = method
        setRequestProperty("User-Agent", "RitmApp/1.0 (Android)")
        setRequestProperty("Accept", accept)
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
        if (form != null) {
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
    }
    return try {
        if (form != null) {
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
        }
        if (conn.responseCode !in 200..299) {
            null
        } else {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    } finally {
        conn.disconnect()
    }
}

/** Уровень опасности: красный — ракеты и массированные удары, жёлтый — угроза дронов. */
enum class AlertLevel { RED, YELLOW }

/**
 * Тревоги: публичный живой отчёт alerts.in.ua (та же служба, что ведёт карту тревог). Ключ не нужен.
 * Отчёт обновляется в течение секунд после начала или отбоя тревоги. Приложение на экране
 * проверяет его раз в 20 секунд, в фоне — раз в 2 минуты.
 *
 * Раздел «CURRENT WARNING STATUS» состоит из записей, каждая начинается с жирного заголовка
 * `**Poltavska oblast (Полтавська область)**`:
 *  - запись без списка районов — тревога по всей области (или по указанному в заголовке району/городу),
 *    уровень строкой `Alert level: yellow (drone level).`;
 *  - запись со списком «N areas affected: …» — тревога только в перечисленных районах/громадах,
 *    уровень тегом `[red (missile / mass-strike level)]` в конце.
 * Тревогой «в Полтаве» считается тревога по всей Полтавській області или в Полтавському районі /
 * Полтавській громаді / самій Полтаві. Тревога только в Кременчуцькому районі — не в Полтаве.
 */
object AlertsRepository {
    const val SOURCE_URL = "https://api.alerts.in.ua/v3/alerts/active.md"

    private val labelRx = Regex("""\*\*([^*\n]+?)\s*\(([^()*\n]+)\)\*\*""")
    private val affectedRx = Regex("""\b\d+\s+areas?\s+affected""", RegexOption.IGNORE_CASE)
    private val ukNameRx = Regex("""\(([^()]*[А-ЯҐЄІЇа-яґєії][^()]*)\)""")
    private val levelRx = Regex("""(?:\[\s*|Alert level:\s*)(red|yellow)\b""", RegexOption.IGNORE_CASE)
    private val sinceRx = Regex("""since\s+(?:[A-Za-z]{3}\s+\d{1,2},\s*)?(\d{1,2}:\d{2})""")
    private val nextSectionRx = Regex("""\n\s*(?:#{1,6}\s|\d+\.\s+[A-Z])""")

    /** null — отчёт не загрузился или не похож на отчёт alerts.in.ua; остаётся прежнее состояние. */
    suspend fun load(lang: AppLanguage): AlertState? = withContext(Dispatchers.IO) {
        val body = runCatching {
            httpRequest(SOURCE_URL, accept = "text/markdown, text/plain;q=0.9, */*;q=0.8")
        }.getOrNull() ?: return@withContext null
        parse(body, lang)
    }

    internal fun parse(body: String, lang: AppLanguage): AlertState? {
        if (!body.contains("WARNING STATE") && !body.contains("alerts.in.ua")) return null
        val section = currentStatusSection(body)
        val labels = labelRx.findAll(section).toList()

        // (украинское название места, текст всей записи)
        val hits = mutableListOf<Pair<String, String>>()
        labels.forEachIndexed { i, label ->
            val end = labels.getOrNull(i + 1)?.range?.first ?: section.length
            val entry = section.substring(label.range.first, end)
            val afterLabel = section.substring(label.range.last + 1, end)
            val affected = affectedRx.find(afterLabel)
            if (affected != null) {
                // Тревога только в перечисленных районах: заголовок области сам по себе не считается.
                ukNameRx.findAll(afterLabel.substring(affected.range.last + 1))
                    .map { it.groupValues[1].trim() }
                    .firstOrNull { isPoltava(it) }
                    ?.let { hits += it to entry }
            } else {
                val name = label.groupValues[2].trim()
                if (isPoltava(name)) hits += name to entry
            }
        }
        if (hits.isEmpty()) return AlertState(configured = true, active = false, text = "")

        // Самая «местная» тревога важнее: город/громада, затем район, затем область.
        val (place, entry) = hits.minByOrNull { rank(it.first) }!!
        val level = when (levelRx.find(entry)?.groupValues?.get(1)?.lowercase()) {
            "yellow" -> AlertLevel.YELLOW
            else -> AlertLevel.RED
        }
        val kindCode = kindCode(entry)
        val since = sinceRx.find(entry)?.groupValues?.get(1)
        return AlertState(
            configured = true,
            active = true,
            text = AlertTexts.line(kindCode, place, since, lang),
            kind = AlertTexts.kind(kindCode, lang),
            place = place,
            since = since,
            level = level,
            kindCode = kindCode
        )
    }

    /** Только раздел текущих тревог: в разделах угроз Полтава может упоминаться как цель БпЛА. */
    private fun currentStatusSection(body: String): String {
        val start = body.indexOf("CURRENT WARNING STATUS")
        if (start < 0) return body
        val from = body.indexOf('\n', start).let { if (it < 0) body.length else it }
        val end = nextSectionRx.find(body, from)?.range?.first ?: body.length
        return body.substring(from, end)
    }

    private fun isPoltava(ukName: String): Boolean =
        ukName.startsWith("Полтавськ") || ukName.contains("м. Полтава") || ukName == "Полтава"

    private fun rank(ukName: String): Int = when {
        ukName.contains("громада") || ukName.contains("Полтава") -> 0
        ukName.contains("район") -> 1
        else -> 2
    }

    private fun kindCode(entry: String): String {
        val d = entry.lowercase()
        return when {
            "air raid" in d -> "air_raid"
            "artillery" in d -> "artillery"
            "urban" in d || "street" in d -> "urban_fights"
            "chemical" in d -> "chemical"
            "radiation" in d -> "radiation"
            "nuclear" in d -> "nuclear"
            else -> "air_raid"
        }
    }
}

/** Тексты тревоги на языке приложения: карточка, бегущая строка, уведомление. */
object AlertTexts {

    /** Тип тревоги для заголовка карточки: «Повітряна тривога». */
    fun kind(code: String, lang: AppLanguage): String = when (code) {
        "artillery" -> lang.tr("Угроза артобстрела", "Загроза артобстрілу", "Artillery threat", "Artilleriebeschuss droht", "砲撃の脅威", "تهديد بقصف مدفعي", "איום ירי ארטילרי")
        "urban_fights" -> lang.tr("Угроза уличных боёв", "Загроза вуличних боїв", "Street fighting threat", "Straßenkämpfe drohen", "市街戦の脅威", "تهديد بمعارك شوارع", "איום לחימה ברחובות")
        "chemical" -> lang.tr("Химическая опасность", "Хімічна небезпека", "Chemical hazard", "Chemische Gefahr", "化学的危険", "خطر كيميائي", "סכנה כימית")
        "radiation" -> lang.tr("Радиационная опасность", "Радіаційна небезпека", "Radiation hazard", "Strahlengefahr", "放射線の危険", "خطر إشعاعي", "סכנת קרינה")
        "nuclear" -> lang.tr("Ядерная опасность", "Ядерна небезпека", "Nuclear hazard", "Nukleare Gefahr", "核の危険", "خطر نووي", "סכנה גרעינית")
        else -> lang.tr("Воздушная тревога", "Повітряна тривога", "Air raid alert", "Luftalarm", "空襲警報", "إنذار غارة جوية", "אזעקת התקפה אווירית")
    }

    /** «У місті оголошено повітряну тривогу» / «В городе объявлена воздушная тревога». */
    fun announced(code: String, lang: AppLanguage): String {
        val what = when (code) {
            "artillery" -> lang.tr("угроза артобстрела", "загрозу артобстрілу", "Artillery threat", "Artilleriebeschuss droht", "砲撃の脅威", "تهديد بقصف مدفعي", "איום ירי ארטילרי")
            "urban_fights" -> lang.tr("угроза уличных боёв", "загрозу вуличних боїв", "Street fighting threat", "Straßenkämpfe drohen", "市街戦の脅威", "تهديد بمعارك شوارع", "איום לחימה ברחובות")
            "chemical" -> lang.tr("химическая опасность", "хімічну небезпеку", "Chemical hazard", "Chemische Gefahr", "化学的危険", "خطر كيميائي", "סכנה כימית")
            "radiation" -> lang.tr("радиационная опасность", "радіаційну небезпеку", "Radiation hazard", "Strahlengefahr", "放射線の危険", "خطر إشعاعي", "סכנת קרינה")
            "nuclear" -> lang.tr("ядерная опасность", "ядерну небезпеку", "Nuclear hazard", "Nukleare Gefahr", "核の危険", "خطر نووي", "סכנה גרעינית")
            else -> lang.tr("воздушная тревога", "повітряну тривогу", "Air raid alert", "Luftalarm", "空襲警報", "إنذار غارة جوية", "אזעקת התקפה אווירית")
        }
        return lang.tr("В городе объявлена $what", "У місті оголошено $what", "$what declared in the city", "In der Stadt gilt: $what", "市内に $what が発令", "أُعلن في المدينة: $what", "הוכרז בעיר: $what")
    }

    /** «червоний рівень небезпеки» / «жёлтый уровень опасности». */
    fun level(level: AlertLevel, lang: AppLanguage): String = when (level) {
        AlertLevel.RED -> lang.tr("красный уровень опасности", "червоний рівень небезпеки", "red threat level", "rote Gefahrenstufe", "危険度：赤", "مستوى خطر أحمر", "רמת סכנה אדומה")
        AlertLevel.YELLOW -> lang.tr("жёлтый уровень опасности", "жовтий рівень небезпеки", "yellow threat level", "gelbe Gefahrenstufe", "危険度：黄", "مستوى خطر أصفر", "רמת סכנה צהובה")
    }

    fun advice(lang: AppLanguage): String =
        lang.tr("Пройдите в ближайшее укрытие.", "Пройдіть у найближче укриття.", "Go to the nearest shelter.", "Begib dich in den nächsten Schutzraum.", "最寄りの避難所へ移動してください。", "توجّه إلى أقرب ملجأ.", "היכנסו למקלט הקרוב.")

    /** Цветной кружок для уведомлений: там нельзя нарисовать свой значок, только символ. */
    fun dot(level: AlertLevel): String = if (level == AlertLevel.YELLOW) "🟡" else "🔴"

    /** Полный текст уведомления: «У місті оголошено повітряну тривогу, 🔴 червоний рівень небезпеки. Пройдіть…». */
    fun notification(state: AlertState, lang: AppLanguage): String =
        "${announced(state.kindCode, lang)}, ${dot(state.level)} ${level(state.level, lang)}. ${advice(lang)}"

    // Уведомления в духе официального приложения «Повітряна тривога»: коротко, где и что делать.

    /** «🔴 Повітряна тривога!» */
    fun startTitle(state: AlertState, lang: AppLanguage): String = "${dot(state.level)} ${kind(state.kindCode, lang)}!"

    /** «Полтавський район. Негайно прямуйте до найближчого укриття!» (+ уровень, если жёлтый). */
    fun startText(state: AlertState, lang: AppLanguage): String = buildString {
        append(where(state.place, lang))
        append(lang.tr("Немедленно пройдите в ближайшее укрытие!", "Негайно прямуйте до найближчого укриття!"))
        if (state.level == AlertLevel.YELLOW) append(" ").append(lang.tr("Жёлтый уровень опасности.", "Жовтий рівень небезпеки."))
    }

    /** Смена уровня во время тревоги. */
    fun levelTitle(state: AlertState, lang: AppLanguage): String = dot(state.level) + " " + when (state.level) {
        AlertLevel.RED -> lang.tr("Уровень опасности повышен до красного", "Рівень небезпеки підвищено до червоного")
        AlertLevel.YELLOW -> lang.tr("Уровень опасности снижен до жёлтого", "Рівень небезпеки знижено до жовтого")
    }

    fun levelText(state: AlertState, lang: AppLanguage): String =
        where(state.place, lang) + kind(state.kindCode, lang) + lang.tr(" продолжается. Оставайтесь в укрытии.", " триває. Залишайтеся в укритті.")

    /** «🟢 Відбій тривоги» */
    fun endTitle(lang: AppLanguage): String = "🟢 " + lang.tr("Отбой тревоги", "Відбій тривоги")

    /** «Відбій повітряної тривоги: Полтавський район. Будьте обережні!» */
    fun endText(kindCode: String?, ukPlace: String?, lang: AppLanguage): String = buildString {
        append(
            when (kindCode) {
                null, "", "air_raid" -> lang.tr("Отбой воздушной тревоги", "Відбій повітряної тривоги")
                else -> lang.tr("Отбой: ", "Відбій: ") + kind(kindCode, lang).lowercase()
            }
        )
        if (!ukPlace.isNullOrBlank()) append(": ").append(place(ukPlace, lang))
        append(". ").append(lang.tr("Будьте осторожны!", "Будьте обережні!"))
    }

    private fun where(ukPlace: String, lang: AppLanguage): String =
        if (ukPlace.isBlank()) "" else place(ukPlace, lang) + ". "

    /** Короткая строка «Повітряна тривога · Полтавська область · з 11:23». */
    fun line(code: String, ukPlace: String, since: String?, lang: AppLanguage): String = buildString {
        append(kind(code, lang)).append(" · ").append(place(ukPlace, lang))
        if (since != null) append(lang.tr(" · с ", " · з ", " · since ", " · seit ", " · 開始 ", " · منذ ", " · מאז ")).append(since)
    }

    /** Название места: в отчёте оно украинское, для других языков переводим известные. */
    fun place(ukName: String, lang: AppLanguage): String {
        if (lang == AppLanguage.UK) return ukName
        fun names(oblast: String, district: String, community: String, city: String) = ukName
            .replace("Полтавська область", oblast)
            .replace("Полтавський район", district)
            .replace("Полтавська територіальна громада", community)
            .replace("Полтавська міська громада", community)
            .replace("м. Полтава", city)
        return when (lang) {
            AppLanguage.RU -> names("Полтавская область", "Полтавский район", "Полтавская громада", "г. Полтава")
            AppLanguage.EN -> names("Poltava Oblast", "Poltava District", "Poltava community", "Poltava city")
            AppLanguage.DE -> names("Oblast Poltawa", "Rajon Poltawa", "Gemeinde Poltawa", "Stadt Poltawa")
            AppLanguage.JA -> names("ポルタヴァ州", "ポルタヴァ地区", "ポルタヴァ自治体", "ポルタヴァ市")
            AppLanguage.AR -> names("مقاطعة بولتافا", "منطقة بولتافا", "مجتمع بولتافا", "مدينة بولتافا")
            AppLanguage.HE -> names("מחוז פולטבה", "נפת פולטבה", "קהילת פולטבה", "העיר פולטבה")
            AppLanguage.UK -> ukName
        }
    }
}

/** Курсы USD и EUR из открытого API Национального банка Украины. Ключ не нужен. */
object CurrencyRepository {
    private const val CACHE_MS = 60 * 60 * 1000L

    @Volatile
    private var cache: CurrencyRate? = null

    suspend fun load(): CurrencyRate? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cached = cache
        if (cached != null && now - cached.fetchedAtMs < CACHE_MS) return@withContext cached

        val usd = fetchRate("USD")
        val eur = fetchRate("EUR")
        if (usd == null || eur == null) return@withContext cached

        CurrencyRate(usd = usd.first, eur = eur.first, date = usd.second, fetchedAtMs = now)
            .also { cache = it }
    }

    private fun fetchRate(code: String): Pair<Double, String>? {
        val body = runCatching {
            httpRequest("https://bank.gov.ua/NBUStatService/v1/statdirectory/exchange?valcode=$code&json")
        }.getOrNull() ?: return null
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return null
        if (arr.length() == 0) return null
        val o = arr.getJSONObject(0)
        val rate = o.optDouble("rate", Double.NaN)
        if (rate.isNaN()) return null
        return rate to o.optString("exchangedate")
    }
}

/** Сеанс: время, формат (3D, SDH…) и ссылка на покупку. */
data class CinemaSession(val time: String, val format: String, val bookingUrl: String)

data class CinemaMovie(val title: String, val sessions: List<CinemaSession>)

/**
 * Расписание Multiplex «Экватор». Каждая ссылка на сеанс в HTML содержит все нужные данные:
 * data-name (название), data-moviehref (ID фильма), data-anchor (дата DDMMYYYY),
 * href (страница покупки), время в <span> и формат в <p class="tag">.
 * Украинская версия страницы — без префикса, русская — с /ru/; названия приходят на языке страницы.
 * Если сайт поменяет разметку, разбор вернёт null, а экран предложит открыть страницу.
 */
object MultiplexRepository {
    private const val BASE = "https://multiplex.ua"
    private const val CACHE_MS = 30 * 60 * 1000L

    /** Кэш в памяти отдельно для каждого языка: время загрузки и расписание. */
    private val cache = java.util.concurrent.ConcurrentHashMap<AppLanguage, Pair<Long, Map<String, List<CinemaMovie>>>>()

    /** У Multiplex есть только украинская и русская версии; для остальных языков — украинская (названия фильмов как в кинотеатре). */
    fun pageUrl(lang: AppLanguage): String =
        if (lang == AppLanguage.RU) "$BASE/ru/cinema/poltava/ekvator" else "$BASE/cinema/poltava/ekvator"

    private val sessionRx = Regex("""<a\b([^>]*\bdata-session-id="\d+"[^>]*)>((?:(?!<a\b)[\s\S])*?)</a>""")
    private val timeRx = Regex("""\b(\d{1,2}:\d{2})\b""")
    private val tagRx = Regex("<[^>]+>")
    private val formatRx = Regex("""<p class="tag">([\s\S]*?)</p>""")
    private val dateRx = Regex("""\d{8}""")

    /** Возвращает расписание по датам ("yyyy-MM-dd") или null, если ничего не распознано. */
    suspend fun load(lang: AppLanguage, force: Boolean = false): Map<String, List<CinemaMovie>>? =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = cache[lang]
            if (!force && cached != null && now - cached.first < CACHE_MS) return@withContext cached.second
            val html = runCatching { httpRequest(pageUrl(lang), accept = "text/html") }.getOrNull()
                ?: return@withContext cached?.second
            val parsed = parse(html, lang).takeIf { it.isNotEmpty() } ?: return@withContext cached?.second
            cache[lang] = now to parsed
            parsed
        }

    internal fun parse(html: String, lang: AppLanguage): Map<String, List<CinemaMovie>> {
        val fallback = lang.tr("Фильм", "Фільм", "Film", "Film", "映画", "فيلم", "סרט")
        val result = linkedMapOf<String, LinkedHashMap<String, MutableList<CinemaSession>>>()
        sessionRx.findAll(html).forEach { m ->
            val attrs = m.groupValues[1]
            val inner = m.groupValues[2]

            val date = attr(attrs, "data-anchor")?.takeIf { dateRx.matches(it) } ?: return@forEach
            val dayKey = "${date.substring(4, 8)}-${date.substring(2, 4)}-${date.substring(0, 2)}"
            val time = timeRx.find(clean(inner))?.groupValues?.get(1) ?: return@forEach
            val href = attr(attrs, "href")?.takeIf { it.startsWith("http") } ?: return@forEach
            val format = formatRx.find(inner)?.groupValues?.get(1)?.let { clean(it) }.orEmpty()

            val name = attr(attrs, "data-name")?.let { decode(it).trim() }.orEmpty()
            val movieId = attr(attrs, "data-moviehref")?.substringAfterLast('/')
            val title = name.ifBlank { movieId?.let { "$fallback $it" } ?: fallback }

            result.getOrPut(dayKey) { linkedMapOf() }
                .getOrPut(title) { mutableListOf() }
                .add(CinemaSession(time = time, format = format, bookingUrl = href))
        }
        return result.mapValues { (_, movies) ->
            movies.map { (title, sessions) ->
                CinemaMovie(
                    title = title,
                    sessions = sessions
                        .distinctBy { it.bookingUrl }
                        .sortedBy { it.time.padStart(5, '0') }
                )
            }
        }
    }

    private fun attr(attrs: String, name: String): String? =
        Regex("""\b${name}="([^"]*)"""").find(attrs)?.groupValues?.get(1)

    private fun clean(raw: String): String =
        decode(tagRx.replace(raw, " ")).replace(Regex("\\s+"), " ").trim()

    private fun decode(raw: String): String =
        raw.replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
}

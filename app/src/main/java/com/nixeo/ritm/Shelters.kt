package com.nixeo.ritm

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Статус укрытия для цвета на карте. */
enum class ShelterStatus {
    /** Рекомендовано/готово и постоянно открыто — зелёный. */
    OPEN,
    /** Открывается по тревоге, в рабочее время, только для работников и т. п. — жёлтый. */
    LIMITED,
    /** «Не готова» или «Не рекомендоване до укриття» — серый. */
    NOT_READY
}

/**
 * Укрытие по реестру ДСНС или пункт незламності (point = true).
 * Текстовые поля — как в источнике, на украинском; для русского интерфейса переводятся при показе.
 */
data class Shelter(
    val id: String,
    val lat: Double,
    val lon: Double,
    val point: Boolean,
    /** Учреждение, в котором укрытие (или название пункта незламності). */
    val title: String,
    val address: String,
    val capacity: Int?,
    /** Сховище / Найпростіше укриття / Протирадіаційне укриття. У пункта — пусто. */
    val kind: String,
    /** Режим доступа укрытия или часы работы пункта. */
    val access: String,
    val readiness: String,
    val lowMobility: Boolean,
    /** Что есть в пункте незламності: генератор, вода, связь… */
    val amenities: String
) {
    val status: ShelterStatus
        get() = when {
            point -> ShelterStatus.OPEN
            readiness == "Не готова" || readiness == "Не рекомендоване до укриття" -> ShelterStatus.NOT_READY
            access != "Постійно відчинене для населення" -> ShelterStatus.LIMITED
            else -> ShelterStatus.OPEN
        }
}

/**
 * Укрытия и пункты незламності Полтавской громады с портала «Полтава Цифрова» (online.poltava.ua/map/near),
 * данные — реестр ДСНС. Отдельного API у портала нет: данные лежат в странице как JSON
 * внутри потока Next.js (self.__next_f.push([1,"…"])), ключи "shelters" и "invincibility".
 */
object SheltersRepository {
    const val SOURCE_URL = "https://online.poltava.ua/map/near"

    /** null — портал недоступен или страница не разобрана (тогда остаётся кэш). */
    suspend fun load(): List<Shelter>? = withContext(Dispatchers.IO) {
        val html = runCatching {
            httpRequest(SOURCE_URL, accept = "text/html", readTimeoutMs = 30_000)
        }.getOrNull() ?: return@withContext null
        runCatching { parse(html) }.getOrNull()?.takeIf { list -> list.any { !it.point } }
    }

    internal fun parse(html: String): List<Shelter> {
        val flight = flightData(html)
        // Если формат страницы изменится и данные окажутся прямо в HTML — пробуем и так.
        val text = if (flight.contains("\"shelters\":[")) flight else html.replace("\\\"", "\"")
        val shelters = arrayAfter(text, "shelters")?.let { JSONArray(it) } ?: JSONArray()
        val points = arrayAfter(text, "invincibility")?.let { JSONArray(it) } ?: JSONArray()

        val result = ArrayList<Shelter>(shelters.length() + points.length())
        for (i in 0 until shelters.length()) {
            val o = shelters.optJSONObject(i) ?: continue
            val lat = o.optDouble("lat")
            val lon = o.optDouble("lng")
            if (lat.isNaN() || lon.isNaN()) continue
            val settlement = o.optString("settlement").trim()
            val addr = o.optString("addr").trim()
            result += Shelter(
                id = o.optString("id"),
                lat = lat,
                lon = lon,
                point = false,
                title = o.optString("institution").trim(),
                address = if (settlement.isEmpty() || settlement == "Полтава") addr else "с. $settlement, $addr",
                capacity = o.optInt("capacity", 0).takeIf { it > 0 },
                kind = o.optString("kind").trim(),
                access = o.optString("access").trim(),
                readiness = o.optString("readiness").trim(),
                lowMobility = o.optBoolean("lowMobility", false),
                amenities = ""
            )
        }
        for (i in 0 until points.length()) {
            val o = points.optJSONObject(i) ?: continue
            val lat = o.optDouble("lat")
            val lon = o.optDouble("lng")
            if (lat.isNaN() || lon.isNaN()) continue
            result += Shelter(
                id = "p_" + o.optString("id"),
                lat = lat,
                lon = lon,
                point = true,
                title = o.optString("name").trim(),
                address = o.optString("address").trim().replace(Regex("""^місто\s+Полтава\s*,\s*"""), ""),
                capacity = o.optInt("capacity", 0).takeIf { it > 0 },
                kind = "",
                access = o.optString("hours").trim(),
                readiness = "",
                lowMobility = o.optString("amenities").contains("Пандус", ignoreCase = true),
                amenities = o.optString("amenities").trim()
            )
        }
        return result.distinctBy { it.id }
    }

    /**
     * Склеивает строки self.__next_f.push([1,"…"]) — это JSON-строки, их раскодирует JSONTokener.
     * Строка читается посимвольно: регулярное выражение на сотнях килобайт может переполнить стек.
     */
    internal fun flightData(html: String): String {
        val marker = "self.__next_f.push([1,\""
        val out = StringBuilder()
        var from = 0
        while (true) {
            val start = html.indexOf(marker, from)
            if (start < 0) break
            var i = start + marker.length
            val raw = StringBuilder()
            var escaped = false
            while (i < html.length) {
                val ch = html[i]
                if (escaped) {
                    raw.append(ch); escaped = false
                } else if (ch == '\\') {
                    raw.append(ch); escaped = true
                } else if (ch == '"') {
                    break
                } else {
                    raw.append(ch)
                }
                i++
            }
            val decoded = runCatching { JSONTokener("\"" + raw + "\"").nextValue() as? String }.getOrNull()
            if (decoded != null) out.append(decoded)
            from = i + 1
        }
        return out.toString()
    }

    /** JSON-массив сразу после "key":[ — с учётом скобок внутри строк. */
    internal fun arrayAfter(text: String, key: String): String? {
        val marker = "\"$key\":["
        val start = text.indexOf(marker)
        if (start < 0) return null
        val open = start + marker.length - 1
        var depth = 0
        var inString = false
        var escaped = false
        for (k in open until text.length) {
            val ch = text[k]
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '[', '{' -> depth++
                ']', '}' -> {
                    depth--
                    if (depth == 0) return text.substring(open, k + 1)
                }
            }
        }
        return null
    }
}

/** Кэш на устройстве: показывается сразу (и без интернета), обновляется не чаще раза в сутки. */
object SheltersSync {
    private const val K_DATA = "shelters_v2"
    private const val K_AT = "shelters_v2_at"
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    fun cached(storage: RitmStorage): List<Shelter> =
        runCatching { decode(storage.prefs.getString(K_DATA, null)) }.getOrDefault(emptyList())

    fun isStale(storage: RitmStorage): Boolean =
        System.currentTimeMillis() - storage.prefs.getLong(K_AT, 0L) > MAX_AGE_MS

    /** Свежий список, кэш (если он ещё актуален) или null при ошибке загрузки. */
    suspend fun refresh(storage: RitmStorage, force: Boolean = false): List<Shelter>? {
        if (!force && !isStale(storage)) return cached(storage)
        val list = SheltersRepository.load() ?: return null
        storage.prefs.edit()
            .putString(K_DATA, encode(list).toString())
            .putLong(K_AT, System.currentTimeMillis())
            .apply()
        return list
    }

    /** Тот же компактный формат идёт и в кэш, и в карту (JS). */
    fun encode(list: List<Shelter>): JSONArray = JSONArray().apply {
        list.forEach { s ->
            put(JSONObject().apply {
                put("i", s.id)
                put("la", s.lat)
                put("lo", s.lon)
                put("p", if (s.point) 1 else 0)
                put("t", s.title)
                put("a", s.address)
                s.capacity?.let { put("c", it) }
                put("k", s.kind)
                put("ac", s.access)
                put("r", s.readiness)
                put("m", if (s.lowMobility) 1 else 0)
                put("am", s.amenities)
                put("s", s.status.ordinal)
            })
        }
    }

    private fun decode(raw: String?): List<Shelter> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Shelter(
                id = o.optString("i"),
                lat = o.getDouble("la"),
                lon = o.getDouble("lo"),
                point = o.optInt("p") == 1,
                title = o.optString("t"),
                address = o.optString("a"),
                capacity = o.optInt("c", 0).takeIf { it > 0 },
                kind = o.optString("k"),
                access = o.optString("ac"),
                readiness = o.optString("r"),
                lowMobility = o.optInt("m") == 1,
                amenities = o.optString("am")
            )
        }
    }
}

/** Карточка на вкладке «Город»: сколько укрытий, кнопки «Ближайшее укрытие» и «Карта». */
@Composable
fun ShelterCard(
    shelters: List<Shelter>,
    loading: Boolean,
    failed: Boolean,
    onOpenMap: (locate: Boolean) -> Unit,
    lang: AppLanguage
) {
    val c = LocalRitmColors.current
    val count = shelters.count { !it.point }
    val open = shelters.count { !it.point && it.status == ShelterStatus.OPEN }
    val points = shelters.count { it.point }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(RitmIcon.PIN, lang.tr("Укрытия Полтавы", "Укриття Полтави", "Poltava shelters", "Schutzräume in Poltawa", "ポルタヴァの避難所", "ملاجئ بولتافا", "מקלטים בפולטבה"))
        Spacer(Modifier.height(8.dp))
        val status = when {
            count > 0 -> lang.tr("Укрытий: $count · всегда открыты: $open", "Укриттів: $count · відкриті постійно: $open", "Shelters: $count · always open: $open", "Schutzräume: $count · immer offen: $open", "避難所: $count · 常時開放: $open", "الملاجئ: $count · مفتوحة دائمًا: $open", "מקלטים: $count · פתוחים תמיד: $open")
            loading -> lang.tr("Загружаю укрытия…", "Завантажую укриття…", "Loading shelters…", "Schutzräume werden geladen…", "避難所を読み込み中…", "جارٍ تحميل الملاجئ…", "טוען מקלטים…")
            failed -> lang.tr("Не удалось загрузить. Попробуем позже.", "Не вдалося завантажити. Спробуємо пізніше.", "Couldn't load. We'll try again later.", "Laden fehlgeschlagen. Wir versuchen es später erneut.", "読み込めませんでした。後で再試行します。", "تعذّر التحميل. سنحاول لاحقًا.", "הטעינה נכשלה. ננסה שוב מאוחר יותר.")
            else -> lang.tr("Список укрытий пока пуст", "Список укриттів поки порожній", "The shelter list is empty for now", "Die Liste der Schutzräume ist noch leer", "避難所リストはまだ空です", "قائمة الملاجئ فارغة حاليًا", "רשימת המקלטים ריקה כרגע")
        }
        Text(status, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        if (points > 0) {
            Text(
                lang.tr("Пунктов несокрушимости: $points", "Пунктів незламності: $points", "Invincibility Points: $points", "Unbezwingbarkeitspunkte: $points", "不屈の拠点: $points", "نقاط الصمود: $points", "נקודות חוסן: $points"),
                color = c.textSecondary,
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            lang.tr("Реестр ГСЧС, данные портала «Полтава Цифрова». Список хранится в телефоне и работает без интернета.", "Реєстр ДСНС, дані порталу «Полтава Цифрова». Список зберігається в телефоні й працює без інтернету.", "State Emergency Service registry, «Poltava Tsyfrova» portal data. The list is stored on the phone and works offline.", "Register des Katastrophenschutzes, Daten des Portals «Poltawa Zyfrowa». Die Liste ist auf dem Handy gespeichert und funktioniert offline.", "国家非常事態庁の登録、ポータル「ポルタヴァ・ツィフローヴァ」のデータ。リストは端末に保存され、オフラインでも使えます。", "سجل خدمة الطوارئ، بيانات بوابة «بولتافا الرقمية». القائمة محفوظة على الهاتف وتعمل دون إنترنت.", "מרשם שירות החירום, נתוני הפורטל «פולטבה דיגיטלית». הרשימה שמורה בטלפון ועובדת בלי אינטרנט."),
            color = c.textSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        if (count > 0) {
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { onOpenMap(true) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A), contentColor = Color.White)
            ) {
                Text(lang.tr("Ближайшее укрытие", "Найближче укриття", "Nearest shelter", "Nächster Schutzraum", "最寄りの避難所", "أقرب ملجأ", "המקלט הקרוב"), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = { onOpenMap(false) },
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(lang.tr("Все укрытия на карте", "Усі укриття на карті", "All shelters on the map", "Alle Schutzräume auf der Karte", "すべての避難所を地図で", "كل الملاجئ على الخريطة", "כל המקלטים במפה"), color = c.textPrimary, fontSize = 14.sp)
            }
        }
    }
}

/** Фильтр меток на карте. */
private enum class ShelterFilter { ALL, OPEN }

/** Окно с картой укрытий: фильтры, пункты незламності, «где я» и три ближайших укрытия. */
@Composable
fun ShelterMapOverlay(shelters: List<Shelter>, autoLocate: Boolean, onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    BackHandler(onBack = onClose)

    val html = remember(shelters, lang) { shelterMapHtml(shelters, lang) }
    val holder = remember { ShelterMapHolder() }
    var filter by remember { mutableStateOf(ShelterFilter.ALL) }
    var showPoints by remember { mutableStateOf(true) }
    var locating by remember { mutableStateOf(false) }
    var locationError by remember { mutableStateOf<String?>(null) }

    val noLocation = lang.tr("Не удалось определить место. Включите геолокацию.", "Не вдалося визначити місце. Увімкніть геолокацію.", "Couldn't find your location. Turn on location services.", "Standort konnte nicht ermittelt werden. Standortdienste einschalten.", "現在地を特定できません。位置情報をオンにしてください。", "تعذّر تحديد موقعك. فعّل خدمة الموقع.", "לא הצלחנו לאתר את המיקום. הפעילו שירותי מיקום.")
    val noPermission = lang.tr("Нет доступа к геолокации — найдите себя на карте вручную.", "Немає доступу до геолокації — знайдіть себе на карті вручну.", "No location access — find yourself on the map manually.", "Kein Standortzugriff — finde dich manuell auf der Karte.", "位置情報にアクセスできません。地図で手動で探してください。", "لا وصول إلى الموقع — ابحث عن نفسك على الخريطة يدويًا.", "אין גישה למיקום — מצאו את עצמכם במפה ידנית.")

    fun locateNow() {
        locating = true
        locationError = null
        requestCurrentLocation(context) { loc ->
            locating = false
            if (loc == null) {
                locationError = noLocation
            } else {
                holder.run("window.ritmShowMe(${loc.latitude}, ${loc.longitude}, ${loc.accuracy.toDouble()})")
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.any { it }) locateNow() else locationError = noPermission
    }

    fun locate() {
        if (hasLocationPermission(context)) {
            locateNow()
        } else {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    LaunchedEffect(Unit) { if (autoLocate) locate() }
    LaunchedEffect(filter, showPoints) {
        holder.run("window.ritmFilter(${filter == ShelterFilter.OPEN}, $showPoints)")
    }

    val outerInteraction = remember { MutableInteractionSource() }
    val innerInteraction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(28.dp)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(interactionSource = outerInteraction, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .clip(shape)
                .background(c.bgBrush)
                .border(1.dp, ritmTint(0.18f), shape)
                .clickable(interactionSource = innerInteraction, indication = null, onClick = {})
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        lang.tr("Укрытия Полтавы", "Укриття Полтави", "Poltava shelters", "Schutzräume in Poltawa", "ポルタヴァの避難所", "ملاجئ بولتافا", "מקלטים בפולטבה"),
                        color = c.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        lang.tr("Реестр ГСЧС · «Полтава Цифрова»", "Реєстр ДСНС · «Полтава Цифрова»", "State Emergency Service · «Poltava Tsyfrova»", "Katastrophenschutz · «Poltawa Zyfrowa»", "国家非常事態庁 · 「ポルタヴァ・ツィフローヴァ」", "خدمة الطوارئ · «بولتافا الرقمية»", "שירות החירום · «פולטבה דיגיטלית»"),
                        color = c.textSecondary,
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                CircleCloseButton(onClick = onClose)
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Chip(
                    text = lang.tr("Все укрытия", "Усі укриття", "All shelters", "Alle Schutzräume", "すべての避難所", "كل الملاجئ", "כל המקלטים"),
                    selected = filter == ShelterFilter.ALL,
                    onClick = { filter = ShelterFilter.ALL }
                )
                Chip(
                    text = lang.tr("Всегда открытые", "Відкриті постійно", "Always open", "Immer offen", "常時開放", "مفتوحة دائمًا", "פתוחים תמיד"),
                    selected = filter == ShelterFilter.OPEN,
                    onClick = { filter = ShelterFilter.OPEN }
                )
                Chip(
                    text = lang.tr("⚡ Пункты несокрушимости", "⚡ Пункти незламності", "⚡ Invincibility Points", "⚡ Unbezwingbarkeitspunkte", "⚡ 不屈の拠点", "⚡ نقاط الصمود", "⚡ נקודות חוסן"),
                    selected = showPoints,
                    onClick = { showPoints = !showPoints }
                )
            }

            Row(
                Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(Color(0xFF16A34A))
                Spacer(Modifier.width(4.dp))
                Text(lang.tr("открыто", "відкрите", "open", "offen", "開放", "مفتوح", "פתוח"), color = c.textSecondary, fontSize = 11.sp)
                Spacer(Modifier.width(10.dp))
                LegendDot(Color(0xFFF59E0B))
                Spacer(Modifier.width(4.dp))
                Text(lang.tr("ограничено", "обмежено", "limited", "eingeschränkt", "制限あり", "محدود", "מוגבל"), color = c.textSecondary, fontSize = 11.sp)
                Spacer(Modifier.width(10.dp))
                LegendDot(Color(0xFF9CA3AF))
                Spacer(Modifier.width(4.dp))
                Text(lang.tr("не готово", "не готове", "not ready", "nicht bereit", "準備中", "غير جاهز", "לא מוכן"), color = c.textSecondary, fontSize = 11.sp)
                Spacer(Modifier.width(10.dp))
                LegendDot(Color(0xFF2563EB))
                Spacer(Modifier.width(4.dp))
                Text(lang.tr("пункт", "пункт", "point", "Punkt", "拠点", "نقطة", "נקודה"), color = c.textSecondary, fontSize = 11.sp)
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.dp, ritmTint(0.18f), RoundedCornerShape(20.dp))
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String?) {
                                    holder.ready(view)
                                }

                                // Ссылки «Маршрут» открываются в картах телефона, а не внутри карты.
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                                    return true
                                }
                            }
                            loadDataWithBaseURL("https://ritm.app/", html, "text/html", "utf-8", null)
                        }
                    }
                )
            }

            Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp)) {
                locationError?.let {
                    Text(it, color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
                }
                Button(
                    onClick = { locate() },
                    enabled = !locating,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A), contentColor = Color.White)
                ) {
                    Text(
                        when {
                            locating -> lang.tr("Определяю, где вы…", "Визначаю, де ви…", "Finding your location…", "Standort wird ermittelt…", "現在地を確認中…", "جارٍ تحديد موقعك…", "מאתר את מיקומכם…")
                            else -> lang.tr("Где я? Ближайшие укрытия", "Де я? Найближчі укриття", "Where am I? Nearest shelters", "Wo bin ich? Nächste Schutzräume", "現在地は？最寄りの避難所", "أين أنا؟ أقرب الملاجئ", "איפה אני? המקלטים הקרובים")
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}

/** Держит WebView карты; команды до загрузки страницы откладываются и выполняются после неё. */
private class ShelterMapHolder {
    private var view: WebView? = null
    private val pending = ArrayList<String>()

    fun ready(webView: WebView) {
        view = webView
        pending.forEach { webView.evaluateJavascript(it, null) }
        pending.clear()
    }

    fun run(js: String) {
        val v = view
        if (v == null) pending += js else v.evaluateJavascript(js, null)
    }
}

internal fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/**
 * Текущее место одним запросом: свежая последняя точка (до 2 минут) сразу, иначе — новый замер.
 * Ответ приходит в главном потоке; null — геолокация выключена или не ответила за 15 секунд.
 */
@SuppressLint("MissingPermission")
internal fun requestCurrentLocation(context: Context, onResult: (Location?) -> Unit) {
    if (!hasLocationPermission(context)) { onResult(null); return }
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    if (lm == null) { onResult(null); return }
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    if (providers.isEmpty()) { onResult(null); return }

    val recent = providers
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .filter { System.currentTimeMillis() - it.time < 2 * 60 * 1000L }
        .minByOrNull { it.accuracy }
    if (recent != null) { onResult(recent); return }

    val handler = android.os.Handler(Looper.getMainLooper())
    var done = false
    fun finish(loc: Location?) {
        if (done) return
        done = true
        onResult(loc)
    }
    // Сеть отвечает быстрее GPS — спрашиваем её первой, если включена.
    val provider = if (LocationManager.NETWORK_PROVIDER in providers) LocationManager.NETWORK_PROVIDER else providers.first()
    if (Build.VERSION.SDK_INT >= 30) {
        runCatching {
            lm.getCurrentLocation(provider, null, ContextCompat.getMainExecutor(context)) { finish(it) }
        }.onFailure { finish(null) }
    } else {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) = finish(location)
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }
        @Suppress("DEPRECATION")
        runCatching { lm.requestSingleUpdate(provider, listener, Looper.getMainLooper()) }.onFailure { finish(null) }
        handler.postDelayed({ lm.removeUpdates(listener) }, 16_000)
    }
    // Последняя известная точка любого возраста лучше, чем ничего.
    handler.postDelayed({
        finish(
            providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        )
    }, 15_000)
}

/** Перевод значений реестра (они на украинском) для остальных языков и краткие формы для украинского. */
private fun shelterDictionary(lang: AppLanguage): JSONObject = JSONObject().apply {
    // Значения реестра ДСНС в одном порядке: ключ — исходный текст, далее перевод на язык интерфейса.
    val keys = listOf(
        "Постійно відчинене для населення",
        "Відчинене для населення лише у разі оповіщення",
        "Для населення у робочий час",
        "Лише для працівників у робочий час",
        "Безперешкодний доступ не забезпечено",
        "Сховище",
        "Найпростіше укриття",
        "Протирадіаційне укриття",
        "Споруда подвійного призначення із захисними властивостями протирадіаційного укриття",
        "Рекомендоване до укриття",
        "Готова",
        "Обмежено готова",
        "Не готова",
        "Не рекомендоване до укриття"
    )
    val values: List<String?> = when (lang) {
        AppLanguage.UK -> listOf(
            "Відчинене постійно", "Відчиняють під час тривоги", null, null, null, null, null, null,
            "Споруда подвійного призначення (ПРУ)", null, null, null, null, null
        )
        AppLanguage.RU -> listOf(
            "Открыто постоянно", "Открывают во время тревоги", "Для всех в рабочее время",
            "Только для работников в рабочее время", "Свободный доступ не обеспечен", "Убежище",
            "Простейшее укрытие", "Противорадиационное укрытие", "Сооружение двойного назначения (ПРУ)",
            "Рекомендовано", "Готово", "Частично готово", "Не готово", "Не рекомендовано"
        )
        AppLanguage.EN -> listOf(
            "Always open", "Opened during alerts", "Open to all during working hours",
            "Staff only during working hours", "Not step-free", "Bomb shelter",
            "Basic shelter", "Radiation shelter", "Dual-use building (radiation shelter)",
            "Recommended", "Ready", "Partly ready", "Not ready", "Not recommended"
        )
        AppLanguage.DE -> listOf(
            "Immer geöffnet", "Bei Alarm geöffnet", "Für alle während der Arbeitszeit",
            "Nur für Mitarbeitende während der Arbeitszeit", "Nicht barrierefrei", "Bunker",
            "Einfacher Schutzraum", "Strahlenschutzraum", "Mehrzweckgebäude (Strahlenschutz)",
            "Empfohlen", "Bereit", "Teilweise bereit", "Nicht bereit", "Nicht empfohlen"
        )
        AppLanguage.JA -> listOf(
            "常時開放", "警報時に開放", "勤務時間中は誰でも利用可",
            "勤務時間中は職員のみ", "バリアフリー非対応", "シェルター",
            "簡易避難所", "放射線防護避難所", "多目的施設（放射線防護）",
            "推奨", "準備完了", "一部準備完了", "準備中", "非推奨"
        )
        AppLanguage.AR -> listOf(
            "مفتوح دائمًا", "يُفتح أثناء الإنذار", "للجميع في ساعات العمل",
            "للموظفين فقط في ساعات العمل", "غير مُيسّر للكراسي المتحركة", "ملجأ محصّن",
            "ملجأ بسيط", "ملجأ مضاد للإشعاع", "مبنى مزدوج الاستخدام (مضاد للإشعاع)",
            "موصى به", "جاهز", "جاهز جزئيًا", "غير جاهز", "غير موصى به"
        )
        AppLanguage.HE -> listOf(
            "פתוח תמיד", "נפתח בזמן אזעקה", "לכולם בשעות העבודה",
            "לעובדים בלבד בשעות העבודה", "לא נגיש", "מקלט מבוצר",
            "מחסה בסיסי", "מקלט נגד קרינה", "מבנה דו־תכליתי (מוגן קרינה)",
            "מומלץ", "מוכן", "מוכן חלקית", "לא מוכן", "לא מומלץ"
        )
    }
    keys.zip(values).forEach { (k, v) -> if (v != null) put(k, v) }
}

/** HTML-страница карты: метки по статусу, пункты незламності, «где я» и ближайшие укрытия. */
private fun shelterMapHtml(shelters: List<Shelter>, lang: AppLanguage): String {
    // JSON — корректный JS; «</» экранируем, чтобы строка не закрыла тег <script>.
    val data = SheltersSync.encode(shelters).toString().replace("</", "<\\/")
    val labels = JSONObject().apply {
        put("shelter", lang.tr("Укрытие", "Укриття", "Shelter", "Schutzraum", "避難所", "ملجأ", "מקלט"))
        put("point", lang.tr("Пункт несокрушимости", "Пункт незламності", "Invincibility Point", "Unbezwingbarkeitspunkt", "不屈の拠点", "نقطة صمود", "נקודת חוסן"))
        put("capacity", lang.tr("Вместимость", "Місткість", "Capacity", "Kapazität", "収容人数", "السعة", "קיבולת"))
        put("people", lang.tr("чел.", "осіб", "people", "Pers.", "人", "شخص", "אנשים"))
        put("hours", lang.tr("Работает", "Працює", "Hours", "Geöffnet", "営業時間", "ساعات العمل", "שעות"))
        put("route", lang.tr("Маршрут пешком", "Маршрут пішки", "Walking route", "Fußweg", "徒歩ルート", "مسار سيرًا", "מסלול הליכה"))
        put("lowMob", lang.tr("Доступно для маломобильных", "Доступне для маломобільних", "Wheelchair accessible", "Barrierefrei", "バリアフリー", "مُيسّر لذوي الإعاقة", "נגיש לבעלי מוגבלויות"))
        put("me", lang.tr("Вы здесь", "Ви тут", "You are here", "Du bist hier", "現在地", "أنت هنا", "אתם כאן"))
        put("nearest", lang.tr("Ближайшие укрытия", "Найближчі укриття", "Nearest shelters", "Nächste Schutzräume", "最寄りの避難所", "أقرب الملاجئ", "המקלטים הקרובים"))
        put("walk", lang.tr("мин пешком", "хв пішки", "min walk", "Min. zu Fuß", "分（徒歩）", "د سيرًا", "דק׳ הליכה"))
        put("m", lang.tr("м", "м", "m", "m", "m", "م", "מ׳"))
        put("km", lang.tr("км", "км", "km", "km", "km", "كم", "ק״מ"))
        put("far", lang.tr("Вы далеко от Полтавы — укрытий рядом в списке нет.", "Ви далеко від Полтави — укриттів поруч у списку немає.", "You are far from Poltava — no shelters nearby in the list.", "Du bist weit von Poltawa entfernt — keine Schutzräume in der Nähe.", "ポルタヴァから離れています。近くの避難所はリストにありません。", "أنت بعيد عن بولتافا — لا ملاجئ قريبة في القائمة.", "אתם רחוקים מפולטבה — אין מקלטים קרובים ברשימה."))
        put("tr", shelterDictionary(lang))
    }.toString()
    return """<!doctype html>
<html><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>
  html, body { height: 100%; margin: 0; background: #e5e7eb; }
  #map { position: absolute !important; top: 0; left: 0; right: 0; bottom: 0; background: #e5e7eb; }
  .p { font: 14px/1.35 sans-serif; min-width: 200px; }
  .p b { font-size: 15px; }
  .p .muted { color: #6b7280; font-size: 12px; }
  .p a, #near a { display: inline-block; margin-top: 8px; padding: 6px 12px; border-radius: 10px;
         background: #16a34a; color: #fff !important; text-decoration: none; font-weight: 600; }
  .pt { width: 24px; height: 24px; border-radius: 50%; background: #2563eb; border: 2px solid #fff; box-sizing: border-box;
        color: #fff; font: 700 13px/20px sans-serif; text-align: center; box-shadow: 0 1px 4px rgba(0,0,0,.45); }
  .me { width: 18px; height: 18px; border-radius: 50%; background: #2563eb; border: 3px solid #fff; box-sizing: border-box;
        box-shadow: 0 0 0 6px rgba(37,99,235,.25); }
  #near { position: absolute; z-index: 1000; left: 8px; right: 8px; bottom: 8px; display: none; max-height: 45%; overflow: auto;
          background: rgba(255,255,255,.97); border-radius: 14px; padding: 10px 12px; box-shadow: 0 2px 10px rgba(0,0,0,.3);
          font: 13px/1.35 sans-serif; color: #111827; }
  #near .row { padding: 6px 0; border-top: 1px solid #e5e7eb; }
  #near .row:first-of-type { border-top: 0; }
  #near .d { font-weight: 700; color: #16a34a; }
  #near .x { float: right; font-size: 18px; line-height: 18px; color: #6b7280; padding: 0 4px; }
</style>
</head><body><div id="map"></div><div id="near"></div>
<script>
var data = __DATA__;
var t = __LABELS__;
function tr(s) { return (s && t.tr[s]) || s || ''; }
function esc(s) {
  return String(s).replace(/[&<>"]/g, function (ch) {
    return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[ch];
  });
}
var map = L.map('map', { zoomControl: true }).setView([49.5883, 34.5514], 13);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
  maxZoom: 19, attribution: '&copy; OpenStreetMap · ДСНС · online.poltava.ua'
}).addTo(map);

/* WebView мог получить размер уже после создания карты — пересчитываем размер. */
function fixSize() {
  try {
    var m = document.getElementById('map');
    if (m.clientHeight === 0 && innerHeight > 0) {
      m.style.position = 'absolute'; m.style.top = '0'; m.style.left = '0';
      m.style.width = innerWidth + 'px'; m.style.height = innerHeight + 'px';
    }
    map.invalidateSize(false);
  } catch (e) {}
}
window.addEventListener('resize', fixSize);
if (window.ResizeObserver) { new ResizeObserver(fixSize).observe(document.getElementById('map')); }
[100, 400, 1000, 2500].forEach(function (ms) { setTimeout(fixSize, ms); });
setInterval(function () { if (document.getElementById('map').clientHeight === 0) fixSize(); }, 1000);

var COLORS = ['#16a34a', '#f59e0b', '#9ca3af'];
function routeLink(s) {
  return 'https://www.google.com/maps/dir/?api=1&travelmode=walking&destination=' + s.la + ',' + s.lo;
}
function popup(s) {
  var h = '<div class="p"><b>' + esc(s.p ? t.point : tr(s.k) || t.shelter) + '</b>';
  if (s.t) h += '<br>' + esc(s.t);
  if (s.a) h += '<br><span class="muted">' + esc(s.a) + '</span>';
  if (s.p) {
    if (s.ac) h += '<br>' + t.hours + ': ' + esc(s.ac);
    if (s.am) h += '<br><span class="muted">' + esc(s.am) + '</span>';
  } else {
    if (s.ac) h += '<br>' + esc(tr(s.ac));
    if (s.r) h += '<br><span class="muted">' + esc(tr(s.r)) + '</span>';
    if (s.m) h += '<br>♿ ' + t.lowMob;
  }
  if (s.c) h += '<br>' + t.capacity + ': ' + s.c + ' ' + t.people;
  h += '<br><a href="' + routeLink(s) + '">' + t.route + '</a></div>';
  return h;
}

var shelterLayer = L.layerGroup().addTo(map);
var pointLayer = L.layerGroup().addTo(map);
var markers = [];
data.forEach(function (s) {
  var mk;
  if (s.p) {
    mk = L.marker([s.la, s.lo], { icon: L.divIcon({ className: '', iconSize: [24, 24], iconAnchor: [12, 12], html: '<div class="pt">⚡</div>' }) });
  } else {
    mk = L.circleMarker([s.la, s.lo], { radius: 8, color: '#ffffff', weight: 2, fillColor: COLORS[s.s] || COLORS[0], fillOpacity: 1 });
  }
  mk.bindPopup(popup(s));
  markers.push({ s: s, mk: mk });
});

var onlyOpen = false, withPoints = true, me = null, meMarker = null;
function visible(s) {
  if (s.p) return withPoints;
  return !onlyOpen || s.s === 0;
}
function redraw() {
  shelterLayer.clearLayers(); pointLayer.clearLayers();
  markers.forEach(function (x) {
    if (visible(x.s)) (x.s.p ? pointLayer : shelterLayer).addLayer(x.mk);
  });
  if (me) showNearest();
}
window.ritmFilter = function (open, points) { onlyOpen = !!open; withPoints = !!points; redraw(); };

function dist(aLat, aLon, bLat, bLon) {
  var R = 6371000, toRad = Math.PI / 180;
  var dLat = (bLat - aLat) * toRad, dLon = (bLon - aLon) * toRad;
  var x = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
          Math.cos(aLat * toRad) * Math.cos(bLat * toRad) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
  return 2 * R * Math.asin(Math.sqrt(x));
}
function fmtDist(d) { return d < 1000 ? Math.round(d / 10) * 10 + ' ' + t.m : (d / 1000).toFixed(1) + ' ' + t.km; }
/* Пешком ~4.5 км/ч, по улицам путь примерно в 1.3 раза длиннее прямой. */
function walkMin(d) { return Math.max(1, Math.round(d * 1.3 / 75)); }

function showNearest() {
  var box = document.getElementById('near');
  /* В ближайшие — только готовые и постоянно открытые укрытия; пункты — если включены. */
  var list = markers.filter(function (x) { return x.s.p ? withPoints : x.s.s === 0; })
    .map(function (x) { return { x: x, d: dist(me[0], me[1], x.s.la, x.s.lo) }; })
    .sort(function (a, b) { return a.d - b.d; });
  var shelters = list.filter(function (o) { return !o.x.s.p; }).slice(0, 3);
  var point = list.filter(function (o) { return o.x.s.p; })[0];
  var top = shelters.concat(point ? [point] : []);
  if (!top.length || top[0].d > 30000) {
    box.innerHTML = '<span class="x" onclick="hideNear()">×</span>' + esc(t.far);
    box.style.display = 'block';
    return;
  }
  var h = '<span class="x" onclick="hideNear()">×</span><b>' + esc(t.nearest) + '</b>';
  top.forEach(function (o, i) {
    var s = o.x.s;
    h += '<div class="row"><span class="d">' + fmtDist(o.d) + ' · ≈' + walkMin(o.d) + ' ' + t.walk + '</span><br>' +
      (s.p ? '⚡ ' + esc(t.point) + ': ' : '') + esc(s.t || tr(s.k) || t.shelter) +
      (s.a ? '<br><span style="color:#6b7280">' + esc(s.a) + '</span>' : '') +
      '<br><a href="' + routeLink(s) + '">' + t.route + '</a></div>';
  });
  box.innerHTML = h;
  box.style.display = 'block';
  var b = L.latLngBounds([me]);
  shelters.forEach(function (o) { b.extend([o.x.s.la, o.x.s.lo]); });
  map.fitBounds(b, { padding: [40, 40], maxZoom: 17 });
}
window.hideNear = function () { document.getElementById('near').style.display = 'none'; };

window.ritmShowMe = function (lat, lon, acc) {
  me = [lat, lon];
  if (meMarker) map.removeLayer(meMarker);
  meMarker = L.marker(me, { icon: L.divIcon({ className: '', iconSize: [18, 18], iconAnchor: [9, 9], html: '<div class="me"></div>' }), zIndexOffset: 2000 })
    .addTo(map).bindPopup(t.me);
  showNearest();
};

redraw();
</script>
</body></html>""".replace("__DATA__", data).replace("__LABELS__", labels)
}

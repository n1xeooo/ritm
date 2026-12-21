package com.nixeo.ritm

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Очередь отключений по адресу — тот же сервис, что «Пошук відключення за адресою» на сайте
 * АТ «Полтаваобленерго» (poe.pl.ua). Цепочка запросов:
 *  1) search-disconnection-cabinet.php {operation_type:"street", filial_id, city_id} — улицы города;
 *  2) то же с operation_type:"building" и street_id — дома улицы;
 *  3) disconnectinforesult-cabinet.php {cityid, streerid, house} — результат:
 *     gp_qnum_1 / gp_qnum_2 — очередь и подочередь ГПВ («3» и «1» → «3.1»).
 * Пустая очередь бывает, если в доме несколько подключений (разные подъезды/квартиры в разных
 * очередях) или дом не входит в графики почасовых отключений.
 */
object PoeAddressRepository {
    private const val BASE = "https://www.poe.pl.ua/customs/"
    const val SITE_URL = "https://www.poe.pl.ua/disconnection/poshuk-vidkliuchennia-za-osobovym-rakhunkom/"

    /** Полтавская объединённая филиал и «місто Полтава» в справочнике облэнерго. */
    private const val POLTAVA_FILIAL = "123"
    private const val POLTAVA_CITY = "11389"

    data class Item(val id: String, val name: String)

    sealed class Result {
        /** message — что сейчас по адресу («не зареєстровано перерв…» и т. п.). */
        data class Queue(val queue: String, val message: String) : Result()
        object SeveralConnections : Result()
        data class NoSchedule(val message: String) : Result()
    }

    @Volatile private var streetsCache: List<Item>? = null

    /** Улицы Полтавы (около тысячи); null — сайт облэнерго не ответил. */
    suspend fun streets(): List<Item>? {
        streetsCache?.let { return it }
        val list = post("search-disconnection-cabinet.php", JSONObject().apply {
            put("operation_type", "street")
            put("filial_id", POLTAVA_FILIAL)
            put("city_id", POLTAVA_CITY)
            put("street_id", "")
        })?.let { parseItems(it) } ?: return null
        val sorted = list.sortedBy { streetSortKey(it.name) }
        if (sorted.isNotEmpty()) streetsCache = sorted
        return sorted
    }

    suspend fun houses(streetId: String): List<Item>? =
        post("search-disconnection-cabinet.php", JSONObject().apply {
            put("operation_type", "building")
            put("filial_id", POLTAVA_FILIAL)
            put("city_id", POLTAVA_CITY)
            put("street_id", streetId)
        })?.let { body -> parseItems(body).sortedWith(compareBy({ houseNumber(it.name) }, { it.name })) }

    suspend fun lookup(streetId: String, house: String): Result? =
        post("disconnectinforesult-cabinet.php", JSONObject().apply {
            put("cityid", POLTAVA_CITY)
            put("streerid", streetId) // именно так, с опечаткой, ключ называется на сайте
            put("house", house)
        })?.let { parseResult(it) }

    private suspend fun post(endpoint: String, payload: JSONObject): String? = withContext(Dispatchers.IO) {
        runCatching {
            httpRequest(
                BASE + endpoint,
                method = "POST",
                form = "disconn=" + URLEncoder.encode(payload.toString(), "UTF-8"),
                readTimeoutMs = 20_000,
                headers = mapOf("X-Requested-With" to "XMLHttpRequest")
            )
        }.getOrNull()
    }

    internal fun parseItems(body: String): List<Item> {
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("instance_name").trim()
            val id = o.opt("instance_id")?.toString().orEmpty()
            if (name.isEmpty() || id.isEmpty() || name == "_") null else Item(id, name)
        }.distinctBy { it.id }
    }

    internal fun parseResult(body: String): Result? {
        val o = runCatching { JSONArray(body).optJSONObject(0) }.getOrNull() ?: return null
        val q1 = o.optString("gp_qnum_1").trim().takeUnless { it == "null" }.orEmpty()
        val q2 = o.optString("gp_qnum_2").trim().takeUnless { it == "null" }.orEmpty()
        val message = o.optString("fn_accident_message").trim().takeUnless { it == "null" }.orEmpty()
        val queue = "$q1.$q2"
        return when {
            q1.isNotEmpty() && q2.isNotEmpty() && queue in ALL_QUEUES -> Result.Queue(queue, message)
            message.contains("декілька підключень", ignoreCase = true) -> Result.SeveralConnections
            else -> Result.NoSchedule(o.optString("gav_message").trim().takeUnless { it == "null" }.orEmpty())
        }
    }

    /** «вул. Соборності» → «соборності»: сортировка и поиск без типа улицы. */
    internal fun streetSortKey(name: String): String =
        normalize(
            name.trim().lowercase()
                .replace(Regex("""^(вул|вулиця|просп|проспект|пров|провулок|пл|площа|бульв|бульвар|тупик|туп|проїзд|узвіз|майдан|шосе|м-н|мікрорайон)\.?\s+"""), "")
        )

    /**
     * Сравнение без учёта языка: «Соборности» (рус.) находит «Соборності» (укр.).
     * і, ї, ы → и; є, э, ё → е; ґ → г; апострофы и твёрдый знак убираются.
     */
    internal fun normalize(s: String): String {
        val out = StringBuilder(s.length)
        for (ch in s.lowercase().trim()) {
            when (ch) {
                'і', 'ї', 'ы' -> out.append('и')
                'є', 'э', 'ё' -> out.append('е')
                'ґ' -> out.append('г')
                '’', 'ʼ', '\'', '`', 'ъ' -> Unit
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    internal fun houseNumber(name: String): Int =
        Regex("""^\d+""").find(name.trim())?.value?.toIntOrNull() ?: Int.MAX_VALUE

    /** Улицы, подходящие под ввод: сначала начинающиеся с введённого, потом содержащие его. */
    fun filterStreets(all: List<Item>, query: String, limit: Int = 40): List<Item> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val key = { it: Item -> streetSortKey(it.name) }
        val starts = all.filter { key(it).startsWith(q) }
        val contains = all.filter { it !in starts && normalize(it.name).contains(q) }
        return (starts + contains).take(limit)
    }
}

/**
 * Окно «Найти очередь по адресу»: улица → дом → очередь. onFound получает очередь и короткую подпись
 * адреса (её можно сохранить как название места).
 */
@Composable
fun AddressQueueFinder(onFound: (queue: String, label: String) -> Unit, onClose: () -> Unit) {
    val overlayAnim = rememberOverlayAnim()
    @Suppress("NAME_SHADOWING") val onClose = overlayAnim.closing(onClose)
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var streets by remember { mutableStateOf<List<PoeAddressRepository.Item>?>(null) }
    var streetsFailed by remember { mutableStateOf(false) }
    var streetQuery by remember { mutableStateOf("") }
    var street by remember { mutableStateOf<PoeAddressRepository.Item?>(null) }
    var houses by remember { mutableStateOf<List<PoeAddressRepository.Item>?>(null) }
    var houseQuery by remember { mutableStateOf("") }
    var house by remember { mutableStateOf<PoeAddressRepository.Item?>(null) }
    var result by remember { mutableStateOf<PoeAddressRepository.Result?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val notResponding = t("Сайт облэнерго не отвечает. Проверьте интернет и попробуйте ещё раз.", "Сайт обленерго не відповідає. Перевірте інтернет і спробуйте ще раз.", "The utility website isn't responding. Check your connection and try again.", "Die Website des Netzbetreibers antwortet nicht. Prüfe die Verbindung und versuche es erneut.", "電力会社のサイトが応答しません。接続を確認して再試行してください。", "موقع شركة الكهرباء لا يستجيب. تحقق من الاتصال وحاول مجددًا.", "אתר חברת החשמל לא מגיב. בדקו את החיבור ונסו שוב.")

    fun loadStreets() {
        streetsFailed = false
        scope.launch {
            val list = PoeAddressRepository.streets()
            if (list.isNullOrEmpty()) streetsFailed = true else streets = list
        }
    }
    LaunchedEffect(Unit) { loadStreets() }

    fun pickStreet(item: PoeAddressRepository.Item) {
        street = item; house = null; result = null; houses = null; houseQuery = ""; error = null
        loading = true
        scope.launch {
            val list = PoeAddressRepository.houses(item.id)
            loading = false
            if (list == null) error = notResponding else houses = list
        }
    }

    fun pickHouse(item: PoeAddressRepository.Item) {
        val s = street ?: return
        house = item; result = null; error = null
        loading = true
        scope.launch {
            val r = PoeAddressRepository.lookup(s.id, item.name)
            loading = false
            if (r == null) error = notResponding else result = r
        }
    }

    // «Назад» поднимается на шаг вверх: результат → дома → улицы → закрыть.
    BackHandler {
        when {
            house != null -> { house = null; result = null }
            street != null -> { street = null; houses = null }
            else -> onClose()
        }
    }

    val outer = remember { MutableInteractionSource() }
    val inner = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(28.dp)

    Box(
        Modifier
            .fillMaxSize()
            .scrimIn(overlayAnim)
            .clickable(interactionSource = outer, indication = null, onClick = onClose)
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.9f)
                .expandIn(overlayAnim)
                .clip(shape)
                .background(c.bgBrush)
                .border(1.dp, ritmTint(0.18f), shape)
                .clickable(interactionSource = inner, indication = null, onClick = {})
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        t("Очередь по адресу", "Черга за адресою", "Group by address", "Gruppe nach Adresse", "住所からグループ", "المجموعة حسب العنوان", "קבוצה לפי כתובת"),
                        color = c.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        t("Полтава · данные «Полтаваоблэнерго»", "Полтава · дані «Полтаваобленерго»", "Poltava · Poltavaoblenergo data", "Poltawa · Daten von Poltawaoblenergo", "ポルタヴァ · ポルタヴァオブルエネルゴのデータ", "بولتافا · بيانات بولتافاأوبلإنيرغو", "פולטבה · נתוני פולטבהאובלאנרגו"),
                        color = c.textSecondary, fontSize = 13.sp
                    )
                }
                CircleCloseButton(onClick = onClose)
            }
            Spacer(Modifier.height(14.dp))

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = c.accent,
                unfocusedBorderColor = c.textSecondary.copy(alpha = 0.4f),
                focusedTextColor = c.textPrimary,
                unfocusedTextColor = c.textPrimary,
                focusedLabelColor = c.accent,
                unfocusedLabelColor = c.textSecondary
            )

            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val chosenStreet = street
                if (chosenStreet == null) {
                    // Шаг 1 — улица.
                    OutlinedTextField(
                        value = streetQuery,
                        onValueChange = { streetQuery = it },
                        label = { Text(t("Улица", "Вулиця", "Street", "Straße", "通り", "الشارع", "רחוב"), fontSize = 15.sp) },
                        placeholder = { Text(t("Например: Соборности", "Наприклад: Соборності", "For example: Sobornosti", "Zum Beispiel: Sobornosti", "例: Sobornosti", "مثال: Sobornosti", "לדוגמה: Sobornosti")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = fieldColors
                    )
                    when {
                        streetsFailed -> {
                            BigHint(notResponding)
                            LiveOutlinedButton(onClick = { loadStreets() }, shape = RoundedCornerShape(14.dp)) {
                                Text(t("Повторить", "Повторити", "Retry", "Erneut versuchen", "再試行", "إعادة المحاولة", "ניסיון חוזר"), color = c.textPrimary, fontSize = 15.sp)
                            }
                        }
                        streets == null -> BigHint(t("Загружаю список улиц…", "Завантажую список вулиць…", "Loading streets…", "Straßen werden geladen…", "通りを読み込み中…", "جارٍ تحميل الشوارع…", "טוען רחובות…"))
                        streetQuery.isBlank() -> BigHint(
                            t("Начните вводить название улицы — без «ул.» и «просп.». Можно по-русски или по-украински.", "Почніть вводити назву вулиці — без «вул.» і «просп.».", "Start typing the street name in Ukrainian or Russian, without «vul.» or «prosp.».", "Gib den Straßennamen auf Ukrainisch oder Russisch ein, ohne «vul.» oder «prosp.».", "通り名をウクライナ語またはロシア語で入力してください（«vul.»・«prosp.» は不要）。", "اكتب اسم الشارع بالأوكرانية أو الروسية، دون «vul.» أو «prosp.».", "הקלידו את שם הרחוב באוקראינית או ברוסית, בלי «vul.» או «prosp.».")
                        )
                        else -> {
                            val matches = PoeAddressRepository.filterStreets(streets.orEmpty(), streetQuery)
                            if (matches.isEmpty()) BigHint(t("Такой улицы не нашлось. Проверьте написание.", "Такої вулиці не знайшлося. Перевірте написання.", "No such street found. Check the spelling.", "Keine solche Straße gefunden. Prüfe die Schreibweise.", "通りが見つかりません。綴りを確認してください。", "لم يُعثر على الشارع. تحقق من الكتابة.", "הרחוב לא נמצא. בדקו את האיות."))
                            matches.forEach { item -> ChoiceRow(item.name) { pickStreet(item) } }
                        }
                    }
                } else {
                    // Выбранная улица — нажатие возвращает к выбору улицы.
                    ChoiceRow(chosenStreet.name, selected = true, hint = t("изменить", "змінити", "change", "ändern", "変更", "تغيير", "שינוי")) {
                        street = null; houses = null; house = null; result = null
                    }
                    val chosenHouse = house
                    if (chosenHouse == null) {
                        // Шаг 2 — дом.
                        OutlinedTextField(
                            value = houseQuery,
                            onValueChange = { houseQuery = it },
                            label = { Text(t("Номер дома", "Номер будинку", "House number", "Hausnummer", "番地", "رقم المنزل", "מספר בית"), fontSize = 15.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            modifier = Modifier.fillMaxWidth(),
                            colors = fieldColors
                        )
                        when {
                            error != null -> BigHint(error!!)
                            loading || houses == null -> BigHint(t("Загружаю дома…", "Завантажую будинки…", "Loading houses…", "Häuser werden geladen…", "番地を読み込み中…", "جارٍ تحميل المنازل…", "טוען בתים…"))
                            else -> {
                                val q = PoeAddressRepository.normalize(houseQuery)
                                val list = houses.orEmpty().filter { q.isEmpty() || PoeAddressRepository.normalize(it.name).startsWith(q) }.take(60)
                                if (list.isEmpty()) BigHint(t("Такого дома в списке нет.", "Такого будинку в списку немає.", "This house isn't on the list.", "Dieses Haus ist nicht in der Liste.", "この番地はリストにありません。", "هذا المنزل غير موجود في القائمة.", "הבית לא נמצא ברשימה."))
                                list.forEach { item -> ChoiceRow(item.name) { pickHouse(item) } }
                            }
                        }
                    } else {
                        ChoiceRow(t("Дом ", "Будинок ", "House ", "Haus ", "番地 ", "المنزل ", "בית ") + chosenHouse.name, selected = true, hint = t("изменить", "змінити", "change", "ändern", "変更", "تغيير", "שינוי")) {
                            house = null; result = null
                        }
                        Spacer(Modifier.height(6.dp))
                        when (val r = result) {
                            null -> BigHint(error ?: t("Узнаю очередь…", "Дізнаюся чергу…", "Looking up your group…", "Gruppe wird ermittelt…", "グループを確認中…", "جارٍ معرفة المجموعة…", "מאתר את הקבוצה…"))
                            is PoeAddressRepository.Result.Queue -> {
                                GlassCard(Modifier.fillMaxWidth(), raised = true) {
                                    Text(t("Ваша очередь", "Ваша черга", "Your group", "Deine Gruppe", "あなたのグループ", "مجموعتك", "הקבוצה שלכם"), color = c.textSecondary, fontSize = 15.sp)
                                    Text(r.queue, color = c.accent, fontSize = 44.sp, fontWeight = FontWeight.Bold)
                                    if (r.message.isNotBlank()) {
                                        Text(
                                            t("Сейчас по адресу: ", "Зараз за адресою: ", "At this address now: ", "Jetzt an dieser Adresse: ", "この住所の現在: ", "الآن في هذا العنوان: ", "כעת בכתובת: ") + r.message,
                                            color = c.textSecondary, fontSize = 14.sp, lineHeight = 19.sp
                                        )
                                    }
                                }
                                LiveButton(
                                    onClick = {
                                        val label = (shortStreet(chosenStreet.name) + ", " + chosenHouse.name).take(24)
                                        onFound(r.queue, label)
                                    },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.button, contentColor = c.onButton)
                                ) {
                                    Text(t("Выбрать очередь ", "Обрати чергу ", "Choose group ", "Gruppe wählen ", "グループを選択 ", "اختيار المجموعة ", "בחירת קבוצה ") + r.queue, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            PoeAddressRepository.Result.SeveralConnections -> {
                                BigHint(
                                    t("В этом доме несколько подключений — разные подъезды или квартиры могут быть в разных очередях. Точную очередь найдите по лицевому счёту на сайте облэнерго или в квитанции за свет.", "У цьому будинку кілька підключень — різні під'їзди чи квартири можуть бути в різних чергах. Точну чергу знайдіть за особовим рахунком на сайті обленерго або в квитанції за світло.", "This building has several connections — entrances or flats may be in different groups. Find your exact group by account number on the utility website or on your electricity bill.", "Dieses Haus hat mehrere Anschlüsse — Eingänge oder Wohnungen können in verschiedenen Gruppen sein. Die genaue Gruppe findest du über die Kundennummer auf der Website des Netzbetreibers oder auf der Stromrechnung.", "この建物には複数の接続があり、入口や部屋ごとにグループが異なる場合があります。正確なグループは電力会社のサイトで契約番号から、または電気料金の請求書で確認してください。", "في هذا المبنى عدة توصيلات — قد تكون المداخل أو الشقق في مجموعات مختلفة. اعرف مجموعتك بدقة برقم الحساب على موقع شركة الكهرباء أو في فاتورة الكهرباء.", "בבניין יש כמה חיבורים — כניסות או דירות עשויות להיות בקבוצות שונות. את הקבוצה המדויקת מצאו לפי מספר החשבון באתר חברת החשמל או בחשבון החשמל.")
                                )
                                LiveOutlinedButton(
                                    onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PoeAddressRepository.SITE_URL))) } },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text(t("Открыть поиск по лицевому счёту", "Відкрити пошук за особовим рахунком", "Open lookup by account number", "Suche nach Kundennummer öffnen", "契約番号で検索を開く", "فتح البحث برقم الحساب", "פתיחת חיפוש לפי מספר חשבון"), color = c.textPrimary, fontSize = 15.sp)
                                }
                            }
                            is PoeAddressRepository.Result.NoSchedule -> {
                                BigHint(
                                    t("Этот адрес не входит в графики почасовых отключений.", "Ця адреса не входить до графіків погодинних відключень.", "This address isn't included in hourly outage schedules.", "Diese Adresse ist nicht in den stündlichen Abschaltplänen enthalten.", "この住所は時間別停電スケジュールの対象外です。", "هذا العنوان غير مشمول بجداول الانقطاع بالساعة.", "כתובת זו אינה כלולה בלוחות ההפסקות השעתיים.") + if (r.message.isNotBlank()) "\n" + r.message else ""
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** «вул. Соборності» → «Соборності» для короткой подписи места. */
private fun shortStreet(name: String): String =
    name.trim().replace(Regex("""^(вул|просп|пров|пл|бульв|туп|м-н)\.\s*"""), "")

@Composable
private fun BigHint(text: String) {
    Text(
        text,
        color = LocalRitmColors.current.textSecondary,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
    )
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean = false, hint: String? = null, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .livePress(RoundedCornerShape(14.dp), onClick, rim = false)
            .background(if (selected) c.accent.copy(alpha = 0.16f) else ritmTint(0.06f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            color = if (selected) c.accent else c.textPrimary,
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (hint != null) {
            Spacer(Modifier.width(8.dp))
            Text(hint, color = c.textSecondary, fontSize = 13.sp)
        }
    }
}

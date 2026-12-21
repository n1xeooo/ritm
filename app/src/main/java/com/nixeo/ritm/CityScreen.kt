package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.em
import androidx.compose.foundation.horizontalScroll
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import java.time.LocalTime
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Цветной кружок уровня опасности (красный/жёлтый) с обводкой, чтобы был виден на любом фоне. */
@Composable
fun AlertLevelDot(level: AlertLevel, outline: Color, modifier: Modifier = Modifier) {
    val fill = if (level == AlertLevel.YELLOW) Color(0xFFFACC15) else Color(0xFFEF4444)
    Box(
        modifier
            .clip(CircleShape)
            .background(fill)
            .border(1.5.dp, outline, CircleShape)
    )
}

/**
 * Полоса тревоги сверху: «У місті оголошено повітряну тривогу, ● червоний рівень небезпеки.
 * Пройдіть у найближче укриття.» Бежит всегда: текст повторяется по кругу, поэтому он длиннее
 * экрана на любом телефоне (бегущая строка в Compose движется, только если текст не помещается).
 */
@Composable
fun AlertTicker(state: AlertState, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val yellow = state.level == AlertLevel.YELLOW
    val background = if (yellow) c.warning else c.danger
    val textColor = if (yellow) Color.Black else Color.White

    val prefix = buildString {
        if (state.test) append(lang.tr("ТЕСТ · ", "ТЕСТ · ", "TEST · ", "TEST · ", "テスト · ", "اختبار · ", "בדיקה · "))
        append(AlertTexts.announced(state.kindCode, lang)).append(", ")
    }
    val rest = " " + AlertTexts.level(state.level, lang) + ". " + AlertTexts.advice(lang)
    val spoken = prefix + rest.trim()

    val text = buildAnnotatedString {
        repeat(4) {
            append(prefix)
            appendInlineContent("dot", "●")
            append(rest)
            append("     •     ")
        }
    }
    val inline = mapOf(
        "dot" to InlineTextContent(Placeholder(13.sp, 13.sp, PlaceholderVerticalAlign.Center)) {
            AlertLevelDot(state.level, outline = textColor, modifier = Modifier.fillMaxSize())
        }
    )

    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.livePress(RoundedCornerShape(14.dp), onClick, rim = false) else Modifier.clip(RoundedCornerShape(14.dp)))
            .background(background.copy(alpha = 0.95f))
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(RitmIcon.WARNING, textColor, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            inlineContent = inline,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier
                .weight(1f)
                .basicMarquee(
                    iterations = Int.MAX_VALUE,
                    initialDelayMillis = 0,
                    repeatDelayMillis = 0
                )
        )
    }
}

/** Вкладка «Город»: тревоги, укрытия, кино. */
@Composable
fun CityScreen(
    vm: RitmViewModel,
    onOpenShelterMap: (locate: Boolean) -> Unit,
    onOpenCinema: () -> Unit,
    onOpenTransport: () -> Unit,
) {
    val lang = LocalRitmStrings.current.lang
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Энергосистема: сообщения Укренерго (обновляются при открытии вкладки, не чаще раза в 15 мин).
        androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshGrid() }
        // Заголовок раздела, как «Discover» в Aura.
        AuraSectionTitle(
            lang.tr("Город", "Місто"),
            lang.tr("Тревоги, энергосистема, транспорт и кино", "Тривоги, енергосистема, транспорт і кіно")
        )
        // Карточки — в порядке, который выбран в настройках («Порядок плиток»).
        vm.cardOrder(OrderArea.CITY).forEach { id ->
            androidx.compose.runtime.key(id) {
                when (id) {
                    "alert" -> AlertCard(
                        state = vm.shownAlert, lang = lang, onFindShelter = { onOpenShelterMap(true) },
                        shelters = vm.shelters, onOpenShelterMap = { onOpenShelterMap(false) }
                    )
                    "grid" -> GridCard(allPosts = vm.gridPosts, loading = vm.gridLoading, lang = lang, checked = vm.gridChecked)
                    "transport" -> TransportSummaryCard(repository = vm.gpsRepository, onOpen = onOpenTransport, lang = lang)
                    "cinema" -> CinemaSummaryCard(days = vm.cinema, failed = vm.cinemaFailed, onOpen = onOpenCinema, lang = lang)
                }
            }
        }
    }
}

/** Компактная карточка кино: сколько фильмов сегодня и ближайший сеанс. Нажатие открывает окно с расписанием. */
@Composable
private fun CinemaSummaryCard(
    days: Map<String, List<CinemaMovie>>,
    failed: Boolean,
    onOpen: () -> Unit,
    lang: AppLanguage
) {
    val outer = LocalRitmColors.current
    val todayKey = LocalDate.now(KYIV_ZONE).toString()
    val today = days[todayKey].orEmpty()
    val now = LocalTime.now(KYIV_ZONE)
    val next = today
        .flatMap { movie -> movie.sessions.map { movie to it } }
        .mapNotNull { (movie, session) ->
            runCatching { LocalTime.parse(session.time.padStart(5, '0')) }.getOrNull()
                ?.takeIf { it.isAfter(now) }
                ?.let { Triple(it, session.time, movie.title) }
        }
        .minByOrNull { it.first }

    GlassCard(
        Modifier
            .fillMaxWidth()
            .livePress(RoundedCornerShape(28.dp), onOpen, rim = false),
        // Тёмная карточка в светлой теме; в тёмной — обычная (тёмное на тёмном не видно).
        tone = if (outer.light) CardTone.INK else CardTone.PLAIN
    ) {
        val c = LocalRitmColors.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionHeader(RitmIcon.FILM, lang.tr("Кино · Multiplex Экватор", "Кіно · Multiplex Екватор", "Cinema · Multiplex Ekvator", "Kino · Multiplex Ekwator", "映画 · Multiplex エクヴァトル", "السينما · Multiplex إكفاتور", "קולנוע · Multiplex אקווטור"))
                Spacer(Modifier.height(6.dp))
                val headline = when {
                    days.isEmpty() && failed -> lang.tr("Расписание недоступно", "Розклад недоступний", "Schedule unavailable", "Programm nicht verfügbar", "上映情報を取得できません", "المواعيد غير متاحة", "הלוח אינו זמין")
                    days.isEmpty() -> lang.tr("Загружаю расписание…", "Завантажую розклад…", "Loading showtimes…", "Programm wird geladen…", "上映情報を読み込み中…", "جارٍ تحميل المواعيد…", "טוען הקרנות…")
                    today.isEmpty() -> lang.tr("Сегодня сеансов нет", "Сьогодні сеансів немає", "No showtimes today", "Heute keine Vorstellungen", "今日の上映はありません", "لا عروض اليوم", "אין הקרנות היום")
                    else -> lang.tr("Сегодня фильмов: ${today.size}", "Сьогодні фільмів: ${today.size}", "Films today: ${today.size}", "Filme heute: ${today.size}", "今日の映画: ${today.size}", "أفلام اليوم: ${today.size}", "סרטים היום: ${today.size}")
                }
                Text(headline, color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp)
                val detail = when {
                    next != null -> (lang.tr("Ближайший: ", "Найближчий: ", "Next: ", "Nächste: ", "次回: ", "الأقرب: ", "הקרוב: ")) + "${next.second} · ${next.third}"
                    today.isNotEmpty() -> lang.tr("На сегодня сеансы закончились", "На сьогодні сеанси закінчились", "No more showtimes today", "Heute keine Vorstellungen mehr", "今日の上映は終了しました", "انتهت عروض اليوم", "ההקרנות להיום הסתיימו")
                    else -> null
                }
                if (detail != null) {
                    Text(detail, color = c.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            ArrowDot(
                Modifier.semantics {
                    contentDescription = lang.tr("Открыть расписание", "Відкрити розклад", "Open showtimes", "Programm öffnen", "上映情報を開く", "فتح المواعيد", "פתיחת הלוח")
                }
            )
        }
    }
}

/** Отдельное окно с полным расписанием кино поверх приложения. */
@Composable
fun CinemaOverlay(vm: RitmViewModel, onClose: () -> Unit) {
    val overlayAnim = rememberOverlayAnim()
    @Suppress("NAME_SHADOWING") val onClose = overlayAnim.closing(onClose)
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    BackHandler(onBack = onClose)
    val outerInteraction = remember { MutableInteractionSource() }
    val innerInteraction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(28.dp)

    Box(
        Modifier
            .fillMaxSize()
            .scrimIn(overlayAnim)
            .clickable(interactionSource = outerInteraction, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
                .expandIn(overlayAnim)
                .clip(shape)
                .background(c.bgBrush)
                .border(1.dp, ritmTint(0.18f), shape)
                .clickable(interactionSource = innerInteraction, indication = null, onClick = {})
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    lang.tr("Кино · Multiplex Экватор", "Кіно · Multiplex Екватор", "Cinema · Multiplex Ekvator", "Kino · Multiplex Ekwator", "映画 · Multiplex エクヴァトル", "السينما · Multiplex إكفاتور", "קולנוע · Multiplex אקווטור"),
                    color = c.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                CircleCloseButton(onClick = onClose)
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                CinemaCard(
                    days = vm.cinema,
                    selectedDay = vm.cinemaDay,
                    failed = vm.cinemaFailed,
                    onSelectDay = vm::selectCinemaDay,
                    notifyEnabled = vm.notifyCinema,
                    onToggle = vm::updateNotifyCinema,
                    lang = lang,
                    showHeader = false
                )
            }
        }
    }
}

@Composable
private fun AlertCard(
    state: AlertState,
    lang: AppLanguage,
    onFindShelter: () -> Unit,
    shelters: List<Shelter> = emptyList(),
    onOpenShelterMap: () -> Unit = {}
) {
    // Спокойно — лавандовая карточка, тревога — лососевая.
    val tone = if (state.active) CardTone.SALMON else CardTone.LAVENDER
    GlassCard(Modifier.fillMaxWidth(), tone = tone) {
        val c = LocalRitmColors.current
        SectionHeader(RitmIcon.WARNING, lang.tr("Тревога и укрытия", "Тривога й укриття", "Alert · Poltava", "Alarm · Poltawa", "警報 · ポルタヴァ", "الإنذار · بولتافا", "אזעקה · פולטבה"))
        Spacer(Modifier.height(8.dp))
        when {
            !state.configured -> Text(
                lang.tr("Проверяю статус…", "Перевіряю статус…", "Checking status…", "Status wird geprüft…", "状況を確認中…", "جارٍ التحقق من الحالة…", "בודק מצב…"),
                color = c.textSecondary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            state.active -> {
                if (state.test) {
                    Text(
                        lang.tr("ТЕСТОВЫЙ РЕЖИМ", "ТЕСТОВИЙ РЕЖИМ", "TEST MODE", "TESTMODUS", "テストモード", "وضع الاختبار", "מצב בדיקה"),
                        color = c.warning,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                // Какая именно тревога — крупно; ниже уровень с цветным кружком, место и время.
                Text(
                    AlertTexts.kind(state.kindCode, lang),
                    color = if (state.level == AlertLevel.YELLOW) c.warning else c.danger,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AlertLevelDot(state.level, outline = c.textPrimary.copy(alpha = 0.5f), modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        AlertTexts.level(state.level, lang).replaceFirstChar { it.uppercase() },
                        color = c.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                val where = buildString {
                    append(AlertTexts.place(state.place, lang))
                    if (state.since != null) append(lang.tr(" · с ", " · з ", " · since ", " · seit ", " · 開始 ", " · منذ ", " · מאז ")).append(state.since)
                }
                if (where.isNotBlank()) {
                    Text(where, color = c.textSecondary, fontSize = 13.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(AlertTexts.advice(lang), color = c.textPrimary, fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 50.dp)
                        .livePress(RoundedCornerShape(50), onFindShelter)
                        .background(Color(0xFF16A34A)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lang.tr("Ближайшее укрытие", "Найближче укриття", "Nearest shelter", "Nächster Schutzraum", "最寄りの避難所", "أقرب ملجأ", "המקלט הקרוב"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em)
                }
            }
            else -> Text(
                lang.tr("Тревог сейчас нет", "Тривог зараз немає", "No alerts right now", "Derzeit kein Alarm", "現在、警報はありません", "لا إنذارات الآن", "אין אזעקות כרגע"),
                color = c.ok,
                fontSize = 26.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = (-0.5).sp
            )
        }
        // Укрытия — прямо здесь, отдельная карточка больше не нужна: сколько их, ближайшее и карта.
        ShelterStrip(shelters, alertActive = state.active, lang = lang, onMap = onOpenShelterMap)
    }
}

@Composable
private fun CinemaCard(
    days: Map<String, List<CinemaMovie>>,
    selectedDay: String?,
    failed: Boolean,
    onSelectDay: (String) -> Unit,
    notifyEnabled: Boolean,
    onToggle: (Boolean) -> Unit,
    lang: AppLanguage,
    showHeader: Boolean = true
) {
    val c = LocalRitmColors.current
    val context = LocalContext.current
    GlassCard(Modifier.fillMaxWidth()) {
        if (showHeader) {
            SectionHeader(RitmIcon.FILM, lang.tr("Кино · Multiplex Экватор", "Кіно · Multiplex Екватор", "Cinema · Multiplex Ekvator", "Kino · Multiplex Ekwator", "映画 · Multiplex エクヴァトル", "السينما · Multiplex إكفاتور", "קולנוע · Multiplex אקווטור"))
            Spacer(Modifier.height(10.dp))
        }

        if (days.isEmpty()) {
            Text(
                text = when {
                    failed -> lang.tr("Не удалось получить расписание. Попробуйте позже.", "Не вдалося отримати розклад. Спробуйте пізніше.", "Couldn't load showtimes. Try again later.", "Programm konnte nicht geladen werden. Später erneut versuchen.", "上映情報を取得できませんでした。後でもう一度お試しください。", "تعذّر تحميل المواعيد. حاول لاحقًا.", "לא הצלחנו לטעון את ההקרנות. נסו שוב מאוחר יותר.")
                    else -> lang.tr("Загружаю расписание…", "Завантажую розклад…", "Loading showtimes…", "Programm wird geladen…", "上映情報を読み込み中…", "جارٍ تحميل المواعيد…", "טוען הקרנות…")
                },
                color = c.textSecondary,
                fontSize = 13.sp
            )
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                days.keys.sorted().take(4).forEach { day ->
                    Chip(
                        text = cinemaDayLabel(day, lang),
                        selected = day == selectedDay,
                        onClick = { onSelectDay(day) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            val movies = selectedDay?.let { days[it] }.orEmpty()
            if (movies.isEmpty()) {
                Text(lang.tr("На этот день сеансов нет", "На цей день сеансів немає", "No showtimes on this day", "An diesem Tag keine Vorstellungen", "この日の上映はありません", "لا عروض في هذا اليوم", "אין הקרנות ביום זה"), color = c.textSecondary, fontSize = 13.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                movies.forEach { movie ->
                    Column {
                        Text(movie.title, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            movie.sessions.forEach { session ->
                                // Сегодняшние сеансы, которые уже начались, — бледными: на них не успеть.
                                val past = selectedDay == LocalDate.now(KYIV_ZONE).toString() &&
                                    runCatching { LocalTime.parse(session.time.padStart(5, '0')) }.getOrNull()
                                        ?.isBefore(LocalTime.now(KYIV_ZONE)) == true
                                Column(
                                    Modifier
                                        .graphicsLayer { alpha = if (past) 0.4f else 1f }
                                        .livePress(RoundedCornerShape(10.dp), { openUrl(context, session.bookingUrl) }, rim = false)
                                        .background(c.accent.copy(alpha = 0.14f))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(session.time, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    if (session.format.isNotBlank()) {
                                        Text(session.format, color = c.textSecondary, fontSize = 9.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                lang.tr("Сообщать о новых сеансах", "Сповіщати про нові сеанси", "Notify about new showtimes", "Über neue Vorstellungen informieren", "新しい上映回を通知", "الإشعار بالعروض الجديدة", "התראה על הקרנות חדשות"),
                color = c.textPrimary,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = notifyEnabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(checkedTrackColor = c.accent)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = lang.tr("Открыть расписание на сайте", "Відкрити розклад на сайті", "Open showtimes on the website", "Programm auf der Website öffnen", "サイトで上映情報を開く", "فتح المواعيد على الموقع", "פתיחת הלוח באתר"),
            color = c.accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .livePress(RoundedCornerShape(8.dp), { openUrl(context, MultiplexRepository.pageUrl(lang)) }, rim = false)
                .padding(vertical = 4.dp)
        )
    }
}

private fun openUrl(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

private fun cinemaDayLabel(key: String, lang: AppLanguage): String {
    val date = LocalDate.parse(key)
    val today = LocalDate.now(KYIV_ZONE)
    return when (date) {
        today -> lang.tr("Сегодня", "Сьогодні", "Today", "Heute", "今日", "اليوم", "היום")
        today.plusDays(1) -> lang.tr("Завтра", "Завтра", "Tomorrow", "Morgen", "明日", "غدًا", "מחר")
        else -> "%02d.%02d".format(date.dayOfMonth, date.monthValue)
    }
}

/** Строка с курсами валют на главном экране. */
@Composable
fun CurrencyLine(text: String) {
    val c = LocalRitmColors.current
    GlassCard(Modifier.fillMaxWidth(), radius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RitmIconView(RitmIcon.CHART, c.accent, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}


/**
 * Укрытия внутри карточки тревоги: «406 укриттів · 71 пункт незламності» и две компактные кнопки.
 * При активной тревоге большая зелёная «Найближче укриття» уже есть выше — здесь только карта.
 */
@Composable
private fun ShelterStrip(
    shelters: List<Shelter>,
    alertActive: Boolean,
    lang: AppLanguage,
    onMap: () -> Unit
) {
    val c = LocalRitmColors.current
    val count = shelters.count { !it.point }
    if (count == 0) return
    val points = shelters.count { it.point }
    Spacer(Modifier.height(12.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(ritmTint(0.08f)))
    Spacer(Modifier.height(10.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        RitmIconView(RitmIcon.HOUSE, c.textSecondary, Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            lang.tr("Укрытий: $count", "Укриттів: $count") +
                if (points > 0) lang.tr(" · пунктов несокрушимости: $points", " · пунктів незламності: $points") else "",
            color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f)
        )
    }
    Spacer(Modifier.height(8.dp))
    // Одна кнопка: на карте есть «Де я? Найближчі укриття».
    Chip(lang.tr("Укрытия на карте", "Укриття на мапі"), !alertActive, onMap, Modifier.fillMaxWidth())
}

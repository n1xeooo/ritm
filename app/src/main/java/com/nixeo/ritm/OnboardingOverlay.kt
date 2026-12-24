package com.nixeo.ritm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// 0 — приветствие, 1..GUIDE_PAGES — гид по функциям, затем очередь и уведомления.
private const val GUIDE_PAGES = 6
private const val QUEUE_STEP = GUIDE_PAGES + 1
private const val ONBOARDING_STEPS = GUIDE_PAGES + 3

/**
 * Онбординг-гид: приветствие, обзор всех функций (по странице на тему, с «где найти»),
 * затем очередь и место, категории уведомлений. Обзор можно пропустить.
 * Язык по умолчанию берётся из системы (см. RitmStorage), здесь его можно сменить.
 */
@Composable
fun OnboardingOverlay(
    initialQueue: String,
    initialLanguage: AppLanguage,
    hasApiKey: Boolean,
    onLanguageChange: (AppLanguage) -> Unit,
    onComplete: (queue: String, placeLabel: String, prefs: NotifyPrefs, demoMode: Boolean, powerReports: Boolean) -> Unit
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = initialLanguage
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)

    var step by rememberSaveable { mutableStateOf(0) }
    var selectedQueue by rememberSaveable(initialQueue) { mutableStateOf(initialQueue) }
    var placeLabel by rememberSaveable { mutableStateOf("") }
    var notifLight by rememberSaveable { mutableStateOf(true) }
    var notifChanges by rememberSaveable { mutableStateOf(true) }
    var notifAlerts by rememberSaveable { mutableStateOf(true) }
    var notifNews by rememberSaveable { mutableStateOf(false) }
    var notifCinema by rememberSaveable { mutableStateOf(false) }
    var showAddressFinder by rememberSaveable { mutableStateOf(false) }
    var powerReports by rememberSaveable { mutableStateOf(false) }
    val pages = guidePages(lang, c.accent)

    fun finish(demo: Boolean) {
        onComplete(
            selectedQueue,
            placeLabel,
            NotifyPrefs(
                light = notifLight,
                changes = notifChanges,
                alerts = notifAlerts,
                news = notifNews,
                cinema = notifCinema
            ),
            demo,
            powerReports
        )
    }

    GlassBackground(Modifier.fillMaxSize()) {
    // Тот же фон, что и в приложении: зимой идёт снег.
    SkyFall(fallFor(SkyMode.AUTO, null, java.time.LocalDate.now(KYIV_ZONE).monthValue), Modifier.fillMaxSize())
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrbitArcLogo(accent = c.accent, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Text(strings.appName, color = c.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                if (AppLanguage.available.size <= 2) {
                    // Два языка — короткими кнопками прямо в шапке.
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppLanguage.available.forEach { option ->
                            Chip(
                                text = if (option == AppLanguage.UK) "UA" else option.code.uppercase(),
                                selected = option == initialLanguage,
                                onClick = { onLanguageChange(option) }
                            )
                        }
                    }
                } else {
                // Много языков — выпадающим списком: кнопками они не помещаются в шапку.
                var langMenu by remember { mutableStateOf(false) }
                Box {
                    Chip(
                        text = initialLanguage.displayName + " ▾",
                        selected = true,
                        onClick = { langMenu = true }
                    )
                    androidx.compose.material3.DropdownMenu(
                        expanded = langMenu,
                        onDismissRequest = { langMenu = false }
                    ) {
                        AppLanguage.available.forEach { option ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(option.displayName) },
                                onClick = {
                                    langMenu = false
                                    onLanguageChange(option)
                                }
                            )
                        }
                    }
                }
                }
            }

            AnimatedContent(
                targetState = step,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(animationSpec = androidx.compose.animation.core.tween(280)) { full -> dir * full / 4 } +
                        fadeIn(animationSpec = androidx.compose.animation.core.tween(260))) togetherWith
                        (slideOutHorizontally(animationSpec = androidx.compose.animation.core.tween(240)) { full -> -dir * full / 4 } +
                            fadeOut(animationSpec = androidx.compose.animation.core.tween(180)))
                },
                label = "onboarding"
            ) { s ->
                FitPage(s) {
                    when (s) {
                        0 -> GuideWelcome(pages)

                        in 1..GUIDE_PAGES -> GuidePageView(pages[s - 1], s, GUIDE_PAGES)

                        QUEUE_STEP -> {
                            // Большинство не знает номер очереди — поиск по адресу идёт первым.
                            GlassCard(Modifier.fillMaxWidth(), raised = true) {
                                Text(
                                    t("Не знаете свою очередь?", "Не знаєте свою чергу?", "Don't know your group?", "Kennst du deine Gruppe nicht?", "グループがわかりませんか？", "لا تعرف مجموعتك؟", "לא יודעים מה הקבוצה שלכם?"),
                                    color = c.textPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    t("Найдём её по адресу — по данным «Полтаваоблэнерго».", "Знайдемо її за адресою — за даними «Полтаваобленерго».", "We'll find it by address using Poltavaoblenergo data.", "Wir finden sie über die Adresse — mit Daten von Poltawaoblenergo.", "住所から探します（ポルタヴァオブルエネルゴのデータ）。", "سنجدها من العنوان — وفق بيانات بولتافاأوبلإنيرغو.", "נמצא אותה לפי הכתובת — לפי נתוני פולטבהאובלאנרגו."),
                                    color = c.textSecondary,
                                    fontSize = 14.sp
                                )
                                Spacer(Modifier.height(10.dp))
                                LiveButton(
                                    onClick = { showAddressFinder = true },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                                ) {
                                    RitmIconView(RitmIcon.SEARCH, c.onAccent, Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(t("Найти по адресу", "Знайти за адресою", "Find by address", "Nach Adresse suchen", "住所で探す", "البحث بالعنوان", "חיפוש לפי כתובת"), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            GlassCard(Modifier.fillMaxWidth()) {
                                SectionHeader(RitmIcon.HOUSE, t("Или выберите очередь сами", "Або оберіть чергу самі", "Or choose your group yourself", "Oder wähle die Gruppe selbst", "または自分で選択", "أو اختر المجموعة بنفسك", "או בחרו קבוצה בעצמכם"))
                                Spacer(Modifier.height(10.dp))
                                ALL_QUEUES.chunked(4).forEach { rowQueues ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        rowQueues.forEach { q ->
                                            Chip(
                                                text = q,
                                                selected = selectedQueue == q,
                                                onClick = { selectedQueue = q },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                                OutlinedTextField(
                                    value = placeLabel,
                                    onValueChange = { placeLabel = it.take(24) },
                                    label = { Text(strings.onboardingPlaceNameOptional) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = c.accent,
                                        unfocusedBorderColor = c.textSecondary.copy(alpha = 0.4f),
                                        focusedTextColor = c.textPrimary,
                                        unfocusedTextColor = c.textPrimary,
                                        focusedLabelColor = c.accent,
                                        unfocusedLabelColor = c.textSecondary
                                    )
                                )
                            }
                            // Источник графика — сразу в настройки: облэнерго или «Лапка» (второй — запасной).
                            GlassCard(Modifier.fillMaxWidth()) {
                                val ctx = androidx.compose.ui.platform.LocalContext.current
                                val store = remember { RitmStorage(ctx) }
                                var source by remember { mutableStateOf(store.scheduleSource) }
                                ScheduleSourcePicker(source) { source = it; store.scheduleSource = it }
                            }
                        }

                        else -> {
                            GlassCard(Modifier.fillMaxWidth()) {
                                SectionHeader(RitmIcon.BELL, t("Что присылать", "Що надсилати", "What to notify about", "Worüber benachrichtigen", "通知する内容", "ما الذي نُشعرك به", "על מה להתריע"))
                                Spacer(Modifier.height(10.dp))
                                OnbSwitchRow(RitmIcon.BULB, t("Свет: включение и выключение", "Світло: увімкнення і вимкнення", "Power: on and off", "Strom: an und aus", "電気：停電と復旧", "الكهرباء: الانقطاع والعودة", "חשמל: הפסקה וחזרה"), notifLight) { notifLight = it }
                                Spacer(Modifier.height(12.dp))
                                OnbSwitchRow(RitmIcon.REFRESH, t("Изменения графика", "Зміни графіка", "Schedule changes", "Planänderungen", "スケジュールの変更", "تغييرات الجدول", "שינויים בלו״ז"), notifChanges) { notifChanges = it }
                                Spacer(Modifier.height(12.dp))
                                OnbSwitchRow(RitmIcon.WARNING, t("Тревоги — сразу, даже в фоне", "Тривоги — одразу, навіть у фоні", "Alerts", "Alarme", "警報", "الإنذارات", "אזעקות"), notifAlerts) { notifAlerts = it }
                                Spacer(Modifier.height(12.dp))
                                OnbSwitchRow(RitmIcon.EYE, t("Новые новости", "Нові новини", "New news", "Neue Nachrichten", "新着ニュース", "أخبار جديدة", "חדשות חדשות"), notifNews) { notifNews = it }
                                Spacer(Modifier.height(12.dp))
                                OnbSwitchRow(RitmIcon.FILM, t("Новые сеансы в кино", "Нові сеанси в кіно", "New cinema showtimes", "Neue Kinovorstellungen", "映画の新しい上映回", "عروض سينما جديدة", "הקרנות חדשות בקולנוע"), notifCinema) { notifCinema = it }
                            }
                            // Необязательная функция: предлагаем, но по умолчанию выключена.
                            GlassCard(Modifier.fillMaxWidth()) {
                                SectionHeader(RitmIcon.CHECK, lang.tr("Дополнительно", "Додатково"))
                                Spacer(Modifier.height(10.dp))
                                OnbSwitchRow(
                                    RitmIcon.CHECK,
                                    lang.tr("Сверка графика с реальностью", "Звірка графіка з реальністю"),
                                    powerReports
                                ) { powerReports = it }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    lang.tr(
                                        "На главной появятся кнопки «Свет есть / Нет». По вашим отметкам приложение покажет, насколько точно соблюдают график и на сколько обычно опаздывают. Отметки хранятся только на телефоне.",
                                        "На головній з'являться кнопки «Є світло / Немає». За вашими відмітками застосунок покаже, наскільки точно дотримуються графіка і на скільки зазвичай запізнюються. Відмітки зберігаються лише на телефоні."
                                    ),
                                    color = c.textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.padding(start = 30.dp)
                                )
                            }
                            Text(
                                t("Всё это можно поменять в настройках в любой момент.", "Усе це можна змінити в налаштуваннях будь-коли.", "You can change all of this in settings at any time.", "Das alles kannst du jederzeit in den Einstellungen ändern.", "これらはいつでも設定で変更できます。", "يمكنك تغيير كل ذلك من الإعدادات في أي وقت.", "אפשר לשנות הכול בהגדרות בכל עת."),
                                color = c.textSecondary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            }

            // Индикатор шага; справа — пропустить обзор и сразу выбрать очередь.
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 30.dp).semantics {
                    contentDescription = t("Шаг ${step + 1} из $ONBOARDING_STEPS", "Крок ${step + 1} з $ONBOARDING_STEPS", "Step ${step + 1} of $ONBOARDING_STEPS", "Schritt ${step + 1} von $ONBOARDING_STEPS", "ステップ ${step + 1}/$ONBOARDING_STEPS", "الخطوة ${step + 1} من $ONBOARDING_STEPS", "שלב ${step + 1} מתוך $ONBOARDING_STEPS")
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(ONBOARDING_STEPS) { i ->
                    Box(
                        Modifier
                            .height(6.dp)
                            .width(if (i == step) 18.dp else 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (i == step) c.accent else c.textSecondary.copy(alpha = 0.35f))
                    )
                }
                if (step in 0..GUIDE_PAGES) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        lang.tr("Пропустить", "Пропустити"),
                        color = c.textSecondary, fontSize = 14.sp, maxLines = 1,
                        modifier = Modifier.livePress(RoundedCornerShape(50), { step = QUEUE_STEP }, rim = false).padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (step > 0) {
                    LiveOutlinedButton(
                        onClick = { step -= 1 },
                        modifier = Modifier.height(52.dp)
                    ) {
                        Text(lang.tr("Назад", "Назад"), fontSize = 15.sp)
                    }
                }
                LiveButton(
                    onClick = {
                        if (step < ONBOARDING_STEPS - 1) {
                            step += 1
                        } else {
                            finish(demo = !hasApiKey)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.accent,
                        contentColor = c.onAccent
                    )
                ) {
                    Text(
                        text = when (step) {
                            0 -> lang.tr("Посмотреть, что умеет", "Подивитися, що вміє")
                            GUIDE_PAGES -> lang.tr("К настройке", "До налаштування")
                            in 1 until ONBOARDING_STEPS - 1 -> lang.tr("Далее", "Далі")
                            else -> if (hasApiKey) t("Готово", "Готово", "Done", "Fertig", "完了", "تم", "סיום") else strings.onboardingDemoStart
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (showAddressFinder) {
            AddressQueueFinder(
                onFound = { queue, label ->
                    selectedQueue = queue
                    if (placeLabel.isBlank()) placeLabel = label
                    showAddressFinder = false
                },
                onClose = { showAddressFinder = false }
            )
        }
    }
    }
}

/**
 * Страница знакомства целиком на экране: если не хватает немного места, она чуть уменьшается,
 * а не заставляет листать на пару пикселей. Прокрутка остаётся, только когда иначе было бы мелко.
 */
@Composable
private fun FitPage(page: Int, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    // Клавиатура сокращает экран — размер страницы от неё не меняем.
    val tallest = remember(page) { intArrayOf(0) }
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        tallest[0] = maxOf(tallest[0], constraints.maxHeight)
        val room = tallest[0]
        SubcomposeLayout(Modifier.fillMaxWidth().verticalScroll(scroll)) { limits ->
            val free = limits.copy(minHeight = 0, maxHeight = Constraints.Infinity)
            fun at(scale: Float) = subcompose(scale) {
                CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
                }
            }.first().measure(free)
            val full = at(FIT_SCALES.first())
            val placed = if (full.height <= room) full else FIT_SCALES.drop(1).firstNotNullOfOrNull { s -> at(s).takeIf { it.height <= room } } ?: full
            layout(placed.width, placed.height) { placed.place(0, 0) }
        }
    }
}

private val FIT_SCALES = listOf(1f, 0.95f, 0.9f, 0.85f, 0.8f, 0.76f)

@Composable
private fun OnbSwitchRow(icon: RitmIcon, title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalRitmColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        RitmIconView(icon, c.textSecondary, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(title, color = c.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = c.accent)
        )
    }
}

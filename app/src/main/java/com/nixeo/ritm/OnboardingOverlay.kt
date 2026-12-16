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

private const val ONBOARDING_STEPS = 3

/**
 * Онбординг в три шага: приветствие, очередь и место, категории уведомлений.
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bgBrush)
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
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (s) {
                        0 -> {
                            GlassCard(Modifier.fillMaxWidth(), raised = true) {
                                Text(
                                    t("Свет, новости и транспорт Полтавы в одном приложении", "Світло, новини та транспорт Полтави в одному застосунку", "Power, news and Poltava transport in one app", "Strom, Nachrichten und Verkehr in Poltawa in einer App", "電気、ニュース、ポルタヴァの交通をひとつのアプリで", "الكهرباء والأخبار ومواصلات بولتافا في تطبيق واحد", "חשמל, חדשות ותחבורה בפולטבה באפליקציה אחת"),
                                    color = c.textPrimary,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 28.sp
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    t("Настроим за минуту. Выберите очередь, и приложение заранее напомнит о включении и выключении света.", "Налаштуємо за хвилину. Оберіть чергу, і застосунок заздалегідь нагадуватиме про увімкнення та вимкнення світла.", "Set up in a minute. Choose your group and the app will remind you before power goes off and comes back.", "In einer Minute eingerichtet. Wähle deine Gruppe, und die App erinnert dich vor Abschaltung und Rückkehr des Stroms.", "1分で設定完了。グループを選ぶと、停電と復旧の前にお知らせします。", "الإعداد خلال دقيقة. اختر مجموعتك وسيذكّرك التطبيق قبل انقطاع الكهرباء وعودتها.", "הגדרה בדקה. בחרו קבוצה והאפליקציה תזכיר לכם לפני שהחשמל נפסק וחוזר."),
                                    color = c.textSecondary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp
                                )
                            }
                            GlassCard(Modifier.fillMaxWidth()) {
                                OnbFeatureRow(RitmIcon.BULB, t("График света по вашей очереди", "Графік світла за вашою чергою", "Power schedule for your group", "Stromplan für deine Gruppe", "あなたのグループの停電スケジュール", "جدول الكهرباء لمجموعتك", "לו״ז חשמל לקבוצה שלכם"))
                                Spacer(Modifier.height(12.dp))
                                OnbFeatureRow(RitmIcon.WARNING, t("Тревоги в Полтавском районе", "Тривоги у Полтавському районі", "Alerts in Poltava district", "Alarme im Kreis Poltawa", "ポルタヴァ地区の警報", "الإنذارات في منطقة بولتافا", "אזעקות במחוז פולטבה"))
                                Spacer(Modifier.height(12.dp))
                                OnbFeatureRow(RitmIcon.EYE, t("Новости Полтавы и курсы валют", "Новини Полтави та курси валют", "Poltava news and exchange rates", "Nachrichten aus Poltawa und Wechselkurse", "ポルタヴァのニュースと為替レート", "أخبار بولتافا وأسعار الصرف", "חדשות פולטבה ושערי מטבע"))
                            }
                        }

                        1 -> {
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
                                Button(
                                    onClick = { showAddressFinder = true },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(14.dp),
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
                        }

                        else -> {
                            GlassCard(Modifier.fillMaxWidth()) {
                                SectionHeader(RitmIcon.BELL, t("Что присылать", "Що надсилати", "What to notify about", "Worüber benachrichtigen", "通知する内容", "ما الذي نُشعرك به", "על מה להתריע"))
                                Spacer(Modifier.height(10.dp))
                                OnbSwitchRow(RitmIcon.BULB, t("Свет: включение и выключение", "Світло: увімкнення і вимкнення", "Power: on and off", "Strom: an und aus", "電気：停電と復旧", "الكهرباء: الانقطاع والعودة", "חשמל: הפסקה וחזרה"), notifLight) { notifLight = it }
                                Spacer(Modifier.height(12.dp))
                                OnbSwitchRow(RitmIcon.REFRESH, t("Изменения графика", "Зміни графіка", "Schedule changes", "Planänderungen", "スケジュールの変更", "تغييرات الجدول", "שינויים בלו״ז"), notifChanges) { notifChanges = it }
                                Spacer(Modifier.height(12.dp))
                                OnbSwitchRow(RitmIcon.WARNING, t("Тревоги — пока приложение открыто", "Тривоги — поки застосунок відкритий", "Alerts", "Alarme", "警報", "الإنذارات", "אזעקות"), notifAlerts) { notifAlerts = it }
                                Spacer(Modifier.height(12.dp))
                                OnbSwitchRow(RitmIcon.EYE, t("Новые новости", "Нові новини", "New news", "Neue Nachrichten", "新着ニュース", "أخبار جديدة", "חדשות חדשות"), notifNews) { notifNews = it }
                                Spacer(Modifier.height(12.dp))
                                OnbSwitchRow(RitmIcon.CALENDAR, t("Новые сеансы в кино", "Нові сеанси в кіно", "New cinema showtimes", "Neue Kinovorstellungen", "映画の新しい上映回", "عروض سينما جديدة", "הקרנות חדשות בקולנוע"), notifCinema) { notifCinema = it }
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

            // Индикатор шага
            Row(
                modifier = Modifier.semantics {
                    contentDescription = t("Шаг ${step + 1} из $ONBOARDING_STEPS", "Крок ${step + 1} з $ONBOARDING_STEPS", "Step ${step + 1} of $ONBOARDING_STEPS", "Schritt ${step + 1} von $ONBOARDING_STEPS", "ステップ ${step + 1}/$ONBOARDING_STEPS", "الخطوة ${step + 1} من $ONBOARDING_STEPS", "שלב ${step + 1} מתוך $ONBOARDING_STEPS")
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(ONBOARDING_STEPS) { i ->
                    Box(
                        Modifier
                            .height(6.dp)
                            .width(if (i == step) 22.dp else 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (i == step) c.accent else c.textSecondary.copy(alpha = 0.35f))
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (step > 0) {
                    OutlinedButton(
                        onClick = { step -= 1 },
                        modifier = Modifier.height(52.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text(t("Назад", "Назад", "Back", "Zurück", "戻る", "رجوع", "חזרה"), color = c.textSecondary, fontSize = 15.sp)
                    }
                }
                Button(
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
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.accent,
                        contentColor = c.onAccent
                    )
                ) {
                    Text(
                        text = when (step) {
                            0 -> t("Начать", "Почати", "Start", "Los geht's", "始める", "ابدأ", "מתחילים")
                            1 -> t("Далее", "Далі", "Next", "Weiter", "次へ", "التالي", "הבא")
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

@Composable
private fun OnbFeatureRow(icon: RitmIcon, text: String) {
    val c = LocalRitmColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        RitmIconView(icon, c.accent, Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, color = c.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
    }
}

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

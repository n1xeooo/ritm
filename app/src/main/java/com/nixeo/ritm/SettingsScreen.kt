package com.nixeo.ritm

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LEAD_OPTIONS = listOf(5, 10, 15, 30, 60)
private val QUIET_PRESETS = listOf(22 to 7, 23 to 7, 0 to 8)

/**
 * Настройки, сгруппированные по задачам пользователя (частое — выше):
 * очередь и места → уведомления о свете → тревоги и город → язык и оформление →
 * обновление графика → о приложении. Служебные разделы — в самом конце.
 */
@Composable
fun SettingsScreen(
    vm: RitmViewModel,
    onOpenQueuePicker: () -> Unit,
    onFindByAddress: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenBugReport: () -> Unit = {},
    onOpenTelegram: () -> Unit = {},
    onOpenSensor: () -> Unit = {},
    /** null — меню разделов; иначе — только этот раздел (см. [settingsSectionTitle]). */
    section: String? = null,
    onOpenSection: (String) -> Unit = {}
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val context = LocalContext.current
    // «О приложении» показывает и служебные разделы — они открываются оттуда пятью нажатиями на версию.
    fun show(key: String) = when (section) {
        "about" -> key in setOf("about", "developer", "debug_notifications")
        // Один экран «Уведомления»: свет сверху, тревоги и город ниже.
        "notifications" -> key.startsWith("n_")
        else -> section == key
    }
    val lang = strings.lang
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)

    val notifAllowed = RitmNotifications.areNotificationsEnabled(context)
    val exactAllowed = RitmReminderScheduler.canScheduleExactAlarms(context)
    var apiKeyInput by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }
    // Служебный раздел открывается пятью нажатиями на номер версии.
    var versionTaps by rememberSaveable { mutableStateOf(0) }
    var showDisclaimer by rememberSaveable { mutableStateOf(false) }
    val devUnlocked = versionTaps >= 5

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        if (section == null) {
            item(key = "menu") { SettingsMenu(vm, onOpenSection, onOpenBugReport) }
            return@LazyColumn
        }
        // 1. Очередь и места — то, ради чего открывают настройки чаще всего.
        if (show("queue_places")) item(key = "queue_places") {
            GlassCard(Modifier.fillMaxWidth()) {
                LiveOutlinedButton(
                    onClick = onFindByAddress,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    RitmIconView(RitmIcon.SEARCH, c.accent, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(t("Найти очередь по адресу", "Знайти чергу за адресою", "Find group by address", "Gruppe nach Adresse suchen", "住所でグループを探す", "ابحث عن المجموعة بالعنوان", "חיפוש קבוצה לפי כתובת"), color = c.textPrimary, fontSize = 15.sp)
                }

                Spacer(Modifier.height(14.dp))
                SectionHeader(RitmIcon.PIN, t("Основная очередь", "Основна черга", "Main group", "Hauptgruppe", "メイングループ", "المجموعة الرئيسية", "קבוצה ראשית"))
                SettingHint(t("Её график — на главном экране, в виджете и напоминаниях.", "Її графік — на головному екрані, у віджеті та нагадуваннях.", "Its schedule is shown on the home screen, in the widget and reminders.", "Ihr Plan erscheint auf dem Startbildschirm, im Widget und in Erinnerungen.", "このスケジュールがホーム画面、ウィジェット、通知に表示されます。", "يظهر جدولها في الشاشة الرئيسية والأداة والتذكيرات.", "הלו״ז שלה מוצג במסך הראשי, בווידג׳ט ובתזכורות."))
                Spacer(Modifier.height(8.dp))
                ALL_QUEUES.chunked(4).forEach { rowQueues ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowQueues.forEach { q ->
                            Chip(
                                text = q,
                                selected = q == vm.queue,
                                onClick = { vm.selectQueue(q) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                CardDivider()
                SectionHeader(RitmIcon.STAR, t("Мои места", "Мої місця", "My places", "Meine Orte", "マイプレイス", "أماكني", "המקומות שלי"))
                SettingHint(
                    if (vm.favorites.isEmpty()) strings.noSavedPlacesHint
                    else t("Переключайтесь между ними на главном экране. Колокольчик — уведомления и для этого места.", "Перемикайтеся між ними на головному екрані. Дзвіночок — сповіщення й для цього місця.", "Switch between them on the home screen. The bell turns on notifications for that place too.", "Wechsle auf dem Startbildschirm zwischen ihnen. Die Glocke aktiviert Benachrichtigungen auch für diesen Ort.", "ホーム画面で切り替えられます。ベルをオンにすると、その場所も通知します。", "بدّل بينها من الشاشة الرئيسية. الجرس يفعّل الإشعارات لهذا المكان أيضًا.", "עברו ביניהם במסך הראשי. הפעמון מפעיל התראות גם למקום הזה.")
                )
                if (vm.favorites.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        vm.favorites.forEach { place ->
                            val active = place.queue == vm.queue
                            val title = if (place.label.isNotBlank()) place.label else "${strings.queueTitle} ${place.queue}"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .livePress(RoundedCornerShape(14.dp), { vm.selectQueue(place.queue) }, rim = false)
                                    .background(if (active) c.accent.copy(alpha = 0.12f) else ritmTint(0.05f))
                                    .padding(start = 14.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                    Text(
                                        text = title,
                                        color = if (active) c.accent else c.textPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${strings.queueTitle} ${place.queue}" +
                                            if (active) t(" · основная", " · основна", " · main", " · Haupt", " · メイン", " · الرئيسية", " · ראשית") else "",
                                        color = c.textSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                                // Колокольчик: уведомления и по этому месту (для основной очереди они и так включены).
                                if (!active) {
                                    val bellLabel = if (place.notify) {
                                        t("Уведомления для «$title» включены", "Сповіщення для «$title» увімкнено", "Notifications for «$title» are on", "Benachrichtigungen für «$title» sind an", "「$title」の通知はオン", "الإشعارات لـ «$title» مفعّلة", "ההתראות עבור «$title» פעילות")
                                    } else {
                                        t("Включить уведомления для «$title»", "Увімкнути сповіщення для «$title»", "Turn on notifications for «$title»", "Benachrichtigungen für «$title» einschalten", "「$title」の通知をオン", "تفعيل الإشعارات لـ «$title»", "הפעלת התראות עבור «$title»")
                                    }
                                    Box(
                                        Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .toggleable(value = place.notify, role = Role.Switch) { vm.setPlaceNotify(place.queue, it) }
                                            .semantics { contentDescription = bellLabel },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        RitmIconView(
                                            RitmIcon.BELL,
                                            if (place.notify) c.accent else c.textSecondary.copy(alpha = 0.5f),
                                            Modifier.size(20.dp)
                                        )
                                    }
                                }
                                val removeLabel = "${strings.delete}: $title"
                                Box(
                                    Modifier
                                        .size(44.dp)
                                        .livePress(CircleShape, { vm.removeFavorite(place.queue) }, rim = false)
                                        .semantics { contentDescription = removeLabel },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("✕", color = c.textSecondary, fontSize = 15.sp)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                SettingAction(RitmIcon.PLUS, strings.addPlace, onClick = onOpenQueuePicker)
            }
        }

        // Уведомления: сверху тревоги, ниже — свет по категориям.
        if (show("n_alerts")) item(key = "n_alerts") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.WARNING, lang.tr("Тревоги", "Тривоги"))
                // Push-сервера нет: на экране проверка каждые 20 с, в фоне (живая служба) — каждые 30 с.
                SettingSwitch(
                    RitmIcon.WARNING,
                    t("Воздушные тревоги", "Повітряні тривоги", "Air raid alerts", "Luftalarm", "空襲警報", "إنذارات الغارات الجوية", "אזעקות"),
                    lang.tr("Начало, смена уровня и отбой", "Початок, зміна рівня й відбій"),
                    vm.notifyAlerts,
                    vm::updateNotifyAlerts
                )
                if (vm.notifyAlerts) {
                    Text(
                        lang.tr("Как уведомлять", "Як сповіщати"),
                        color = c.textSecondary, fontSize = 13.sp,
                        modifier = Modifier.padding(start = 34.dp, top = 2.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 34.dp)) {
                        listOf(
                            AlertSound.TRIPLE to lang.tr("3 вибрации", "3 вібрації"),
                            AlertSound.SINGLE to lang.tr("1 вибрация", "1 вібрація"),
                            AlertSound.SILENT to lang.tr("Беззвучно", "Беззвучно")
                        ).forEach { (mode, label) ->
                            Chip(label, vm.alertSound == mode, { vm.updateAlertSound(mode) }, Modifier.weight(1f))
                        }
                    }
                    Text(
                        when (vm.alertSound) {
                            AlertSound.TRIPLE -> lang.tr("Звук и три длинные вибрации. Отбой — одной.", "Звук і три довгі вібрації. Відбій — однією.")
                            AlertSound.SINGLE -> lang.tr("Звук и одна вибрация — и для тревоги, и для отбоя.", "Звук і одна вібрація — і для тривоги, і для відбою.")
                            AlertSound.SILENT -> lang.tr("Только уведомление в шторке, без звука и вибрации.", "Лише сповіщення в шторці, без звуку й вібрації.")
                        },
                        color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp,
                        modifier = Modifier.padding(start = 34.dp, top = 6.dp, bottom = 4.dp)
                    )
                    SettingSwitch(
                        RitmIcon.CLOCK,
                        lang.tr("Сразу, даже когда «Ритм» закрыт", "Одразу, навіть коли «Ритм» закритий"),
                        lang.tr("Проверка каждые 30 с, почти без трафика; в шторке — тихое уведомление «Ритм на связи»", "Перевірка кожні 30 с, майже без трафіку; у шторці — тихе сповіщення «Ритм на зв'язку»"),
                        vm.backgroundAlerts,
                        vm::updateBackgroundAlerts
                    )
                }
                HideServiceRow()
                SettingHint(lang.tr("Самый надёжный источник тревог — официальное приложение:", "Найнадійніше джерело тривог — офіційний застосунок:"))
                SettingAction(
                    RitmIcon.WARNING,
                    t("Установить «Повітряна тривога»", "Встановити «Повітряна тривога»", "Install «Povitriana Tryvoha»", "«Powitrjana Tryvoha» installieren", "「Povitriana Tryvoha」をインストール", "تثبيت «Povitriana Tryvoha»", "להתקין את «Povitriana Tryvoha»"),
                    external = true
                ) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=" + Uri.encode("Повітряна тривога") + "&c=apps"))
                        )
                    }
                }
            }
        }
        // Предупреждения: уведомления выключены, фон ограничен, нет точных будильников.
        val notifWarnings = !notifAllowed || BatteryOptimization.isRestricted(context) ||
            (vm.notifyEnabled && !exactAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        if (show("n_warn") && notifWarnings) item(key = "n_warn") {
            GlassCard(Modifier.fillMaxWidth()) {
                if (!notifAllowed) {
                    WarningActionRow(
                        message = strings.settingsNotifBlockedHint,
                        actionText = strings.settingsOpenNotifSettings,
                        color = c.danger
                    ) {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        context.startActivity(intent)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                // Оптимизация батареи у Xiaomi/Samsung/Huawei убивает фоновую работу — просим её отключить.
                if (BatteryOptimization.isRestricted(context)) {
                    WarningActionRow(
                        message = t("Android ограничивает «Ритм» в фоне: напоминания могут опаздывать, сводка и тревоги — не приходить. На Xiaomi, Samsung и Huawei также включите автозапуск.", "Android обмежує «Ритм» у фоні: нагадування можуть запізнюватися, зведення й тривоги — не надходити. На Xiaomi, Samsung і Huawei також увімкніть автозапуск.", "Android restricts Rytm in the background: reminders may be late, and the summary and alerts may not arrive. On Xiaomi, Samsung and Huawei, also enable autostart.", "Android schränkt Rytm im Hintergrund ein: Erinnerungen können sich verspäten, Zusammenfassung und Alarme ausbleiben. Auf Xiaomi, Samsung und Huawei auch Autostart aktivieren.", "Androidがリトムのバックグラウンド動作を制限しています。通知が遅れたり、まとめや警報が届かないことがあります。Xiaomi・Samsung・Huaweiでは自動起動もオンにしてください。", "يقيّد Android تطبيق ريتم في الخلفية: قد تتأخر التذكيرات ولا يصل الملخص والإنذارات. على Xiaomi وSamsung وHuawei فعّل التشغيل التلقائي أيضًا.", "Android מגביל את ריתם ברקע: תזכורות עלולות לאחר, והסיכום והאזעקות עלולים לא להגיע. ב‑Xiaomi, Samsung ו‑Huawei הפעילו גם הפעלה אוטומטית."),
                        actionText = t("Разрешить работу в фоне", "Дозволити роботу у фоні", "Allow background activity", "Hintergrundaktivität erlauben", "バックグラウンド動作を許可", "السماح بالعمل في الخلفية", "לאפשר פעילות ברקע"),
                        color = c.warning
                    ) { BatteryOptimization.openSettings(context) }
                    Spacer(Modifier.height(8.dp))
                }

                if (vm.notifyEnabled && !exactAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    WarningActionRow(
                        message = strings.settingsExactAlarmHint,
                        actionText = strings.settingsOpenExactAlarm,
                        color = c.warning
                    ) {
                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    }
                    Spacer(Modifier.height(8.dp))
                }

            }
        }
        if (show("n_light")) item(key = "n_light") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.BULB, lang.tr("Свет по графику", "Світло за графіком"))
                SettingSwitch(
                    RitmIcon.CLOCK,
                    t("Напоминать о переключении", "Нагадувати про перемикання", "Switch reminders", "An Umschaltung erinnern", "切り替えを通知", "التذكير بالتبديل", "תזכורת מעבר"),
                    t("Перед отключением и включением света", "Перед вимкненням і увімкненням світла", "Before power goes off and comes back", "Vor Abschaltung und Rückkehr des Stroms", "停電と復旧の前に", "قبل الانقطاع وعودة الكهرباء", "לפני הפסקה וחזרת חשמל"),
                    vm.notifyEnabled,
                    vm::setNotifyBefore
                )
                if (vm.notifyEnabled) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        t("За сколько минут", "За скільки хвилин", "Minutes before", "Minuten vorher", "何分前", "كم دقيقة قبل", "כמה דקות לפני"),
                        color = c.textSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 34.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(start = 34.dp)
                    ) {
                        LEAD_OPTIONS.forEach { m ->
                            Chip("$m", vm.leadMinutes == m, { vm.setLeadTime(m) }, Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                SettingSwitch(
                    RitmIcon.REFRESH,
                    t("Изменения графика", "Зміни графіка", "Schedule changes", "Planänderungen", "スケジュールの変更", "تغييرات الجدول", "שינויים בלו״ז"),
                    t("Когда график меняется или выходит на завтра", "Коли графік змінюється або виходить на завтра", "When the schedule changes or tomorrow's is published", "Wenn sich der Plan ändert oder der für morgen erscheint", "変更時や明日の分の公開時", "عند تغيّر الجدول أو نشر جدول الغد", "כשהלו״ז משתנה או כשמתפרסם לו״ז למחר"),
                    vm.notifyChangesEnabled,
                    vm::setNotifyOnChange
                )

                SettingSwitch(
                    RitmIcon.WARNING,
                    t("Аварийные отключения", "Аварійні вимкнення", "Emergency outages", "Notabschaltungen", "緊急停電", "انقطاعات طارئة", "הפסקות חירום"),
                    t("Громкое уведомление, даже в тихие часы", "Гучне сповіщення, навіть у тихі години", "Loud notification, even during quiet hours", "Laute Benachrichtigung, auch in Ruhezeiten", "おやすみ時間中も音で通知", "إشعار بصوت عالٍ حتى في ساعات الهدوء", "התראה קולית, גם בשעות שקטות"),
                    vm.notifyEmergency,
                    vm::updateNotifyEmergency
                )

            }
        }
        if (show("n_summary")) item(key = "n_summary") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.CLOCK, lang.tr("Сводки", "Зведення"))
                SettingSwitch(
                    RitmIcon.CALENDAR,
                    t("Сводка на завтра", "Зведення на завтра", "Tomorrow summary", "Zusammenfassung für morgen", "明日のまとめ", "ملخص الغد", "סיכום למחר"),
                    t("Вечером: сколько отключений и когда первое", "Увечері: скільки вимкнень і коли перше", "In the evening: how many outages and when the first one is", "Abends: wie viele Abschaltungen und wann die erste", "夕方に：停電の回数と最初の時刻", "مساءً: عدد الانقطاعات وموعد أولها", "בערב: כמה הפסקות ומתי הראשונה"),
                    vm.notifyTomorrowSummary,
                    vm::updateNotifyTomorrowSummary
                )

                SettingSwitch(
                    RitmIcon.BULB,
                    lang.tr("Сводка на сегодня", "Зведення на сьогодні"),
                    lang.tr("Утром: сколько отключений осталось и когда ближайшее", "Зранку: скільки вимкнень залишилось і коли найближче"),
                    vm.notifyMorningSummary,
                    vm::updateNotifyMorningSummary
                )

                SettingSwitch(
                    RitmIcon.CLOCK,
                    lang.tr("Статус в шторке", "Статус у шторці"),
                    lang.tr("Постоянное тихое уведомление с отсчётом до переключения", "Постійне тихе сповіщення з відліком до перемикання"),
                    vm.statusNotification,
                    vm::updateStatusNotification
                )
            }
        }

        if (show("n_quiet")) item(key = "n_quiet") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.MOON, lang.tr("Ночью", "Уночі"))

                SettingSwitch(
                    RitmIcon.MOON,
                    strings.settingsQuietHours,
                    t("Ночью уведомления о свете не приходят", "Вночі сповіщення про світло не надходять", "No power notifications at night", "Nachts keine Strom-Benachrichtigungen", "夜間は電気の通知なし", "لا إشعارات كهرباء ليلًا", "בלי התראות חשמל בלילה"),
                    vm.quietHoursEnabled,
                    vm::setQuietHours
                )
                if (vm.quietHoursEnabled) {
                    Column(Modifier.padding(start = 34.dp)) {
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QUIET_PRESETS.forEach { (start, end) ->
                                val label = "%02d–%02d".format(start, end)
                                val selected = vm.quietStartHour == start && vm.quietEndHour == end
                                Chip(label, selected, { vm.setQuietRange(start, end) }, Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        // Свои часы: начало и конец тишины, шаг — час, по кругу через полночь.
                        HourStepper(
                            title = t("Тишина с", "Тиша з", "Quiet from", "Ruhe ab", "開始", "الهدوء من", "שקט מ‑"),
                            hour = vm.quietStartHour,
                            onChange = { vm.setQuietRange(it, vm.quietEndHour) }
                        )
                        Spacer(Modifier.height(6.dp))
                        HourStepper(
                            title = t("до", "до", "to", "bis", "終了", "إلى", "עד"),
                            hour = vm.quietEndHour,
                            onChange = { vm.setQuietRange(vm.quietStartHour, it) }
                        )
                        if (vm.quietStartHour == vm.quietEndHour) {
                            Text(
                                t("Начало и конец совпадают — тишина не действует.", "Початок і кінець збігаються — тиша не діє.", "Start and end are the same — quiet hours are off.", "Beginn und Ende sind gleich — Ruhezeit ist aus.", "開始と終了が同じため、おやすみ時間は無効です。", "البداية والنهاية متطابقتان — ساعات الهدوء غير مفعّلة.", "ההתחלה והסיום זהים — השעות השקטות לא פעילות."),
                                color = c.warning,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

            }
        }
        if (show("n_extra")) item(key = "n_extra") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.HOUSE, lang.tr("Датчик и Telegram", "Датчик і Telegram"))
                SettingNavRow(
                    RitmIcon.HOUSE,
                    lang.tr("Датчик света дома", "Датчик світла вдома"),
                    when {
                        vm.sensorMode -> lang.tr("Этот телефон — датчик", "Цей телефон — датчик")
                        vm.watchTopic != null -> lang.tr("Подключён — свет дома на главной", "Підключено — світло вдома на головній")
                        else -> lang.tr("Есть ли свет дома на самом деле — по второму телефону", "Чи є світло вдома насправді — за другим телефоном")
                    },
                    onOpenSensor
                )
                SettingNavRow(
                    RitmIcon.SHARE,
                    lang.tr("Дублировать в Telegram", "Дублювати в Telegram"),
                    vm.telegramChat?.let { lang.tr("Подключено: $it", "Підключено: $it") }
                        ?: lang.tr("Себе или в семейную группу — через своего бота", "Собі або в сімейну групу — через свого бота"),
                    onOpenTelegram
                )

            }
        }
        if (show("n_city")) item(key = "n_city") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.PIN, lang.tr("Город", "Місто"))
                SettingSwitch(
                    RitmIcon.EYE,
                    t("Новости Полтавы", "Новини Полтави", "Poltava news", "Nachrichten aus Poltawa", "ポルタヴァのニュース", "أخبار بولتافا", "חדשות פולטבה"),
                    t("Пока приложение открыто", "Поки застосунок відкритий", "While the app is open", "Solange die App offen ist", "アプリを開いている間", "ما دام التطبيق مفتوحًا", "כל עוד האפליקציה פתוחה"),
                    vm.notifyNews,
                    vm::updateNotifyNews
                )
                SettingSwitch(
                    RitmIcon.FILM,
                    t("Новые сеансы в кино", "Нові сеанси в кіно", "New cinema showtimes", "Neue Kinovorstellungen", "映画の新しい上映回", "عروض سينما جديدة", "הקרנות חדשות בקולנוע"),
                    "Multiplex " + t("Экватор", "Екватор", "Ekvator", "Ekwator", "エクヴァトル", "إكفاتور", "אקווטור"),
                    vm.notifyCinema,
                    vm::updateNotifyCinema
                )
            }
        }
        if (show("n_test")) item(key = "n_test") {
            GlassCard(Modifier.fillMaxWidth()) {
                SettingAction(RitmIcon.BELL, t("Отправить тестовое уведомление", "Надіслати тестове сповіщення", "Send a test notification", "Testbenachrichtigung senden", "テスト通知を送信", "إرسال إشعار تجريبي", "שליחת התראת בדיקה")) {
                    RitmNotifications.showTest(context, strings)
                }
            }
        }

        // 4. Язык и оформление.
        if (show("appearance")) item(key = "appearance") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.EYE, t("Язык", "Мова", "Language", "Sprache", "言語", "اللغة", "שפה"))
                Spacer(Modifier.height(8.dp))
                // По 4 в ряд: если включить больше языков, названия всё равно поместятся.
                val perRow = minOf(4, AppLanguage.available.size)
                AppLanguage.available.chunked(perRow).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { lang ->
                            Chip(lang.displayName, vm.language == lang, { vm.setAppLanguage(lang) }, Modifier.weight(1f))
                        }
                        repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Spacer(Modifier.height(14.dp))
                SectionHeader(RitmIcon.MOON, t("Тема", "Тема", "Theme", "Design", "テーマ", "السمة", "ערכת נושא"))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeMode.SYSTEM to t("Системная", "Системна", "System", "System", "システム", "حسب النظام", "לפי המערכת"),
                        ThemeMode.LIGHT to t("Светлая", "Світла", "Light", "Hell", "ライト", "فاتح", "בהיר"),
                        ThemeMode.DARK to t("Тёмная", "Темна", "Dark", "Dunkel", "ダーク", "داكن", "כהה")
                    ).forEach { (mode, title) ->
                        Chip(title, vm.themeMode == mode, { vm.updateThemeMode(mode) }, Modifier.weight(1f))
                    }
                }

                Spacer(Modifier.height(14.dp))
                SectionHeader(RitmIcon.DROP, strings.settingsAccentSection)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AccentPreset.entries.forEachIndexed { i, preset ->
                        // Образец — тот цвет, что реально применится: в светлой теме акцент темнее и насыщеннее.
                        ColorSwatch(
                            color = if (c.light) preset.lightColor else preset.color,
                            selected = vm.accent == i,
                            onClick = { vm.setAccentIndex(i) }
                        )
                    }
                }

                CardDivider()
                SettingSwitch(
                    RitmIcon.GLASS,
                    t("Эффект жидкого стекла", "Ефект рідкого скла", "Liquid glass effect", "Flüssigglas-Effekt", "リキッドガラス効果", "تأثير الزجاج السائل", "אפקט זכוכית נוזלית"),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        t("Выключите на слабом телефоне", "Вимкніть на слабкому телефоні", "Turn off on slower phones", "Auf langsamen Handys ausschalten", "低性能の端末ではオフに", "أوقفه على الهواتف الضعيفة", "כבו בטלפונים חלשים")
                    } else {
                        t("Нужен Android 12 или новее", "Потрібен Android 12 або новіший", "Requires Android 12 or newer", "Erfordert Android 12 oder neuer", "Android 12 以降が必要", "يتطلب Android 12 أو أحدث", "דורש Android 12 ומעלה")
                    },
                    vm.glassEffect,
                    vm::updateGlassEffect
                )
                SettingSwitch(
                    RitmIcon.MOON,
                    t("Чёрный фон в тёмной теме", "Чорний фон у темній темі", "Black background in dark theme", "Schwarzer Hintergrund im dunklen Design", "ダークテーマで黒背景", "خلفية سوداء في السمة الداكنة", "רקע שחור בערכה הכהה"),
                    t("Экономит заряд на OLED-экранах", "Економить заряд на OLED-екранах", "Saves battery on OLED screens", "Spart Akku bei OLED-Displays", "有機ELでバッテリーを節約", "يوفّر البطارية في شاشات OLED", "חוסך סוללה במסכי OLED"),
                    vm.amoled,
                    vm::setAmoledMode
                )

                CardDivider()
                SectionHeader(RitmIcon.DROP, lang.tr("Снег и дождь на фоне главной", "Сніг і дощ на тлі головної"))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkyMode.entries.forEach { m -> Chip(m.title(lang), vm.skyMode == m, { vm.updateSkyMode(m) }, Modifier.weight(if (m == SkyMode.AUTO) 1.5f else 1f)) }
                }
                SettingHint(lang.tr(
                    "«По погоде» — как на улице; зимой в сухую погоду идёт снег. В режиме экономии заряда анимации нет.",
                    "«За погодою» — як надворі; узимку в суху погоду йде сніг. У режимі економії заряду анімації немає."
                ))

                CardDivider()
                SectionHeader(RitmIcon.CALENDAR, lang.tr("Интервалы в полном графике", "Інтервали в повному графіку"))
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    strings.displayModes.forEachIndexed { i, title ->
                        Chip(title, vm.displayMode == i, { vm.setDisplayFilter(i) }, Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(8.dp))
                SettingSwitch(
                    RitmIcon.CHECK,
                    lang.tr("Сверка графика с реальностью", "Звірка графіка з реальністю"),
                    lang.tr(
                        "Кнопки «Свет есть / Нет» на главной и точность графика",
                        "Кнопки «Є світло / Немає» на головній і точність графіка"
                    ),
                    vm.powerReportsEnabled,
                    vm::updatePowerReports
                )
                if (SmallWidgets.canPin(context)) {
                    CardDivider()
                    SectionHeader(RitmIcon.HOUSE, lang.tr("Виджет на рабочий стол", "Віджет на робочий стіл"))
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "1×1" to RitmMiniWidget::class.java,
                            "4×1" to RitmStripWidget::class.java,
                            "4×2" to RitmWidgetProvider::class.java
                        ).forEach { (label, cls) ->
                            Chip(label, false, { SmallWidgets.pin(context, cls) }, Modifier.weight(1f))
                        }
                    }
                    SettingHint(lang.tr(
                        "Квадратик, узкая полоска или большая карточка со шкалой дня — телефон предложит поставить его на экран.",
                        "Квадратик, вузька смужка або велика картка зі шкалою дня — телефон запропонує поставити його на екран."
                    ))
                }
            }
        }

        // 5. Обновление графика.
        if (show("data")) item(key = "data") {
            GlassCard(Modifier.fillMaxWidth()) {
                ScheduleSourcePicker(vm.scheduleSource, vm::updateScheduleSource)
                Spacer(Modifier.height(10.dp))
                SettingSwitch(
                    RitmIcon.CLOCK,
                    t("Обновлять в фоне", "Оновлювати у фоні", "Update in background", "Im Hintergrund aktualisieren", "バックグラウンドで更新", "التحديث في الخلفية", "עדכון ברקע"),
                    (if (vm.liveService) lang.tr("На экране раз в минуту, в фоне — раз в 3 минуты", "На екрані щохвилини, у фоні — раз на 3 хвилини")
                    else lang.tr("На экране раз в минуту, в фоне — примерно раз в 15 минут (раз в 3 минуты — со службой «Ритм на связи»)", "На екрані щохвилини, у фоні — приблизно раз на 15 хвилин (раз на 3 хвилини — зі службою «Ритм на зв'язку»)")),
                    vm.autoSyncEnabled,
                    vm::setAutoSync
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(34.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t("Обновить сейчас", "Оновити зараз", "Update now", "Jetzt aktualisieren", "今すぐ更新", "التحديث الآن", "לעדכן עכשיו"), color = c.textPrimary, fontSize = 15.sp)
                        Text(
                            vm.syncMessage ?: strings.settingsManualSyncSubtitle,
                            color = c.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                    IconChip(
                        icon = RitmIcon.REFRESH,
                        selected = false,
                        spinning = vm.syncing,
                        onClick = { vm.runSync(force = true) },
                        contentDescription = strings.refreshAction
                    )
                }
            }
        }

        // 6. О приложении.
        if (show("about")) item(key = "about") {
            GlassCard(Modifier.fillMaxWidth()) {
                SettingNavRow(
                    RitmIcon.CHART,
                    t("Источники данных и лицензии", "Джерела даних і ліцензії", "Data sources and licenses", "Datenquellen und Lizenzen", "データの出典とライセンス", "مصادر البيانات والتراخيص", "מקורות נתונים ורישיונות"),
                    t("Откуда данные и как связаться", "Звідки дані та як зв'язатися", "Where the data comes from and how to get in touch", "Woher die Daten kommen und Kontakt", "データの出典と連絡先", "مصدر البيانات وطريقة التواصل", "מאיפה הנתונים ואיך ליצור קשר"),
                    onOpenAbout
                )
                SettingNavRow(
                    RitmIcon.WARNING,
                    lang.tr("Застережение", "Застереження"),
                    lang.tr("Неофициальное приложение: точность данных не гарантируется", "Неофіційний застосунок: точність даних не гарантовано")
                ) { showDisclaimer = true }
                if (showDisclaimer) DisclaimerDialog(onAccept = { showDisclaimer = false })
                SettingNavRow(
                    RitmIcon.STAR,
                    lang.tr("Поддержать автора", "Підтримати автора"),
                    lang.tr("Донат на Donatello", "Донат на Donatello")
                ) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(DONATE_URL))) }
                }
                SettingNavRow(
                    RitmIcon.SHARE,
                    lang.tr("Поделиться приложением", "Поділитися застосунком"),
                    lang.tr("Ссылка на скачивание для друзей и родных", "Посилання на завантаження для друзів і рідних")
                ) {
                    val text = lang.tr(
                        "«Ритм» — графики отключений света в Полтаве, напоминания и всё о городе. Скачать: ",
                        "«Ритм» — графіки вимкнень світла в Полтаві, нагадування і все про місто. Завантажити: "
                    ) + "https://github.com/${BuildConfig.UPDATE_REPO}/releases/latest"
                    runCatching {
                        context.startActivity(
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                                lang.tr("Поделиться «Ритмом»", "Поділитися «Ритмом»")
                            )
                        )
                    }
                }
                if (UpdateChecker.isConfigured) {
                    val update = vm.availableUpdate
                    if (update != null) {
                        // Найдена новая версия — та же карточка, что на главной: обновиться можно прямо отсюда.
                        Spacer(Modifier.height(6.dp))
                        UpdateCard(
                            update = update,
                            state = UpdateUiState(vm.updateProgress, vm.updateReady, vm.updateError),
                            onUpdate = vm::startUpdate,
                            onCancel = vm::cancelUpdateDownload,
                            onDismiss = vm::dismissUpdate
                        )
                        Spacer(Modifier.height(6.dp))
                    } else {
                        UpdateCheckRow(
                            title = lang.tr("Обновления", "Оновлення"),
                            subtitle =                             when {
                                vm.checkingUpdate -> lang.tr("Проверяем…", "Перевіряємо…")
                                else -> vm.updateCheckMessage
                                    ?: lang.tr("Сейчас установлена ${UpdateChecker.installedDisplay}", "Зараз встановлено ${UpdateChecker.installedDisplay}")
                            },
                            checking = vm.checkingUpdate,
                            buttonText = lang.tr("Проверить", "Перевірити")
                        ) { vm.checkForUpdates(manual = true) }
                    }
                    SettingNavRow(
                        RitmIcon.CALENDAR,
                        lang.tr("История версий", "Історія версій"),
                        lang.tr("Что менялось — на GitHub", "Що змінювалося — на GitHub")
                    ) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.releasesPage))) }
                    }
                }
                SettingNavRow(
                    RitmIcon.STAR,
                    t("Пройти знакомство заново", "Пройти знайомство знову", "Replay the introduction", "Einführung erneut zeigen", "紹介をもう一度", "إعادة الجولة التعريفية", "להציג שוב את ההיכרות"),
                    t("Повторить первую настройку", "Повторити перше налаштування", "Repeat the initial setup", "Ersteinrichtung wiederholen", "初期設定をやり直す", "إعادة الإعداد الأولي", "לחזור על ההגדרה הראשונית"),
                    vm::replayOnboarding
                )
                CardDivider()
                Text(
                    text = "${strings.appName} ${t("версия", "версія", "version", "Version", "バージョン", "الإصدار", "גרסה")} ${UpdateChecker.installedDisplay}" +
                        if (devUnlocked) t(" · режим разработчика", " · режим розробника", " · developer mode", " · Entwicklermodus", " · 開発者モード", " · وضع المطوّر", " · מצב מפתח") else "",
                    color = c.textSecondary.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .livePress(RoundedCornerShape(8.dp), { versionTaps += 1 }, rim = false)
                        .padding(vertical = 8.dp)
                )
            }
        }

        if (devUnlocked) {
            if (show("developer")) item(key = "developer") {
                GlassCard(Modifier.fillMaxWidth()) {
                    SettingsCardTitle(RitmIcon.KEY, t("Для разработчика", "Для розробника", "For developers", "Für Entwickler", "開発者向け", "للمطوّر", "למפתחים"))
                    Spacer(Modifier.height(8.dp))
                    SettingSwitch(
                        RitmIcon.WARNING,
                        t("Тестовая тревога", "Тестова тривога", "Test alert", "Testalarm", "テスト警報", "إنذار تجريبي", "אזעקת בדיקה"),
                        t("С пометкой «ТЕСТ», до перезапуска", "З позначкою «ТЕСТ», до перезапуску", "Marked «TEST», until restart", "Mit «TEST» markiert, bis zum Neustart", "「テスト」表示、再起動まで", "مع وسم «اختبار» حتى إعادة التشغيل", "מסומן «בדיקה», עד הפעלה מחדש"),
                        vm.alertTestMode,
                        vm::setAlertTest
                    )
                    SettingSwitch(RitmIcon.STAR, strings.settingsDemoMode, strings.settingsDemoModeDesc, vm.demoMode, vm::setDemoEnabled)

                    if (!vm.hasBuiltInApiKey()) {
                        Spacer(Modifier.height(12.dp))
                        Text(strings.settingsApiKeyTitle, color = c.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = {
                                apiKeyInput = it
                                keyError = null
                            },
                            placeholder = { Text(strings.settingsApiKeyPlaceholder) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = c.accent,
                                unfocusedBorderColor = c.textSecondary.copy(alpha = 0.4f),
                                focusedTextColor = c.textPrimary,
                                unfocusedTextColor = c.textPrimary
                            )
                        )
                        if (keyError != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(keyError!!, color = c.danger, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip(
                                text = strings.settingsSaveKey,
                                selected = true,
                                onClick = {
                                    keyError = vm.saveCustomApiKey(apiKeyInput)
                                    if (keyError == null) apiKeyInput = ""
                                },
                                modifier = Modifier.weight(1f)
                            )
                            if (vm.hasAnyApiKey()) {
                                Chip(
                                    text = strings.delete,
                                    selected = false,
                                    onClick = { vm.clearCustomApiKey() },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Chip(
                        text = strings.settingsClearCache,
                        selected = false,
                        onClick = vm::clearScheduleCache,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Обратная связь — внизу: сообщить об ошибке на почту или в Telegram.
        if (show("feedback")) item(key = "feedback") {
            GlassCard(Modifier.fillMaxWidth()) {
                SettingsCardTitle(RitmIcon.WARNING, lang.tr("Обратная связь", "Зворотний зв'язок"))
                Spacer(Modifier.height(6.dp))
                SettingNavRow(
                    RitmIcon.BELL,
                    lang.tr("Сообщить об ошибке", "Повідомити про помилку"),
                    lang.tr("На почту или в Telegram — со скриншотом", "На пошту або в Telegram — зі скриншотом"),
                    onOpenBugReport
                )
            }
        }

        // Отладка: в debug-сборке всегда, в release — после открытия раздела разработчика.
        if (BuildConfig.DEBUG || devUnlocked) {
            if (show("debug_notifications")) item(key = "debug_notifications") {
                GlassCard(Modifier.fillMaxWidth()) {
                    SettingsCardTitle(RitmIcon.BELL, t("Отладка уведомлений", "Налагодження сповіщень", "Notification debugging", "Benachrichtigungs-Debugging", "通知のデバッグ", "تصحيح الإشعارات", "ניפוי התראות"))
                    SettingHint(t("Пример каждого типа уведомлений в его настоящий канал, с пометкой «ТЕСТ».", "Приклад кожного типу сповіщень у його справжній канал, з позначкою «ТЕСТ».", "A sample of every notification type in its real channel, marked «TEST».", "Ein Beispiel jedes Benachrichtigungstyps im echten Kanal, mit «TEST» markiert.", "各種類の通知を実際のチャンネルに「テスト」付きで送信します。", "مثال لكل نوع إشعار في قناته الحقيقية مع وسم «اختبار».", "דוגמה לכל סוג התראה בערוץ האמיתי שלה, מסומנת «בדיקה»."))
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DebugNotificationType.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { type ->
                                    DebugTile(type.title(lang), Modifier.weight(1f)) {
                                        DebugNotifications.send(
                                            context = context,
                                            type = type,
                                            queue = vm.queue,
                                            placeLabel = vm.favorites.firstOrNull { it.queue == vm.queue }?.label,
                                            strings = strings
                                        )
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Заголовок карточки настроек: иконка в цветном кружке и название раздела. */
@Composable
private fun SettingsCardTitle(icon: RitmIcon, title: String) {
    val c = LocalRitmColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(c.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            RitmIconView(icon, c.accent, Modifier.size(17.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

/** Пояснение под подзаголовком группы. */
@Composable
private fun SettingHint(text: String) {
    Text(
        text,
        color = LocalRitmColors.current.textSecondary,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        modifier = Modifier.padding(top = 2.dp)
    )
}

/** «Сховати „Ритм на зв'язку“»: открывает переключатель Android; когда уже скрыто — строка говорит об этом. */
@Composable
private fun HideServiceRow() {
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var shown by remember { mutableStateOf(SensorWatchService.isShown(context)) }
    // Вернулись из настроек Android — перечитываем.
    androidx.compose.runtime.LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { shown = SensorWatchService.isShown(context) }
    }
    SettingNavRow(
        RitmIcon.BELL,
        lang.tr("Уведомление «Ритм на связи»", "Сповіщення «Ритм на зв'язку»"),
        if (shown) lang.tr("Нажмите и выключите — тревоги будут приходить так же быстро", "Натисніть і вимкніть — тривоги надходитимуть так само швидко")
        else lang.tr("Скрыто. Тревоги проверяются как обычно", "Сховано. Тривоги перевіряються, як і раніше")
    ) { runCatching { context.startActivity(SensorWatchService.hideIntent(context)) } }
}

/** Тонкий разделитель между группами внутри карточки. */
@Composable
private fun ColumnScope.CardDivider() {
    Spacer(Modifier.height(12.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(ritmTint(0.08f))
    )
    Spacer(Modifier.height(12.dp))
}

/**
 * Второстепенная кнопка в стиле Material «tonal button»: заливка и обводка в цвете акцента,
 * поэтому сразу видно, что её можно нажать. [external] — стрелка «откроется в другом приложении».
 */
@Composable
private fun SettingAction(icon: RitmIcon, text: String, external: Boolean = false, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .heightIn(min = 48.dp)
            .livePress(shape, onClick, rim = false)
            .background(c.accent.copy(alpha = 0.14f))
            .border(1.dp, c.accent.copy(alpha = 0.4f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        RitmIconView(icon, c.accent, Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            color = c.accent,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (external) {
            Spacer(Modifier.width(6.dp))
            Text("↗", color = c.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Строка-переход: иконка, название, пояснение и стрелка. */
@Composable
private fun SettingNavRow(icon: RitmIcon, title: String, subtitle: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .livePress(RoundedCornerShape(12.dp), onClick, rim = false)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(icon, c.textSecondary, Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 15.sp)
            Text(subtitle, color = c.textSecondary, fontSize = 13.sp)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(18.dp).rotate(-90f))
    }
}

/** Кнопка отладки: компактная плитка, текст до двух строк. */
@Composable
private fun DebugTile(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .livePress(RoundedCornerShape(14.dp), onClick, rim = false)
            .background(ritmTint(0.06f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = c.textPrimary, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 16.sp)
    }
}

@Composable
private fun WarningActionRow(
    message: String,
    actionText: String,
    color: Color,
    onAction: () -> Unit
) {
    val c = LocalRitmColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(message, color = c.textPrimary, fontSize = 14.sp)
        Text(
            text = actionText,
            color = color,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .livePress(RoundedCornerShape(8.dp), onAction, rim = false)
                .padding(vertical = 2.dp)
        )
    }
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Box(
        modifier = Modifier
            .size(46.dp)
            .livePress(CircleShape, onClick, rim = false)
            .background(color)
            .border(
                width = if (selected) 3.dp else 0.dp,
                color = if (selected) c.textPrimary else Color.Transparent,
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            RitmIconView(RitmIcon.CHECK, c.onAccent, Modifier.size(18.dp))
        }
    }
}

/**
 * Переключатель в стиле списка Material: название, пояснение под ним, свитч справа.
 * Переключается нажатием на всю строку, а не только на сам свитч.
 */
@Composable
private fun SettingSwitch(
    icon: RitmIcon,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    val c = LocalRitmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(icon, c.textSecondary, Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 15.sp)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = c.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = c.accent,
                checkedThumbColor = Color.White,
                checkedBorderColor = Color.Transparent
            )
        )
    }
}

/** Выбор часа кнопками «−» и «+» (по кругу 0–23): крупно и понятно, без мелкого колеса времени. */
@Composable
private fun HourStepper(title: String, hour: Int, onChange: (Int) -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = c.textPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        StepButton("−", lang.tr("На час раньше", "На годину раніше", "One hour earlier", "Eine Stunde früher", "1時間早く", "ساعة أبكر", "שעה מוקדם יותר")) { onChange((hour + 23) % 24) }
        Text(
            "%02d:00".format(hour),
            color = c.accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 14.dp)
        )
        StepButton("+", lang.tr("На час позже", "На годину пізніше", "One hour later", "Eine Stunde später", "1時間遅く", "بعد ساعة", "שעה מאוחר יותר")) { onChange((hour + 1) % 24) }
    }
}

@Composable
private fun StepButton(symbol: String, description: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Box(
        Modifier
            .size(48.dp)
            .livePress(CircleShape, onClick, rim = false)
            .background(ritmTint(0.08f))
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(symbol, color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

/** Название раздела настроек — для заголовка его экрана и строки меню. */
fun settingsSectionTitle(id: String, lang: AppLanguage): String = when (id) {
    "queue_places" -> lang.tr("Очередь и места", "Черга та місця")
    "notifications" -> lang.tr("Уведомления", "Сповіщення")
    "appearance" -> lang.tr("Язык и оформление", "Мова та оформлення")
    "data" -> lang.tr("Обновление графика", "Оновлення графіка")
    "about" -> lang.tr("О приложении", "Про застосунок")
    else -> lang.tr("Настройки", "Налаштування")
}

/** Меню настроек: компактные пункты, каждый открывает свой экран — листать почти не нужно. */
@Composable
private fun SettingsMenu(vm: RitmViewModel, onOpenSection: (String) -> Unit, onOpenBugReport: () -> Unit) {
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    val theme = when (vm.themeMode) {
        ThemeMode.SYSTEM -> lang.tr("тема как в системе", "тема як у системі")
        ThemeMode.LIGHT -> lang.tr("светлая тема", "світла тема")
        ThemeMode.DARK -> lang.tr("тёмная тема", "темна тема")
    }
    val places = vm.favorites.size
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassCard(Modifier.fillMaxWidth()) {
            MenuRow(RitmIcon.HOUSE, settingsSectionTitle("queue_places", lang),
                "${strings.queueTitle} ${vm.queue}" + if (places > 0) lang.tr(" · мест: $places", " · місць: $places") else "") { onOpenSection("queue_places") }
            MenuDivider()
            MenuRow(RitmIcon.BELL, settingsSectionTitle("notifications", lang),
                lang.tr("Тревоги, свет, датчик, Telegram, город", "Тривоги, світло, датчик, Telegram, місто")) { onOpenSection("notifications") }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            MenuRow(RitmIcon.DROP, settingsSectionTitle("appearance", lang),
                "${vm.language.displayName} · $theme") { onOpenSection("appearance") }
            MenuDivider()
            // Живая подпись: когда график последний раз обновился и обновляется ли сам.
            val synced = vm.lastSyncAtMs.takeIf { it > 0 }?.let {
                val t = java.time.Instant.ofEpochMilli(it).atZone(KYIV_ZONE)
                val time = "%02d:%02d".format(t.hour, t.minute)
                if (t.toLocalDate() == java.time.LocalDate.now(KYIV_ZONE)) lang.tr("обновлён в $time", "оновлено о $time")
                else lang.tr("обновлён %02d.%02d", "оновлено %02d.%02d").format(t.dayOfMonth, t.monthValue)
            } ?: lang.tr("ещё не обновлялся", "ще не оновлювався")
            MenuRow(RitmIcon.REFRESH, settingsSectionTitle("data", lang),
                synced.replaceFirstChar { it.uppercase() } + " · " +
                    if (vm.autoSyncEnabled) (if (vm.liveService) lang.tr("в фоне раз в 3 мин", "у фоні раз на 3 хв") else lang.tr("на экране раз в минуту", "на екрані щохвилини")) else lang.tr("автообновление выключено", "автооновлення вимкнено")
            ) { onOpenSection("data") }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            MenuRow(RitmIcon.EYE, settingsSectionTitle("about", lang),
                lang.tr("Версия ${UpdateChecker.installedDisplay} · источники · поделиться", "Версія ${UpdateChecker.installedDisplay} · джерела · поділитися")) { onOpenSection("about") }
            MenuDivider()
            MenuRow(RitmIcon.SHARE, lang.tr("Сообщить об ошибке", "Повідомити про помилку"),
                lang.tr("На почту или в Telegram — со скриншотом", "На пошту або в Telegram — зі скриншотом"), onOpenBugReport)
        }
    }
}

@Composable
private fun MenuRow(icon: RitmIcon, title: String, subtitle: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Row(
        Modifier.fillMaxWidth()
            .livePress(RoundedCornerShape(14.dp), onClick, glow = c.accent, glowAlpha = 0.16f, rim = false, growDp = 3f)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) { RitmIconView(icon, c.accent, Modifier.size(18.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, color = c.textSecondary, fontSize = 12.sp, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp).rotate(-90f))
    }
}

@Composable
private fun MenuDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 46.dp).height(1.dp).background(ritmTint(0.08f)))
}

/**
 * Строка-действие «Обновления»: справа кнопка «Перевірити», а не стрелка — проверка происходит
 * прямо здесь, результат появляется в подписи. Пока идёт проверка — вращающийся индикатор.
 */
@Composable
private fun UpdateCheckRow(title: String, subtitle: String, checking: Boolean, buttonText: String, onCheck: () -> Unit) {
    val c = LocalRitmColors.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(RitmIcon.REFRESH, c.textSecondary, Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 15.sp)
            Text(subtitle, color = c.textSecondary, fontSize = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .heightIn(min = 36.dp)
                .then(if (checking) Modifier.clip(RoundedCornerShape(50)) else Modifier.livePress(RoundedCornerShape(50), onCheck, glow = c.accent, glowAlpha = 0.2f, rim = false))
                .background(c.accent.copy(alpha = 0.14f))
                .border(1.dp, c.accent.copy(alpha = 0.35f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (checking) {
                androidx.compose.material3.CircularProgressIndicator(
                    color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp)
                )
            } else {
                Text(buttonText, color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

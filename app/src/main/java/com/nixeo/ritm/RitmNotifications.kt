package com.nixeo.ritm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object RitmNotifications {
    private const val CHANNEL_REMINDERS = "ritm_reminders"
    private const val CHANNEL_CHANGES = "ritm_changes"
    private const val CHANNEL_ALERTS = "ritm_alerts"
    private const val CHANNEL_CITY = "ritm_city"
    private const val CHANNEL_EMERGENCY = "ritm_emergency"
    private const val CHANNEL_UPDATES = "ritm_updates"
    private const val UPDATE_NOTIFICATION_ID = 4301

    /** Новая версия приложения — тихий канал, по нажатию открывается приложение с карточкой обновления. */
    fun showUpdate(context: Context, update: AppUpdate, strings: RitmStrings) {
        val nm = ensureChannels(context, strings)
        val l = strings.lang
        val title = l.tr("Доступна новая версия «Ритма» — ${update.versionName}", "Доступна нова версія «Ритму» — ${update.versionName}")
        val text = update.notes.lineSequence().firstOrNull { it.isNotBlank() }?.removePrefix("• ")
            ?: l.tr("Нажмите, чтобы обновить", "Натисніть, щоб оновити")
        notify(context, nm, CHANNEL_UPDATES, UPDATE_NOTIFICATION_ID, title, text)
    }

    fun areNotificationsEnabled(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.areNotificationsEnabled()
    }

    fun show(context: Context, id: Int, title: String, text: String) {
        showReminder(context, id, title, text, stringsFor(RitmStorage(context).language))
    }

    /** Воздушная тревога — отдельный канал: его можно настроить отдельно от напоминаний о свете. */
    fun showAlert(context: Context, id: Int, title: String, text: String) {
        val nm = ensureChannels(context, stringsFor(RitmStorage(context).language))
        notify(context, nm, CHANNEL_ALERTS, id, title, text)
    }

    /** Новости и новые сеансы кино — негромкий канал «Город». */
    fun showCity(context: Context, id: Int, title: String, text: String) {
        val nm = ensureChannels(context, stringsFor(RitmStorage(context).language))
        notify(context, nm, CHANNEL_CITY, id, title, text)
    }

    fun showReminder(
        context: Context,
        id: Int,
        title: String,
        text: String,
        strings: RitmStrings
    ) {
        val nm = ensureChannels(context, strings)
        notify(context, nm, CHANNEL_REMINDERS, id, title, text)
    }

    fun showChange(
        context: Context,
        id: Int,
        title: String,
        text: String,
        strings: RitmStrings
    ) {
        val nm = ensureChannels(context, strings)
        notify(context, nm, CHANNEL_CHANGES, id, title, text)
    }

    /** Аварийные отключения — отдельный канал с высокой важностью и вибрацией, его можно настроить отдельно. */
    fun showEmergency(context: Context, id: Int, title: String, text: String, strings: RitmStrings) {
        val nm = ensureChannels(context, strings)
        notify(context, nm, CHANNEL_EMERGENCY, id, title, text)
    }

    fun showTest(context: Context, strings: RitmStrings) {
        val l = strings.lang
        val title = l.tr("Тест уведомлений Ритм", "Тест сповіщень Ритм", "Rytm notification test", "Rytm-Testbenachrichtigung",
            "リトムの通知テスト", "اختبار إشعارات ريتم", "בדיקת התראות ריתם")
        val body = l.tr(
            "Уведомления работают корректно — вы получите предупреждение перед сменой света.",
            "Сповіщення працюють коректно — ви отримаєте попередження перед зміною світла.",
            "Notifications work — you'll get a heads-up before the power changes.",
            "Benachrichtigungen funktionieren — du wirst vor jeder Stromänderung gewarnt.",
            "通知は正常です。電気が切り替わる前にお知らせします。",
            "الإشعارات تعمل — ستتلقى تنبيهًا قبل تغيّر الكهرباء.",
            "ההתראות עובדות — תקבלו התראה לפני שינוי בחשמל."
        )
        showReminder(context, 991_001, title, body, strings)
    }

    /**
     * Каналы уведомлений. createNotificationChannel вызывается каждый раз: для существующего канала
     * Android обновляет название и описание — так они следуют за языком приложения.
     * Важность и вибрацию после создания поменять нельзя, это решает пользователь в настройках.
     */
    private fun ensureChannels(context: Context, strings: RitmStrings): NotificationManager {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val l = strings.lang
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_REMINDERS,
                l.tr("Напоминания о переключениях", "Нагадування про перемикання", "Switch reminders", "Umschalt-Erinnerungen",
                    "切り替えの通知", "تذكيرات التبديل", "תזכורות מעבר"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = l.tr(
                    "Предупреждения перед отключением или включением света",
                    "Попередження перед вимкненням або увімкненням світла",
                    "Heads-up before power goes off or comes back",
                    "Hinweis vor Abschaltung oder Rückkehr des Stroms",
                    "停電・復旧の前のお知らせ",
                    "تنبيه قبل انقطاع الكهرباء أو عودتها",
                    "התראה לפני הפסקה או חזרת חשמל"
                )
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_CHANGES,
                l.tr("Изменения графика", "Зміни графіка", "Schedule changes", "Planänderungen", "スケジュールの変更", "تغييرات الجدول", "שינויים בלו״ז"),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = l.tr(
                    "Уведомления, когда оператор обновляет график",
                    "Сповіщення, коли оператор оновлює графік",
                    "When the operator updates the schedule",
                    "Wenn der Netzbetreiber den Plan aktualisiert",
                    "電力会社がスケジュールを更新したとき",
                    "عندما يحدّث المشغّل الجدول",
                    "כשחברת החשמל מעדכנת את הלו״ז"
                )
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERTS,
                l.tr("Воздушная тревога", "Повітряна тривога", "Air raid alert", "Luftalarm", "空襲警報", "إنذار غارة جوية", "אזעקת התקפה אווירית"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = l.tr(
                    "Начало тревоги и смена уровня опасности. Мгновенно — пока приложение открыто, в фоне — с задержкой до ~15 мин.",
                    "Початок тривоги та зміна рівня небезпеки. Миттєво — поки застосунок відкритий, у фоні — із затримкою до ~15 хв.",
                    "Alert start and threat level changes. Instant while the app is open, up to ~15 min late in the background.",
                    "Alarmbeginn und Änderung der Gefahrenstufe. Sofort bei offener App, im Hintergrund bis zu ~15 Min. verzögert.",
                    "警報の開始と危険度の変化。アプリを開いている間は即時、バックグラウンドでは最大約15分遅れます。",
                    "بدء الإنذار وتغيّر مستوى الخطر. فوري والتطبيق مفتوح، وبتأخير حتى ~15 د في الخلفية.",
                    "תחילת אזעקה ושינוי רמת סכנה. מיידי כשהאפליקציה פתוחה, ברקע באיחור של עד ~15 דק׳."
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 500)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_EMERGENCY,
                l.tr("Аварийные отключения", "Аварійні вимкнення", "Emergency outages", "Notabschaltungen", "緊急停電", "انقطاعات طارئة", "הפסקות חירום"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = l.tr(
                    "Когда оператор объявляет аварийные отключения и график может не действовать",
                    "Коли оператор оголошує аварійні вимкнення і графік може не діяти",
                    "When the operator announces emergency outages and the schedule may not apply",
                    "Wenn der Netzbetreiber Notabschaltungen ankündigt und der Plan evtl. nicht gilt",
                    "電力会社が緊急停電を発表し、スケジュールが適用されない可能性があるとき",
                    "عندما يعلن المشغّل انقطاعات طارئة وقد لا يُطبَّق الجدول",
                    "כשחברת החשמל מכריזה על הפסקות חירום והלו״ז עלול לא לחול"
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 200, 300)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_CITY,
                l.tr("Город: новости и кино", "Місто: новини та кіно", "City: news and cinema", "Stadt: Nachrichten und Kino",
                    "街：ニュースと映画", "المدينة: الأخبار والسينما", "העיר: חדשות וקולנוע"),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = l.tr("Новые новости Полтавы и новые сеансы в кино", "Нові новини Полтави та нові сеанси в кіно",
                    "New Poltava news and new cinema showtimes", "Neue Nachrichten aus Poltawa und neue Kinovorstellungen",
                    "ポルタヴァの新着ニュースと映画の新しい上映回", "أخبار بولتافا الجديدة وعروض السينما الجديدة",
                    "חדשות חדשות מפולטבה והקרנות חדשות")
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_UPDATES,
                l.tr("Обновления приложения", "Оновлення застосунку"),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = l.tr("Когда выходит новая версия «Ритма»", "Коли виходить нова версія «Ритму»")
            }
        )
        return nm
    }

    private fun notify(
        context: Context,
        nm: NotificationManager,
        channelId: String,
        id: Int,
        title: String,
        text: String
    ) {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_ritm)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(id, notification)
        // Важное о свете и тревогах — ещё и в Telegram, если пользователь подключил своего бота.
        if (channelId in TELEGRAM_CHANNELS) TelegramRelay.enqueue(context, title, text)
    }

    /** Какие уведомления дублировать в Telegram: о свете, графике, аварийных и тревогах (не новости). */
    private val TELEGRAM_CHANNELS = setOf(CHANNEL_REMINDERS, CHANNEL_CHANGES, CHANNEL_EMERGENCY, CHANNEL_ALERTS)
}


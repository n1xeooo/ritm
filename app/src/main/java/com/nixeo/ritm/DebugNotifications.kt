package com.nixeo.ritm

import android.content.Context

/** Типы уведомлений, которые можно отправить из отладочного раздела настроек. */
enum class DebugNotificationType {
    REMINDER_OUT,
    REMINDER_ON,
    SCHEDULE_CHANGED,
    TOMORROW_PUBLISHED,
    TOMORROW_SUMMARY,
    EMERGENCY,
    ALERT,
    NEWS,
    CINEMA,
    APP_UPDATE;

    fun title(lang: AppLanguage): String = when (this) {
        REMINDER_OUT -> lang.tr("Напоминание: отключение", "Нагадування: вимкнення", "Reminder: power off", "Erinnerung: Abschaltung", "通知：停電", "تذكير: انقطاع", "תזכורת: הפסקה")
        REMINDER_ON -> lang.tr("Напоминание: включение", "Нагадування: увімкнення", "Reminder: power on", "Erinnerung: Strom kommt", "通知：復旧", "تذكير: عودة الكهرباء", "תזכורת: חזרת חשמל")
        SCHEDULE_CHANGED -> lang.tr("График изменён", "Графік змінено", "Schedule changed", "Plan geändert", "スケジュール変更", "تغيّر الجدول", "הלו״ז השתנה")
        TOMORROW_PUBLISHED -> lang.tr("Опубликован график на завтра", "Опубліковано графік на завтра", "Tomorrow's schedule published", "Plan für morgen veröffentlicht", "明日のスケジュール公開", "نُشر جدول الغد", "הלו״ז למחר פורסם")
        TOMORROW_SUMMARY -> lang.tr("Сводка на завтра", "Зведення на завтра", "Tomorrow summary", "Zusammenfassung für morgen", "明日のまとめ", "ملخص الغد", "סיכום למחר")
        EMERGENCY -> lang.tr("Аварийные отключения", "Аварійні вимкнення", "Emergency outages", "Notabschaltungen", "緊急停電", "انقطاعات طارئة", "הפסקות חירום")
        ALERT -> lang.tr("Воздушная тревога", "Повітряна тривога", "Air raid alert", "Luftalarm", "空襲警報", "إنذار غارة جوية", "אזעקת התקפה אווירית")
        NEWS -> lang.tr("Новость", "Новина", "News", "Nachricht", "ニュース", "خبر", "חדשה")
        CINEMA -> lang.tr("Новые сеансы в кино", "Нові сеанси в кіно", "New cinema showtimes", "Neue Kinovorstellungen", "映画の新しい上映回", "عروض سينما جديدة", "הקרנות חדשות בקולנוע")
        APP_UPDATE -> lang.tr("Новая версия приложения", "Нова версія застосунку", "New app version")
    }
}

/**
 * Отправляет пример уведомления каждого типа: тот же канал и тот же формат текста,
 * что и у настоящих, но на выдуманных данных, с пометкой «ТЕСТ» и своими id,
 * чтобы не затирать настоящие уведомления.
 */
object DebugNotifications {
    private const val BASE_ID = 992_000

    fun send(
        context: Context,
        type: DebugNotificationType,
        queue: String,
        placeLabel: String?,
        strings: RitmStrings
    ) {
        val lang = strings.lang
        val test = lang.tr("ТЕСТ · ", "ТЕСТ · ", "TEST · ", "TEST · ", "テスト · ", "اختبار · ", "בדיקה · ")
        val id = BASE_ID + type.ordinal
        val place = placeLabel?.takeIf { it.isNotBlank() }
        val placeSuffix = place?.let { " · $it" }.orEmpty()

        when (type) {
            DebugNotificationType.REMINDER_OUT, DebugNotificationType.REMINDER_ON -> {
                val state = if (type == DebugNotificationType.REMINDER_OUT) SlotState.OUT else SlotState.ON
                RitmNotifications.showReminder(
                    context, id,
                    "$test${strings.queueTitle} $queue$placeSuffix",
                    reminderText(state, 15, "18:00", lang),
                    strings
                )
            }

            DebugNotificationType.SCHEDULE_CHANGED -> {
                val before = sampleDay(36..39)
                val after = sampleDay(20..23, 36..39)
                val notice = buildScheduleChangeNotice(
                    before, after, queue, place, isTomorrow = true, fromSlot = 0, strings = strings
                ) ?: return
                RitmNotifications.showChange(context, id, test + notice.title, notice.text, strings)
            }

            DebugNotificationType.TOMORROW_PUBLISHED -> {
                val notice = buildTomorrowPublishedNotice(sampleDay(20..23, 36..39), queue, place, strings) ?: return
                RitmNotifications.showChange(context, id, test + notice.title, notice.text, strings)
            }

            DebugNotificationType.TOMORROW_SUMMARY -> {
                val notice = TomorrowSummary.build(sampleDay(12..17, 36..39), queue, place, strings) ?: return
                RitmNotifications.showChange(context, id, test + notice.title, notice.text, strings)
            }

            DebugNotificationType.EMERGENCY -> {
                val notice = buildEmergencyNotice(queue, place, "Полтаваобленерго", strings)
                RitmNotifications.showEmergency(context, id, test + notice.title, notice.text, strings)
            }

            DebugNotificationType.ALERT -> {
                val ukPlace = "Полтавська область"
                val now = nowKyiv()
                val alert = AlertState(
                    configured = true,
                    active = true,
                    text = AlertTexts.line("air_raid", ukPlace, "%02d:%02d".format(now.hour, now.minute), lang),
                    kind = AlertTexts.kind("air_raid", lang),
                    place = ukPlace,
                    test = true,
                    level = AlertLevel.RED,
                    kindCode = "air_raid"
                )
                RitmNotifications.showAlert(
                    context, id,
                    test + lang.tr("Тревога в Полтаве", "Тривога у Полтаві", "Alert in Poltava", "Alarm in Poltawa", "ポルタヴァで警報", "إنذار في بولتافا", "אזעקה בפולטבה"),
                    AlertTexts.notification(alert, lang)
                )
            }

            DebugNotificationType.APP_UPDATE -> RitmNotifications.showUpdate(
                context,
                AppUpdate(
                    versionName = "9.9.0",
                    apkUrl = "https://github.com/${BuildConfig.UPDATE_REPO}/releases",
                    apkSize = 0,
                    notes = "• " + lang.tr("Пример: что нового в этой версии", "Приклад: що нового в цій версії", "Example: what's new in this version"),
                    pageUrl = UpdateChecker.releasesPage
                ),
                strings
            )

            DebugNotificationType.NEWS -> RitmNotifications.showCity(
                context, id,
                test + lang.tr("Новости Полтавы", "Новини Полтави", "Poltava news", "Nachrichten aus Poltawa", "ポルタヴァのニュース", "أخبار بولتافا", "חדשות פולטבה"),
                lang.tr("Пример заголовка новости для проверки уведомления", "Приклад заголовка новини для перевірки сповіщення", "Sample news headline to test the notification", "Beispiel-Schlagzeile zum Testen der Benachrichtigung", "通知テスト用のニュース見出しの例", "مثال لعنوان خبر لاختبار الإشعار", "כותרת לדוגמה לבדיקת ההתראה")
            )

            DebugNotificationType.CINEMA -> RitmNotifications.showCity(
                context, id,
                test + lang.tr("Новые сеансы в кино", "Нові сеанси в кіно", "New cinema showtimes", "Neue Kinovorstellungen", "映画の新しい上映回", "عروض سينما جديدة", "הקרנות חדשות בקולנוע"),
                lang.tr("Multiplex Экватор: Пример фильма. Новых сеансов: 3", "Multiplex Екватор: Приклад фільму. Нових сеансів: 3", "Multiplex Ekvator: Sample film. New showtimes: 3", "Multiplex Ekwator: Beispielfilm. Neue Vorstellungen: 3", "Multiplex エクヴァトル：サンプル映画。新しい上映回: 3", "Multiplex إكفاتور: فيلم تجريبي. عروض جديدة: 3", "Multiplex אקווטור: סרט לדוגמה. הקרנות חדשות: 3")
            )
        }
    }

    /** Сутки со светом, кроме указанных диапазонов слотов (там отключение). */
    private fun sampleDay(vararg outages: IntRange): List<SlotState> =
        List(SLOTS_PER_DAY) { slot -> if (outages.any { slot in it }) SlotState.OUT else SlotState.ON }
}

package com.nixeo.ritm

/** Готовый текст уведомления об изменении графика. */
data class ScheduleChangeNotice(val title: String, val text: String)

private enum class ChangeKind { ADDED_OUTAGE, CANCELED_OUTAGE, LIGHT_CONFIRMED, UNSURE }

private fun changeKind(from: SlotState, to: SlotState): ChangeKind? = when {
    from == to -> null
    to == SlotState.OUT -> ChangeKind.ADDED_OUTAGE
    to == SlotState.MAYBE -> ChangeKind.UNSURE
    from == SlotState.OUT -> ChangeKind.CANCELED_OUTAGE
    else -> ChangeKind.LIGHT_CONFIRMED
}

private const val MAX_CHANGES_SHOWN = 3
private const val MAX_OUTAGES_SHOWN = 4

/**
 * Понятное уведомление об изменении графика очереди на сегодня или завтра:
 * первая строка — что изменилось человеческим языком («Новое отключение 10:00–12:00»),
 * вторая — какие отключения остались в итоге.
 *
 * Для сегодняшнего дня изменения в уже прошедших слотах (до [fromSlot]) не учитываются.
 * Возвращает null, если значимых изменений нет и уведомлять не о чем.
 */
fun buildScheduleChangeNotice(
    before: List<SlotState>,
    after: List<SlotState>,
    queue: String,
    placeLabel: String?,
    isTomorrow: Boolean,
    fromSlot: Int,
    strings: RitmStrings
): ScheduleChangeNotice? {
    if (before.size != SLOTS_PER_DAY || after.size != SLOTS_PER_DAY) return null
    val l = strings.lang
    val start = if (isTomorrow) 0 else fromSlot.coerceIn(0, SLOTS_PER_DAY)

    val changes = mutableListOf<String>()
    var i = start
    while (i < SLOTS_PER_DAY) {
        val kind = changeKind(before[i], after[i])
        if (kind == null) {
            i++
            continue
        }
        val runStart = i
        while (i < SLOTS_PER_DAY && changeKind(before[i], after[i]) == kind) i++
        changes += changePhrase(kind, timeRange(slotToTime(runStart), slotToTime(i)), l)
    }
    if (changes.isEmpty()) return null

    val place = placeLabel?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
    val title = "${strings.queueTitle} $queue$place: " + if (isTomorrow) {
        l.tr("график на завтра изменён", "графік на завтра змінено", "tomorrow's schedule changed",
            "Plan für morgen geändert", "明日のスケジュールが変更されました", "تغيّر جدول الغد", "הלו״ז למחר השתנה")
    } else {
        l.tr("график на сегодня изменён", "графік на сьогодні змінено", "today's schedule changed",
            "Plan für heute geändert", "今日のスケジュールが変更されました", "تغيّر جدول اليوم", "הלו״ז להיום השתנה")
    }

    val changesLine = buildString {
        append(changes.take(MAX_CHANGES_SHOWN).joinToString(". "))
        val rest = changes.size - MAX_CHANGES_SHOWN
        if (rest > 0) append(
            l.tr(". Ещё изменений: $rest", ". Ще змін: $rest", ". More changes: $rest", ". Weitere Änderungen: $rest",
                "。ほかに変更 $rest 件", ". تغييرات أخرى: $rest", ". שינויים נוספים: $rest")
        )
    }

    return ScheduleChangeNotice(title, changesLine + "\n" + outagesLine(after, start, isTomorrow, strings))
}

/**
 * Уведомление о том, что график на завтра появился впервые (раньше его не было вовсе).
 * Возвращает null, если в графике нет ни одного известного слота.
 */
fun buildTomorrowPublishedNotice(
    slots: List<SlotState>,
    queue: String,
    placeLabel: String?,
    strings: RitmStrings
): ScheduleChangeNotice? {
    if (slots.size != SLOTS_PER_DAY || slots.all { it == SlotState.MAYBE }) return null
    val l = strings.lang

    val place = placeLabel?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
    val title = "${strings.queueTitle} $queue$place: " +
        l.tr("опубликован график на завтра", "опубліковано графік на завтра", "tomorrow's schedule is out",
            "Plan für morgen veröffentlicht", "明日のスケジュールが公開されました", "نُشر جدول الغد", "הלו״ז למחר פורסם")

    val text = buildString {
        append(outagesLine(slots, start = 0, isTomorrow = true, strings = strings))
        val maybeMinutes = slots.count { it == SlotState.MAYBE } * 30
        if (maybeMinutes > 0) {
            val d = strings.formatDuration(maybeMinutes)
            append(
                l.tr("\nВозможны изменения: $d", "\nМожливі зміни: $d", "\nMay change: $d", "\nÄnderungen möglich: $d",
                    "\n変更の可能性: $d", "\nقد يتغير: $d", "\nייתכנו שינויים: $d")
            )
        }
    }
    return ScheduleChangeNotice(title, text)
}

/** Уведомление об аварийных отключениях: график может не действовать, свет могут отключить в любой момент. */
fun buildEmergencyNotice(queue: String, placeLabel: String?, operator: String, strings: RitmStrings): ScheduleChangeNotice {
    val l = strings.lang
    val place = placeLabel?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
    val title = strings.emergencyBannerTitle + " · ${strings.mid(strings.queueTitle)} $queue$place"
    val who = operator.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
    val text = l.tr(
        "Оператор$who объявил аварийные отключения: график может не действовать, свет могут отключить в любой момент. Зарядите телефон и павербанк.",
        "Оператор$who оголосив аварійні вимкнення: графік може не діяти, світло можуть вимкнути будь-коли. Зарядіть телефон і павербанк.",
        "The operator$who announced emergency outages: the schedule may not apply and power can go off at any time. Charge your phone and power bank.",
        "Der Netzbetreiber$who hat Notabschaltungen angekündigt: Der Plan gilt evtl. nicht, der Strom kann jederzeit ausfallen. Handy und Powerbank laden.",
        "電力会社$who が緊急停電を発表しました。スケジュールは適用されず、いつでも停電する可能性があります。スマホとバッテリーを充電してください。",
        "أعلن المشغّل$who عن انقطاعات طارئة: قد لا يُطبَّق الجدول وقد تنقطع الكهرباء في أي وقت. اشحن هاتفك وبنك الطاقة.",
        "חברת החשמל$who הכריזה על הפסקות חירום: ייתכן שהלו״ז לא יתקיים והחשמל עלול להיפסק בכל רגע. טענו טלפון וסוללה ניידת."
    )
    return ScheduleChangeNotice(title, text)
}

/** Одно изменение графика простыми словами; [tone]: -1 — стало хуже (новое отключение), 1 — лучше, 0 — неясно. */
data class ScheduleChangeLine(val text: String, val tone: Int)

/** Все изменения между двумя версиями графика за день — для истории изменений на вкладке «Свет». */
fun describeScheduleChanges(before: List<SlotState>, after: List<SlotState>, strings: RitmStrings): List<ScheduleChangeLine> {
    if (before.size != SLOTS_PER_DAY || after.size != SLOTS_PER_DAY) return emptyList()
    val out = mutableListOf<ScheduleChangeLine>()
    var i = 0
    while (i < SLOTS_PER_DAY) {
        val kind = changeKind(before[i], after[i])
        if (kind == null) {
            i++
            continue
        }
        val runStart = i
        while (i < SLOTS_PER_DAY && changeKind(before[i], after[i]) == kind) i++
        val tone = when (kind) {
            ChangeKind.ADDED_OUTAGE -> -1
            ChangeKind.CANCELED_OUTAGE, ChangeKind.LIGHT_CONFIRMED -> 1
            ChangeKind.UNSURE -> 0
        }
        out += ScheduleChangeLine(changePhrase(kind, timeRange(slotToTime(runStart), slotToTime(i)), strings.lang), tone)
    }
    return out
}

private fun changePhrase(kind: ChangeKind, range: String, l: AppLanguage): String = when (kind) {
    ChangeKind.ADDED_OUTAGE -> l.tr("Новое отключение $range", "Нове вимкнення $range", "New outage $range",
        "Neue Abschaltung $range", "新たな停電 $range", "انقطاع جديد $range", "הפסקה חדשה $range")
    ChangeKind.CANCELED_OUTAGE -> l.tr("Отключение $range отменено", "Вимкнення $range скасовано", "Outage $range canceled",
        "Abschaltung $range entfällt", "停電 $range は中止", "أُلغي الانقطاع $range", "ההפסקה $range בוטלה")
    ChangeKind.LIGHT_CONFIRMED -> l.tr("Свет будет $range", "Світло буде $range", "Power on $range",
        "Strom da $range", "通電 $range", "الكهرباء متوفرة $range", "יהיה חשמל $range")
    ChangeKind.UNSURE -> l.tr("$range — возможны изменения", "$range — можливі зміни", "$range — may change",
        "$range — Änderungen möglich", "$range — 変更の可能性", "$range — قد يتغير", "$range — ייתכנו שינויים")
}

/** Итог: отключения после изменения (для сегодня — только те, что ещё не закончились). */
private fun outagesLine(
    after: List<SlotState>,
    start: Int,
    isTomorrow: Boolean,
    strings: RitmStrings
): String {
    val l = strings.lang
    val outages = runsOf(after).filter { it.state == SlotState.OUT && it.endSlot > start }
    if (outages.isEmpty()) {
        return if (isTomorrow) {
            l.tr("Отключений по графику нет", "Вимкнень за графіком немає", "No outages scheduled",
                "Keine Abschaltungen geplant", "停電の予定はありません", "لا انقطاعات مجدولة", "אין הפסקות מתוכננות")
        } else {
            l.tr("Отключений по графику больше нет", "Вимкнень за графіком більше немає", "No more outages scheduled",
                "Keine weiteren Abschaltungen geplant", "これ以上停電の予定はありません", "لا مزيد من الانقطاعات المجدولة", "אין עוד הפסקות מתוכננות")
        }
    }
    val prefix = if (isTomorrow) {
        l.tr("Отключения", "Вимкнення", "Outages", "Abschaltungen", "停電", "الانقطاعات", "הפסקות")
    } else {
        l.tr("Оставшиеся отключения", "Решта вимкнень", "Remaining outages", "Restliche Abschaltungen",
            "残りの停電", "الانقطاعات المتبقية", "הפסקות שנותרו")
    }
    val list = outages.take(MAX_OUTAGES_SHOWN).joinToString(", ") { timeRange(it.startText, it.endText) } +
        if (outages.size > MAX_OUTAGES_SHOWN) ", …" else ""
    val total = strings.formatDuration(outages.sumOf { it.durationMinutes })
    return "$prefix: $list ($total)"
}

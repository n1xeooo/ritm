package com.nixeo.ritm

import java.time.ZoneId

/** Подпись источника у сохранённых графиков. */
const val DEFAULT_SOURCE_NAME = "Ритм"
const val SCHEDULE_SOURCE_NAME = "Ритм"

/** Часовой пояс, в котором живёт график. */
val KYIV_ZONE: ZoneId = ZoneId.of("Europe/Kyiv")

const val SLOTS_PER_DAY = 48

val ALL_QUEUES = listOf(
    "1.1", "1.2", "2.1", "2.2",
    "3.1", "3.2", "4.1", "4.2",
    "5.1", "5.2", "6.1", "6.2"
)

enum class SlotState(val code: Int, val label: String) {
    ON(0, "Свет есть"),
    OUT(1, "Света нет"),
    MAYBE(2, "Возможны изменения");

    companion object {
        fun fromCode(code: Int): SlotState = entries.firstOrNull { it.code == code } ?: MAYBE
    }
}

/**
 * Один вариант графика на дату.
 * queues: очередь -> 48 получасовых слотов (00:00, 00:30, ... 23:30).
 */
data class ScheduleVersion(
    val id: String,
    val dayKey: String,
    val dateLabel: String,
    val updatedAt: String,
    val source: String,
    val queues: Map<String, List<SlotState>>,
    val availableQueues: Set<String> = emptySet(),
    val updatedAtEpochMillis: Long = 0L,
    val isEmergency: Boolean = false,
    val regionName: String = "",
    val operatorName: String = "",
    val isDemo: Boolean = false
)

/** Непрерывный отрезок одного состояния: слоты [startSlot, endSlot). */
data class OutageInterval(val startSlot: Int, val endSlot: Int, val state: SlotState) {
    val startText: String get() = slotToTime(startSlot)
    val endText: String get() = slotToTime(endSlot)
    val durationMinutes: Int get() = (endSlot - startSlot) * 30
}

data class ContinuityAnalytics(
    val currentState: SlotState,
    val nextState: SlotState?,
    val secondsToNextChange: Int,
    val nextChangeTime: String,
    val crossesMidnight: Boolean,
    val currentIntervalTotalMinutes: Int,
    val hoursOut: Float,
    val hoursOn: Float,
    val hoursMaybe: Float,
    val longestOnMinutes: Int,
    val longestOutMinutes: Int,
    val uptimePercent: Int,
    val outageIntervals: List<OutageInterval>
)

data class FavoritePlace(
    val queue: String,
    val label: String = "",
    /** Присылать напоминания и изменения графика и для этого места, а не только для основной очереди. */
    val notify: Boolean = false,
    /** Где это место на карте (для «Мої місця на мапі»); null — ещё не отмечено. */
    val lat: Double? = null,
    val lon: Double? = null
)

data class DailyPowerStat(
    val dateLabel: String,
    val shortDate: String,
    val hoursOn: Float,
    val hoursOut: Float,
    val hoursMaybe: Float
)

data class WeeklyStats(
    val days: List<DailyPowerStat>,
    val avgHoursOn: Float,
    val avgHoursOut: Float,
    val uptimePercent: Int
)

/**
 * Android 13+: язык приложения для системы — плитка, описание виджета и «Язык приложения»
 * в настройках телефона показываются на том же языке, что и сам «Ритм». Без лишних вызовов:
 * смена языка пересоздаёт экран.
 */
fun applySystemLocale(context: android.content.Context, lang: AppLanguage) {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
    runCatching {
        val lm = context.getSystemService(android.app.LocaleManager::class.java) ?: return
        val wanted = android.os.LocaleList.forLanguageTags(lang.code)
        if (lm.applicationLocales.toLanguageTags() != wanted.toLanguageTags()) lm.applicationLocales = wanted
    }
}

/**
 * Языки интерфейса. Названия — на самом языке, чтобы человек нашёл свой, даже если сейчас включён чужой.
 * [isRtl] — письмо справа налево: интерфейс зеркалится (шкалы времени остаются слева направо).
 * [enabled] — язык доступен пользователю. Сейчас включены русский, украинский и английский; переводы
 * на остальные языки остаются в коде, чтобы вернуть язык, достаточно поставить enabled = true.
 */
enum class AppLanguage(
    val code: String,
    val displayName: String,
    val isRtl: Boolean = false,
    val enabled: Boolean = true
) {
    RU("ru", "Русский"),
    UK("uk", "Українська"),
    EN("en", "English"),
    DE("de", "Deutsch", enabled = false),
    JA("ja", "日本語", enabled = false),
    AR("ar", "العربية", isRtl = true, enabled = false),
    HE("he", "עברית", isRtl = true, enabled = false);

    /** Строка на языке интерфейса. Порядок аргументов один для всего приложения; выключенным языкам достаётся английский. */
    fun tr(ru: String, uk: String, en: String): String = when (this) { RU -> ru; UK -> uk; else -> en }

    /** Запись таблицы, где есть только русский и украинский: английский берём из словаря [English]. */
    fun tr(ru: String, uk: String): String = when (this) { RU -> ru; UK -> uk; else -> English[uk] ?: uk }

    /** Числа с единицами («36,90 грн за л») собираются по-украински; по-английски — «36.90 UAH per l». */
    fun units(text: String): String = if (this == RU || this == UK) text else English.units(text)

    /** Язык дат: «вівторок, 29 грудня» или «Tuesday, 29 December». */
    val locale: java.util.Locale get() = java.util.Locale.forLanguageTag(if (this == EN) "en-GB" else code)

    fun tr(ru: String, uk: String, en: String, de: String, ja: String, ar: String, he: String): String = when (this) {
        RU -> ru
        UK -> uk
        EN -> en
        DE -> de
        JA -> ja
        AR -> ar
        HE -> he
    }

    companion object {
        /** Языки, которые можно выбрать в настройках и при первом запуске. */
        val available: List<AppLanguage> get() = entries.filter { it.enabled }

        /** Сохранённый язык; выключенный или неизвестный — по языку системы. */
        fun fromCode(code: String?): AppLanguage =
            available.firstOrNull { it.code == code } ?: fromSystem(java.util.Locale.getDefault().language)

        /**
         * Язык по системе: если основной язык телефона русский — русский, при любом другом —
         * украинский (если включить другие языки, их система тоже выберет сама).
         */
        fun fromSystem(systemCode: String): AppLanguage {
            val code = if (systemCode == "iw") "he" else systemCode // старый код иврита в Java
            return available.firstOrNull { it.code == code } ?: if (UK.enabled) UK else RU
        }
    }
}


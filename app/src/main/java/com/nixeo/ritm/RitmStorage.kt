package com.nixeo.ritm

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Все настройки и кэш графика в одном месте. */
class RitmStorage(context: Context) {
    private val appContext = context.applicationContext
    val prefs = appContext.getSharedPreferences("ritm_prefs", Context.MODE_PRIVATE)

    /** Слабый телефон: Android помечает его как low-RAM или памяти меньше 4 ГБ. */
    private fun isLowEndDevice(): Boolean = runCatching {
        val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        am.isLowRamDevice || mem.totalMem < 4L * 1024 * 1024 * 1024
    }.getOrDefault(false)

    var selectedQueue: String
        get() = prefs.getString(K_QUEUE, "4.2")?.takeIf { it in ALL_QUEUES } ?: "4.2"
        set(v) = prefs.edit().putString(K_QUEUE, v).apply()

    var isAmoled: Boolean
        get() = prefs.getBoolean(K_AMOLED, true)
        set(v) = prefs.edit().putBoolean(K_AMOLED, v).apply()

    var accentIndex: Int
        get() = prefs.getInt(K_ACCENT, 0).coerceIn(0, AccentPreset.entries.lastIndex)
        set(v) = prefs.edit().putInt(K_ACCENT, v).apply()

    /** 0 = полный график, 1 = только интервалы «света нет», 2 = только «свет есть». */
    var displayMode: Int
        get() = prefs.getInt(K_MODE, 0).coerceIn(0, 2)
        set(v) = prefs.edit().putInt(K_MODE, v).apply()

    var notifyEnabled: Boolean
        get() = prefs.getBoolean(K_NOTIFY, true)
        set(v) = prefs.edit().putBoolean(K_NOTIFY, v).apply()

    var notifyChangesEnabled: Boolean
        get() = prefs.getBoolean(K_NOTIFY_CHANGES, true)
        set(v) = prefs.edit().putBoolean(K_NOTIFY_CHANGES, v).apply()

    var leadMinutes: Int
        get() = prefs.getInt(K_LEAD, 15).coerceIn(1, 180)
        set(v) = prefs.edit().putInt(K_LEAD, v).apply()

    var quietHoursEnabled: Boolean
        get() = prefs.getBoolean(K_QUIET_ENABLED, false)
        set(v) = prefs.edit().putBoolean(K_QUIET_ENABLED, v).apply()

    var quietStartHour: Int
        get() = prefs.getInt(K_QUIET_START, 23).coerceIn(0, 23)
        set(v) = prefs.edit().putInt(K_QUIET_START, v.coerceIn(0, 23)).apply()

    var quietEndHour: Int
        get() = prefs.getInt(K_QUIET_END, 7).coerceIn(0, 23)
        set(v) = prefs.edit().putInt(K_QUIET_END, v.coerceIn(0, 23)).apply()

    var autoSyncEnabled: Boolean
        get() = prefs.getBoolean(K_AUTOSYNC, true)
        set(v) = prefs.edit().putBoolean(K_AUTOSYNC, v).apply()

    var language: AppLanguage
        get() = AppLanguage.fromCode(prefs.getString(K_LANGUAGE, null) ?: systemLanguageCode())
        set(v) = prefs.edit().putString(K_LANGUAGE, v.code).apply()

    var demoMode: Boolean
        get() = prefs.getBoolean(K_DEMO_MODE, false)
        set(v) = prefs.edit().putBoolean(K_DEMO_MODE, v).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean(K_ONBOARDING_DONE, false)
        set(v) = prefs.edit().putBoolean(K_ONBOARDING_DONE, v).apply()

    var lastSyncAtMs: Long
        get() = prefs.getLong(K_LAST_SYNC, 0L)
        set(v) = prefs.edit().putLong(K_LAST_SYNC, v).apply()

    /** Тревоги в push-уведомлениях. */
    var notifyAlerts: Boolean
        get() = prefs.getBoolean(K_NOTIFY_ALERTS, true)
        set(v) = prefs.edit().putBoolean(K_NOTIFY_ALERTS, v).apply()

    /**
     * Откуда брать график: [SOURCE_LAPKA] (по умолчанию) или [SOURCE_POE] (сайт облэнерго); второй — запасной.
     * Ключ «_v2» — намеренно: с 1.3.4d прежний выбор («schedule_source») не читается, и обновление один раз
     * переводит всех на «Лапку». Выбор, сделанный после этого, сохраняется как обычно.
     */
    var scheduleSource: String
        get() = prefs.getString(K_SCHEDULE_SOURCE, SOURCE_LAPKA) ?: SOURCE_LAPKA
        set(v) = prefs.edit().putString(K_SCHEDULE_SOURCE, v).apply()

    /** Прежний выбор товаров «Моего набора» (украинские названия из [Prices.basket]). */
    val priceBasket: Set<String>
        get() = prefs.getStringSet("price_basket", null)?.toSet() ?: Prices.basketDefault.toSet()

    /** Список покупок «Моего набора»; первый раз собирается из прежнего выбора товаров. */
    var basketItems: List<BasketItem>
        get() = prefs.getString("basket_items", null)?.let(Basket::decode)
            ?: Prices.basket.filter { it.uk in priceBasket }.map { BasketItem(it.uk) }
        set(v) = prefs.edit().putString("basket_items", Basket.encode(v)).apply()

    /** Новые новости в push-уведомлениях. */
    var notifyNews: Boolean
        get() = prefs.getBoolean(K_NOTIFY_NEWS, false)
        set(v) = prefs.edit().putBoolean(K_NOTIFY_NEWS, v).apply()

    /** Новые сеансы кино в push-уведомлениях. */
    var notifyCinema: Boolean
        get() = prefs.getBoolean(K_NOTIFY_CINEMA, false)
        set(v) = prefs.edit().putBoolean(K_NOTIFY_CINEMA, v).apply()

    /**
     * Тема. Раньше был только флаг «светлая»: кто включал её вручную, остаётся на светлой,
     * остальные получают «как в системе».
     */
    var themeMode: ThemeMode
        get() {
            val saved = prefs.getString(K_THEME_MODE, null)
            if (saved != null) return runCatching { ThemeMode.valueOf(saved) }.getOrDefault(ThemeMode.SYSTEM)
            return if (prefs.getBoolean(K_LIGHT, false)) ThemeMode.LIGHT else ThemeMode.SYSTEM
        }
        set(v) = prefs.edit().putString(K_THEME_MODE, v.name).apply()

    /**
     * Сверка графика с реальностью: кнопки «Как у вас сейчас?» на главной и карточка точности.
     * Выключена по умолчанию: её предлагают включить при первой настройке и в настройках.
     */
    var powerReportsEnabled: Boolean
        get() = prefs.getBoolean("power_reports_enabled", false)
        set(v) = prefs.edit().putBoolean("power_reports_enabled", v).apply()

    /** Версия, которую пользователь отложил кнопкой «Позже»: её на главной больше не предлагаем. */
    var dismissedUpdateVersion: String?
        get() = prefs.getString("update_dismissed_version", null)
        set(v) = prefs.edit().putString("update_dismissed_version", v).apply()

    /** Версия, о которой уже присылали уведомление из фона: повторно не присылаем. */
    var notifiedUpdateVersion: String?
        get() = prefs.getString("update_notified_version", null)
        set(v) = prefs.edit().putString("update_notified_version", v).apply()

    /** Постоянное уведомление-статус в шторке: «Свет есть · отключение в 18:00» и обратный отсчёт. */
    var statusNotification: Boolean
        get() = prefs.getBoolean("status_notification", false)
        set(v) = prefs.edit().putBoolean("status_notification", v).apply()

    /** Утренняя сводка на сегодня (7:00–10:00): сколько отключений осталось и когда ближайшее. */
    var notifyMorningSummary: Boolean
        get() = prefs.getBoolean("notify_morning_summary", false)
        set(v) = prefs.edit().putBoolean("notify_morning_summary", v).apply()

    /** Дата («dd.MM.yyyy»), за которую утренняя сводка уже отправлена. */
    var lastMorningSummaryDate: String?
        get() = prefs.getString("last_morning_summary", null)
        set(v) = prefs.edit().putString("last_morning_summary", v).apply()

    /** Версия, для которой уже показали «Что нового»; null — ещё ни разу (первый запуск). */
    var lastSeenVersion: String?
        get() = prefs.getString("last_seen_version", null)
        set(v) = prefs.edit().putString("last_seen_version", v).apply()

    /** Версия, для которой уже показано предупреждение о точности данных. */
    var disclaimerVersion: String?
        get() = prefs.getString("disclaimer_version", null)
        set(v) = prefs.edit().putString("disclaimer_version", v).apply()

    /** Вечерняя сводка «что завтра» одним уведомлением. */
    var notifyTomorrowSummary: Boolean
        get() = prefs.getBoolean("notify_tomorrow_summary", true)
        set(v) = prefs.edit().putBoolean("notify_tomorrow_summary", v).apply()

    /** Дата (dd.MM.yyyy), для которой сводка уже отправлена — чтобы не слать дважды. */
    var lastSummaryForDate: String
        get() = prefs.getString("last_summary_for", "") ?: ""
        set(v) = prefs.edit().putString("last_summary_for", v).apply()

    /** Отдельное громкое уведомление об аварийных отключениях. */
    var notifyEmergency: Boolean
        get() = prefs.getBoolean("notify_emergency", true)
        set(v) = prefs.edit().putBoolean("notify_emergency", v).apply()

    /** Время, когда пользователь закрыл подсказку про оптимизацию батареи (0 — не закрывал). */
    var batteryHintDismissedAt: Long
        get() = prefs.getLong("battery_hint_dismissed", 0L)
        set(v) = prefs.edit().putLong("battery_hint_dismissed", v).apply()

    /** Проверять тревоги в фоне, когда приложение закрыто. */
    var backgroundAlerts: Boolean
        get() = prefs.getBoolean("background_alerts", true)
        set(v) = prefs.edit().putBoolean("background_alerts", v).apply()

    /** Была ли активна тревога при прошлой фоновой проверке — уведомляем только о начале. */
    var lastAlertActive: Boolean
        get() = prefs.getBoolean("last_alert_active", false)
        set(v) = prefs.edit().putBoolean("last_alert_active", v).apply()

    /** Как уведомлять о тревоге: triple / single / silent (см. AlertSound). */
    var alertSound: String
        get() = prefs.getString("alert_sound", "triple") ?: "triple"
        set(v) = prefs.edit().putString("alert_sound", v).apply()

    /** Вид и место последней тревоги — для текста отбоя. */
    var lastAlertKind: String?
        get() = prefs.getString("last_alert_kind", null)
        set(v) = prefs.edit().putString("last_alert_kind", v).apply()
    var lastAlertPlace: String?
        get() = prefs.getString("last_alert_place", null)
        set(v) = prefs.edit().putString("last_alert_place", v).apply()

    /** Уровень тревоги при прошлой проверке (RED/YELLOW) — чтобы сообщить о смене уровня один раз. */
    var lastAlertLevel: String?
        get() = prefs.getString("last_alert_level", null)
        set(v) = prefs.edit().putString("last_alert_level", v).apply()

    /**
     * Эффект жидкого стекла. Пока пользователь не выбрал сам, включён только на телефонах
     * с достаточной памятью: на слабых по умолчанию обычные карточки — интерфейс плавнее.
     */
    var glassEffect: Boolean
        get() = prefs.getBoolean(K_GLASS, !isLowEndDevice())
        set(v) = prefs.edit().putBoolean(K_GLASS, v).apply()

    /** Осадки на фоне главной ([SkyMode]). */
    var skyMode: SkyMode
        get() = SkyMode.of(prefs.getString("sky_mode", null))
        set(v) = prefs.edit().putString("sky_mode", v.key).apply()

    /** Светлая ли тема для мест без Compose (виджет): «как в системе» смотрит на ночной режим Android. */
    fun isLightTheme(context: android.content.Context): Boolean {
        val night = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        return themeMode.isLight(systemDark = night)
    }

    /** Адрес самой свежей новости, о которой уже уведомили. */
    var lastNewsUrl: String
        get() = prefs.getString(K_LAST_NEWS, "") ?: ""
        set(v) = prefs.edit().putString(K_LAST_NEWS, v).apply()

    /** Последняя полученная погода: показываем её сразу при запуске, пока грузится свежая. */
    fun loadWeather(): CityWeather? = runCatching {
        val o = org.json.JSONObject(prefs.getString("weather_cache", null) ?: return null)
        CityWeather(
            tempC = o.getDouble("t"),
            feelsC = if (o.has("f")) o.getDouble("f") else null,
            code = o.optInt("c", -1),
            windKmh = if (o.has("w")) o.getDouble("w") else null,
            aqi = if (o.has("a")) o.getInt("a") else null,
            fetchedAtMs = o.optLong("at", 0L)
        )
    }.getOrNull()

    fun saveWeather(w: CityWeather) {
        val o = org.json.JSONObject()
            .put("t", w.tempC)
            .put("c", w.code)
            .put("at", w.fetchedAtMs)
        w.feelsC?.let { o.put("f", it) }
        w.windKmh?.let { o.put("w", it) }
        w.aqi?.let { o.put("a", it) }
        prefs.edit().putString("weather_cache", o.toString()).apply()
    }

    private fun systemLanguageCode(): String =
        AppLanguage.fromSystem(java.util.Locale.getDefault().language).code // ru → RU, любой другой → UK

    /** Сеансы, которые уже видели (ссылки на покупку): по ним определяются новые сеансы. */
    var lastCinemaKeys: Set<String>
        get() = prefs.getStringSet(K_LAST_CINEMA, emptySet())?.toSet() ?: emptySet()
        set(v) = prefs.edit().putStringSet(K_LAST_CINEMA, v).apply()

    /** Последнее загруженное расписание кино: показывается сразу при запуске, даже без сети. */
    fun saveCinemaCache(lang: AppLanguage, days: Map<String, List<CinemaMovie>>) {
        val daysObj = JSONObject()
        days.forEach { (day, movies) ->
            val arr = JSONArray()
            movies.forEach { movie ->
                arr.put(JSONObject().apply {
                    put("t", movie.title)
                    put("s", JSONArray().apply {
                        movie.sessions.forEach { s ->
                            put(JSONObject().apply {
                                put("time", s.time)
                                put("f", s.format)
                                put("u", s.bookingUrl)
                            })
                        }
                    })
                })
            }
            daysObj.put(day, arr)
        }
        val root = JSONObject().apply {
            put("lang", lang.code)
            put("at", System.currentTimeMillis())
            put("days", daysObj)
        }
        prefs.edit().putString(K_CINEMA_CACHE, root.toString()).apply()
    }

    /** Расписание из кэша для языка [lang]; null — кэша нет или он на другом языке. */
    fun loadCinemaCache(lang: AppLanguage): Map<String, List<CinemaMovie>>? {
        val raw = prefs.getString(K_CINEMA_CACHE, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            if (root.optString("lang") != lang.code) return null
            val daysObj = root.getJSONObject("days")
            val out = linkedMapOf<String, List<CinemaMovie>>()
            daysObj.keys().asSequence().sorted().forEach { day ->
                val arr = daysObj.getJSONArray(day)
                out[day] = List(arr.length()) { i ->
                    val m = arr.getJSONObject(i)
                    val ss = m.getJSONArray("s")
                    CinemaMovie(
                        title = m.getString("t"),
                        sessions = List(ss.length()) { j ->
                            val s = ss.getJSONObject(j)
                            CinemaSession(time = s.getString("time"), format = s.optString("f"), bookingUrl = s.getString("u"))
                        }
                    )
                }
            }
            out
        }.getOrNull()
    }

    fun loadFavorites(): List<FavoritePlace> =
        runCatching { decodeFavorites(prefs.getString(K_FAVORITES, null)) }.getOrDefault(emptyList())

    fun saveFavorites(list: List<FavoritePlace>) {
        val clean = list
            .filter { it.queue in ALL_QUEUES }
            .distinctBy { it.queue }
        prefs.edit().putString(K_FAVORITES, encodeFavorites(clean)).apply()
    }

    /** Очереди, по которым шлём уведомления: основная + места с включённым флагом notify. */
    fun notifyQueues(): List<String> =
        (listOf(selectedQueue) + loadFavorites().filter { it.notify }.map { it.queue }).distinct()

    fun labelForQueue(queue: String): String? =
        loadFavorites().firstOrNull { it.queue == queue }?.label?.takeIf { it.isNotBlank() }

    fun loadVersions(): List<ScheduleVersion> =
        runCatching { decode(prefs.getString(K_VERSIONS, null)) }.getOrDefault(emptyList())

    fun saveVersions(list: List<ScheduleVersion>) =
        prefs.edit().putString(K_VERSIONS, encode(list)).apply()

    fun clearVersions() =
        prefs.edit().remove(K_VERSIONS).remove(K_LAST_SYNC).apply()

    private fun encodeFavorites(list: List<FavoritePlace>): String {
        val arr = JSONArray()
        for (p in list) {
            arr.put(JSONObject().apply {
                put("q", p.queue)
                put("l", p.label)
                put("n", p.notify)
                if (p.lat != null && p.lon != null) { put("la", p.lat); put("lo", p.lon) }
            })
        }
        return arr.toString()
    }

    private fun decodeFavorites(raw: String?): List<FavoritePlace> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        val out = ArrayList<FavoritePlace>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val q = o.optString("q")
            if (q in ALL_QUEUES) {
                out += FavoritePlace(
                    queue = q, label = o.optString("l", "").trim(), notify = o.optBoolean("n", false),
                    lat = o.optDouble("la").takeIf { o.has("la") && !it.isNaN() },
                    lon = o.optDouble("lo").takeIf { o.has("lo") && !it.isNaN() }
                )
            }
        }
        return out
    }

    private fun encode(list: List<ScheduleVersion>): String {
        val arr = JSONArray()
        for (v in list) {
            arr.put(JSONObject().apply {
                put("id", v.id)
                put("dayKey", v.dayKey)
                put("dateLabel", v.dateLabel)
                put("updatedAt", v.updatedAt)
                put("source", v.source)
                put("ms", v.updatedAtEpochMillis)
                put("emergency", v.isEmergency)
                put("region", v.regionName)
                put("operator", v.operatorName)
                put("demo", v.isDemo)
                put("available", JSONArray(v.availableQueues.toList()))
                put("queues", JSONObject().apply {
                    v.queues.forEach { (queue, slots) -> put(queue, JSONArray(slots.map { it.code })) }
                })
            })
        }
        return arr.toString()
    }

    private fun decode(raw: String?): List<ScheduleVersion> {
        if (raw.isNullOrBlank()) return emptyList()
        val arr = JSONArray(raw)
        val out = ArrayList<ScheduleVersion>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val qo = o.getJSONObject("queues")
            val queues = qo.keys().asSequence().associateWith { key ->
                val a = qo.getJSONArray(key)
                List(a.length()) { SlotState.fromCode(a.getInt(it)) }
            }
            val av = o.getJSONArray("available")
            out += ScheduleVersion(
                id = o.getString("id"),
                dayKey = o.getString("dayKey"),
                dateLabel = o.getString("dateLabel"),
                updatedAt = o.optString("updatedAt"),
                source = o.optString("source"),
                queues = queues,
                availableQueues = List(av.length()) { av.getString(it) }.toSet(),
                updatedAtEpochMillis = o.optLong("ms"),
                isEmergency = o.optBoolean("emergency", false),
                regionName = o.optString("region", ""),
                operatorName = o.optString("operator", ""),
                isDemo = o.optBoolean("demo", false)
            )
        }
        return out
    }

    companion object {
        const val K_QUEUE = "queue"
        const val K_AMOLED = "amoled"
        const val K_ACCENT = "accent"
        const val K_MODE = "schedule_mode"
        const val K_NOTIFY = "notify"
        const val K_NOTIFY_CHANGES = "notify_changes"
        const val K_LEAD = "lead_min"
        const val K_QUIET_ENABLED = "quiet_enabled"
        const val K_QUIET_START = "quiet_start"
        const val K_QUIET_END = "quiet_end"
        const val K_AUTOSYNC = "autosync"
        const val K_LANGUAGE = "language"
        const val K_DEMO_MODE = "demo_mode"
        const val K_ONBOARDING_DONE = "onboarding_done"
        const val K_LAST_SYNC = "last_sync_ms"
        const val K_FAVORITES = "favorites_v1"
        const val K_VERSIONS = "versions_v2"
        const val K_SCHEDULE_SOURCE = "schedule_source_v2"
        const val SOURCE_POE = "poe"
        const val SOURCE_LAPKA = "lapka"
        const val K_NOTIFY_ALERTS = "notify_alerts"
        const val K_NOTIFY_NEWS = "notify_news"
        const val K_NOTIFY_CINEMA = "notify_cinema"
        const val K_LIGHT = "light_theme"
        const val K_THEME_MODE = "theme_mode"
        const val K_GLASS = "glass_effect"
        const val K_LAST_NEWS = "last_news_url"
        // v2: ключи — ссылки на сеансы (не зависят от языка); старые ключи не используются.
        const val K_LAST_CINEMA = "last_cinema_sessions_v2"
        const val K_CINEMA_CACHE = "cinema_cache_v1"
    }
}


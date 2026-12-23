package com.nixeo.ritm

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nixeo.ritm.gps.GpsLiveApi
import com.nixeo.ritm.gps.GpsRealtimeRepository
import com.nixeo.ritm.lapka.LapkaApiKeyStore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Центральное состояние приложения: переживает повороты экрана,
 * координирует синхронизацию графика, новости, городские данные,
 * избранные места, уведомления и живой GPS-транспорт.
 */
class RitmViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = RitmStorage(application)
    /** Перепланирование будильников по очереди: два подряд не должны перемешать будильники. */
    private val rescheduleMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Страховка от вылетов: необработанная ошибка в фоновой операции экрана (сеть, разбор ответа,
     * файл) пишется в лог, а приложение продолжает работать.
     */
    private val crashGuard = kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        android.util.Log.w("Ritm", "Ошибка в фоновой операции", e)
    }

    /** Виджет, плитка, статус в шторке — пересчитываются в фоне, чтобы не тормозить экран. */
    private fun refreshOutsideViews() {
        val app = getApplication<Application>()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default + crashGuard) { RitmWidgetProvider.refreshAll(app) }
    }

    var queue by mutableStateOf(storage.selectedQueue)
        private set
    var favorites by mutableStateOf(storage.loadFavorites())
        private set
    var amoled by mutableStateOf(storage.isAmoled)
        private set
    var themeMode by mutableStateOf(storage.themeMode)
        private set
    var glassEffect by mutableStateOf(storage.glassEffect)
        private set
    var accent by mutableIntStateOf(storage.accentIndex)
        private set
    var displayMode by mutableIntStateOf(storage.displayMode)
        private set
    var notifyEnabled by mutableStateOf(storage.notifyEnabled)
        private set
    var notifyChangesEnabled by mutableStateOf(storage.notifyChangesEnabled)
        private set
    var notifyAlerts by mutableStateOf(storage.notifyAlerts)
        private set
    var notifyTomorrowSummary by mutableStateOf(storage.notifyTomorrowSummary)
        private set
    /** Сверка графика с реальностью (отметки «свет есть / нет» и точность графика). */
    var powerReportsEnabled by mutableStateOf(storage.powerReportsEnabled)
        private set
    var notifyEmergency by mutableStateOf(storage.notifyEmergency)
        private set
    var backgroundAlerts by mutableStateOf(storage.backgroundAlerts)
        private set
    var notifyNews by mutableStateOf(storage.notifyNews)
        private set
    var notifyCinema by mutableStateOf(storage.notifyCinema)
        private set
    var leadMinutes by mutableIntStateOf(storage.leadMinutes)
        private set
    var quietHoursEnabled by mutableStateOf(storage.quietHoursEnabled)
        private set
    var quietStartHour by mutableIntStateOf(storage.quietStartHour)
        private set
    var quietEndHour by mutableIntStateOf(storage.quietEndHour)
        private set
    var autoSyncEnabled by mutableStateOf(storage.autoSyncEnabled)
        private set
    var language by mutableStateOf(storage.language)
        private set
    var demoMode by mutableStateOf(storage.demoMode)
        private set
    var onboardingDone by mutableStateOf(storage.onboardingDone)
        private set
    var versions by mutableStateOf(storage.loadVersions())
        private set
    var lastSyncAtMs by mutableLongStateOf(storage.lastSyncAtMs)
        private set
    var syncing by mutableStateOf(false)
        private set
    var syncMessage by mutableStateOf<String?>(null)
        private set
    var newsLoading by mutableStateOf(false)
        private set
    var alertState by mutableStateOf(AlertState.NONE)
        private set
    /** Тестовая тревога из настроек; не сохраняется, после перезапуска выключена. */
    var alertTestMode by mutableStateOf(false)
        private set
    private var alertTestSince by mutableStateOf("")
    var currency by mutableStateOf<CurrencyRate?>(null)
        private set

    /** Погода и воздух для «Полтава сейчас» (Open-Meteo, кэш 20 минут). */
    var weather by mutableStateOf(storage.loadWeather())
        private set
    var shelters by mutableStateOf<List<Shelter>>(emptyList())
        private set
    var sheltersLoading by mutableStateOf(false)
        private set
    var sheltersFailed by mutableStateOf(false)
        private set
    var cinema by mutableStateOf<Map<String, List<CinemaMovie>>>(emptyMap())
        private set
    var cinemaFailed by mutableStateOf(false)
        private set
    var cinemaDay by mutableStateOf<String?>(null)
        private set
    var tab by mutableIntStateOf(0)
        private set
    var dayOffset by mutableIntStateOf(0)
        private set

    // Сводка «сколько машин на линии» для карточки и списка маршрутов; карта опрашивает машины сама.
    val gpsRepository = GpsRealtimeRepository(fetch = { GpsLiveApi.fetchOnline() }, pollIntervalMs = 20_000L)

    /** Строка курсов для главного экрана; null, пока курс не загружен. */
    val currencyText: String?
        get() = currency?.let { rate ->
            "USD ${"%.2f".format(rate.usd)} · EUR ${"%.2f".format(rate.eur)} · " +
                language.tr("НБУ", "НБУ", "NBU", "NBU", "NBU", "NBU", "NBU") + " ${rate.date}"
        }

    private var lastRescheduleKey: String? = null
    private var alertsBusy = false
    private var cinemaCheckedAt = 0L
    private var sheltersTriedAt = 0L

    init {
        // APK уже установленных версий больше не нужны.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO + crashGuard) { UpdateInstaller.cleanup(application) }
        // Служебное (фоновые задачи, службы, будильники, кэши кино и укрытий) — не в главном потоке:
        // первому кадру это не нужно, а запуск становится быстрее.
        val bgAutoSync = autoSyncEnabled
        val bgAlerts = notifyAlerts && backgroundAlerts
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default + crashGuard) {
            RitmSyncWorker.configure(application, bgAutoSync)
            // Телефон-датчик: при каждом открытии убеждаемся, что служба датчика работает.
            if (HomeSensor.isSensor(storage)) PowerSensorService.start(application)
            // Основной телефон: живая связь с датчиком в фоне (если подключён и не выключено).
            SensorWatchService.sync(application)
            AlertsWorker.configure(application, bgAlerts)
            CityDailyWorker.schedule(application)
        }
        rescheduleRemindersIfNeeded()
        if (onboardingDone) {
            runSync()
        }
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO + crashGuard) {
            val cachedCinema = CinemaSync.cached(storage)
            val cachedShelters = SheltersSync.cached(storage)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (cinema.isEmpty()) {
                    cinema = cachedCinema
                    cinemaDay = cinema.keys.firstOrNull()
                }
                if (shelters.isEmpty()) shelters = cachedShelters
            }
        }
    }

    fun selectTab(index: Int) {
        tab = index.coerceIn(0, Tabs.LIGHT)
    }

    fun selectDayOffset(offset: Int) {
        dayOffset = offset.coerceIn(0, 1)
    }

    fun selectQueue(newQueue: String) {
        if (newQueue !in ALL_QUEUES || newQueue == queue) return
        queue = newQueue
        storage.selectedQueue = newQueue
        rescheduleRemindersIfNeeded()
        refreshOutsideViews()
        runSync()
    }

    fun addOrUpdateFavorite(targetQueue: String, label: String) {
        if (targetQueue !in ALL_QUEUES) return
        val clean = label.trim()
        // Переименование не сбрасывает флаг уведомлений и отметку на карте у места.
        val old = favorites.firstOrNull { it.queue == targetQueue }
        val updated = favorites.filterNot { it.queue == targetQueue } +
            (old?.copy(label = clean) ?: FavoritePlace(targetQueue, clean))
        favorites = updated.sortedBy { ALL_QUEUES.indexOf(it.queue) }
        storage.saveFavorites(favorites)
        refreshOutsideViews()
    }

    fun removeFavorite(targetQueue: String) {
        favorites = favorites.filterNot { it.queue == targetQueue }
        storage.saveFavorites(favorites)
        refreshOutsideViews()
    }

    fun setAmoledMode(enabled: Boolean) {
        amoled = enabled
        storage.isAmoled = enabled
        refreshOutsideViews()
    }

    fun selectCinemaDay(day: String) {
        cinemaDay = day
    }

    var skyMode by mutableStateOf(storage.skyMode)
        private set

    fun updateSkyMode(mode: SkyMode) {
        skyMode = mode
        storage.skyMode = mode
    }

    fun updateGlassEffect(enabled: Boolean) {
        glassEffect = enabled
        storage.glassEffect = enabled
    }

    fun updateThemeMode(mode: ThemeMode) {
        themeMode = mode
        storage.themeMode = mode
        refreshOutsideViews()
    }

    fun setAccentIndex(index: Int) {
        val safe = index.coerceIn(0, AccentPreset.entries.lastIndex)
        accent = safe
        storage.accentIndex = safe
        refreshOutsideViews()
    }

    fun setDisplayFilter(mode: Int) {
        val safe = mode.coerceIn(0, 2)
        displayMode = safe
        storage.displayMode = safe
    }

    fun setNotifyBefore(enabled: Boolean) {
        notifyEnabled = enabled
        storage.notifyEnabled = enabled
        rescheduleRemindersIfNeeded(force = true)
    }

    fun setNotifyOnChange(enabled: Boolean) {
        notifyChangesEnabled = enabled
        storage.notifyChangesEnabled = enabled
    }

    fun updateNotifyAlerts(enabled: Boolean) {
        notifyAlerts = enabled
        storage.notifyAlerts = enabled
        AlertsWorker.configure(getApplication(), enabled && backgroundAlerts)
        SensorWatchService.sync(getApplication())
    }

    /** Подсказка на главной «разрешите работу в фоне» — пока Android ограничивает приложение. */
    var batteryHint by mutableStateOf(BatteryOptimization.shouldShowHomeHint(application, storage))
        private set

    /** Перепроверить после возврата из системных настроек. */
    fun refreshBatteryHint() {
        batteryHint = BatteryOptimization.shouldShowHomeHint(getApplication(), storage)
    }

    fun dismissBatteryHint() {
        storage.batteryHintDismissedAt = System.currentTimeMillis()
        batteryHint = false
    }

    fun updateNotifyEmergency(enabled: Boolean) {
        notifyEmergency = enabled
        storage.notifyEmergency = enabled
    }

    /** Включить/выключить уведомления для сохранённого места (напоминания и изменения графика). */
    fun setPlaceNotify(targetQueue: String, enabled: Boolean) {
        favorites = favorites.map { if (it.queue == targetQueue) it.copy(notify = enabled) else it }
        storage.saveFavorites(favorites)
        rescheduleRemindersIfNeeded(force = true)
        if (enabled) syncAllPlaces()
    }

    var statusNotification by mutableStateOf(storage.statusNotification)
        private set
    var notifyMorningSummary by mutableStateOf(storage.notifyMorningSummary)
        private set

    fun updateStatusNotification(enabled: Boolean) {
        statusNotification = enabled
        storage.statusNotification = enabled
        refreshOutsideViews() // сразу показать или убрать
    }

    /** «Підключено: Сім'я» — название чата, если Telegram включён; null — выключен. */
    var telegramChat by mutableStateOf(telegramChatTitle())
        private set

    private fun telegramChatTitle(): String? =
        if (TelegramRelay.isEnabled(storage)) TelegramRelay.config(storage)?.chatTitle.orEmpty() else null

    fun refreshTelegramStatus() {
        telegramChat = telegramChatTitle()
    }

    fun updateNotifyMorningSummary(enabled: Boolean) {
        notifyMorningSummary = enabled
        storage.notifyMorningSummary = enabled
    }

    /** «Что нового» после обновления: заметки версий новее той, что человек видел. */
    var whatsNew by mutableStateOf<List<WhatsNew.Release>>(emptyList())
        private set

    /** Быстрое действие с иконки приложения («shelter», «schedule», «refresh»), ждущее обработки. */
    var pendingShortcut by mutableStateOf<String?>(null)
        private set

    fun openShortcut(id: String?) {
        if (id != null) pendingShortcut = id
    }

    fun consumeShortcut() {
        pendingShortcut = null
    }

    /** Вызывается при запуске: после обновления показать «Что нового», при первой установке — нет. */
    fun loadWhatsNew() {
        val current = BuildConfig.VERSION_NAME
        val seen = storage.lastSeenVersion
        if (seen == current) return
        if (!onboardingDone) {
            storage.lastSeenVersion = current // новая установка: всё и так новое
            return
        }
        whatsNew = WhatsNew.since(seen, current)
        if (whatsNew.isEmpty()) storage.lastSeenVersion = current
    }

    /** Предупреждение о точности данных: после установки и после каждого обновления — до «Что нового». */
    var disclaimerAccepted by mutableStateOf(storage.disclaimerVersion == BuildConfig.VERSION_NAME)
        private set

    fun acceptDisclaimer() {
        disclaimerAccepted = true
        storage.disclaimerVersion = BuildConfig.VERSION_NAME
    }

    fun dismissWhatsNew() {
        whatsNew = emptyList()
        storage.lastSeenVersion = BuildConfig.VERSION_NAME
    }

    fun updatePowerReports(enabled: Boolean) {
        powerReportsEnabled = enabled
        storage.powerReportsEnabled = enabled
    }

    fun updateNotifyTomorrowSummary(enabled: Boolean) {
        notifyTomorrowSummary = enabled
        storage.notifyTomorrowSummary = enabled
    }

    var alertSound by mutableStateOf(AlertSound.of(storage.alertSound))
        private set

    /** Служба «Ритм на связи» теперь работает всегда — с ней график в фоне обновляется раз в 3 минуты. */
    val liveService: Boolean
        get() = true

    /** Способ уведомления о тревоге; сразу показываем пример — так понятно, как это будет. */
    fun updateAlertSound(mode: AlertSound) {
        alertSound = mode
        storage.alertSound = mode.key
        val lang = language
        RitmNotifications.showAlert(
            getApplication(), ALERT_NOTIFICATION_ID,
            lang.tr("ТЕСТ · ", "ТЕСТ · ") + AlertTexts.startTitle(testAlert(), lang),
            lang.tr("Так будет приходить тревога. ", "Так надходитиме тривога. ") + AlertTexts.startText(testAlert(), lang),
            relay = false // пример — только на этот телефон, не в Telegram
        )
    }

    fun updateBackgroundAlerts(enabled: Boolean) {
        backgroundAlerts = enabled
        storage.backgroundAlerts = enabled
        AlertsWorker.configure(getApplication(), enabled && notifyAlerts)
        SensorWatchService.sync(getApplication())
    }

    /** Источник графика: смена сразу обновляет график из нового источника. */
    var scheduleSource by mutableStateOf(storage.scheduleSource)
        private set

    fun updateScheduleSource(source: String) {
        if (source == scheduleSource) return
        scheduleSource = source
        storage.scheduleSource = source
        runSync(force = true)
    }

    fun updateNotifyNews(enabled: Boolean) {
        // Пока было выключено, новости не читались: сначала запоминаем свежую, а не шлём её сразу.
        if (enabled && !notifyNews) storage.lastNewsUrl = ""
        notifyNews = enabled
        storage.notifyNews = enabled
    }

    fun updateNotifyCinema(enabled: Boolean) {
        notifyCinema = enabled
        storage.notifyCinema = enabled
    }

    fun setLeadTime(minutes: Int) {
        val safe = minutes.coerceIn(1, 180)
        leadMinutes = safe
        storage.leadMinutes = safe
        rescheduleRemindersIfNeeded(force = true)
    }

    fun setQuietHours(enabled: Boolean) {
        quietHoursEnabled = enabled
        storage.quietHoursEnabled = enabled
        rescheduleRemindersIfNeeded(force = true)
    }

    fun setQuietRange(startHour: Int, endHour: Int) {
        quietStartHour = startHour.coerceIn(0, 23)
        quietEndHour = endHour.coerceIn(0, 23)
        storage.quietStartHour = quietStartHour
        storage.quietEndHour = quietEndHour
        rescheduleRemindersIfNeeded(force = true)
    }

    fun setAutoSync(enabled: Boolean) {
        autoSyncEnabled = enabled
        storage.autoSyncEnabled = enabled
        RitmSyncWorker.configure(getApplication(), enabled)
    }

    /**
     * При запуске: на Android 13+ язык можно сменить и в настройках телефона («Язык приложения») —
     * тогда берём его; иначе сообщаем системе язык, выбранный в «Ритме».
     */
    fun syncSystemLocale() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val lm = getApplication<Application>().getSystemService(android.app.LocaleManager::class.java)
            val fromSystem = lm?.applicationLocales?.takeIf { !it.isEmpty }?.get(0)?.language
            val chosen = AppLanguage.available.firstOrNull { it.code == fromSystem }
            if (chosen != null && chosen != language) {
                setAppLanguage(chosen)
                return
            }
        }
        applySystemLocale(getApplication(), language)
    }

    fun setAppLanguage(newLang: AppLanguage) {
        if (newLang == language) return
        language = newLang
        storage.language = newLang
        applySystemLocale(getApplication(), newLang)
        refreshOutsideViews()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default + crashGuard) { AppShortcuts.update(getApplication()) }
        // Расписание кино и тексты тревог — на новом языке.
        cinema = CinemaSync.cached(storage)
        cinemaDay = cinema.keys.firstOrNull()
        cinemaFailed = false
        viewModelScope.launch(crashGuard) {
            loadCinema()
            pollAlerts()
        }
    }

    fun setDemoEnabled(enabled: Boolean) {
        demoMode = enabled
        storage.demoMode = enabled
        runSync()
    }

    fun saveCustomApiKey(rawKey: String): String? {
        return try {
            LapkaApiKeyStore(getApplication()).saveApiKey(rawKey)
            demoMode = false
            storage.demoMode = false
            runSync()
            null
        } catch (e: Exception) {
            e.message ?: "Ошибка сохранения ключа"
        }
    }

    fun clearCustomApiKey() {
        LapkaApiKeyStore(getApplication()).clearApiKey()
        syncMessage = null
    }

    fun clearScheduleCache() {
        storage.clearVersions()
        versions = emptyList()
        lastSyncAtMs = 0L
        syncMessage = null
        rescheduleRemindersIfNeeded(force = true)
        refreshOutsideViews()
    }

    fun replayOnboarding() {
        onboardingDone = false
        storage.onboardingDone = false
    }

    fun completeOnboarding(
        chosenQueue: String,
        placeLabel: String,
        prefs: NotifyPrefs,
        useDemo: Boolean,
        powerReports: Boolean = false
    ) {
        val q = chosenQueue.takeIf { it in ALL_QUEUES } ?: queue
        queue = q
        scheduleSource = storage.scheduleSource // выбран на экране знакомства
        storage.selectedQueue = q
        if (placeLabel.isNotBlank()) {
            addOrUpdateFavorite(q, placeLabel)
        }
        applyNotifyPrefs(prefs)
        updatePowerReports(powerReports)
        storage.lastSeenVersion = BuildConfig.VERSION_NAME
        demoMode = useDemo
        storage.demoMode = useDemo
        onboardingDone = true
        storage.onboardingDone = true
        runSync()
    }

    /** Категории уведомлений из онбординга (или экрана настроек). */
    fun applyNotifyPrefs(prefs: NotifyPrefs) {
        notifyEnabled = prefs.light
        storage.notifyEnabled = prefs.light
        notifyChangesEnabled = prefs.changes
        storage.notifyChangesEnabled = prefs.changes
        updateNotifyAlerts(prefs.alerts)
        updateNotifyNews(prefs.news)
        updateNotifyCinema(prefs.cinema)
        rescheduleRemindersIfNeeded(force = true)
    }

    /** Новости для уведомления: на экране их показывает лента, поэтому без уведомлений не грузим. */
    fun refreshNews() {
        if (newsLoading || !notifyNews) return
        viewModelScope.launch(crashGuard) {
            newsLoading = true
            try {
                val items = NewsRepository.load(force = false)
                notifyAboutFreshNews(items)
            } finally {
                newsLoading = false
            }
        }
    }

    /** Уведомляет только о новости, которой ещё не видели; первый запуск лишь запоминает самую свежую. */
    private fun notifyAboutFreshNews(items: List<NewsItem>) {
        val first = items.firstOrNull() ?: return
        val seen = storage.lastNewsUrl
        if (first.url == seen) return
        storage.lastNewsUrl = first.url
        if (seen.isNotEmpty() && notifyNews) {
            val lang = language
            RitmNotifications.showCity(
                getApplication(),
                NEWS_NOTIFICATION_ID,
                lang.tr("Новости Полтавы", "Новини Полтави", "Poltava news", "Nachrichten aus Poltawa", "ポルタヴァのニュース", "أخبار بولتافا", "חדשות פולטבה"),
                first.title
            )
        }
    }

    /** Обновить график; [force] — по жесту «потянуть вниз»: сразу, мимо минутного кэша. */
    fun runSync(force: Boolean = false) {
        if (syncing) return
        refreshNews()
        viewModelScope.launch(crashGuard) {
            syncing = true
            try {
                val result = ScheduleRepository.sync(getApplication(), storage, force = force)
                syncMessage = result.message
                versions = result.versions
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    TomorrowSummary.maybeNotify(getApplication(), storage)
                    MorningSummary.maybeNotify(getApplication(), storage)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncMessage = friendlySyncError(e, language)
            } finally {
                syncing = false
                lastSyncAtMs = storage.lastSyncAtMs
            }
            rescheduleRemindersIfNeeded()
        }
    }

    fun syncAllPlaces() {
        if (syncing) return
        viewModelScope.launch(crashGuard) {
            syncing = true
            try {
                val result = ScheduleRepository.syncFavorites(getApplication(), storage)
                syncMessage = result.message
                versions = result.versions
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncMessage = friendlySyncError(e, language)
            } finally {
                syncing = false
                lastSyncAtMs = storage.lastSyncAtMs
            }
            rescheduleRemindersIfNeeded()
        }
    }

    // ---------- Обновления приложения (релизы GitHub) ----------

    /** Новая версия, которую стоит предложить; null — обновлений нет или отложено. */
    var availableUpdate by mutableStateOf<AppUpdate?>(null)
        private set
    var checkingUpdate by mutableStateOf(false)
        private set
    /** Ответ ручной проверки в настройках («У вас последняя версия» и т.п.). */
    var updateCheckMessage by mutableStateOf<String?>(null)
        private set
    /** Загрузка APK: null — не идёт, 0..1 — доля, -1 — размер неизвестен. */
    var updateProgress by mutableStateOf<Float?>(null)
        private set
    /** APK скачан и проверен — можно ставить. */
    var updateReady by mutableStateOf(false)
        private set
    /** Ошибка загрузки или установки — показывается под кнопкой. */
    var updateError by mutableStateOf<String?>(null)
        private set
    /** Ждём, пока пользователь разрешит установку в системных настройках, чтобы сразу продолжить. */
    private var installAfterPermission = false
    private var updateJob: kotlinx.coroutines.Job? = null

    /** Когда последний раз проверяли, пока приложение открыто (отдельно от фоновой проверки). */
    private var lastForegroundCheckMs = 0L

    /**
     * Проверка обновлений: при каждом запуске ([force]) — всегда; при возврате в приложение —
     * не чаще раза в 15 минут; по кнопке ([manual]) — сразу, с ответом и даже для отложенной версии.
     */
    fun checkForUpdates(manual: Boolean = false, force: Boolean = false) {
        if (!UpdateChecker.isConfigured || checkingUpdate || updateProgress != null) return
        val now = System.currentTimeMillis()
        // О версии уже пришло уведомление, а карточки ещё нет (открыли по нему) — не ждём 15 минут.
        val announced = availableUpdate == null && storage.notifiedUpdateVersion?.let {
            UpdateChecker.isWanted(it, BuildConfig.VERSION_NAME, storage.dismissedUpdateVersion)
        } == true
        if (!manual && !force && !announced &&
            !UpdateChecker.isDue(lastForegroundCheckMs, now, UpdateChecker.FOREGROUND_INTERVAL_MS)
        ) return
        lastForegroundCheckMs = now
        viewModelScope.launch(crashGuard) {
            checkingUpdate = true
            if (manual) updateCheckMessage = null
            try {
                val result = UpdateChecker.fetch()
                val found = (result as? UpdateChecker.Result.Found)?.update
                val dismissed = if (manual) null else storage.dismissedUpdateVersion
                availableUpdate = UpdateChecker.relevant(found, BuildConfig.VERSION_NAME, dismissed)
                    ?: availableUpdate?.takeIf { result is UpdateChecker.Result.Failed }
                updateReady = availableUpdate?.let { UpdateInstaller.readyFile(getApplication(), it) } != null
                if (manual) {
                    updateCheckMessage = when {
                        result is UpdateChecker.Result.Failed ->
                            language.tr("Не удалось проверить — нет связи с GitHub", "Не вдалося перевірити — немає зв'язку з GitHub")
                        availableUpdate == null -> language.tr("У вас последняя версия", "У вас остання версія")
                        else -> null
                    }
                }
            } finally {
                checkingUpdate = false
            }
        }
    }

    /**
     * «Обновить»: скачивает APK (если ещё не скачан), проверяет и открывает системный установщик.
     * Если установка из «Ритма» ещё не разрешена — открывает это разрешение и продолжит после возврата.
     */
    fun startUpdate() {
        val update = availableUpdate ?: return
        if (updateProgress != null) return
        val app = getApplication<Application>()
        updateError = null
        UpdateInstaller.readyFile(app, update)?.let { file ->
            updateReady = true
            launchInstaller(file)
            return
        }
        updateJob = viewModelScope.launch(crashGuard) {
            updateProgress = 0f
            try {
                val file = UpdateInstaller.download(app, update) { p -> updateProgress = p }
                updateReady = true
                launchInstaller(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateError = language.tr("Не удалось скачать: ", "Не вдалося завантажити: ") +
                    (e.message ?: language.tr("нет связи", "немає зв'язку"))
            } finally {
                updateProgress = null
            }
        }
    }

    fun cancelUpdateDownload() {
        updateJob?.cancel()
        updateJob = null
    }

    private fun launchInstaller(file: java.io.File) {
        val app = getApplication<Application>()
        if (!UpdateInstaller.canInstall(app)) {
            installAfterPermission = true
            UpdateInstaller.openInstallPermission(app)
            return
        }
        installAfterPermission = false
        if (!UpdateInstaller.install(app, file)) {
            updateError = language.tr("Не удалось открыть установщик", "Не вдалося відкрити інсталятор")
        }
    }

    /** При возврате в приложение: если разрешение на установку только что дали — сразу ставим. */
    fun onResumeUpdates() {
        val app = getApplication<Application>()
        if (installAfterPermission && UpdateInstaller.canInstall(app)) {
            availableUpdate?.let { UpdateInstaller.readyFile(app, it) }?.let(::launchInstaller)
        }
        checkForUpdates()
    }

    /** «Позже»: эту версию больше не предлагаем на главной (в настройках проверить можно всегда). */
    fun dismissUpdate() {
        availableUpdate?.let { storage.dismissedUpdateVersion = it.versionName }
        availableUpdate = null
        updateReady = false
        updateError = null
    }

    // ---------- Датчик света дома ----------

    /** Этот телефон — датчик (лежит дома на зарядке). */
    var sensorMode by mutableStateOf(HomeSensor.isSensor(storage))
        private set
    /** Код (тема ntfy), за которым следим; null — не следим. */
    var watchTopic by mutableStateOf(HomeSensor.watchTopic(storage))
        private set
    var watchNotify by mutableStateOf(HomeSensor.watchNotify(storage))
        private set
    /** Мгновенно и в фоне — служба держит соединение с ntfy. */
    var watchLive by mutableStateOf(HomeSensor.watchLive(storage))
        private set
    /** Свет дома по датчику; null — ещё не знаем. */
    var sensorState by mutableStateOf<SensorState?>(null)
        private set
    private var sensorCheckedAt = 0L

    fun sensorCode(): String = HomeSensor.sensorTopic(storage)

    fun updateSensorMode(enabled: Boolean) {
        sensorMode = enabled
        HomeSensor.setSensor(storage, enabled)
        val app = getApplication<Application>()
        if (enabled) PowerSensorService.start(app) else PowerSensorService.stop(app)
    }

    /** Подключиться к датчику по коду; false — код не похож на код «Ритма». */
    fun connectSensor(code: String): Boolean {
        val topic = HomeSensor.normalizeTopic(code) ?: return false
        HomeSensor.setWatchTopic(storage, topic)
        watchTopic = topic
        sensorState = null
        refreshSensor(force = true)
        SensorWatchService.sync(getApplication())
        return true
    }

    fun disconnectSensor() {
        HomeSensor.setWatchTopic(storage, null)
        watchTopic = null
        sensorState = null
        SensorWatchService.sync(getApplication())
    }

    fun updateWatchNotify(enabled: Boolean) {
        watchNotify = enabled
        HomeSensor.setWatchNotify(storage, enabled)
    }

    fun updateWatchLive(enabled: Boolean) {
        watchLive = enabled
        HomeSensor.setWatchLive(storage, enabled)
        SensorWatchService.sync(getApplication())
    }

    /** Пришло сообщение от датчика (живая подписка) — сразу обновить состояние на экране. */
    suspend fun onSensorEvent(message: String? = null) {
        sensorCheckedAt = System.currentTimeMillis()
        HomeSensor.checkAndNotify(getApplication(), storage, message)?.let { sensorState = it }
    }

    /**
     * Запасной опрос датчика, пока приложение открыто: основное — живая подписка ([onSensorEvent]),
     * а это на случай, если она не смогла подключиться. Не чаще раза в 5 минут.
     */
    fun refreshSensor(force: Boolean = false) {
        if (watchTopic == null) return
        val now = System.currentTimeMillis()
        if (!force && now - sensorCheckedAt < 5 * 60_000L) return
        sensorCheckedAt = now
        viewModelScope.launch(crashGuard) {
            HomeSensor.checkAndNotify(getApplication(), storage)?.let { sensorState = it }
        }
    }

    // ---------- Порядок плиток ----------

    private var cardOrders by mutableStateOf(OrderArea.entries.associateWith { CardOrder.load(storage, it) })

    /** Порядок плиток на главной, в «Місті» или в «Полтава зараз». */
    fun cardOrder(area: OrderArea): List<String> = cardOrders[area] ?: area.defaults

    fun moveCard(area: OrderArea, id: String, delta: Int) {
        val updated = CardOrder.move(cardOrder(area), id, delta)
        cardOrders = cardOrders + (area to updated)
        CardOrder.save(storage, area, updated)
    }

    /** Новый порядок после перетаскивания. */
    fun setCardOrder(area: OrderArea, order: List<String>) {
        val normalized = CardOrder.normalize(area, order)
        if (normalized == cardOrder(area)) return
        cardOrders = cardOrders + (area to normalized)
        CardOrder.save(storage, area, normalized)
    }

    private var hiddenCards by mutableStateOf(OrderArea.entries.associateWith { CardOrder.loadHidden(storage, it) })

    fun hiddenCards(area: OrderArea): Set<String> = hiddenCards[area].orEmpty()

    /** Плитки, которые показываем, — в выбранном порядке. */
    fun visibleCards(area: OrderArea): List<String> = cardOrder(area) - hiddenCards(area)

    /** Спрятать плитку или вернуть её. */
    fun toggleCard(area: OrderArea, id: String) {
        val now = hiddenCards(area)
        val updated = when {
            id in now -> now - id
            CardOrder.canHide(area, id, now) -> now + id
            else -> return
        }
        hiddenCards = hiddenCards + (area to updated)
        CardOrder.saveHidden(storage, area, updated)
    }

    fun resetCardOrder(area: OrderArea) {
        hiddenCards = hiddenCards + (area to emptySet())
        CardOrder.saveHidden(storage, area, emptySet())
        cardOrders = cardOrders + (area to area.defaults)
        storage.prefs.edit().remove(area.prefKey).apply()
    }

    // ---------- Энергосистема (Укренерго) ----------

    /** Последние сообщения Укренерго (из кэша сразу, затем свежие из сети). */
    var gridPosts by mutableStateOf(GridStatus.cached(storage))
        private set
    var gridLoading by mutableStateOf(false)
        private set
    /** Сообщения уже проверены в этот запуск (пустой список — про Полтавщину ничего нового). */
    var gridChecked by mutableStateOf(false)
        private set
    private var gridLoadedAtMs = 0L

    /** Обновить сообщения Укренерго — не чаще раза в 15 минут, если не [force]. */
    fun refreshGrid(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (gridLoading || (!force && now - gridLoadedAtMs < 15 * 60 * 1000L)) return
        viewModelScope.launch(crashGuard) {
            gridLoading = true
            try {
                GridStatus.fetch()?.let { fresh ->
                    gridPosts = fresh
                    gridChecked = true
                    gridLoadedAtMs = now
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { GridStatus.save(storage, fresh) }
                }
            } finally {
                gridLoading = false
            }
        }
    }

    /** Очередь, график которой сейчас догружается для сравнения (null — ничего не грузится). */
    var compareLoading by mutableStateOf<String?>(null)
        private set

    /**
     * Догружает график очереди для сравнения, если его ещё нет на нужный день.
     * Основная очередь и уведомления не меняются: уведомления идут только по своим очередям.
     */
    fun loadCompareQueue(other: String, date: java.time.LocalDate) {
        if (other !in ALL_QUEUES || compareLoading != null) return
        if (latestFor(versions, other, date) != null) return
        viewModelScope.launch(crashGuard) {
            compareLoading = other
            try {
                versions = ScheduleRepository.sync(getApplication(), storage, other).versions
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Карточка сравнения сама покажет, что графика нет.
            } finally {
                compareLoading = null
            }
        }
    }

    /** Отметки «свет есть / нет» по всем очередям (последние 30 дней). */
    var reports by mutableStateOf(UserReports.load(storage))
        private set

    /** Последняя отметка по текущей очереди за последние 2 часа — её показываем на главной. */
    val recentReport: PowerReport?
        get() = reports.lastOrNull { it.queue == queue && System.currentTimeMillis() - it.atMs < 2 * 3600 * 1000L }

    /** Сводка точности графика по текущей очереди. */
    val reportSummary: ReportSummary?
        get() = UserReports.summary(reports.filter { it.queue == queue })

    /** Отметка «у меня сейчас свет есть/нет»: сверяется с графиком и сохраняется на телефоне. */
    fun reportPower(state: SlotState) {
        val today = java.time.LocalDate.now(KYIV_ZONE)
        val slots = latestFor(versions, queue, today)?.queues?.get(queue) ?: return
        val tomorrow = latestFor(versions, queue, today.plusDays(1))?.queues?.get(queue)
        val now = nowKyiv()
        val a = analyzeContinuity(slots, tomorrow, now)
        val safe = normalizeSlots(slots)
        val cur = currentSlotIndex(now)
        var runStart = cur
        while (runStart > 0 && safe[runStart - 1] == safe[cur]) runStart--
        val previous = if (runStart > 0) safe[runStart - 1] else null
        val minutesSince = now.hour * 60 + now.minute - runStart * 30
        val (kind, delta) = UserReports.classify(
            reported = state,
            scheduled = a.currentState,
            next = a.nextState,
            minutesToChange = a.secondsToNextChange / 60,
            previous = previous,
            minutesSinceChange = minutesSince
        )
        reports = UserReports.add(storage, PowerReport(System.currentTimeMillis(), queue, state, kind, delta))
    }

    fun hasAnyApiKey(): Boolean = ScheduleRepository.resolveApiKey(getApplication()).isNotBlank()
    fun hasBuiltInApiKey(): Boolean = ScheduleRepository.hasBuiltInApiKey()

    fun shareCurrentDay(dateLabel: String, slots: List<SlotState>, isEmergency: Boolean): String {
        val strings = stringsFor(language)
        return formatScheduleShareText(
            queue = queue,
            placeLabel = favorites.firstOrNull { it.queue == queue }?.label,
            dateLabel = dateLabel,
            slots = slots,
            isEmergency = isEmergency,
            strings = strings
        )
    }

    /** Фоновый опрос тревог и курсов каждые пару минут, пока открыто приложение. */
    /**
     * Городские данные (тревога, погода, курсы, кино, укрытия) — пока приложение на экране:
     * MainActivity запускает это в repeatOnLifecycle(STARTED), свёрнули — опрос останавливается.
     * Важно: процесс может жить и в фоне (служба датчика), и тогда опрос впустую тратил бы батарею.
     */
    suspend fun cityPollingLoop() {
        while (true) {
            runCatching { refreshCity() }.onFailure { if (it is CancellationException) throw it }
            delay(ALERTS_POLL_MS)
        }
    }

    private suspend fun refreshCity() {
        pollAlerts()

        CurrencyRepository.load()?.let { currency = it }
        WeatherRepository.load()?.let {
            if (it != weather) storage.saveWeather(it)
            weather = it
        }

        if (System.currentTimeMillis() - cinemaCheckedAt > CINEMA_POLL_MS) {
            loadCinema()
        }

        // Укрытия: из кэша сразу, из сети — раз в сутки; при ошибке повтор не чаще раза в 15 минут.
        val now = System.currentTimeMillis()
        if (!sheltersLoading && SheltersSync.isStale(storage) && now - sheltersTriedAt > 15 * 60 * 1000L) {
            sheltersTriedAt = now
            sheltersLoading = true
            try {
                val fresh = SheltersSync.refresh(storage)
                if (fresh != null) {
                    shelters = fresh
                    sheltersFailed = false
                } else {
                    sheltersFailed = shelters.isEmpty()
                }
            } finally {
                sheltersLoading = false
            }
        }
    }

    /** Тревога для показа: настоящая или тестовая. */
    val shownAlert: AlertState
        get() = if (alertTestMode) testAlert() else alertState

    fun setAlertTest(enabled: Boolean) {
        alertTestMode = enabled
        if (enabled) {
            val now = nowKyiv()
            alertTestSince = "%02d:%02d".format(now.hour, now.minute)
            val lang = language
            RitmNotifications.showAlert(
                getApplication(),
                ALERT_NOTIFICATION_ID,
                lang.tr("ТЕСТ · ", "ТЕСТ · ") + AlertTexts.startTitle(testAlert(), lang),
                AlertTexts.startText(testAlert(), lang),
                relay = false
            )
        }
    }

    private fun testAlert(): AlertState {
        val lang = language
        val place = "Полтавська область"
        val since = alertTestSince.ifBlank { null }
        return AlertState(
            configured = true,
            active = true,
            text = AlertTexts.line("air_raid", place, since, lang),
            kind = AlertTexts.kind("air_raid", lang),
            place = place,
            since = since,
            test = true,
            level = AlertLevel.RED,
            kindCode = "air_raid"
        )
    }

    /** Одна проверка статуса тревоги; вызывается каждые 20 с, пока приложение на экране. */
    suspend fun pollAlerts() {
        if (alertsBusy) return
        alertsBusy = true
        try {
            refreshAlerts()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Цикл опроса каждые 20 с не должен ронять приложение из-за одного неудачного ответа.
            android.util.Log.w("Ritm", "Не удалось обновить тревоги", e)
        } finally {
            alertsBusy = false
        }
    }

    private suspend fun refreshAlerts() {
        // Общая проверка с живой службой и фоновой задачей: уведомления о начале, смене уровня и отбое —
        // только там, по сохранённому состоянию, поэтому одно событие не приходит дважды.
        AlertsWatch.check(getApplication(), storage)?.let { alertState = it }
    }

    /** Обновляет расписание кино на текущем языке; уведомления о новых сеансах — в CinemaSync. */
    private suspend fun loadCinema() {
        cinemaCheckedAt = System.currentTimeMillis()
        val lang = language
        val data = CinemaSync.refresh(getApplication(), storage)
        if (lang != language) return // язык сменили, пока шла загрузка
        if (data == null) {
            cinemaFailed = cinema.isEmpty()
            return
        }
        cinemaFailed = false
        cinema = data
        if (cinemaDay == null || cinemaDay !in data) {
            cinemaDay = data.keys.firstOrNull()
        }
    }

    private fun rescheduleRemindersIfNeeded(force: Boolean = false) {
        val signature = buildString {
            append(queue).append('|')
            append(notifyEnabled).append('|')
            append(leadMinutes).append('|')
            append(quietHoursEnabled).append('|')
            append(quietStartHour).append('|')
            append(quietEndHour).append('|')
            versions.filter { queue in it.availableQueues }
                .take(4)
                .forEach { append(it.id).append(':').append(it.queues[queue]?.hashCode()).append(';') }
        }
        if (!force && signature == lastRescheduleKey) return
        lastRescheduleKey = signature
        // Значения берём сейчас, а будильники ставим в фоне — это десятки вызовов AlarmManager.
        val app = getApplication<Application>()
        val v = versions; val q = queue; val on = notifyEnabled; val lead = leadMinutes
        val quiet = quietHoursEnabled; val qs = quietStartHour; val qe = quietEndHour
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default + crashGuard) {
            rescheduleMutex.withLock {
                RitmReminderScheduler.reschedule(
                    context = app, versions = v, queue = q, enabled = on, leadMinutes = lead,
                    quietHoursEnabled = quiet, quietStartHour = qs, quietEndHour = qe
                )
            }
        }
    }
}

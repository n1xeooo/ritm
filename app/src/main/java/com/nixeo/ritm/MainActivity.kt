package com.nixeo.ritm

import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Ключ быстрого действия в Intent (см. res/xml/shortcuts.xml). */
const val EXTRA_SHORTCUT = "shortcut"

/** Имя «MainActivity» занято псевдонимом с иконкой сезона — см. [SeasonIcon]. */
class AppActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        SeasonIcon.screenVisible = true
    }

    override fun onStop() {
        super.onStop()
        SeasonIcon.screenVisible = false
        if (!isChangingConfigurations) SeasonIcon.applyIfHidden(this)
    }

    /** Быстрое действие с иконки, когда приложение уже открыто. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        ViewModelProvider(this)[RitmViewModel::class.java].openShortcut(intent.getStringExtra(EXTRA_SHORTCUT))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        val vm = ViewModelProvider(this)[RitmViewModel::class.java]
        // Каждый запуск приложения (не поворот экрана) — сразу проверяем, нет ли новой версии.
        if (savedInstanceState == null) {
            vm.checkForUpdates(force = true)
            vm.loadWhatsNew()
            vm.syncSystemLocale()
            vm.openShortcut(intent?.getStringExtra(EXTRA_SHORTCUT))
        }
        // После возврата из системных настроек батареи — перепроверить, нужна ли ещё подсказка.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                vm.refreshBatteryHint()
                // Меню ярлыка: язык приложения и свежий статус «Світло є · до 18:00».
                launch(kotlinx.coroutines.Dispatchers.Default) { AppShortcuts.update(applicationContext) }
                vm.onResumeUpdates() // проверка (не чаще раза в 15 мин) и продолжение установки после разрешения
            }
        }

        // Пока приложение на экране, статус тревоги обновляется раз в минуту.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    vm.pollAlerts()
                    vm.refreshSensor() // запасной опрос: сам не чаще раза в 5 минут, основное — живая подписка ниже
                    delay(ALERTS_FOREGROUND_POLL_MS)
                }
            }
        }

        // Городские данные — только пока приложение на экране (в фоне процесс может жить ради датчика).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { vm.cityPollingLoop() }
        }
        // График, пока приложение на экране: сразу при возврате и дальше раз в минуту.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    if (vm.autoSyncEnabled && System.currentTimeMillis() - vm.lastSyncAtMs >= 55_000L) vm.runSync()
                    kotlinx.coroutines.delay(5_000L)
                }
            }
        }

        // Объявления автора из Telegram-канала — каждые 10 секунд, пока приложение на экране.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    runCatching { Announcements.check(applicationContext, RitmStorage(applicationContext)) }
                    kotlinx.coroutines.delay(Announcements.POLL_MS)
                }
            }
        }

        // Датчик света дома — живая подписка, пока приложение на экране: сообщение приходит в ту же секунду.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                androidx.compose.runtime.snapshotFlow { vm.watchTopic }.collectLatest { topic ->
                    if (topic != null) HomeSensor.stream(topic) { message -> vm.onSensorEvent(message) }
                }
            }
        }

        setContent {
            val context = LocalContext.current
            val strings = remember(vm.language) { stringsFor(vm.language) }
            val systemDark = isSystemInDarkTheme()
            val light = vm.themeMode.isLight(systemDark)
            // Значки строки состояния и навигации: тёмные на светлой теме, светлые на тёмной.
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            val colors = remember(vm.amoled, vm.accent, light) {
                buildRitmColors(vm.amoled, vm.accent, light)
            }
            var showQueueSheet by remember { mutableStateOf(false) }
            // Режим «Порядок плиток»: карточки текущей вкладки свёрнуты в плашки, их можно перетаскивать.
            var editingOrder by remember { mutableStateOf(false) }
            // Отчёт о прошлом падении (если был) — предложим отправить после застереження.
            var pendingCrash by remember { mutableStateOf(CrashReport.pending(this@AppActivity)) }
            // Полный график (бывшая вкладка «Світло») — отдельным экраном по кнопке на главной.
            // Открытый раздел настроек (null — меню разделов).
            var settingsSection by rememberSaveable { mutableStateOf<String?>(null) }
            var openArticle by remember { mutableStateOf<NewsItem?>(null) }
            // null — карта укрытий закрыта; true — открыть и сразу найти ближайшие; false — просто карта.
            var shelterMap by remember { mutableStateOf<Boolean?>(null) }
            var showTransport by remember { mutableStateOf(false) }
            var showAddressFinder by remember { mutableStateOf(false) }
            var showAbout by remember { mutableStateOf(false) }
            var showGames by rememberSaveable { mutableStateOf(false) }
            // Открытый городской раздел: цены, афиша, новости, справочник, статистика.
            var service by rememberSaveable { mutableStateOf<CityService?>(null) }
            var openGame by remember { mutableStateOf<MiniGame?>(null) }
            var showBugReport by remember { mutableStateOf(false) }
            var showTelegram by remember { mutableStateOf(false) }
            var showSensor by remember { mutableStateOf(false) }
            var showAddPlace by remember { mutableStateOf(false) }
            // true — поиск по адресу ищет очередь для нового места, основную очередь не трогает.
            var finderForPlace by remember { mutableStateOf(false) }

            val notifPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                // Разрешение не обязательно (статус — в настройках). Если дали — служба «на связи» покажет своё уведомление.
                if (granted) SensorWatchService.sync(context)
            }

            LaunchedEffect(vm.onboardingDone) {
                if (vm.onboardingDone && Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            BackHandler(enabled = editingOrder) { editingOrder = false }
            // На «Світлі» и в настройках переставлять нечего — режим выключается.
            val place = Tabs.order.indexOf(if (vm.tab == Tabs.SETTINGS) Tabs.MORE else vm.tab)
            val slide = remember { TabSlide(place) }
            LaunchedEffect(place) { slide.settle(place) }
            // Пока тянут панель, заголовок — у того экрана, который уже занял больше половины.
            val headTab by remember { androidx.compose.runtime.derivedStateOf { if (slide.dragging) Tabs.order[slide.pos.value.roundToInt().coerceIn(Tabs.order.indices)] else vm.tab } }
            LaunchedEffect(vm.tab) { if (vm.tab != Tabs.HOME && vm.tab != Tabs.MORE) editingOrder = false }
            // «Назад»: настройки → «Ще» → главная, и только с главной — выход.
            BackHandler(enabled = !editingOrder && vm.tab != Tabs.HOME) { vm.selectTab(if (vm.tab == Tabs.SETTINGS) Tabs.MORE else Tabs.HOME) }
            BackHandler(enabled = settingsSection != null) { settingsSection = null }

            // Быстрые действия с иконки приложения.
            LaunchedEffect(vm.pendingShortcut, vm.onboardingDone) {
                val id = vm.pendingShortcut ?: return@LaunchedEffect
                if (!vm.onboardingDone) return@LaunchedEffect
                editingOrder = false
                when (id) {
                    AppShortcuts.SHELTER -> shelterMap = true
                    AppShortcuts.TRANSPORT -> showTransport = true
                    AppShortcuts.STATUS -> {
                        vm.selectTab(Tabs.LIGHT)
                        vm.selectDayOffset(0)
                    }
                    AppShortcuts.TOMORROW -> {
                        vm.selectTab(Tabs.LIGHT)
                        vm.selectDayOffset(1)
                    }
                    AppShortcuts.UTILITIES -> service = CityService.UTILITIES
                    AppShortcuts.BASKET -> {
                        service = null
                        vm.basketOpen = true
                        vm.selectTab(Tabs.PRICES)
                    }
                    "refresh" -> {
                        vm.selectTab(0)
                        vm.runSync(force = true)
                    }
                }
                vm.consumeShortcut()
            }

            RitmRootTheme(colors, strings) {
            CompositionLocalProvider(LocalGlassEnabled provides vm.glassEffect) {
                if (!vm.onboardingDone) {
                    OnboardingOverlay(
                        initialQueue = vm.queue,
                        initialLanguage = vm.language,
                        onLanguageChange = vm::setAppLanguage,
                        onComplete = { chosenQueue, placeLabel, prefs, useDemo, powerReports ->
                            vm.completeOnboarding(chosenQueue, placeLabel, prefs, useDemo, powerReports)
                        }
                    )
                    return@CompositionLocalProvider
                }

                val currentPlaceLabel = vm.favorites.firstOrNull { it.queue == vm.queue }?.label
                val shareTitle = "${strings.appName} · ${vm.queue}"

                // Цветной фон, сквозь который «смотрят» стеклянные карточки (Liquid Glass).
                GlassBackground(Modifier.fillMaxSize()) {
                    // Снег или дождь под карточками — только на самой главной, а не под открытыми поверх экранами.
                    if (vm.tab != Tabs.SETTINGS && !showGames && service == null) {
                        SkyFall(
                            fallFor(vm.skyMode, vm.weather?.code, java.time.LocalDate.now(KYIV_ZONE).monthValue),
                            Modifier.fillMaxSize()
                        )
                    }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Бегущая строка тревоги: видна только при активной тревоге.
                        val shownAlert = vm.shownAlert
                        AnimatedVisibility(visible = shownAlert.active) {
                            // Нажатие на бегущую строку сразу ищет ближайшее укрытие.
                            AlertTicker(state = shownAlert, onClick = { shelterMap = true })
                        }

                        Header(
                            queue = vm.queue,
                            favorites = vm.favorites,
                            versions = vm.versions,
                            onSelectQueue = vm::selectQueue,
                            onOtherQueue = { showQueueSheet = true },
                            onAddPlace = { showAddPlace = true },
                            editing = editingOrder,
                            canEdit = headTab == Tabs.HOME || headTab == Tabs.MORE,
                            onEditClick = { editingOrder = !editingOrder },
                            onOpenLink = if (headTab == Tabs.HOME) ({ url -> SiteLink.open(context, url, strings.lang) }) else null,
                            onNeedSchedules = vm::syncAllPlaces,
                            title = Tabs.title(headTab, strings.lang),
                            // Менять очередь — на «Світлі»: на главной кнопка не помещалась и отвлекала.
                            showQueue = headTab == Tabs.LIGHT,
                            pill = if (headTab == Tabs.HOME) null else ({
                                WeatherPill(vm.weather, vm.shownAlert) { service = CityService.WEATHER }
                            })
                        )

                        TabPages(slide, vm.tab, Modifier.weight(1f).fillMaxWidth()) { t ->
                            // Правка — на самих карточках вкладки: они уменьшаются и дрожат.
                            val cityNow: @Composable ((@Composable (@Composable (String) -> Unit) -> Unit)?) -> Unit = { board ->
                                CityNowCard(
                                    weather = vm.weather,
                                    alert = vm.shownAlert,
                                    gpsRepository = vm.gpsRepository,
                                    onOpenCity = { vm.selectTab(Tabs.MORE) },
                                    onOpenTransport = { showTransport = true },
                                    onOpenWeather = { service = CityService.WEATHER },
                                    onOpenUtilities = { service = CityService.UTILITIES },
                                    order = vm.visibleCards(OrderArea.NOW),
                                    board = board
                                )
                            }
                            val extraCard: @Composable (String) -> Unit = { id ->
                                when (id) {
                                    "welcome" -> WelcomeCard()
                                    "prices" -> HomePricesCard(vm.ratesText) { vm.selectTab(Tabs.PRICES) }
                                    "phones" -> HomePhonesCard { service = CityService.DIRECTORY }
                                }
                            }
                            when (t) {
                                Tabs.NEWS -> NewsFeedScreen(onOpen = { openArticle = it })
                                Tabs.PRICES -> PricesScreen(vm)
                                Tabs.LIGHT -> ScheduleScreen(
                                    versions = vm.versions,
                                    queue = vm.queue,
                                    placeLabel = currentPlaceLabel,
                                    displayMode = vm.displayMode,
                                    selectedDayOffset = vm.dayOffset,
                                    syncing = vm.syncing,
                                    onRefresh = { vm.runSync(force = true) },
                                    onDayOffsetChange = vm::selectDayOffset,
                                    reportSummary = if (vm.powerReportsEnabled) vm.reportSummary else null,
                                    favorites = vm.favorites,
                                    compareLoading = vm.compareLoading,
                                    onLoadCompare = vm::loadCompareQueue,
                                    onShare = { dateLabel, slots, isEmergency ->
                                        val text = vm.shareCurrentDay(dateLabel, slots, isEmergency)
                                        shareScheduleText(context, shareTitle, text)
                                    },
                                    placesCard = { PlacesCard(vm = vm) },
                                    gridCard = {
                                        // Сообщения Укренерго: при открытии вкладки, не чаще раза в 15 минут.
                                        LaunchedEffect(Unit) { vm.refreshGrid() }
                                        GridCard(allPosts = vm.gridPosts, loading = vm.gridLoading, lang = strings.lang, checked = vm.gridChecked)
                                    },
                                    onOpenStats = { service = CityService.STATS },
                                    updated = formatRelativeUpdated(vm.lastSyncAtMs, System.currentTimeMillis(), "", strings)
                                )
                                0 -> StatusScreen(
                                    versions = vm.versions,
                                    queue = vm.queue,
                                    favorites = vm.favorites,
                                    displayMode = vm.displayMode,
                                    syncing = vm.syncing,
                                    syncMessage = vm.syncMessage,
                                    lastSyncAtMs = vm.lastSyncAtMs,
                                    demoMode = vm.demoMode,
                                    onRefresh = { vm.runSync(force = true) },
                                    onSelectQueue = vm::selectQueue,
                                    onOpenQueuePicker = { showQueueSheet = true },
                                    onAddPlace = { showAddPlace = true },
                                    onSyncAllPlaces = vm::syncAllPlaces,
                                    batteryHint = vm.batteryHint,
                                    onFixBattery = { BatteryOptimization.openSettings(context) },
                                    onDismissBattery = vm::dismissBatteryHint,
                                    update = vm.availableUpdate,
                                    updateState = UpdateUiState(vm.updateProgress, vm.updateReady, vm.updateError),
                                    onUpdate = vm::startUpdate,
                                    onCancelUpdate = vm::cancelUpdateDownload,
                                    onDismissUpdate = vm::dismissUpdate,
                                    recentReport = vm.recentReport,
                                    onReport = vm::reportPower,
                                    showReports = vm.powerReportsEnabled,
                                    homeSensor = vm.sensorState,
                                    sensorWatching = vm.watchTopic != null,
                                    homeOrder = vm.visibleCards(OrderArea.HOME),
                                    extra = extraCard,
                                    cityNow = { cityNow(null) },
                                    onOpenLight = { vm.selectTab(Tabs.LIGHT) },
                                    board = if (!editingOrder) null else { hero, scrollBy ->
                                        AreaBoard(vm, OrderArea.HOME, scrollBy) { id ->
                                            when (id) {
                                                "hero" -> hero()
                                                "city_now" -> cityNow { tile -> TilesOf(vm, OrderArea.NOW, 2, scrollBy, tile = tile) }
                                                "welcome", "prices", "phones" -> extraCard(id)
                                            }
                                        }
                                    },
                                    onShare = { dateLabel, slots, isEmergency ->
                                        val text = vm.shareCurrentDay(dateLabel, slots, isEmergency)
                                        shareScheduleText(context, shareTitle, text)
                                    }
                                )
                                1 -> CityScreen(
                                    vm = vm,
                                    onOpenShelterMap = { locate -> shelterMap = locate },
                                    onOpenService = { service = it },
                                    onOpenGames = { showGames = true },
                                    onOpenSettings = { vm.selectTab(Tabs.SETTINGS) },
                                    onOpenAbout = { showAbout = true },
                                    editing = editingOrder
                                )
                                else -> SettingsScreen(
                                    vm = vm,
                                    section = null,
                                    onOpenSection = { settingsSection = it },
                                    onOpenQueuePicker = { showAddPlace = true },
                                    onFindByAddress = {
                                        finderForPlace = false
                                        showAddressFinder = true
                                    },
                                    onOpenAbout = { showAbout = true },
                                    onOpenBugReport = { showBugReport = true },
                                    onOpenTelegram = { showTelegram = true },
                                    onOpenSensor = { showSensor = true }
                                )
                            }
                        }

                        BottomTabs(current = vm.tab, slide = slide, onSelect = vm::selectTab)
                    }

                    if (showTransport) {
                        TransportOverlay(repository = vm.gpsRepository, onClose = { showTransport = false })
                    }

                    // Мини-игры — по кнопке с геймпадом на главной.
                    val closeGames = { if (openGame != null) openGame = null else showGames = false }
                    BackHandler(enabled = showGames) { closeGames() }
                    AnimatedVisibility(
                        visible = showGames,
                        modifier = Modifier.fillMaxSize(),
                        enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 10 },
                        exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 10 }
                    ) {
                        FullScreenPage(title = openGame.title(strings.lang), onBack = closeGames) {
                            GamesScreen(openGame) { openGame = it }
                        }
                    }

                    // Городской раздел — поверх графика (статистика открывается и из него).
                    BackHandler(enabled = service != null) { service = null }
                    AnimatedVisibility(
                        visible = service != null,
                        modifier = Modifier.fillMaxSize(),
                        enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 10 },
                        exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 10 }
                    ) {
                        // Пока экран уезжает, показываем последний открытый раздел.
                        var last by remember { mutableStateOf(CityService.PRICES) }
                        service?.let { last = it }
                        FullScreenPage(title = last.title(strings.lang), onBack = { service = null }) {
                            when (last) {
                                CityService.PRICES -> PricesScreen(vm)
                                CityService.EVENTS -> EventsScreen { CinemaBlock(vm) }
                                CityService.VENUES -> VenuesScreen()
                                CityService.HELP -> HelpScreen()
                                CityService.UTILITIES -> UtilitiesScreen()
                                CityService.NEWS -> NewsFeedScreen(onOpen = { openArticle = it })
                                CityService.DIRECTORY -> DirectoryScreen()
                                CityService.STATS -> LightStatsScreen(vm.queue, currentPlaceLabel)
                                CityService.WEATHER -> WeatherScreen(vm.weather?.aqi)
                            }
                        }
                    }

                    // Раздел настроек — своим экраном поверх меню.
                    AnimatedVisibility(
                        visible = settingsSection != null,
                        modifier = Modifier.fillMaxSize(),
                        enter = fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 6 },
                        exit = fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { it / 6 }
                    ) {
                        // Пока экран уезжает, показываем последний открытый раздел.
                        var lastSection by remember { mutableStateOf("queue_places") }
                        settingsSection?.let { lastSection = it }
                        FullScreenPage(
                            title = settingsSectionTitle(lastSection, strings.lang),
                            onBack = { settingsSection = null }
                        ) {
                            SettingsScreen(
                                vm = vm,
                                section = lastSection,
                                onOpenQueuePicker = { showAddPlace = true },
                                onFindByAddress = {
                                    finderForPlace = false
                                    showAddressFinder = true
                                },
                                onOpenAbout = { showAbout = true },
                                onOpenBugReport = { showBugReport = true },
                                onOpenTelegram = { showTelegram = true },
                                onOpenSensor = { showSensor = true }
                            )
                        }
                    }

                    shelterMap?.let { locate ->
                        ShelterMapOverlay(shelters = vm.shelters, autoLocate = locate, onClose = { shelterMap = null })
                    }

                    openArticle?.let { article ->
                        ArticleOverlay(article = article, onClose = { openArticle = null })
                    }

                    if (!vm.disclaimerAccepted) {
                        DisclaimerDialog(onAccept = vm::acceptDisclaimer)
                    } else if (pendingCrash != null) {
                        CrashReportDialog(pendingCrash!!, onDone = { pendingCrash = null })
                    } else if (vm.whatsNew.isNotEmpty()) {
                        WhatsNewDialog(vm.whatsNew, onClose = vm::dismissWhatsNew)
                    }

                    if (showQueueSheet) {
                        QueueSwitcherSheet(
                            currentQueue = vm.queue,
                            favorites = vm.favorites,
                            versions = vm.versions,
                            onSelectQueue = vm::selectQueue,
                            onAddPlace = {
                                showQueueSheet = false
                                showAddPlace = true
                            },
                            onRemoveFavorite = vm::removeFavorite,
                            onFindByAddress = {
                                showQueueSheet = false
                                finderForPlace = false
                                showAddressFinder = true
                            },
                            onDismiss = { showQueueSheet = false }
                        )
                    }

                    // Эти окна открываются и из настроек, поэтому рисуются поверх них.
                    if (showAddressFinder) {
                        AddressQueueFinder(
                            onFound = { queue, label ->
                                if (finderForPlace) {
                                    vm.addOrUpdateFavorite(queue, label)
                                } else {
                                    vm.selectQueue(queue)
                                    if (vm.favorites.none { it.queue == queue }) vm.addOrUpdateFavorite(queue, label)
                                }
                                showAddressFinder = false
                            },
                            onClose = { showAddressFinder = false }
                        )
                    }

                    if (showAddPlace) {
                        AddPlaceSheet(
                            favorites = vm.favorites,
                            onSave = { queue, label -> vm.addOrUpdateFavorite(queue, label) },
                            onFindByAddress = {
                                showAddPlace = false
                                finderForPlace = true
                                showAddressFinder = true
                            },
                            onDismiss = { showAddPlace = false }
                        )
                    }

                    if (showAbout) {
                        AboutOverlay(onClose = { showAbout = false })
                    }

                    if (showBugReport) {
                        BugReportOverlay(onClose = { showBugReport = false })
                    }

                    if (showSensor) {
                        SensorSetupOverlay(vm = vm, onClose = { showSensor = false })
                    }

                    if (showTelegram) {
                        TelegramSetupOverlay(onClose = {
                            showTelegram = false
                            vm.refreshTelegramStatus()
                        })
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun Header(
    queue: String,
    favorites: List<FavoritePlace>,
    versions: List<ScheduleVersion>,
    onSelectQueue: (String) -> Unit,
    onOtherQueue: () -> Unit,
    onAddPlace: () -> Unit,
    editing: Boolean,
    canEdit: Boolean,
    onEditClick: () -> Unit,
    /** Кнопки сайта и бота — только на главной (null — не показывать). */
    onOpenLink: ((String) -> Unit)? = null,
    /** Открыли список, а у части мест ещё нет графика — догрузить. */
    onNeedSchedules: () -> Unit = {},
    /** Крупный заголовок вкладки вместо названия приложения. */
    title: String? = null,
    showQueue: Boolean = true,
    pill: (@Composable () -> Unit)? = null
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    var menuOpen by remember { mutableStateOf(false) }
    // Точки состояния пересчитываются раз в минуту и при открытии списка.
    var minute by remember { mutableStateOf(System.currentTimeMillis() / 60_000L) }
    TickWhileVisible(60_000L, alignToPeriod = true) { minute = System.currentTimeMillis() / 60_000L }
    val placeLabel = favorites.firstOrNull { it.queue == queue }?.label?.takeIf { it.isNotBlank() }
    // Текущая очередь всегда первая; если она не среди мест — показываем её отдельно.
    val entries = remember(queue, favorites, versions, minute, menuOpen) {
        val list = if (favorites.any { it.queue == queue }) favorites else listOf(FavoritePlace(queue)) + favorites
        placeStatuses(list, versions)
    }
    val currentState = entries.firstOrNull { it.place.queue == queue }?.state
    // Коротко: название места, а если его нет — «Черга 3.1».
    val queueText = placeLabel ?: "${strings.queueTitle} $queue"

    // Высота как у кнопки справа — шапка не «прыгает» на вкладках, где кнопки нет.
    Row(Modifier.heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
        OrbitArcLogo(accent = c.accent, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(8.dp))
        // Заголовок вкладки сам уменьшается, чтобы поместиться рядом с погодой и кнопками.
        androidx.compose.foundation.text.BasicText(
            title ?: strings.appName, maxLines = 1, modifier = if (showQueue) Modifier else Modifier.weight(1f),
            style = androidx.compose.ui.text.TextStyle(fontFamily = FixelFamily, color = c.textPrimary, fontSize = if (title == null) 19.sp else 25.sp, fontWeight = FontWeight.ExtraBold),
            autoSize = if (title == null || showQueue) null else androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 25.sp)
        )
        Spacer(Modifier.width(10.dp))

        // Глобальный выпадающий список очередей и мест: один на всех вкладках.
        if (pill != null && !showQueue) pill()
        if (showQueue) Box(Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .livePress(RoundedCornerShape(50), {
                        menuOpen = true
                        if (entries.any { it.state == null }) onNeedSchedules()
                    }, glow = c.accent, rim = false)
                    .background(ritmTint(0.07f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(stateColor(currentState, c)))
                Text(
                    text = queueText,
                    color = c.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (placeLabel != null) Text(queue, color = c.textSecondary, fontSize = 13.sp, maxLines = 1)
                RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp))
            }
            androidx.compose.material3.DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                shape = RoundedCornerShape(18.dp),
                containerColor = if (c.light) Color(0xFFF7F9FC) else if (c.amoled) Color(0xFF0B0F17) else Color(0xFF172231),
                modifier = Modifier.widthIn(min = 230.dp)
            ) {
                entries.forEach { s ->
                    val selected = s.place.queue == queue
                    androidx.compose.material3.DropdownMenuItem(
                        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(stateColor(s.state, c))) },
                        text = {
                            Column {
                                Text(
                                    s.place.label.ifBlank { "${strings.queueTitle} ${s.place.queue}" },
                                    color = if (selected) c.accent else c.textPrimary, fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1
                                )
                                val sub = listOfNotNull(
                                    s.place.queue.takeIf { s.place.label.isNotBlank() },
                                    s.state?.let { strings.stateLabel(it) + (s.nextChangeTime?.let { t -> strings.tr(" до $t", " до $t", " until $t") } ?: "") }
                                ).joinToString(" · ")
                                if (sub.isNotEmpty()) Text(sub, color = c.textSecondary, fontSize = 13.sp, maxLines = 1)
                            }
                        },
                        trailingIcon = if (selected) {
                            { RitmIconView(RitmIcon.CHECK, c.accent, Modifier.size(16.dp)) }
                        } else null,
                        onClick = {
                            menuOpen = false
                            if (!selected) onSelectQueue(s.place.queue)
                        }
                    )
                }
                androidx.compose.material3.HorizontalDivider(
                    Modifier.padding(vertical = 4.dp), color = c.textSecondary.copy(alpha = 0.2f)
                )
                androidx.compose.material3.DropdownMenuItem(
                    leadingIcon = { RitmIconView(RitmIcon.HOUSE, c.textSecondary, Modifier.size(16.dp)) },
                    text = { Text(lang.tr("Другая очередь…", "Інша черга…", "Another group…"), color = c.textPrimary, fontSize = 15.sp) },
                    onClick = { menuOpen = false; onOtherQueue() }
                )
                androidx.compose.material3.DropdownMenuItem(
                    leadingIcon = { RitmIconView(RitmIcon.PLUS, c.textSecondary, Modifier.size(16.dp)) },
                    text = { Text(strings.addPlace, color = c.textPrimary, fontSize = 15.sp) },
                    onClick = { menuOpen = false; onAddPlace() }
                )
            }
        }

        // На «Світлі» погода — справа от очереди: длинное название места сокращается само.
        if (pill != null && showQueue) {
            Spacer(Modifier.width(8.dp))
            pill()
        }

        if (onOpenLink != null && !editing) {
            Spacer(Modifier.width(8.dp))
            IconChip(
                icon = RitmIcon.GLOBE,
                selected = false,
                onClick = { onOpenLink(SiteLink.SITE) },
                contentDescription = lang.tr("Сайт", "Сайт", "Website")
            )
            Spacer(Modifier.width(8.dp))
            IconChip(
                icon = RitmIcon.TELEGRAM,
                selected = false,
                onClick = { onOpenLink(SiteLink.BOT) },
                contentDescription = lang.tr("Telegram-бот", "Telegram-бот", "Telegram bot")
            )
        }
        // Справа — «Порядок плиток» (настройки теперь вкладкой внизу). В режиме правки — «✓ Готово».
        if (canEdit || editing) {
            Spacer(Modifier.width(8.dp))
            IconChip(
                icon = if (editing) RitmIcon.CHECK else RitmIcon.PENCIL,
                selected = editing,
                onClick = onEditClick,
                contentDescription = if (editing) strings.lang.tr("Готово", "Готово", "Done") else strings.lang.tr("Порядок плиток", "Порядок плиток", "Tile order")
            )
        }
    }
}

@Composable
private fun BottomTabs(current: Int, slide: TabSlide, onSelect: (Int) -> Unit) {
    val c = LocalRitmColors.current
    val haptic = LocalHapticFeedback.current
    val lang = LocalRitmStrings.current.lang
    val items = Tabs.order.map { tab ->
        when (tab) {
            Tabs.HOME -> RitmIcon.HOUSE to lang.tr("Главная", "Головна", "Home")
            Tabs.NEWS -> RitmIcon.NEWS to lang.tr("Новости", "Новини", "News")
            Tabs.PRICES -> RitmIcon.CART to lang.tr("Цены", "Ціни", "Prices")
            Tabs.LIGHT -> RitmIcon.BULB to lang.tr("Свет", "Світло", "Power")
            else -> RitmIcon.MENU to lang.tr("Ещё", "Ще", "More")
        }
    }
    // Настройки живут внутри «Ще» — подсвечиваем её кнопку.
    val active = Tabs.order.indexOf(if (current == Tabs.SETTINGS) Tabs.MORE else current)
    val gap = 4.dp
    // Подложку можно тянуть вдоль панели: она и сами экраны идут за пальцем ([TabSlide]), где отпустили — там и остаёмся.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val drop by androidx.compose.runtime.rememberUpdatedState { tab: Int -> if (Tabs.order[tab] != current) onSelect(Tabs.order[tab]) }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(CircleShape)
            .liquidGlass(
                cornerRadius = 31.dp,
                tint = if (c.light) Color(0x8CFFFFFF) else if (c.amoled) Color(0x99050810) else Color(0x6612223B),
                fallback = androidx.compose.ui.graphics.SolidColor(c.textPrimary.copy(alpha = 0.05f))
            )
            .padding(5.dp)
    ) {
        val count = items.size
        val tabWidth = (maxWidth - gap * (count - 1).toFloat()) / count.toFloat()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val step = with(density) { (tabWidth + gap).toPx() }
        val half = with(density) { tabWidth.toPx() / 2f }
        fun place(x: Float) = ((x - half) / step).coerceIn(0f, (count - 1).toFloat())
        val shown by remember(slide) { androidx.compose.runtime.derivedStateOf { slide.pos.targetValue.roundToInt() } }

        Box(
            Modifier
                .offset { IntOffset((slide.pos.value * step).roundToInt(), 0) }
                .width(tabWidth)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(if (c.light) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f))
        )

        Row(
            Modifier.fillMaxSize().pointerInput(step) {
                var over = -1
                var last = 0f
                fun end(x: Float) {
                    slide.dragging = false
                    val to = place(x).roundToInt()
                    scope.launch { slide.settle(to) }
                    drop(to)
                }
                detectHorizontalDragGestures(
                    onDragStart = { slide.dragging = true; last = it.x; over = place(it.x).roundToInt(); scope.launch { slide.follow(place(it.x)) } },
                    onDragEnd = { end(last) },
                    onDragCancel = { end(last) }
                ) { change, _ ->
                    change.consume()
                    last = change.position.x
                    scope.launch { slide.follow(place(last)) }
                    val now = place(last).roundToInt()
                    if (now != over) { over = now; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                }
            },
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            items.forEachIndexed { i, (icon, label) ->
                val selectedTab = i == shown
                val tint by animateColorAsState(
                    targetValue = if (selectedTab) c.accent else c.textSecondary,
                    animationSpec = tween(220),
                    label = "tabTint"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .livePress(CircleShape, {
                            if (Tabs.order[i] != current) onSelect(Tabs.order[i])
                        }, glow = c.accent, glowAlpha = 0.2f, rim = false, growDp = 3f, role = Role.Tab)
                        .semantics(mergeDescendants = true) {
                            this.selected = i == active
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    RitmIconView(icon, tint, Modifier.size(20.dp), contentDescription = label)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        color = tint,
                        fontSize = 11.sp,
                        fontWeight = if (selectedTab) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}


/** Экран поверх приложения: стрелка «назад», заголовок и содержимое на всю высоту. */
@Composable
private fun FullScreenPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    val c = LocalRitmColors.current
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    GlassBackground(
        Modifier.fillMaxSize()
            // Касания не проходят сквозь экран на то, что под ним.
            .clickable(interactionSource = interaction, indication = null, onClick = {})
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Заголовок по центру экрана; слева и справа отступ на ширину кнопки «Назад», чтобы не наезжал.
            var backWidth by remember { mutableStateOf(0) }
            val sidePad = with(androidx.compose.ui.platform.LocalDensity.current) { backWidth.toDp() } + 8.dp
            Box(Modifier.fillMaxWidth().heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                // Заметная кнопка «‹ Назад»: пилюля с фоном, живой отклик на палец.
                Row(
                    Modifier.align(Alignment.CenterStart).heightIn(min = 40.dp)
                        .onSizeChanged { backWidth = it.width }
                        .livePress(RoundedCornerShape(50), onBack, glow = c.accent, glowAlpha = 0.2f)
                        .background(ritmTint(0.07f))
                        .padding(start = 8.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RitmIconView(RitmIcon.CHEVRON_DOWN, c.textPrimary, Modifier.size(20.dp).rotate(90f))
                    Spacer(Modifier.width(2.dp))
                    Text(LocalRitmStrings.current.lang.tr("Назад", "Назад", "Back"), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                // Одна строка: длинное название слегка уменьшается, а не переносится.
                androidx.compose.foundation.text.BasicText(
                    title,
                    modifier = Modifier.padding(horizontal = sidePad),
                    style = androidx.compose.ui.text.TextStyle(fontFamily = FixelFamily,
                        color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    ),
                    maxLines = 1,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 20.sp)
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

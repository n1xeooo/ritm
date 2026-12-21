package com.nixeo.ritm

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.contentDescription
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

class MainActivity : ComponentActivity() {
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

        // Пока приложение на экране, статус тревоги обновляется каждые 20 секунд.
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
            var pendingCrash by remember { mutableStateOf(CrashReport.pending(this@MainActivity)) }
            // Полный график (бывшая вкладка «Світло») — отдельным экраном по кнопке на главной.
            var showSchedule by rememberSaveable { mutableStateOf(false) }
            // Открытый раздел настроек (null — меню разделов).
            var settingsSection by rememberSaveable { mutableStateOf<String?>(null) }
            var openArticle by remember { mutableStateOf<NewsItem?>(null) }
            // null — карта укрытий закрыта; true — открыть и сразу найти ближайшие; false — просто карта.
            var shelterMap by remember { mutableStateOf<Boolean?>(null) }
            var showCinema by remember { mutableStateOf(false) }
            var showTransport by remember { mutableStateOf(false) }
            var showAddressFinder by remember { mutableStateOf(false) }
            var showAbout by remember { mutableStateOf(false) }
            var showGames by rememberSaveable { mutableStateOf(false) }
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
            LaunchedEffect(vm.tab) { if (vm.tab == 2) editingOrder = false }
            BackHandler(enabled = showSchedule) { showSchedule = false }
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
                        showSchedule = true
                        vm.selectDayOffset(0)
                    }
                    AppShortcuts.TOMORROW -> {
                        showSchedule = true
                        vm.selectDayOffset(1)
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
                        hasApiKey = vm.hasAnyApiKey(),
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
                            canEdit = vm.tab == 0 || vm.tab == 1,
                            onEditClick = { editingOrder = !editingOrder },
                            onGamesClick = if (vm.tab == 0) ({ showGames = true }) else null,
                            onNeedSchedules = vm::syncAllPlaces
                        )

                        AnimatedContent(
                            targetState = vm.tab,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            transitionSpec = {
                                val dir = if (targetState > initialState) 1 else -1
                                (slideInHorizontally(animationSpec = tween(280)) { full -> dir * full / 4 } +
                                    fadeIn(animationSpec = tween(260))) togetherWith
                                    (slideOutHorizontally(animationSpec = tween(240)) { full -> -dir * full / 4 } +
                                        fadeOut(animationSpec = tween(180)))
                            },
                            label = "tabs"
                        ) { t ->
                            // В режиме правки вместо вкладки — её карточки плашками, которые можно перетаскивать.
                            androidx.compose.animation.Crossfade(
                                targetState = editingOrder && (t == 0 || t == 1),
                                animationSpec = tween(220),
                                label = "orderEdit"
                            ) { editing ->
                            if (editing) {
                                CardOrderEditor(vm = vm, area = if (t == 0) OrderArea.HOME else OrderArea.CITY)
                            } else when (t) {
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
                                    onEnableDemo = { vm.setDemoEnabled(true) },
                                    showDemoOffer = !vm.hasAnyApiKey(),
                                    news = vm.news,
                                    newsLoading = vm.newsLoading,
                                    onOpenArticle = { openArticle = it },
                                    currencyText = vm.currencyText,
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
                                    homeOrder = vm.cardOrder(OrderArea.HOME),
                                    quickActions = {
                                        QuickActionsRow(
                                            onSchedule = { vm.selectDayOffset(0); showSchedule = true },
                                            onTomorrow = { vm.selectDayOffset(1); showSchedule = true },
                                            onShelter = { shelterMap = false },
                                            onTransport = { showTransport = true },
                                            onCinema = { showCinema = true }
                                        )
                                    },
                                    onOpenSchedule = { showSchedule = true },
                                    cityNow = {
                                        CityNowCard(
                                            weather = vm.weather,
                                            alert = vm.shownAlert,
                                            gpsRepository = vm.gpsRepository,
                                            onOpenCity = { vm.selectTab(1) },
                                            onOpenTransport = { showTransport = true },
                                            order = vm.cardOrder(OrderArea.NOW)
                                        )
                                    },
                                    onShare = { dateLabel, slots, isEmergency ->
                                        val text = vm.shareCurrentDay(dateLabel, slots, isEmergency)
                                        shareScheduleText(context, shareTitle, text)
                                    }
                                )
                                1 -> CityScreen(
                                    vm = vm,
                                    onOpenShelterMap = { locate -> shelterMap = locate },
                                    onOpenCinema = { showCinema = true },
                                    onOpenTransport = { showTransport = true }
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
                        }

                        BottomTabs(current = vm.tab, onSelect = vm::selectTab, onCenter = { showSchedule = true }, onShelter = { shelterMap = false })
                    }

                    if (showTransport) {
                        TransportOverlay(repository = vm.gpsRepository, onClose = { showTransport = false })
                    }

                    // Полный график на сегодня и завтра — по кнопке «Повний графік» на главной.
                    AnimatedVisibility(
                        visible = showSchedule,
                        modifier = Modifier.fillMaxSize(),
                        enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 10 },
                        exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 10 }
                    ) {
                        FullScreenPage(
                            title = strings.lang.tr("Свет", "Світло"),
                            onBack = { showSchedule = false }
                        ) {
                            ScheduleScreen(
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
                                placesCard = { PlacesCard(vm = vm) }
                            )
                        }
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

                    if (showCinema) {
                        CinemaOverlay(vm = vm, onClose = { showCinema = false })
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
    /** Кнопка мини-игр — только на главной (null — не показывать). */
    onGamesClick: (() -> Unit)? = null,
    /** Открыли список, а у части мест ещё нет графика — догрузить. */
    onNeedSchedules: () -> Unit = {}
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
    // Приветствие по времени суток — как «Good Afternoon, Martina!» в Aura.
    val hour = java.time.LocalTime.now(KYIV_ZONE).hour
    val greeting = when (hour) {
        in 5..10 -> lang.tr("Доброе утро", "Доброго ранку")
        in 11..17 -> lang.tr("Добрый день", "Добрий день")
        in 18..22 -> lang.tr("Добрый вечер", "Добрий вечір")
        else -> lang.tr("Доброй ночи", "Доброї ночі")
    }

    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        // «Аватар» — логотип в круге с фиалковой кромкой.
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(c.surface)
                .border(2.dp, Brush.linearGradient(listOf(Color(0xFF6F73EE), Color(0xFFC0A6FF))), CircleShape),
            contentAlignment = Alignment.Center
        ) { OrbitArcLogo(accent = c.accent, modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.width(12.dp))

        // Глобальный выпадающий список очередей и мест: один на всех вкладках.
        Box(Modifier.weight(1f)) {
            Column(
                modifier = Modifier
                    .livePress(RoundedCornerShape(14.dp), {
                        menuOpen = true
                        if (entries.any { it.state == null }) onNeedSchedules()
                    }, glow = c.accent, rim = false)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text("$greeting,", color = c.textSecondary, fontSize = 13.sp, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = queueText,
                        color = c.textPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(Modifier.size(8.dp).clip(CircleShape).background(stateColor(currentState, c)))
                    RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp))
                }
            }
            androidx.compose.material3.DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                shape = RoundedCornerShape(16.dp),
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
                                    color = if (selected) c.accent else c.textPrimary, fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1
                                )
                                val sub = listOfNotNull(
                                    s.place.queue.takeIf { s.place.label.isNotBlank() },
                                    s.state?.let { strings.stateLabel(it) + (s.nextChangeTime?.let { t -> " до $t" } ?: "") }
                                ).joinToString(" · ")
                                if (sub.isNotEmpty()) Text(sub, color = c.textSecondary, fontSize = 12.sp, maxLines = 1)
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
                    text = { Text(lang.tr("Другая очередь…", "Інша черга…"), color = c.textPrimary, fontSize = 14.sp) },
                    onClick = { menuOpen = false; onOtherQueue() }
                )
                androidx.compose.material3.DropdownMenuItem(
                    leadingIcon = { RitmIconView(RitmIcon.PLUS, c.textSecondary, Modifier.size(16.dp)) },
                    text = { Text(strings.addPlace, color = c.textPrimary, fontSize = 14.sp) },
                    onClick = { menuOpen = false; onAddPlace() }
                )
            }
        }

        if (onGamesClick != null && !editing) {
            Spacer(Modifier.width(8.dp))
            IconChip(
                icon = RitmIcon.GAMEPAD,
                selected = false,
                onClick = onGamesClick,
                contentDescription = lang.tr("Игры", "Ігри")
            )
        }
        // Справа — «Порядок плиток» (настройки теперь вкладкой внизу). В режиме правки — «✓ Готово».
        if (canEdit || editing) {
            Spacer(Modifier.width(8.dp))
            IconChip(
                icon = if (editing) RitmIcon.CHECK else RitmIcon.PENCIL,
                selected = editing,
                onClick = onEditClick,
                contentDescription = if (editing) strings.lang.tr("Готово", "Готово") else strings.lang.tr("Порядок плиток", "Порядок плиток")
            )
        }
    }
}

@Composable
private fun BottomTabs(current: Int, onSelect: (Int) -> Unit, onCenter: () -> Unit, onShelter: () -> Unit) {
    val c = LocalRitmColors.current
    val haptic = LocalHapticFeedback.current
    val lang = LocalRitmStrings.current.lang
    // Панель Aura: значки без подписей (подпись — только у выбранной вкладки), в центре — приподнятая
    // фиалковая кнопка «Графік». Справа от неё — укрытия (быстро при тревоге) и настройки.
    data class Item(val icon: RitmIcon, val label: String, val tab: Int?, val action: (() -> Unit)? = null)
    val left = listOf(
        Item(RitmIcon.HOUSE, lang.tr("Главная", "Головна", "Home", "Start", "ホーム", "الرئيسية", "ראשי"), 0),
        Item(RitmIcon.PIN, lang.tr("Полтава", "Полтава"), 1)
    )
    val right = listOf(
        Item(RitmIcon.CROSSHAIR, lang.tr("Укрытия", "Укриття"), null, onShelter),
        Item(RitmIcon.SLIDERS, LocalRitmStrings.current.tabSettings, 2)
    )
    val barBg = if (c.light) Color.White else if (c.amoled) Color(0xFF0E1130) else Color(0xFF141942)
    val idle = if (c.light) Color(0xFF8A8FB8) else Color(0xFF7D83B8)
    Box(Modifier.fillMaxWidth().height(78.dp), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(barBg)
                .border(1.dp, if (c.light) Color(0x1A5A5EE0) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(32.dp))
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            @Composable
            fun TabItem(item: Item, modifier: Modifier) {
                val selectedTab = item.tab != null && item.tab == current
                val tint by animateColorAsState(if (selectedTab) c.accent else idle, tween(220), label = "tabTint")
                Column(
                    modifier = modifier
                        .fillMaxHeight()
                        .livePress(RoundedCornerShape(26.dp), {
                            if (item.action != null) item.action.invoke()
                            else if (!selectedTab) onSelect(item.tab!!)
                        }, glow = c.accent, glowAlpha = 0.14f, rim = false, growDp = 3f, role = Role.Tab)
                        .semantics(mergeDescendants = true) { this.selected = selectedTab },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    RitmIconView(item.icon, tint, Modifier.size(22.dp), contentDescription = item.label)
                    AnimatedVisibility(visible = selectedTab) {
                        Text(
                            item.label, color = tint, fontSize = 9.sp, letterSpacing = (-0.2).sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
            left.forEach { TabItem(it, Modifier.weight(1f)) }
            Spacer(Modifier.width(72.dp))
            right.forEach { TabItem(it, Modifier.weight(1f)) }
        }
        // Центральная кнопка выступает над панелью, как в Aura.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .size(60.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF6F73EE), Color(0xFFA59BFF))))
                .border(3.dp, barBg, CircleShape)
                .livePress(CircleShape, {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    onCenter()
                }, glow = Color.White, glowAlpha = 0.2f, rim = false)
                .semantics { contentDescription = lang.tr("График", "Графік") },
            contentAlignment = Alignment.Center
        ) {
            RitmIconView(RitmIcon.CALENDAR, Color.White, Modifier.size(26.dp))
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
                        .livePress(CircleShape, onBack, glow = c.accent, glowAlpha = 0.2f)
                        .background(c.surface)
                        .padding(start = 8.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RitmIconView(RitmIcon.CHEVRON_DOWN, c.textPrimary, Modifier.size(20.dp).rotate(90f))
                    Spacer(Modifier.width(2.dp))
                    Text(LocalRitmStrings.current.lang.tr("Назад", "Назад"), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                // Одна строка: длинное название слегка уменьшается, а не переносится.
                androidx.compose.foundation.text.BasicText(
                    title,
                    modifier = Modifier.padding(horizontal = sidePad),
                    style = androidx.compose.ui.text.TextStyle(
                        color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    ),
                    maxLines = 1,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp)
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

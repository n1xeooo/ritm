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
import androidx.compose.foundation.shape.CircleShape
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
                    vm.refreshSensor() // сам не чаще раза в 30 секунд
                    delay(ALERTS_FOREGROUND_POLL_MS)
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
            var showSettings by remember { mutableStateOf(false) }
            var openArticle by remember { mutableStateOf<NewsItem?>(null) }
            // null — карта укрытий закрыта; true — открыть и сразу найти ближайшие; false — просто карта.
            var shelterMap by remember { mutableStateOf<Boolean?>(null) }
            var showCinema by remember { mutableStateOf(false) }
            var showTransport by remember { mutableStateOf(false) }
            var showAddressFinder by remember { mutableStateOf(false) }
            var showAbout by remember { mutableStateOf(false) }
            var showBugReport by remember { mutableStateOf(false) }
            var showTelegram by remember { mutableStateOf(false) }
            var showSensor by remember { mutableStateOf(false) }
            var showCardOrder by remember { mutableStateOf(false) }
            var showAddPlace by remember { mutableStateOf(false) }
            // true — поиск по адресу ищет очередь для нового места, основную очередь не трогает.
            var finderForPlace by remember { mutableStateOf(false) }

            val notifPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { /* разрешение не обязательно, статус отображается в настройках */ }

            LaunchedEffect(vm.onboardingDone) {
                if (vm.onboardingDone && Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            BackHandler(enabled = showSettings) { showSettings = false }

            // Быстрые действия с иконки приложения.
            LaunchedEffect(vm.pendingShortcut, vm.onboardingDone) {
                val id = vm.pendingShortcut ?: return@LaunchedEffect
                if (!vm.onboardingDone) return@LaunchedEffect
                showSettings = false
                when (id) {
                    AppShortcuts.SHELTER -> shelterMap = true
                    AppShortcuts.TRANSPORT -> showTransport = true
                    AppShortcuts.STATUS -> {
                        vm.selectTab(1)
                        vm.selectDayOffset(0)
                    }
                    AppShortcuts.TOMORROW -> {
                        vm.selectTab(1)
                        vm.selectDayOffset(1)
                    }
                    "refresh" -> {
                        vm.selectTab(0)
                        vm.runSync()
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
                            onSettingsClick = { showSettings = true },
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
                            when (t) {
                                0 -> StatusScreen(
                                    versions = vm.versions,
                                    queue = vm.queue,
                                    favorites = vm.favorites,
                                    displayMode = vm.displayMode,
                                    syncing = vm.syncing,
                                    syncMessage = vm.syncMessage,
                                    lastSyncAtMs = vm.lastSyncAtMs,
                                    demoMode = vm.demoMode,
                                    onRefresh = vm::runSync,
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
                                    cityNow = {
                                        CityNowCard(
                                            weather = vm.weather,
                                            alert = vm.shownAlert,
                                            gpsRepository = vm.gpsRepository,
                                            onOpenCity = { vm.selectTab(2) },
                                            onOpenTransport = { showTransport = true },
                                            order = vm.cardOrder(OrderArea.NOW)
                                        )
                                    },
                                    onShare = { dateLabel, slots, isEmergency ->
                                        val text = vm.shareCurrentDay(dateLabel, slots, isEmergency)
                                        shareScheduleText(context, shareTitle, text)
                                    }
                                )
                                1 -> ScheduleScreen(
                                    versions = vm.versions,
                                    queue = vm.queue,
                                    placeLabel = currentPlaceLabel,
                                    displayMode = vm.displayMode,
                                    selectedDayOffset = vm.dayOffset,
                                    syncing = vm.syncing,
                                    onRefresh = vm::runSync,
                                    onDayOffsetChange = vm::selectDayOffset,
                                    reportSummary = if (vm.powerReportsEnabled) vm.reportSummary else null,
                                    favorites = vm.favorites,
                                    compareLoading = vm.compareLoading,
                                    onLoadCompare = vm::loadCompareQueue,
                                    onShare = { dateLabel, slots, isEmergency ->
                                        val text = vm.shareCurrentDay(dateLabel, slots, isEmergency)
                                        shareScheduleText(context, shareTitle, text)
                                    }
                                )
                                else -> CityScreen(
                                    vm = vm,
                                    onOpenShelterMap = { locate -> shelterMap = locate },
                                    onOpenCinema = { showCinema = true },
                                    onOpenTransport = { showTransport = true }
                                )
                            }
                        }

                        BottomTabs(current = vm.tab, onSelect = vm::selectTab)
                    }

                    if (showTransport) {
                        TransportOverlay(repository = vm.gpsRepository, onClose = { showTransport = false })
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

                    if (vm.whatsNew.isNotEmpty()) {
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

                    AnimatedVisibility(
                        visible = showSettings,
                        modifier = Modifier.fillMaxSize(),
                        enter = fadeIn(tween(220)) + slideInVertically(tween(280)) { it / 8 },
                        exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 8 }
                    ) {
                        SettingsPanel(
                            vm = vm,
                            onClose = { showSettings = false },
                            onOpenQueuePicker = { showAddPlace = true },
                            onFindByAddress = {
                                finderForPlace = false
                                showAddressFinder = true
                            },
                            onOpenAbout = { showAbout = true },
                            onOpenBugReport = { showBugReport = true },
                            onOpenTelegram = { showTelegram = true },
                            onOpenSensor = { showSensor = true },
                            onOpenCardOrder = { showCardOrder = true }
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

                    if (showCardOrder) {
                        CardOrderOverlay(vm = vm, onClose = { showCardOrder = false })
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
    onSettingsClick: () -> Unit,
    /** Открыли список, а у части мест ещё нет графика — догрузить. */
    onNeedSchedules: () -> Unit = {}
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    var menuOpen by remember { mutableStateOf(false) }
    // Точки состояния пересчитываются раз в минуту и при открытии списка.
    var minute by remember { mutableStateOf(System.currentTimeMillis() / 60_000L) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L)
            minute = System.currentTimeMillis() / 60_000L
        }
    }
    val placeLabel = favorites.firstOrNull { it.queue == queue }?.label?.takeIf { it.isNotBlank() }
    // Текущая очередь всегда первая; если она не среди мест — показываем её отдельно.
    val entries = remember(queue, favorites, versions, minute, menuOpen) {
        val list = if (favorites.any { it.queue == queue }) favorites else listOf(FavoritePlace(queue)) + favorites
        placeStatuses(list, versions)
    }
    val currentState = entries.firstOrNull { it.place.queue == queue }?.state
    // Коротко: название места, а если его нет — «Черга 3.1».
    val queueText = placeLabel ?: "${strings.queueTitle} $queue"

    Row(verticalAlignment = Alignment.CenterVertically) {
        OrbitArcLogo(accent = c.accent, modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(8.dp))
        Text(strings.appName, color = c.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(10.dp))

        // Глобальный выпадающий список очередей и мест: один на всех вкладках.
        Box(Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.accent.copy(alpha = 0.14f))
                    .clickable(role = Role.Button) {
                        menuOpen = true
                        if (entries.any { it.state == null }) onNeedSchedules()
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(stateColor(currentState, c)))
                Text(
                    text = queueText,
                    color = c.accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (placeLabel != null) Text(queue, color = c.accent.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
                RitmIconView(RitmIcon.CHEVRON_DOWN, c.accent, Modifier.size(14.dp))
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

        // Обновление — жестом «потянуть вниз» на экранах, тема — в настройках: в шапке только очередь и настройки.
        Spacer(Modifier.width(8.dp))
        IconChip(
            icon = RitmIcon.SLIDERS,
            selected = false,
            onClick = onSettingsClick,
            contentDescription = strings.tabSettings
        )
    }
}

@Composable
private fun BottomTabs(current: Int, onSelect: (Int) -> Unit) {
    val c = LocalRitmColors.current
    val haptic = LocalHapticFeedback.current
    val lang = LocalRitmStrings.current.lang
    val items = listOf(
        RitmIcon.HOUSE to (lang.tr("Главная", "Головна", "Home", "Start", "ホーム", "الرئيسية", "ראשי")),
        RitmIcon.BULB to (lang.tr("Свет", "Світло", "Power", "Strom", "電気", "الكهرباء", "חשמל")),
        RitmIcon.PIN to (lang.tr("Город", "Місто", "City", "Stadt", "街", "المدينة", "העיר"))
    )
    val gap = 4.dp
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(RoundedCornerShape(22.dp))
            .liquidGlass(
                cornerRadius = 22.dp,
                tint = if (c.light) Color(0x8CFFFFFF) else if (c.amoled) Color(0x99050810) else Color(0x6612223B),
                fallback = androidx.compose.ui.graphics.SolidColor(c.textPrimary.copy(alpha = 0.05f))
            )
            .padding(5.dp)
    ) {
        val count = items.size
        val tabWidth = (maxWidth - gap * (count - 1).toFloat()) / count.toFloat()
        val indicatorX by animateDpAsState(
            targetValue = (tabWidth + gap) * current.toFloat(),
            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
            label = "tabIndicator"
        )

        Box(
            Modifier
                .offset { IntOffset(indicatorX.roundToPx(), 0) }
                .width(tabWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(17.dp))
                .background(c.accent.copy(alpha = 0.2f))
        )

        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            items.forEachIndexed { i, (icon, label) ->
                val selectedTab = i == current
                val tint by animateColorAsState(
                    targetValue = if (selectedTab) c.accent else c.textSecondary,
                    animationSpec = tween(220),
                    label = "tabTint"
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(17.dp))
                        .semantics(mergeDescendants = true) {
                            this.selected = selectedTab
                        }
                        .clickable(role = Role.Tab) {
                            if (!selectedTab) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(i)
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    RitmIconView(icon, tint, Modifier.size(20.dp), contentDescription = label)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        color = tint,
                        fontSize = 10.sp,
                        fontWeight = if (selectedTab) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Экран настроек поверх приложения: закрывается круглой кнопкой или системным «назад». */
@Composable
private fun SettingsPanel(
    vm: RitmViewModel,
    onClose: () -> Unit,
    onOpenQueuePicker: () -> Unit,
    onFindByAddress: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenBugReport: () -> Unit = {},
    onOpenTelegram: () -> Unit = {},
    onOpenSensor: () -> Unit = {},
    onOpenCardOrder: () -> Unit = {}
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    Column(
        Modifier
            .fillMaxSize()
            .background(c.bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = strings.tabSettings,
                color = c.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CircleCloseButton(onClick = onClose)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            SettingsScreen(
                vm = vm,
                onOpenQueuePicker = onOpenQueuePicker,
                onFindByAddress = onFindByAddress,
                onOpenAbout = onOpenAbout,
                onOpenBugReport = onOpenBugReport,
                onOpenTelegram = onOpenTelegram,
                onOpenSensor = onOpenSensor,
                onOpenCardOrder = onOpenCardOrder
            )
        }
    }
}

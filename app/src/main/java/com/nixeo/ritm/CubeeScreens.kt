package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/*
 * Экраны нового интерфейса (по мотивам Cubee), собранные заново, а не из старых карточек:
 * главная — панель «как дела со светом прямо сейчас» без ленты; «Світло» — аналитика дня;
 * «Полтава» — сервисы города, как «устройства»; профиль — вместо прежнего меню настроек.
 */

private fun slotStateIcon(s: SlotState) = when (s) {
    SlotState.ON -> RitmIcon.BULB
    SlotState.OUT -> RitmIcon.MOON
    SlotState.MAYBE -> RitmIcon.WARNING
}

private fun slotCaption(s: SlotState, lang: AppLanguage) = when (s) {
    SlotState.ON -> lang.tr("свет", "світло")
    SlotState.OUT -> lang.tr("нет света", "немає")
    SlotState.MAYBE -> lang.tr("возможно", "можливо")
}

/** Строка-кнопка Cubee: круглый значок, текст, стрелка. */
@Composable
private fun ActionPill(icon: RitmIcon, title: String, sub: String? = null, tint: Color? = null, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val t = tint ?: c.accent
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().livePress(shape, onClick, rim = false)
            .background(if (c.light) Color.White else Color.White.copy(alpha = 0.05f))
            .border(1.dp, if (c.light) Color.Black.copy(alpha = 0.05f) else EnergyMint.copy(alpha = 0.12f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(t.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) { RitmIconView(icon, t, Modifier.size(18.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(15.dp).rotate(-90f))
    }
}

/** Большая светлая кнопка во всю ширину (как «Get started» у Cubee). */
@Composable
private fun BigButton(text: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val bg = if (c.light) InkDark else Color.White
    val fg = if (c.light) Color.White else InkDark
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).livePress(RoundedCornerShape(50), onClick, rim = false)
            .background(bg).padding(vertical = 15.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Medium) }
}

// ───────────────────────────── Главная ─────────────────────────────

/**
 * Главная-панель: таймер, куб, три плитки, «что дальше» и одно уведомление (самое важное сейчас).
 * Новости, город и прочее переехали на свои вкладки — здесь только свет.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboard(
    vm: RitmViewModel,
    onOpenLight: () -> Unit,
    onOpenQueuePicker: () -> Unit,
    onFixBattery: () -> Unit,
    onFindShelter: () -> Unit
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    var now by remember { mutableStateOf(nowKyiv()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    TickWhileVisible(1_000L) {
        now = nowKyiv()
        nowMs = System.currentTimeMillis()
    }
    val today = LocalDate.now(KYIV_ZONE)
    val todayVersion = remember(vm.versions, vm.queue, today) { latestFor(vm.versions, vm.queue, today) }
    val tomorrowVersion = remember(vm.versions, vm.queue, today) { latestFor(vm.versions, vm.queue, today.plusDays(1)) }
    val slots = todayVersion?.queues?.get(vm.queue)
    val tomorrowSlots = tomorrowVersion?.queues?.get(vm.queue)

    PullToRefreshBox(isRefreshing = vm.syncing, onRefresh = { vm.runSync(force = true) }, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (slots == null) {
                // Графика нет: серый куб и два действия.
                Spacer(Modifier.height(24.dp))
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(lang.tr("Графика пока нет", "Графіка поки немає"), color = c.textSecondary, fontSize = 14.sp)
                    GlowNumber("—:—", fontSize = 72.sp)
                    EnergyCube(SlotState.MAYBE, Modifier.size(width = 170.dp, height = 132.dp))
                }
                Spacer(Modifier.height(10.dp))
                BigButton(if (vm.syncing) strings.refreshing else lang.tr("Обновить", "Оновити")) { vm.runSync(force = true) }
                ActionPill(RitmIcon.HOUSE, strings.changeQueueBtn, "${strings.queueTitle} ${vm.queue}", onClick = onOpenQueuePicker)
                return@Column
            }

            val a = analyzeContinuity(slots, tomorrowSlots, now)
            val nowSlot = currentSlotIndex(now)
            val upcoming = upcomingRuns(slots, tomorrowSlots, nowSlot, count = 3)
            val target = when (a.nextState) {
                SlotState.OUT -> strings.untilOutAt(a.nextChangeTime)
                SlotState.ON -> strings.untilOnAt(a.nextChangeTime)
                else -> strings.untilChangeAt(a.nextChangeTime)
            } + if (a.crossesMidnight && a.nextState != null) " (${strings.tomorrowSuffix})" else ""
            val nowMinuteMs = nowMs / 60_000L * 60_000L
            val stale = if (vm.syncing) null else PowerSnapshot.staleLabel(vm.lastSyncAtMs, nowMinuteMs)

            PowerHero(
                modifier = Modifier.padding(top = 4.dp),
                title = strings.stateLabel(a.currentState),
                state = a.currentState,
                countdown = heroCountdown(a.secondsToNextChange),
                caption = target,
                freshness = if (vm.syncing) strings.refreshing else formatRelativeUpdated(vm.lastSyncAtMs, nowMinuteMs, todayVersion.updatedAt, strings),
                staleText = stale?.let {
                    lang.tr("Данные от $it — нажмите, чтобы обновить", "Дані від $it — натисніть, щоб оновити")
                },
                onRefresh = { vm.runSync(force = true) },
                onOpenSchedule = onOpenLight
            )
            BentoRow {
                GaugeTile(bentoCell(), a.hoursOn, lang.tr("ч", "год"), lang.tr("со светом сегодня", "зі світлом сьогодні"))
                Column(bentoCell(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile(
                        Modifier.fillMaxWidth().weight(1f), lang.tr("Дальше", "Далі"), a.nextChangeTime,
                        sub = (a.nextState?.let { slotCaption(it, lang) } ?: lang.tr("без изменений", "без змін")) +
                            if (a.crossesMidnight) lang.tr(" · завтра", " · завтра") else ""
                    )
                    val outH = compactHours(a.hoursOut, lang)
                    StatTile(
                        Modifier.fillMaxWidth().weight(1f), lang.tr("Без света", "Без світла"),
                        outH.substringBefore(' '), unit = outH.substringAfter(' ', ""), sub = lang.tr("за сегодня", "за сьогодні")
                    )
                }
            }
            if (upcoming.isNotEmpty()) {
                val steps = listOf(FlowStep(a.currentState, lang.tr("Сейчас", "Зараз"), slotCaption(a.currentState, lang), slotStateIcon(a.currentState))) +
                    upcoming.map { u ->
                        FlowStep(u.state, u.startText, slotCaption(u.state, lang) + if (u.tomorrow) lang.tr(" · завт.", " · завт.") else "", slotStateIcon(u.state))
                    }
                EnergyFlowCard(lang.tr("Свет дальше", "Світло далі"), steps, onOpenLight)
            }

            // Свет дома по датчику — отдельной строкой: это реальность, а не график.
            val sensor = vm.sensorState
            if (vm.watchTopic != null && sensor != null) {
                val mins = ((System.currentTimeMillis() - sensor.sinceMs) / 60_000L).toInt().coerceAtLeast(0)
                NoticePill(
                    if (sensor.powerOn) RitmIcon.BULB else RitmIcon.MOON,
                    if (sensor.powerOn) lang.tr("Дома свет есть", "Вдома світло є") else lang.tr("Дома света нет", "Вдома світла немає"),
                    lang.tr("по датчику · ", "за датчиком · ") + strings.formatDuration(mins)
                )
            }

            // Одно уведомление — самое важное: обновление, тревога, фон, аварийные, совет.
            val update = vm.availableUpdate
            val alert = vm.shownAlert
            when {
                update != null -> ActionPill(
                    RitmIcon.REFRESH,
                    lang.tr("Новая версия ${UpdateChecker.display(update.versionName)}", "Нова версія ${UpdateChecker.display(update.versionName)}"),
                    when {
                        vm.updateError != null -> vm.updateError
                        vm.updateReady -> lang.tr("Готово — нажмите, чтобы установить", "Готово — натисніть, щоб встановити")
                        vm.updateProgress != null -> lang.tr("Загрузка…", "Завантаження…") +
                            (vm.updateProgress?.takeIf { it >= 0f }?.let { " ${(it * 100).toInt()}%" } ?: "")
                        else -> lang.tr("Нажмите, чтобы обновить", "Натисніть, щоб оновити")
                    },
                    onClick = vm::startUpdate
                )
                alert.active -> ActionPill(
                    RitmIcon.WARNING, AlertTexts.kind(alert.kindCode, lang),
                    lang.tr("Найти ближайшее укрытие", "Знайти найближче укриття"), tint = c.danger, onClick = onFindShelter
                )
                vm.batteryHint -> ActionPill(
                    RitmIcon.WARNING, lang.tr("Разрешите работу в фоне", "Дозвольте роботу у фоні"),
                    lang.tr("Иначе уведомления могут опаздывать", "Інакше сповіщення можуть запізнюватися"), tint = c.warning, onClick = onFixBattery
                )
                todayVersion.isEmergency -> NoticePill(RitmIcon.WARNING, strings.emergencyBannerTitle, strings.emergencyBannerText)
                else -> {
                    val tip = heroTip(
                        currentState = a.currentState, nextState = a.nextState, minutesToChange = a.secondsToNextChange / 60,
                        changeTime = a.nextChangeTime, currentIntervalMinutes = a.currentIntervalTotalMinutes,
                        next = upcoming.firstOrNull(), lang = lang, variant = (nowMs / 600_000L).toInt()
                    )
                    NoticePill(RitmIcon.BULB, tip.title, tip.text, lang.tr("сейчас", "зараз"))
                }
            }

            // Сверка с реальностью (если включена): две кнопки в одну строку.
            if (vm.powerReportsEnabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val mine = vm.recentReport?.state
                    listOf(SlotState.ON to lang.tr("У меня свет есть", "У мене світло є"), SlotState.OUT to lang.tr("Света нет", "Світла немає")).forEach { (s, label) ->
                        val sel = mine == s
                        val shape = RoundedCornerShape(16.dp)
                        Row(
                            Modifier.weight(1f).livePress(shape, { vm.reportPower(s) }, rim = false)
                                .background(if (sel) stateTint(s).copy(alpha = 0.22f) else if (c.light) Color.White else Color.White.copy(alpha = 0.05f))
                                .border(1.dp, if (sel) stateTint(s) else EnergyMint.copy(alpha = 0.12f), shape)
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(stateTint(s)))
                            Spacer(Modifier.width(7.dp))
                            Text(label, color = c.textPrimary, fontSize = 13.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Світло ─────────────────────────────

/**
 * «Світло» — аналитика дня, как экран analytics у Cubee: сегменты «День / Місця», листание дат,
 * крупное число часов со светом, ступенчатый график, четыре показателя и список интервалов.
 */
@Composable
fun LightAnalytics(
    vm: RitmViewModel,
    onShare: (dateLabel: String, slots: List<SlotState>, isEmergency: Boolean) -> Unit,
    onAddPlace: () -> Unit,
    onOpenDetails: () -> Unit
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var now by remember { mutableStateOf(nowKyiv()) }
    TickWhileVisible(60_000L, alignToPeriod = true) { now = nowKyiv() }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 8.dp)
    ) {
        item { SegmentedTabs(listOf(lang.tr("День", "День"), lang.tr("Места", "Місця")), mode, { mode = it }) }
        if (mode == 1) {
            val list = if (vm.favorites.any { it.queue == vm.queue }) vm.favorites else listOf(FavoritePlace(vm.queue)) + vm.favorites
            val entries = placeStatuses(list, vm.versions)
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    SmallLabel(lang.tr("Сейчас в ваших местах", "Зараз у ваших місцях"))
                    Spacer(Modifier.height(6.dp))
                    entries.forEachIndexed { i, s ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(ritmTint(0.07f)))
                        Row(
                            Modifier.fillMaxWidth().livePress(RoundedCornerShape(14.dp), { vm.selectQueue(s.place.queue); mode = 0 }, rim = false)
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(stateTint(s.state)))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.place.label.ifBlank { "${strings.queueTitle} ${s.place.queue}" }, color = c.textPrimary, fontSize = 15.sp, maxLines = 1)
                                Text(
                                    listOfNotNull(s.place.queue.takeIf { s.place.label.isNotBlank() }, s.state?.let { strings.stateLabel(it) }).joinToString(" · "),
                                    color = c.textSecondary, fontSize = 12.sp
                                )
                            }
                            Text(s.nextChangeTime?.let { lang.tr("до $it", "до $it") } ?: "—", color = c.textPrimary, fontSize = 14.sp)
                        }
                    }
                }
            }
            item { ActionPill(RitmIcon.PLUS, strings.addPlace, lang.tr("Дом, работа, родители", "Дім, робота, батьки"), onClick = onAddPlace) }
            return@LazyColumn
        }

        val dayOffset = vm.dayOffset.coerceIn(0, 1)
        val date = LocalDate.now(KYIV_ZONE).plusDays(dayOffset.toLong())
        val version = latestFor(vm.versions, vm.queue, date)
        val slots = version?.queues?.get(vm.queue)
        val locale = if (lang == AppLanguage.RU) java.util.Locale("ru") else java.util.Locale("uk")
        val dateText = date.format(DateTimeFormatter.ofPattern("d MMMM", locale))

        item {
            // Листание дат: ‹ Сьогодні · 21 грудня ›
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(RitmIcon.CHEVRON_DOWN, { vm.selectDayOffset(0) }, rotate = 90f, contentDescription = lang.tr("Сегодня", "Сьогодні"))
                Text(
                    (if (dayOffset == 0) lang.tr("Сегодня", "Сьогодні") else lang.tr("Завтра", "Завтра")) + " · " + dateText,
                    color = c.textPrimary, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                )
                RoundIconButton(RitmIcon.CHEVRON_DOWN, { vm.selectDayOffset(1) }, rotate = -90f, contentDescription = lang.tr("Завтра", "Завтра"))
            }
        }
        if (slots == null) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(
                        if (dayOffset == 1) lang.tr("График на завтра ещё не опубликован — обычно появляется вечером.", "Графік на завтра ще не опублікований — зазвичай з'являється ввечері.")
                        else lang.tr("Графика на сегодня нет. Потяните вниз на главной, чтобы обновить.", "Графіка на сьогодні немає. Потягніть вниз на головній, щоб оновити."),
                        color = c.textSecondary, fontSize = 14.sp, lineHeight = 19.sp
                    )
                }
            }
            return@LazyColumn
        }
        val a = analyzeContinuity(slots, null, if (dayOffset == 0) now else java.time.LocalTime.MIDNIGHT)
        val nowSlot = if (dayOffset == 0) currentSlotIndex(now) else -1
        val runs = runsOf(slots)
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SmallLabel(lang.tr("Со светом", "Зі світлом"))
                        val h = compactHours(a.hoursOn, lang)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            GlowNumber(h.substringBefore(' '), fontSize = 44.sp, unit = h.substringAfter(' ', ""))
                        }
                    }
                    Text(
                        "${a.uptimePercent}%", color = c.ok, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.ok.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    RoundIconButton(RitmIcon.SHARE, { onShare(dateText, slots, version.isEmergency) }, contentDescription = lang.tr("Поделиться", "Поділитися"))
                }
                Spacer(Modifier.height(12.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    StepChart(slots, nowSlot, Modifier.fillMaxWidth().height(130.dp))
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        listOf("0", "6", "12", "18", "24").forEachIndexed { i, l ->
                            if (i > 0) Spacer(Modifier.weight(1f))
                            Text(l, color = c.textSecondary, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
        item {
            val outH = compactHours(a.hoursOut, lang)
            val longOn = compactHours(a.longestOnMinutes / 60f, lang)
            val longOut = compactHours(a.longestOutMinutes / 60f, lang)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BentoRow {
                    StatTile(bentoCell(), lang.tr("Без света", "Без світла"), outH.substringBefore(' '), outH.substringAfter(' ', ""))
                    StatTile(bentoCell(), lang.tr("Отключений", "Відключень"), "${runs.count { it.state == SlotState.OUT }}")
                }
                BentoRow {
                    StatTile(bentoCell(), lang.tr("Дольше всего свет", "Найдовше світло"), longOn.substringBefore(' '), longOn.substringAfter(' ', ""))
                    StatTile(bentoCell(), lang.tr("Дольше всего без", "Найдовше без"), longOut.substringBefore(' '), longOut.substringAfter(' ', ""))
                }
            }
        }
        item {
            // Список интервалов — как список приборов: цветной квадрат, время, длительность справа.
            GlassCard(Modifier.fillMaxWidth()) {
                SmallLabel(lang.tr("Интервалы", "Інтервали"))
                Spacer(Modifier.height(4.dp))
                runs.forEach { run ->
                    val current = nowSlot in run.startSlot until run.endSlot
                    val past = nowSlot >= run.endSlot
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(if (current) stateTint(run.state).copy(alpha = 0.12f) else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(if (past) c.muted(stateTint(run.state)) else stateTint(run.state)))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "${run.startText}–${run.endText}", color = if (past) c.textSecondary else c.textPrimary, fontSize = 14.sp,
                            fontWeight = if (current) FontWeight.Medium else FontWeight.Normal, modifier = Modifier.weight(1f)
                        )
                        Text(
                            (if (current) lang.tr("сейчас · ", "зараз · ") else "") + slotCaption(run.state, lang),
                            color = c.textSecondary, fontSize = 12.sp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(strings.formatDuration(run.durationMinutes), color = if (past) c.textSecondary else c.textPrimary, fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            ActionPill(
                RitmIcon.CHART, lang.tr("Сравнение и точность графика", "Порівняння й точність графіка"),
                lang.tr("Другая очередь рядом, отметки «как у вас»", "Інша черга поруч, позначки «як у вас»"), onClick = onOpenDetails
            )
        }
    }
}

// ───────────────────────────── Полтава ─────────────────────────────

/**
 * «Полтава» — сервисы города, как «устройства» у Cubee: две плитки сверху (тревога, укрытия),
 * ряд-аккордеон сервисов, кнопка «укрытие рядом»; новости и энергосистема — своими сегментами.
 */
@Composable
fun CityDevices(
    vm: RitmViewModel,
    onOpenShelterMap: (locate: Boolean) -> Unit,
    onOpenCinema: () -> Unit,
    onOpenTransport: () -> Unit,
    onOpenArticle: (NewsItem) -> Unit
) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    var mode by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { vm.refreshGrid() }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm.gpsRepository, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) { vm.gpsRepository.run() }
    }
    val gps by vm.gpsRepository.state.collectAsState()
    val onLine = remember(gps.routes) { PoltavaRoutes.lines(gps.routes).sumOf { it.online } }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 8.dp)
    ) {
        item {
            SegmentedTabs(
                listOf(lang.tr("Сейчас", "Зараз"), lang.tr("Новости", "Новини"), lang.tr("Энергосистема", "Енергосистема")),
                mode, { mode = it }
            )
        }
        when (mode) {
            1 -> {
                if (vm.news.isEmpty()) item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(
                            if (vm.newsLoading) lang.tr("Загружаю новости…", "Завантажую новини…") else lang.tr("Новостей пока нет", "Новин поки немає"),
                            color = c.textSecondary, fontSize = 14.sp
                        )
                    }
                }
                items(vm.news, key = { it.url }) { n ->
                    GlassCard(Modifier.fillMaxWidth().livePress(RoundedCornerShape(22.dp), { onOpenArticle(n) }, rim = false)) {
                        Row {
                            Text(n.source, color = c.accent, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(timeAgo(n.publishedAtMs, lang), color = c.textSecondary, fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(n.title, color = c.textPrimary, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            2 -> item { GridCard(allPosts = vm.gridPosts, loading = vm.gridLoading, lang = lang, checked = vm.gridChecked) }
            else -> {
                item {
                    val alert = vm.shownAlert
                    BentoRow {
                        GlassCard(
                            bentoCell().livePress(RoundedCornerShape(22.dp), { onOpenShelterMap(alert.active) }, rim = false),
                            tone = if (alert.active) CardTone.SALMON else CardTone.PLAIN
                        ) {
                            SmallLabel(lang.tr("Тревога", "Тривога"))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                when {
                                    !alert.configured -> "—"
                                    alert.active -> lang.tr("Сейчас!", "Зараз!")
                                    else -> lang.tr("Нет", "Немає")
                                },
                                color = if (alert.active) EnergyCoral else LocalRitmColors.current.ok, fontSize = 26.sp, fontWeight = FontWeight.Light
                            )
                            Text(
                                if (alert.active) AlertTexts.kind(alert.kindCode, lang) + (alert.since?.let { lang.tr(" · с $it", " · з $it") } ?: "")
                                else lang.tr("в Полтаве спокойно", "у Полтаві спокійно"),
                                color = LocalRitmColors.current.textSecondary, fontSize = 11.sp, maxLines = 2
                            )
                        }
                        GlassCard(bentoCell().livePress(RoundedCornerShape(22.dp), { onOpenShelterMap(false) }, rim = false)) {
                            SmallLabel(lang.tr("Укрытия", "Укриття"))
                            Spacer(Modifier.height(4.dp))
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                GlowNumber(if (vm.shelters.isEmpty()) "—" else "${vm.shelters.size}", fontSize = 26.sp)
                            }
                            Text(lang.tr("на карте города", "на мапі міста"), color = c.textSecondary, fontSize = 11.sp)
                        }
                    }
                }
                item {
                    // Аккордеон сервисов: погода, воздух, транспорт, кино.
                    val weather = vm.weather
                    val air = weather?.aqi?.let { WeatherRepository.airLabel(it, lang) }
                    val todayKey = LocalDate.now(KYIV_ZONE).toString()
                    val films = vm.cinema[todayKey].orEmpty()
                    val ids = listOf("weather", "air", "transport", "cinema")
                    var expanded by rememberSaveable { mutableStateOf("weather") }
                    Row(Modifier.fillMaxWidth().height(188.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ids.forEach { id ->
                            androidx.compose.runtime.key(id) {
                                val open = id == expanded
                                val w by androidx.compose.animation.core.animateFloatAsState(
                                    if (open) 3.4f else 1f, androidx.compose.animation.core.tween(320), label = "devW"
                                )
                                val mod = Modifier.weight(w).height(188.dp)
                                val expand = { expanded = id }
                                when (id) {
                                    "weather" -> NowTile(
                                        title = lang.tr("Погода", "Погода"),
                                        value = weather?.let { formatTemp(it.tempC) } ?: "",
                                        detail = weather?.let { WeatherRepository.describe(it.code, lang) }.orEmpty(),
                                        loading = weather == null, tone = CardTone.BLUE, icon = RitmIcon.DROP,
                                        modifier = mod, open = open, onExpand = expand
                                    )
                                    "air" -> NowTile(
                                        title = lang.tr("Воздух", "Повітря"),
                                        value = air?.first ?: "—", valueColor = air?.second,
                                        detail = weather?.aqi?.let { lang.tr("индекс ", "індекс ") + it } ?: lang.tr("датчики молчат", "датчики мовчать"),
                                        loading = weather == null, tone = CardTone.LIME, icon = RitmIcon.CHART,
                                        modifier = mod, open = open, onExpand = expand
                                    )
                                    "transport" -> NowTile(
                                        title = lang.tr("Транспорт", "Транспорт"), value = "$onLine",
                                        detail = lang.tr("на линии · карта", "на лінії · мапа"),
                                        loading = gps.routes.isEmpty(), tone = CardTone.LAVENDER, icon = RitmIcon.BUS,
                                        modifier = mod, open = open, onExpand = expand, onClick = onOpenTransport
                                    )
                                    else -> NowTile(
                                        title = lang.tr("Кино", "Кіно"),
                                        value = if (films.isEmpty()) "—" else "${films.size}",
                                        detail = lang.tr("фильмов сегодня · Экватор", "фільмів сьогодні · Екватор"),
                                        tone = CardTone.SALMON, icon = RitmIcon.FILM,
                                        modifier = mod, open = open, onExpand = expand, onClick = onOpenCinema
                                    )
                                }
                            }
                        }
                    }
                }
                vm.currencyText?.let { cur -> item { NoticePill(RitmIcon.CHART, lang.tr("Курс НБУ", "Курс НБУ"), cur) } }
                item { BigButton(lang.tr("Ближайшее укрытие", "Найближче укриття")) { onOpenShelterMap(true) } }
            }
        }
    }
}

// ───────────────────────────── Профиль ─────────────────────────────

/** Профиль вместо меню настроек: «аватар» с номером очереди, три показателя и разделы. */
@Composable
fun ProfileScreen(
    vm: RitmViewModel,
    onOpenSection: (String) -> Unit,
    onOpenBugReport: () -> Unit,
    onFindByAddress: () -> Unit,
    onOpenQueuePicker: () -> Unit
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    val place = vm.favorites.firstOrNull { it.queue == vm.queue }?.label?.takeIf { it.isNotBlank() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(96.dp).clip(CircleShape)
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF1C3A2B), Color(0xFF0B1611))))
                    .border(1.dp, EnergyMint.copy(alpha = 0.3f), CircleShape)
                    .livePress(CircleShape, onOpenQueuePicker, rim = false),
                contentAlignment = Alignment.Center
            ) {
                CompositionLocalProvider(LocalRitmColors provides c.forTone(CardTone.BLUE)) { GlowNumber(vm.queue, fontSize = 34.sp) }
            }
            Spacer(Modifier.height(10.dp))
            Text(place ?: "${strings.queueTitle} ${vm.queue}", color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            Text(lang.tr("Полтава · ${strings.appName} ${UpdateChecker.installedDisplay}", "Полтава · ${strings.appName} ${UpdateChecker.installedDisplay}"), color = c.textSecondary, fontSize = 13.sp)
        }
        BentoRow {
            StatTile(bentoCell(), lang.tr("Мест", "Місць"), "${vm.favorites.size.coerceAtLeast(1)}")
            StatTile(bentoCell(), lang.tr("Укрытий", "Укриттів"), if (vm.shelters.isEmpty()) "—" else "${vm.shelters.size}")
            StatTile(bentoCell(), lang.tr("Датчик", "Датчик"), if (vm.watchTopic != null) lang.tr("есть", "є") else "—")
        }
        val theme = when (vm.themeMode) {
            ThemeMode.SYSTEM -> lang.tr("как в системе", "як у системі")
            ThemeMode.LIGHT -> lang.tr("светлая", "світла")
            ThemeMode.DARK -> lang.tr("тёмная", "темна")
        }
        ActionPill(RitmIcon.HOUSE, settingsSectionTitle("queue_places", lang), "${strings.queueTitle} ${vm.queue}") { onOpenSection("queue_places") }
        ActionPill(RitmIcon.SEARCH, lang.tr("Очередь по адресу", "Черга за адресою"), lang.tr("Поиск на сайте облэнерго", "Пошук на сайті обленерго"), onClick = onFindByAddress)
        ActionPill(RitmIcon.BELL, settingsSectionTitle("notifications", lang), lang.tr("Тревоги, свет, датчик, Telegram", "Тривоги, світло, датчик, Telegram")) { onOpenSection("notifications") }
        ActionPill(RitmIcon.DROP, settingsSectionTitle("appearance", lang), "${vm.language.displayName} · $theme") { onOpenSection("appearance") }
        ActionPill(RitmIcon.REFRESH, settingsSectionTitle("data", lang), lang.tr("Источник, автообновление", "Джерело, автооновлення")) { onOpenSection("data") }
        ActionPill(RitmIcon.EYE, settingsSectionTitle("about", lang), lang.tr("Версия, источники, поделиться", "Версія, джерела, поділитися")) { onOpenSection("about") }
        ActionPill(RitmIcon.SHARE, lang.tr("Сообщить об ошибке", "Повідомити про помилку"), lang.tr("Со скриншотом", "Зі скриншотом"), tint = c.danger, onClick = onOpenBugReport)
    }
}

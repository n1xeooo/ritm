package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate

/*
 * Экраны вкладок в стиле Talkie: пастельные карточки, огонёк «Іскра», списки с «Усі»,
 * оливковые кнопки. Данные — из RitmViewModel, логика прежняя.
 */

private fun slotIcon(s: SlotState) = when (s) {
    SlotState.ON -> RitmIcon.BULB
    SlotState.OUT -> RitmIcon.MOON
    SlotState.MAYBE -> RitmIcon.WARNING
}

private fun slotCaption(s: SlotState, lang: AppLanguage) = when (s) {
    SlotState.ON -> lang.tr("свет", "світло")
    SlotState.OUT -> lang.tr("нет света", "немає світла")
    SlotState.MAYBE -> lang.tr("возможно", "можливо")
}

/** Строка списка Talkie: пастельный значок, заголовок, подпись, справа — значение или стрелка. */
@Composable
private fun ListRow(
    icon: RitmIcon,
    tone: CardTone,
    title: String,
    sub: String? = null,
    trailing: String? = null,
    onClick: (() -> Unit)? = null
) {
    val c = LocalRitmColors.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.livePress(RoundedCornerShape(14.dp), onClick, rim = false) else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TonedIcon(icon, tone)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        } else if (onClick != null) {
            RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp).rotate(-90f))
        }
    }
}

@Composable
private fun RowDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(1.dp).background(ritmTint(0.06f)))
}

/** Пастельная плитка сетки: значок, подпись, крупное значение, пояснение. */
@Composable
private fun PastelTile(
    tone: CardTone,
    icon: RitmIcon,
    title: String,
    value: String,
    detail: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    GlassCard(
        modifier.heightIn(min = 140.dp)
            .then(if (onClick != null) Modifier.livePress(RoundedCornerShape(24.dp), onClick, rim = false) else Modifier),
        tone = tone
    ) {
        val c = LocalRitmColors.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(c.surfaceAlt),
                contentAlignment = Alignment.Center
            ) { RitmIconView(icon, c.accent, Modifier.size(19.dp)) }
            Spacer(Modifier.weight(1f))
            if (onClick != null) RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp).rotate(-90f))
        }
        Spacer(Modifier.weight(1f).height(12.dp))
        Text(title, color = c.textSecondary, fontSize = 13.sp, maxLines = 1)
        Text(value, color = c.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail.isNotEmpty()) Text(detail, color = c.textSecondary, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// ───────────────────────────── Главная ─────────────────────────────

/**
 * Главная: пастельная карточка с огоньком и таймером, три «пилюли», важное уведомление,
 * «Далі сьогодні» списком и совет. Новости и город — на вкладке «Полтава».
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
    val alert = vm.shownAlert

    PullToRefreshBox(isRefreshing = vm.syncing, onRefresh = { vm.runSync(force = true) }, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (slots == null) {
                // Графика нет: огонёк спокойно ждёт, две кнопки.
                Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    SparkBuddy(BuddyMood.CALM, Modifier.size(180.dp))
                    Text(lang.tr("Графика пока нет", "Графіка поки немає"), color = c.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        lang.tr("Обновите или выберите другую очередь", "Оновіть або оберіть іншу чергу"),
                        color = c.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(8.dp))
                OliveButton(if (vm.syncing) strings.refreshing else lang.tr("Обновить", "Оновити"), { vm.runSync(force = true) }, Modifier.fillMaxWidth())
                GlassCard(Modifier.fillMaxWidth()) {
                    ListRow(RitmIcon.HOUSE, CardTone.LAVENDER, strings.changeQueueBtn, "${strings.queueTitle} ${vm.queue}", onClick = onOpenQueuePicker)
                }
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
            val spoken = strings.stateLabel(a.currentState) + ". " + target

            // Главная карточка: слева текст и таймер, справа огонёк.
            GlassCard(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = spoken },
                radius = 28.dp, tone = if (alert.active) CardTone.SALMON else toneFor(a.currentState)
            ) {
                val cc = LocalRitmColors.current
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(strings.stateLabel(a.currentState), color = cc.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.6).sp, lineHeight = 32.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(target, color = cc.textSecondary, fontSize = 14.sp, lineHeight = 18.sp)
                        Spacer(Modifier.height(10.dp))
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
                        ) { GlowNumber(heroCountdown(a.secondsToNextChange), fontSize = 38.sp, color = cc.accent) }
                    }
                    SparkBuddy(moodFor(a.currentState, alert.active), Modifier.size(132.dp))
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OliveChipButton(lang.tr("График", "Графік"), onOpenLight)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (vm.syncing) strings.refreshing else formatRelativeUpdated(vm.lastSyncAtMs, nowMinuteMs, todayVersion.updatedAt, strings),
                        color = cc.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (stale != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        lang.tr("Данные от $stale — нажмите, чтобы обновить", "Дані від $stale — натисніть, щоб оновити"),
                        color = cc.textPrimary, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).livePress(RoundedCornerShape(10.dp), { vm.runSync(force = true) }, rim = false)
                            .background(cc.surfaceAlt).padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // Три «пилюли» — как счётчики на экране поздравления Talkie.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill(RitmIcon.BULB, compactHours(a.hoursOn, lang), lang.tr("со светом", "зі світлом"), CardTone.LIME, Modifier.weight(1f))
                StatPill(RitmIcon.MOON, compactHours(a.hoursOut, lang), lang.tr("без света", "без світла"), CardTone.SALMON, Modifier.weight(1f))
                StatPill(RitmIcon.CHART, "${a.uptimePercent}%", lang.tr("суток", "доби"), CardTone.LAVENDER, Modifier.weight(1f))
            }

            // Одно важное уведомление: обновление, тревога, фон, аварийные.
            val update = vm.availableUpdate
            when {
                update != null -> GlassCard(Modifier.fillMaxWidth(), tone = CardTone.BLUE) {
                    ListRow(
                        RitmIcon.REFRESH, CardTone.BLUE,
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
                }
                alert.active -> GlassCard(Modifier.fillMaxWidth(), tone = CardTone.SALMON) {
                    Text(AlertTexts.kind(alert.kindCode, lang), color = LocalRitmColors.current.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Black)
                    Text(lang.tr("Пройдите в укрытие", "Пройдіть в укриття"), color = LocalRitmColors.current.textSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    OliveButton(lang.tr("Ближайшее укрытие", "Найближче укриття"), onFindShelter, Modifier.fillMaxWidth(), RitmIcon.CROSSHAIR)
                }
                vm.batteryHint -> GlassCard(Modifier.fillMaxWidth(), tone = CardTone.SUN) {
                    ListRow(
                        RitmIcon.WARNING, CardTone.SUN, lang.tr("Разрешите работу в фоне", "Дозвольте роботу у фоні"),
                        lang.tr("Иначе уведомления могут опаздывать", "Інакше сповіщення можуть запізнюватися"), onClick = onFixBattery
                    )
                }
                todayVersion.isEmergency -> GlassCard(Modifier.fillMaxWidth(), tone = CardTone.SUN) {
                    ListRow(RitmIcon.WARNING, CardTone.SUN, strings.emergencyBannerTitle, strings.emergencyBannerText)
                }
            }

            // «Далі сьогодні» — список ближайших переключений.
            SectionHeading(lang.tr("Дальше", "Далі"), onMore = onOpenLight)
            GlassCard(Modifier.fillMaxWidth()) {
                if (upcoming.isEmpty()) {
                    ListRow(slotIcon(a.currentState), toneFor(a.currentState), lang.tr("До конца суток без изменений", "До кінця доби без змін"), slotCaption(a.currentState, lang))
                } else {
                    upcoming.forEachIndexed { i, u ->
                        if (i > 0) RowDivider()
                        ListRow(
                            slotIcon(u.state), toneFor(u.state),
                            lang.tr("с ", "з ") + u.startText + if (u.tomorrow) lang.tr(" · завтра", " · завтра") else "",
                            slotCaption(u.state, lang),
                            strings.formatDuration(u.durationMinutes)
                        )
                    }
                }
            }

            // Свет дома по датчику — реальность, а не график.
            val sensor = vm.sensorState
            if (vm.watchTopic != null && sensor != null) {
                val mins = ((System.currentTimeMillis() - sensor.sinceMs) / 60_000L).toInt().coerceAtLeast(0)
                GlassCard(Modifier.fillMaxWidth()) {
                    ListRow(
                        if (sensor.powerOn) RitmIcon.BULB else RitmIcon.MOON, if (sensor.powerOn) CardTone.LIME else CardTone.SALMON,
                        if (sensor.powerOn) lang.tr("Дома свет есть", "Вдома світло є") else lang.tr("Дома света нет", "Вдома світла немає"),
                        lang.tr("по датчику · ", "за датчиком · ") + strings.formatDuration(mins)
                    )
                }
            }

            // Совет — лавандовая карточка с маленьким огоньком.
            val tip = heroTip(
                currentState = a.currentState, nextState = a.nextState, minutesToChange = a.secondsToNextChange / 60,
                changeTime = a.nextChangeTime, currentIntervalMinutes = a.currentIntervalTotalMinutes,
                next = upcoming.firstOrNull(), lang = lang, variant = (nowMs / 600_000L).toInt()
            )
            GlassCard(Modifier.fillMaxWidth(), tone = CardTone.LAVENDER) {
                val cc = LocalRitmColors.current
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tip.title, color = cc.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(tip.text, color = cc.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    SparkBuddy(BuddyMood.CALM, Modifier.size(72.dp))
                }
            }

            // Сверка с реальностью (если включена).
            if (vm.powerReportsEnabled) {
                SectionHeading(lang.tr("Как у вас сейчас?", "Як у вас зараз?"))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val mine = vm.recentReport?.state
                    listOf(SlotState.ON to lang.tr("Свет есть", "Світло є"), SlotState.OUT to lang.tr("Света нет", "Світла немає")).forEach { (s, label) ->
                        val sel = mine == s
                        val shape = RoundedCornerShape(16.dp)
                        val t = toneFor(s)
                        Row(
                            Modifier.weight(1f).clip(shape).livePress(shape, { vm.reportPower(s) }, rim = false)
                                .background(if (sel) (if (c.light) t.bg else t.darkBg) else c.surface)
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                        ) {
                            RitmIconView(slotIcon(s), stateTint(s), Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(label, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Світло ─────────────────────────────

/**
 * «Світло»: сегменты «Сьогодні / Завтра / Місця», карточка с часами и столбиками по часам,
 * сводка списком, интервалы и переход к подробному графику (сравнение, точность).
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
    var places by rememberSaveable { mutableStateOf(false) }
    var now by remember { mutableStateOf(nowKyiv()) }
    TickWhileVisible(60_000L, alignToPeriod = true) { now = nowKyiv() }
    val dayOffset = vm.dayOffset.coerceIn(0, 1)

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            SegmentedTabs(
                listOf(lang.tr("Сегодня", "Сьогодні"), lang.tr("Завтра", "Завтра"), lang.tr("Места", "Місця")),
                if (places) 2 else dayOffset,
                { i -> if (i == 2) places = true else { places = false; vm.selectDayOffset(i) } }
            )
        }
        if (places) {
            val list = if (vm.favorites.any { it.queue == vm.queue }) vm.favorites else listOf(FavoritePlace(vm.queue)) + vm.favorites
            val entries = placeStatuses(list, vm.versions)
            item { SectionHeading(lang.tr("Ваши места", "Ваші місця")) }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    entries.forEachIndexed { i, s ->
                        if (i > 0) RowDivider()
                        ListRow(
                            s.state?.let { slotIcon(it) } ?: RitmIcon.HOUSE, toneFor(s.state),
                            s.place.label.ifBlank { "${strings.queueTitle} ${s.place.queue}" },
                            listOfNotNull(s.place.queue.takeIf { s.place.label.isNotBlank() }, s.state?.let { strings.stateLabel(it) }).joinToString(" · ").ifBlank { null },
                            s.nextChangeTime?.let { lang.tr("до $it", "до $it") },
                            onClick = { vm.selectQueue(s.place.queue); places = false }
                        )
                    }
                }
            }
            item { OliveButton(strings.addPlace, onAddPlace, Modifier.fillMaxWidth(), RitmIcon.PLUS) }
            return@LazyColumn
        }

        val date = LocalDate.now(KYIV_ZONE).plusDays(dayOffset.toLong())
        val version = latestFor(vm.versions, vm.queue, date)
        val slots = version?.queues?.get(vm.queue)
        val locale = if (lang == AppLanguage.RU) java.util.Locale("ru") else java.util.Locale("uk")
        val dateText = date.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", locale))
        if (slots == null) {
            item {
                GlassCard(Modifier.fillMaxWidth(), tone = CardTone.SUN) {
                    val cc = LocalRitmColors.current
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(lang.tr("Пока пусто", "Поки порожньо"), color = cc.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Black)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (dayOffset == 1) lang.tr("График на завтра обычно публикуют вечером.", "Графік на завтра зазвичай публікують увечері.")
                                else lang.tr("Графика на сегодня нет. Потяните вниз на главной.", "Графіка на сьогодні немає. Потягніть вниз на головній."),
                                color = cc.textSecondary, fontSize = 13.sp, lineHeight = 18.sp
                            )
                        }
                        SparkBuddy(BuddyMood.SLEEPY, Modifier.size(88.dp))
                    }
                }
            }
            return@LazyColumn
        }
        val a = analyzeContinuity(slots, null, if (dayOffset == 0) now else java.time.LocalTime.MIDNIGHT)
        val nowSlot = if (dayOffset == 0) currentSlotIndex(now) else -1
        val runs = runsOf(slots)
        item {
            GlassCard(Modifier.fillMaxWidth(), radius = 28.dp, tone = CardTone.BLUE) {
                val cc = LocalRitmColors.current
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(dateText, color = cc.textSecondary, fontSize = 13.sp)
                        val h = compactHours(a.hoursOn, lang)
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
                        ) { GlowNumber(h.substringBefore(' '), fontSize = 46.sp, unit = h.substringAfter(' ', "") + " " + lang.tr("со светом", "зі світлом")) }
                    }
                    RoundIconButton(RitmIcon.SHARE, { onShare(dateText, slots, version.isEmergency) }, contentDescription = lang.tr("Поделиться", "Поділитися"))
                }
                Spacer(Modifier.height(14.dp))
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
                ) { HourBars(slots, nowSlot, Modifier.fillMaxWidth()) }
            }
        }
        item {
            // Сводка — список строк на лавандовой подложке (как «New words · Reading time · Voicing»).
            GlassCard(Modifier.fillMaxWidth(), tone = CardTone.LAVENDER) {
                ListRow(RitmIcon.MOON, CardTone.SALMON, lang.tr("Без света", "Без світла"), trailing = compactHours(a.hoursOut, lang))
                ListRow(RitmIcon.WARNING, CardTone.SUN, lang.tr("Отключений", "Відключень"), trailing = "${runs.count { it.state == SlotState.OUT }}")
                ListRow(RitmIcon.BULB, CardTone.LIME, lang.tr("Дольше всего со светом", "Найдовше зі світлом"), trailing = compactHours(a.longestOnMinutes / 60f, lang))
                ListRow(RitmIcon.CLOCK, CardTone.BLUE, lang.tr("Дольше всего без света", "Найдовше без світла"), trailing = compactHours(a.longestOutMinutes / 60f, lang))
            }
        }
        item { SectionHeading(lang.tr("Интервалы", "Інтервали")) }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                val maxDur = runs.maxOfOrNull { it.durationMinutes }?.coerceAtLeast(1) ?: 1
                runs.forEachIndexed { i, run ->
                    if (i > 0) RowDivider()
                    val current = nowSlot in run.startSlot until run.endSlot
                    val past = nowSlot >= run.endSlot
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TonedIcon(slotIcon(run.state), toneFor(run.state), size = 36)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${run.startText}–${run.endText}" + if (current) lang.tr(" · сейчас", " · зараз") else "",
                                color = if (past) c.textSecondary else c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(5.dp))
                            // Полоска длительности — как красная черта под словом в Talkie.
                            Box(
                                Modifier.fillMaxWidth(0.15f + 0.85f * run.durationMinutes / maxDur).height(4.dp).clip(CircleShape)
                                    .background(if (past) c.muted(stateTint(run.state)) else stateTint(run.state))
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(strings.formatDuration(run.durationMinutes), color = if (past) c.textSecondary else c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                ListRow(
                    RitmIcon.CHART, CardTone.LAVENDER, lang.tr("Сравнение и точность", "Порівняння й точність"),
                    lang.tr("Другая очередь рядом, отметки «как у вас»", "Інша черга поруч, позначки «як у вас»"), onClick = onOpenDetails
                )
            }
        }
    }
}

// ───────────────────────────── Полтава ─────────────────────────────

/**
 * «Полтава»: карточка тревоги с огоньком, сетка пастельных плиток (погода, воздух, транспорт,
 * кино, укрытия, курс), новости и Укренерго — своими сегментами.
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

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            SegmentedTabs(listOf(lang.tr("Город", "Місто"), lang.tr("Новости", "Новини"), lang.tr("Укрэнерго", "Укренерго")), mode, { mode = it })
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
                    GlassCard(Modifier.fillMaxWidth().livePress(RoundedCornerShape(24.dp), { onOpenArticle(n) }, rim = false)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                n.source, color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(timeAgo(n.publishedAtMs, lang), color = c.textSecondary, fontSize = 11.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(n.title, color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            2 -> item { GridCard(allPosts = vm.gridPosts, loading = vm.gridLoading, lang = lang, checked = vm.gridChecked) }
            else -> {
                item {
                    val alert = vm.shownAlert
                    GlassCard(Modifier.fillMaxWidth(), radius = 28.dp, tone = if (alert.active) CardTone.SALMON else CardTone.LIME) {
                        val cc = LocalRitmColors.current
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(lang.tr("Тревога", "Тривога"), color = cc.textSecondary, fontSize = 13.sp)
                                Text(
                                    when {
                                        !alert.configured -> "—"
                                        alert.active -> lang.tr("Тревога!", "Тривога!")
                                        else -> lang.tr("Тихо", "Тихо")
                                    },
                                    color = cc.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.Black
                                )
                                Text(
                                    if (alert.active) AlertTexts.kind(alert.kindCode, lang) + (alert.since?.let { lang.tr(" · с $it", " · з $it") } ?: "")
                                    else lang.tr("в Полтаве спокойно", "у Полтаві спокійно"),
                                    color = cc.textSecondary, fontSize = 13.sp, maxLines = 2
                                )
                            }
                            SparkBuddy(if (alert.active) BuddyMood.ALARMED else BuddyMood.HAPPY, Modifier.size(100.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        OliveButton(
                            if (alert.active) lang.tr("Ближайшее укрытие", "Найближче укриття") else lang.tr("Укрытия на карте", "Укриття на мапі"),
                            { onOpenShelterMap(alert.active) }, Modifier.fillMaxWidth(), RitmIcon.CROSSHAIR
                        )
                    }
                }
                item {
                    val weather = vm.weather
                    val air = weather?.aqi?.let { WeatherRepository.airLabel(it, lang) }
                    val films = vm.cinema[LocalDate.now(KYIV_ZONE).toString()].orEmpty()
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BentoRow {
                            PastelTile(
                                CardTone.BLUE, RitmIcon.DROP, lang.tr("Погода", "Погода"),
                                weather?.let { formatTemp(it.tempC) } ?: "…",
                                weather?.let { WeatherRepository.describe(it.code, lang) }.orEmpty(), bentoCell()
                            )
                            PastelTile(
                                CardTone.LIME, RitmIcon.CHART, lang.tr("Воздух", "Повітря"), air?.first ?: "—",
                                weather?.aqi?.let { lang.tr("индекс $it", "індекс $it") } ?: lang.tr("нет данных", "немає даних"), bentoCell()
                            )
                        }
                        BentoRow {
                            PastelTile(
                                CardTone.SUN, RitmIcon.BUS, lang.tr("Транспорт", "Транспорт"),
                                if (gps.routes.isEmpty()) "…" else "$onLine", lang.tr("на линии · карта", "на лінії · мапа"), bentoCell(), onOpenTransport
                            )
                            PastelTile(
                                CardTone.LAVENDER, RitmIcon.FILM, lang.tr("Кино", "Кіно"),
                                if (films.isEmpty()) "—" else "${films.size}", lang.tr("фильмов сегодня", "фільмів сьогодні"), bentoCell(), onOpenCinema
                            )
                        }
                        BentoRow {
                            PastelTile(
                                CardTone.INK, RitmIcon.HOUSE, lang.tr("Укрытия", "Укриття"),
                                if (vm.shelters.isEmpty()) "—" else "${vm.shelters.size}", lang.tr("в городе", "у місті"), bentoCell(), { onOpenShelterMap(false) }
                            )
                            val cur = vm.currencyText
                            PastelTile(
                                CardTone.SALMON, RitmIcon.STAR, lang.tr("Курс НБУ", "Курс НБУ"),
                                cur?.substringBefore(" · ")?.ifBlank { null } ?: "—",
                                cur?.substringAfter(" · ", "")?.substringBefore(" · ").orEmpty(), bentoCell()
                            )
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Профиль ─────────────────────────────

/** Профиль: огонёк, очередь крупно, три «пилюли» и разделы списком. */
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
    val theme = when (vm.themeMode) {
        ThemeMode.SYSTEM -> lang.tr("как в системе", "як у системі")
        ThemeMode.LIGHT -> lang.tr("светлая", "світла")
        ThemeMode.DARK -> lang.tr("тёмная", "темна")
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SparkBuddy(BuddyMood.HAPPY, Modifier.size(140.dp).livePress(CircleShape, onOpenQueuePicker, rim = false))
            Text(place ?: "${strings.queueTitle} ${vm.queue}", color = c.textPrimary, fontSize = 28.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp)
            Text(
                (if (place != null) "${strings.queueTitle} ${vm.queue} · " else "") + "Полтава · ${strings.appName} ${UpdateChecker.installedDisplay}",
                color = c.textSecondary, fontSize = 13.sp
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill(RitmIcon.PIN, "${vm.favorites.size.coerceAtLeast(1)}", lang.tr("мест", "місць"), CardTone.SALMON, Modifier.weight(1f))
            StatPill(RitmIcon.HOUSE, if (vm.shelters.isEmpty()) "—" else "${vm.shelters.size}", lang.tr("укрытий", "укриттів"), CardTone.LIME, Modifier.weight(1f))
            StatPill(RitmIcon.BULB, if (vm.watchTopic != null) lang.tr("есть", "є") else "—", lang.tr("датчик", "датчик"), CardTone.SUN, Modifier.weight(1f))
        }
        SectionHeading(lang.tr("Настройки", "Налаштування"))
        GlassCard(Modifier.fillMaxWidth()) {
            ListRow(RitmIcon.HOUSE, CardTone.SALMON, settingsSectionTitle("queue_places", lang), "${strings.queueTitle} ${vm.queue}") { onOpenSection("queue_places") }
            RowDivider()
            ListRow(RitmIcon.SEARCH, CardTone.BLUE, lang.tr("Очередь по адресу", "Черга за адресою"), lang.tr("Поиск на сайте облэнерго", "Пошук на сайті обленерго"), onClick = onFindByAddress)
            RowDivider()
            ListRow(RitmIcon.BELL, CardTone.SUN, settingsSectionTitle("notifications", lang), lang.tr("Тревоги, свет, датчик, Telegram", "Тривоги, світло, датчик, Telegram")) { onOpenSection("notifications") }
            RowDivider()
            ListRow(RitmIcon.DROP, CardTone.LAVENDER, settingsSectionTitle("appearance", lang), "${vm.language.displayName} · $theme") { onOpenSection("appearance") }
            RowDivider()
            ListRow(RitmIcon.REFRESH, CardTone.LIME, settingsSectionTitle("data", lang), lang.tr("Источник, автообновление", "Джерело, автооновлення")) { onOpenSection("data") }
        }
        SectionHeading(lang.tr("Приложение", "Застосунок"))
        GlassCard(Modifier.fillMaxWidth()) {
            ListRow(RitmIcon.EYE, CardTone.BLUE, settingsSectionTitle("about", lang), lang.tr("Версия, источники, поделиться", "Версія, джерела, поділитися")) { onOpenSection("about") }
            RowDivider()
            ListRow(RitmIcon.SHARE, CardTone.SALMON, lang.tr("Сообщить об ошибке", "Повідомити про помилку"), lang.tr("Со скриншотом", "Зі скриншотом"), onClick = onOpenBugReport)
        }
    }
}

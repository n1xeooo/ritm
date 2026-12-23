package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.roundToInt

/** Экран графика: день, интерактивная шкала, интервалы, история изменений и 7-дневная аналитика. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    versions: List<ScheduleVersion>,
    queue: String,
    placeLabel: String?,
    displayMode: Int,
    selectedDayOffset: Int,
    syncing: Boolean,
    onRefresh: () -> Unit,
    onDayOffsetChange: (Int) -> Unit,
    onShare: (dateLabel: String, slots: List<SlotState>, isEmergency: Boolean) -> Unit,
    /** Точность графика по отметкам пользователя «свет есть / нет»; null — отметок ещё нет. */
    reportSummary: ReportSummary? = null,
    /** Сохранённые места — первыми в выборе очереди для сравнения графиков. */
    favorites: List<FavoritePlace> = emptyList(),
    /** Очередь, график которой догружается для сравнения. */
    compareLoading: String? = null,
    onLoadCompare: (String, LocalDate) -> Unit = { _, _ -> },
    /** «Світло в моїх місцях» — показывается после графика (на экране «Світло»). */
    placesCard: (@Composable () -> Unit)? = null,
    /** Сообщения Укренерго — видны и тогда, когда графика на день нет. */
    gridCard: @Composable () -> Unit = {},
    onOpenStats: () -> Unit = {},
    /** «Оновлено …» под циферблатом. */
    updated: String = ""
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val today = LocalDate.now(KYIV_ZONE)
    val date = today.plusDays(selectedDayOffset.toLong())
    val dayVersions = remember(versions, queue, date) { versionsForDay(versions, queue, date) }
    val version = dayVersions.firstOrNull()
    val slots = version?.queues?.get(queue)

    var now by remember { mutableStateOf(nowKyiv()) }
    TickWhileVisible(30_000L) { now = nowKyiv() }
    val nowSlot = if (selectedDayOffset == 0) currentSlotIndex(now) else null
    val nowLabel = "${strings.nowTimePrefix} %02d:%02d".format(now.hour, now.minute)
    val weeklyStats = remember(versions, queue, today) { computeWeeklyStats(versions, queue, today) }


    PullToRefreshBox(
        isRefreshing = syncing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            val todaySlots = versionsForDay(versions, queue, today).firstOrNull()?.queues?.get(queue)
            if (todaySlots != null) item(key = "dial") {
                LightDial(todaySlots, versionsForDay(versions, queue, today.plusDays(1)).firstOrNull()?.queues?.get(queue), updated)
            }
            item(key = "day_switch") {
                DaySwitch(
                    labels = listOf(
                        "${strings.todayLabel} · ${today.format(DATE_LABEL_FMT).take(5)}",
                        "${strings.tomorrowLabel} · ${today.plusDays(1).format(DATE_LABEL_FMT).take(5)}"
                    ),
                    selected = selectedDayOffset,
                    onSelect = onDayOffsetChange
                )
            }

            if (slots == null) {
                item(key = "empty_day") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            RitmIconView(RitmIcon.EMPTY, c.textSecondary, Modifier.size(40.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = strings.scheduleNotPublishedFor(date.format(DATE_LABEL_FMT)),
                                color = c.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            if (selectedDayOffset == 1) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = strings.scheduleTomorrowHint,
                                    color = c.textSecondary,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            Chip(
                                text = if (syncing) strings.refreshing else strings.refreshAction,
                                selected = true,
                                onClick = onRefresh
                            )
                        }
                    }
                }
                item(key = "grid") { gridCard() }
            } else {
                val normalized = normalizeSlots(slots)
                val onSlots = normalized.count { it == SlotState.ON }
                val offSlots = normalized.count { it == SlotState.OUT }
                val known = onSlots + offSlots
                val uptimePct = if (known > 0) (onSlots * 100f / known).roundToInt() else 0
                val runs = runsOf(normalized)
                val maxOnMin = runs.filter { it.state == SlotState.ON }.maxOfOrNull { it.durationMinutes } ?: 0
                val hourUnit = strings.tr("ч", "год", "h", "Std.", "時間", "س", "שע׳")

                item(key = "day_overview") {
                    GlassCard(Modifier.fillMaxWidth(), raised = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    // Название места уже в шапке — здесь только номер очереди.
                                    text = "${strings.queueTitle} $queue",
                                    color = c.textPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (version.updatedAt.isNotBlank()) {
                                    Text(
                                        text = strings.updatedAtPrefix(version.updatedAt),
                                        color = c.textSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            IconChip(
                                icon = RitmIcon.SHARE,
                                selected = false,
                                onClick = { onShare(version.dateLabel, normalized, version.isEmergency) },
                                contentDescription = strings.shareSchedule
                            )
                        }

                        if (version.isEmergency) {
                            Spacer(Modifier.height(8.dp))
                            StatusPillBadge(strings.emergencyBannerTitle, c.warning)
                        }

                        Spacer(Modifier.height(12.dp))
                        DayTimeline(normalized, nowSlot, nowLabel, interactive = true)
                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Legend(c.ok, "${strings.stateOn} · ${strings.formatDuration(onSlots * 30)}")
                            Legend(c.danger, "${strings.stateOut} · ${strings.formatDuration(offSlots * 30)}")
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusPillBadge("$uptimePct% ${strings.uptimeLabel}", c.ok)
                            if (maxOnMin > 0) {
                                StatusPillBadge("${strings.longestWindow}: ${strings.formatDuration(maxOnMin)}", c.accent)
                            }
                        }
                    }
                }

                val shown = runs.filter {
                    when (displayMode) {
                        1 -> it.state == SlotState.OUT
                        2 -> it.state == SlotState.ON
                        else -> true
                    }
                }
                val currentRun = nowSlot?.let { s -> runs.firstOrNull { s in it.startSlot until it.endSlot } }
                val nextRun = nowSlot?.let { s -> runs.firstOrNull { it.startSlot > s } }

                item(key = "intervals_card") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        SectionHeader(
                            RitmIcon.CLOCK,
                            when (displayMode) {
                                1 -> strings.outIntervals
                                2 -> strings.onIntervals
                                else -> strings.allIntervals
                            }
                        )
                        Spacer(Modifier.height(10.dp))
                        if (shown.isEmpty()) {
                            Text(strings.noIntervals, color = c.textSecondary, fontSize = 14.sp)
                        } else {
                            // Прошедшие интервалы сегодня свёрнуты в одну строку: важнее то, что впереди.
                            val past = shown.filter { nowSlot != null && it.endSlot <= nowSlot }
                            var pastExpanded by remember(selectedDayOffset) { mutableStateOf(false) }
                            val visible = if (pastExpanded || past.size < 2) shown else shown - past.toSet()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (past.size >= 2) {
                                    PastToggleRow(past.size, pastExpanded) { pastExpanded = !pastExpanded }
                                }
                                visible.forEach { interval ->
                                    val isCurrent = currentRun == interval
                                    val isNext = nextRun == interval
                                    val isPast = nowSlot != null && interval.endSlot <= nowSlot
                                    IntervalRow(interval, isCurrent = isCurrent, isNext = isNext, isPast = isPast)
                                }
                            }
                        }
                    }
                }

                item(key = "grid") { gridCard() }

                if (placesCard != null) {
                    item(key = "places") { placesCard() }
                }

                item(key = "compare") {
                    CompareCard(
                        versions = versions,
                        queue = queue,
                        mySlots = normalized,
                        favorites = favorites,
                        date = date,
                        nowSlot = nowSlot,
                        loadingQueue = compareLoading,
                        onLoad = onLoadCompare
                    )
                }

                if (reportSummary != null && selectedDayOffset == 0) {
                    item(key = "accuracy") { AccuracyCard(reportSummary) }
                }

                if (dayVersions.isNotEmpty()) {
                    item(key = "version_history") {
                        VersionHistoryCard(dayVersions, queue, date.toString())
                    }
                }
            }

            if (weeklyStats != null && weeklyStats.days.size >= 2) {
                item(key = "weekly_stats") {
                    WeeklyStatsCard(weeklyStats)
                }
            }
            item(key = "more_stats") {
                GlassCard(Modifier.fillMaxWidth()) { ServiceRow(CityService.STATS, onOpenStats) }
            }
        }
    }
}

@Composable
private fun WeeklyStatsCard(stats: WeeklyStats) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val hourUnit = strings.tr("ч", "год", "h", "Std.", "時間", "س", "שע׳")

    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(RitmIcon.CHART, strings.weeklyStatsTitle)
            Spacer(Modifier.weight(1f))
            StatusPillBadge("${stats.uptimePercent}% ${strings.uptimeLabel}", c.ok)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "${strings.weeklyAvgOn}: ${"%.1f".format(stats.avgHoursOn)} $hourUnit",
            color = c.textPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            stats.days.forEach { day ->
                val total = (day.hoursOn + day.hoursOut + day.hoursMaybe).coerceAtLeast(0.5f)
                val onFrac = (day.hoursOn / total).coerceIn(0f, 1f)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("%.0f".format(day.hoursOn), color = c.textSecondary, fontSize = 10.sp)
                    Spacer(Modifier.height(4.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.danger.copy(alpha = 0.45f)),
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height((54f * onFrac).dp)
                                .background(c.ok.copy(alpha = 0.85f))
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(day.shortDate, color = c.textSecondary, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
internal fun DaySwitch(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = LocalRitmColors.current
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ritmTint(0.05f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .livePress(RoundedCornerShape(12.dp), { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(i) }, rim = false)
                    .background(if (active) c.accent.copy(alpha = 0.2f) else Color.Transparent)
                    
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (active) c.accent else c.textSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    val c = LocalRitmColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, color = c.textSecondary, fontSize = 12.sp)
    }
}

@Composable
private fun IntervalRow(
    interval: OutageInterval,
    isCurrent: Boolean = false,
    isNext: Boolean = false,
    isPast: Boolean = false
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val color = when (interval.state) {
        SlotState.ON -> c.ok
        SlotState.OUT -> c.danger
        SlotState.MAYBE -> c.warning
    }
    val readableStateColor = androidx.compose.ui.graphics.lerp(color, c.textPrimary, 0.38f)
    // Прошедшие интервалы — нейтральный фон и приглушённая полоска вместо полупрозрачности всей строки:
    // на белом прозрачность превращает цвета в блёклую пастель.
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isPast) (if (c.light) 0.7f else 0.5f) else 1f }
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    isPast -> ritmTint(0.04f)
                    isCurrent -> color.copy(alpha = 0.2f)
                    else -> color.copy(alpha = if (c.light) 0.08f else 0.10f)
                }
            )
            .border(
                width = if (isCurrent) 1.dp else 0.dp,
                color = if (isCurrent) color.copy(alpha = 0.6f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Слева время и под ним состояние; справа отметка «сейчас/далее» и длительность.
        // Состояние под временем, а не в строку: с отметкой «Далі» на узком экране оно обрезалось.
        Box(Modifier.width(4.dp).height(32.dp).clip(RoundedCornerShape(2.dp)).background(if (isPast) c.muted(color) else color))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                timeRange(interval.startText, interval.endText),
                color = c.textPrimary,
                maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(fontFamily = FixelFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            )
            Text(
                strings.stateLabel(interval.state),
                color = readableStateColor,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
        Spacer(Modifier.width(8.dp))
        // Справа длительность и под ней отметка «Зараз/Далі» — так время и состояние слева
        // не обрезаются даже на узком экране с крупным шрифтом.
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(strings.formatDuration(interval.durationMinutes), color = c.textSecondary, fontSize = 13.sp, maxLines = 1)
            if (isCurrent) {
                StatusPillBadge(strings.nowBadge, color)
            } else if (isNext) {
                StatusPillBadge(strings.nextBadge, c.accent)
            }
        }
    }
}

/**
 * «Точность графика» по вашим отметкам за 30 дней: сколько совпало, в среднем на сколько
 * раньше/позже переключают и сколько было отключений вне графика.
 */
@Composable
private fun AccuracyCard(s: ReportSummary) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(RitmIcon.CHECK, t("Точность графика", "Точність графіка", "Schedule accuracy", "Genauigkeit des Plans", "スケジュールの正確さ", "دقة الجدول", "דיוק הלו״ז"))
        Spacer(Modifier.height(8.dp))
        val pct = s.matches * 100 / s.total
        Text(
            t("$pct% отметок совпали с графиком", "$pct% відміток збіглися з графіком", "$pct% of your reports matched the schedule", "$pct % deiner Meldungen passten zum Plan", "報告の $pct% がスケジュール通り", "$pct% من بلاغاتك طابقت الجدول", "$pct% מהדיווחים שלכם תאמו ללו״ז"),
            color = c.textPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        val shift = s.avgShiftMinutes
        val shiftText = when {
            shift == null -> null
            shift > 0 -> t("В среднем переключают на ${strings.formatDuration(shift)} раньше", "У середньому перемикають на ${strings.formatDuration(shift)} раніше", "On average switches happen ${strings.formatDuration(shift)} early", "Im Schnitt wird ${strings.formatDuration(shift)} früher umgeschaltet", "平均で ${strings.formatDuration(shift)} 早く切り替わります", "في المتوسط يحدث التبديل أبكر بـ ${strings.formatDuration(shift)}", "בממוצע המעבר מתרחש ${strings.formatDuration(shift)} מוקדם")
            shift < 0 -> t("В среднем переключают на ${strings.formatDuration(-shift)} позже", "У середньому перемикають на ${strings.formatDuration(-shift)} пізніше", "On average switches happen ${strings.formatDuration(-shift)} late", "Im Schnitt wird ${strings.formatDuration(-shift)} später umgeschaltet", "平均で ${strings.formatDuration(-shift)} 遅れて切り替わります", "في المتوسط يحدث التبديل متأخرًا بـ ${strings.formatDuration(-shift)}", "בממוצע המעבר מתרחש באיחור של ${strings.formatDuration(-shift)}")
            else -> t("Переключают точно по времени", "Перемикають точно за часом", "Switches happen right on time", "Umgeschaltet wird pünktlich", "時間通りに切り替わります", "يحدث التبديل في موعده تمامًا", "המעברים מתרחשים בדיוק בזמן")
        }
        if (shiftText != null) Text(shiftText, color = c.textSecondary, fontSize = 13.sp)
        if (s.unplanned > 0) {
            Text(t("Вне графика: ${s.unplanned}", "Поза графіком: ${s.unplanned}", "Off schedule: ${s.unplanned}", "Außerplanmäßig: ${s.unplanned}", "予定外: ${s.unplanned}", "خارج الجدول: ${s.unplanned}", "מחוץ ללו״ז: ${s.unplanned}"), color = c.warning, fontSize = 13.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            t("По вашим отметкам на главной · всего ${s.total} · хранятся только на телефоне", "За вашими відмітками на головній · всього ${s.total} · зберігаються лише на телефоні", "Based on your reports on the home screen · ${s.total} total · stored only on this phone", "Nach deinen Meldungen auf dem Startbildschirm · insgesamt ${s.total} · nur auf diesem Handy gespeichert", "ホーム画面での報告に基づく · 計 ${s.total} 件 · この端末にのみ保存", "بحسب بلاغاتك في الشاشة الرئيسية · المجموع ${s.total} · محفوظة على هذا الهاتف فقط", "לפי הדיווחים שלכם במסך הראשי · סה״כ ${s.total} · נשמרים רק בטלפון"),
            color = c.textSecondary.copy(alpha = 0.8f),
            fontSize = 11.sp
        )
    }
}

/** Свёрнутые прошедшие интервалы: одна строка «Ещё N прошедших», по нажатию раскрываются. */
@Composable
private fun PastToggleRow(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val label = when {
        expanded -> lang.tr("Скрыть прошедшие", "Сховати минулі", "Hide past", "Vergangene ausblenden", "過去を隠す", "إخفاء السابقة", "הסתרת הקודמים")
        else -> lang.tr("Ещё прошедших: $count", "Ще минулих: $count", "$count earlier", "$count vorherige",
            "過去の区間: $count", "سابقة: $count", "קודמים: $count")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .livePress(RoundedCornerShape(12.dp), onToggle, rim = false)
            .background(ritmTint(0.04f))
            
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        RitmIconView(
            RitmIcon.CHEVRON_DOWN,
            c.textSecondary,
            Modifier.size(16.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f }
        )
    }
}


package com.nixeo.ritm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import kotlin.random.Random
import java.time.LocalDate
import java.time.LocalTime

/** Главный экран: статус с учётом перехода через полночь, быстрые места, таймлайн и интервалы. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusScreen(
    versions: List<ScheduleVersion>,
    queue: String,
    favorites: List<FavoritePlace>,
    displayMode: Int,
    syncing: Boolean,
    syncMessage: String?,
    lastSyncAtMs: Long,
    demoMode: Boolean,
    onRefresh: () -> Unit,
    onSelectQueue: (String) -> Unit,
    onOpenQueuePicker: () -> Unit,
    /** «+» у полосы мест: новое место, основная очередь не меняется. */
    onAddPlace: () -> Unit = onOpenQueuePicker,
    onSyncAllPlaces: () -> Unit,
    onShare: (dateLabel: String, slots: List<SlotState>, isEmergency: Boolean) -> Unit,
    /** Подсказка «разрешите работу в фоне», пока Android ограничивает приложение. */
    batteryHint: Boolean = false,
    onFixBattery: () -> Unit = {},
    onDismissBattery: () -> Unit = {},
    /** Новая версия приложения (null — нет), состояние загрузки и действия. */
    update: AppUpdate? = null,
    updateState: UpdateUiState = UpdateUiState(),
    onUpdate: () -> Unit = {},
    onCancelUpdate: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    /** Последняя отметка «свет есть/нет» по этой очереди (за 2 часа) и действие отметить. */
    recentReport: PowerReport? = null,
    onReport: (SlotState) -> Unit = {},
    /** Показывать «Как у вас сейчас?» — только если включена сверка графика с реальностью. */
    showReports: Boolean = false,
    /** Свет дома по датчику (если подключён) и подключён ли датчик вообще. */
    homeSensor: SensorState? = null,
    sensorWatching: Boolean = false,
    cityNow: (@Composable () -> Unit)? = null,
    onOpenLight: () -> Unit = {},
    homeOrder: List<String> = OrderArea.HOME.defaults,
    /** Карточки главной, которым не нужны данные графика: приветствие, цены, телефоны. */
    extra: @Composable (String) -> Unit = {},
    /** Правка плиток: рисует все карточки сама, карточку света получает готовой; null — обычный вид. */
    board: (@Composable (hero: @Composable () -> Unit, scrollBy: (Float) -> Float) -> Unit)? = null
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    var now by remember { mutableStateOf(nowKyiv()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Для «15 хв тому» и «оновлено щойно» достаточно точности до минуты: эти блоки
    // перерисовываются раз в минуту, а не каждую секунду вместе с таймером.
    val nowMinuteMs = nowMs / 60_000L * 60_000L
    // Номер варианта подсказки: случайный при открытии, следующий — при каждом обновлении (жест «потянуть вниз»).
    var tipSeed by rememberSaveable { mutableIntStateOf(Random.nextInt(0, 1000)) }
    LaunchedEffect(syncing) {
        if (syncing) tipSeed++
    }

    TickWhileVisible(1_000L) {
        now = nowKyiv()
        nowMs = System.currentTimeMillis()
    }

    val todayDate = LocalDate.now(KYIV_ZONE)
    val tomorrowDate = todayDate.plusDays(1)
    // Экран перерисовывается каждую секунду (таймер) — поиск версий графика только при смене данных или даты.
    val todayVersion = remember(versions, queue, todayDate) { latestFor(versions, queue, todayDate) }
    val tomorrowVersion = remember(versions, queue, tomorrowDate) { latestFor(versions, queue, tomorrowDate) }
    val slots = todayVersion?.queues?.get(queue)
    val tomorrowSlots = tomorrowVersion?.queues?.get(queue)
    val placeLabel = favorites.firstOrNull { it.queue == queue }?.label?.takeIf { it.isNotBlank() }

    PullToRefreshBox(
        isRefreshing = syncing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        // Порядок карточек поменяли — список наверх, иначе новая первая карточка окажется выше экрана.
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        val orderKey = remember { mutableStateOf(homeOrder) }
        LaunchedEffect(board != null) { listState.scrollToItem(0) }
        LaunchedEffect(homeOrder) {
            if (board == null && orderKey.value != homeOrder) {
                orderKey.value = homeOrder
                listState.scrollToItem(0)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 8.dp)
        ) {
            if (update != null && board == null) {
                item(key = "app_update") {
                    UpdateCard(update, updateState, onUpdate = onUpdate, onCancel = onCancelUpdate, onDismiss = onDismissUpdate)
                }
            }

            if (batteryHint && board == null) {
                item(key = "battery_hint") {
                    BatteryHintCard(onFix = onFixBattery, onDismiss = onDismissBattery)
                }
            }

            if (demoMode && board == null) {
                item(key = "demo_banner") {
                    BannerCard(
                        icon = RitmIcon.STAR,
                        color = c.accent,
                        title = strings.demoBannerTitle,
                        text = strings.demoBannerText
                    )
                }
            }

            if (slots == null && board != null) {
                item(key = "board") {
                    board({
                        GlassCard(Modifier.fillMaxWidth(), raised = true) { Text(strings.scheduleMissingToday, color = c.textSecondary, fontSize = 15.sp) }
                    }, listState::dispatchRawDelta)
                }
                return@LazyColumn
            }

            if (slots == null) {
                val noSchedule: @Composable () -> Unit = {
                    GlassCard(Modifier.fillMaxWidth(), raised = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RitmIconView(RitmIcon.EMPTY, c.textSecondary, Modifier.size(38.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "${strings.queueTitle} $queue" + (placeLabel?.let { " · $it" }.orEmpty()),
                                    color = c.textPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(strings.scheduleMissingToday, color = c.textSecondary, fontSize = 15.sp)
                            }
                        }
                        if (!syncMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(syncMessage, color = c.warning, fontSize = 15.sp)
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MainButton(
                                text = if (syncing) strings.refreshing else strings.refreshAction,
                                onClick = onRefresh,
                                modifier = Modifier.weight(1f)
                            )
                            Chip(
                                text = strings.changeQueueBtn,
                                selected = false,
                                onClick = onOpenQueuePicker,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                // Графика нет, но тревога, погода и транспорт нужны и без него.
                homeOrder.forEach { id ->
                    when (id) {
                        "hero" -> item(key = "empty_state") { noSchedule() }
                        "city_now" -> if (cityNow != null) item(key = "city_now") { cityNow() }
                        "welcome", "prices", "phones" -> item(key = id) { extra(id) }
                    }
                }
                return@LazyColumn
            }

            if (todayVersion.isEmergency && board == null) {
                item(key = "emergency_banner") {
                    BannerCard(
                        icon = RitmIcon.WARNING,
                        color = c.warning,
                        title = strings.emergencyBannerTitle,
                        text = buildString {
                            append(strings.emergencyBannerText)
                            if (todayVersion.operatorName.isNotBlank()) {
                                append(" (${todayVersion.operatorName})")
                            }
                        }
                    )
                }
            }

            val a = analyzeContinuity(slots, tomorrowSlots, now)
            val nowSlot = currentSlotIndex(now)
            val runs = runsOf(slots)
            val stateColor = when (a.currentState) {
                SlotState.ON -> c.ok
                SlotState.OUT -> c.danger
                SlotState.MAYBE -> c.warning
            }
            // Ближайший отрезок и те, что после него (сквозь полночь, если есть график на завтра).
            val upcoming = upcomingRuns(slots, tomorrowSlots, nowSlot, count = 3)
            val targetTimeText = buildString {
                val base = when (a.nextState) {
                    SlotState.OUT -> strings.untilOutAt(a.nextChangeTime)
                    SlotState.ON -> strings.untilOnAt(a.nextChangeTime)
                    else -> a.noOutageText(strings.lang) ?: strings.untilChangeAt(a.nextChangeTime)
                }
                append(base)
                if (a.crossesMidnight && a.nextState != null) {
                    append(" (${strings.tomorrowSuffix})")
                }
            }
            val freshness = formatRelativeUpdated(lastSyncAtMs, nowMinuteMs, todayVersion.updatedAt, strings)

            // Отключений нет ни сегодня, ни завтра — карточка сжимается в строку и не занимает лучшее место.
            // Данные устарели или датчик говорит, что света нет, — полный вид: там есть предупреждение.
            val calm = !todayVersion.isEmergency && quietDays(slots, tomorrowSlots) && !showReports &&
                (syncing || PowerSnapshot.staleLabel(lastSyncAtMs, nowMinuteMs) == null) &&
                !(sensorWatching && homeSensor != null && !homeSensor.powerOn)

            val full: @Composable () -> Unit = {
                val lang = strings.lang
                val queueText = if (placeLabel != null) "$placeLabel · $queue" else "${strings.queueTitle} $queue"
                // Для TalkBack — одна понятная фраза вместо набора цифр.
                val spoken = buildString {
                    append(strings.stateLabel(a.currentState)).append(". ")
                    append(targetTimeText).append(". ")
                    append(lang.tr("Осталось ", "Залишилось ", "Remaining ", "Noch ", "残り ", "المتبقي ", "נותרו ")).append(strings.formatDuration((a.secondsToNextChange / 60).toInt())).append(". ")
                    append(queueText)
                }
                GlassCard(
                    Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = spoken },
                    raised = true
                ) {
                    Column(
                        Modifier.drawBehind {
                            // Мягкое свечение цвета состояния из угла: статус читается ещё до текста.
                            // Рисуем на всю карточку (за отступами); края обрезает форма GlassCard.
                            val pad = 14.dp.toPx()
                            drawRect(
                                brush = Brush.radialGradient(
                                    // На белом то же свечение выглядит розово-грязным — там оно вдвое слабее.
                                    colors = listOf(stateColor.copy(alpha = if (c.light) 0.10f else 0.24f), Color.Transparent),
                                    center = Offset(size.width * 0.1f, 0f),
                                    radius = size.maxDimension * 0.8f
                                ),
                                topLeft = Offset(-pad, -pad),
                                size = Size(size.width + pad * 2, size.height + pad * 2)
                            )
                        }
                    ) {
                        // 1. Статус и свежесть данных. Какое это место — видно по выбранному месту над карточкой.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatePill(strings.stateLabel(a.currentState), stateColor)
                            Spacer(Modifier.weight(1f))
                            if (freshness.isNotBlank() || syncing) {
                                Text(
                                    // Чей это график: на главной переключателя очереди нет, только подпись.
                                    text = queueText + " · " + strings.mid(if (syncing) strings.refreshing else freshness),
                                    color = c.textSecondary.copy(alpha = 0.8f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }

                        // Давно не обновлялись (нет сети?) — заметно предупреждаем: расчёт может быть неактуален.
                        val staleSince = if (syncing) null else PowerSnapshot.staleLabel(lastSyncAtMs, nowMinuteMs)
                        if (staleSince != null) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .livePress(RoundedCornerShape(18.dp), onRefresh, rim = false)
                                    .background(c.warning.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RitmIconView(RitmIcon.WARNING, c.warning, Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    lang.tr(
                                        "Данные от $staleSince — могут быть неактуальны. Нажмите, чтобы обновить.",
                                        "Дані від $staleSince — можуть бути неактуальні. Натисніть, щоб оновити.",
                                        "Data from $staleSince — may be out of date. Tap to refresh.",
                                        "Daten von $staleSince — evtl. veraltet. Zum Aktualisieren tippen.",
                                        "$staleSince 時点のデータです。古い可能性があります。タップして更新。",
                                        "بيانات من $staleSince — قد تكون قديمة. انقر للتحديث.",
                                        "נתונים מ‑$staleSince — ייתכן שאינם עדכניים. הקישו לרענון."
                                    ),
                                    color = c.textPrimary,
                                    fontSize = 13.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        // 2. Главная цифра — сколько осталось; справа — что будет после ближайшего переключения.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                // Шрифт подбирается под ширину: на узких экранах и с крупным
                                // системным шрифтом «3:37:05» не обрезается, а становится мельче.
                                FitCountdownText(
                                    text = heroCountdown(a.secondsToNextChange),
                                    color = c.textPrimary
                                )
                                Text(
                                    text = targetTimeText.replaceFirstChar { it.uppercase() },
                                    color = c.textPrimary.copy(alpha = 0.85f),
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            // Справа — не повтор цифр, а что сделать сейчас (зарядить, беречь холод…).
                            val tip = heroTip(
                                currentState = a.currentState,
                                nextState = a.nextState,
                                minutesToChange = a.secondsToNextChange / 60,
                                changeTime = a.nextChangeTime,
                                currentIntervalMinutes = a.currentIntervalTotalMinutes,
                                next = upcoming.firstOrNull(),
                                lang = lang,
                                variant = tipSeed
                            )
                            Spacer(Modifier.width(8.dp))
                            // Подсказка не шире 45% карточки — иначе на узком экране она отнимает место у таймера.
                            TipColumn(tip, Modifier.fillMaxWidth(0.45f).widthIn(max = 170.dp))
                        }

                        Spacer(Modifier.height(14.dp))

                        // 3. День одной полоской с отметкой «сейчас».
                        // Ось времени всегда слева направо, даже в арабском и иврите — как часы на табло.
                        androidx.compose.runtime.CompositionLocalProvider(
                            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
                        ) {
                            Column {
                                HeroDayBar(runs, now, Modifier.fillMaxWidth().height(10.dp))
                                Spacer(Modifier.height(4.dp))
                                Row(Modifier.fillMaxWidth()) {
                                    listOf("00", "06", "12", "18", "24").forEachIndexed { i, label ->
                                        if (i > 0) Spacer(Modifier.weight(1f))
                                        Text(label, color = c.textSecondary.copy(alpha = 0.7f), fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // 4. Итог дня — компактно («13,5 год»), чтобы обе плашки всегда помещались в строку.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatChip(
                                color = c.ok,
                                text = lang.tr(
                                    "${compactHours(a.hoursOn, lang)} света", "${compactHours(a.hoursOn, lang)} світла",
                                    "${compactHours(a.hoursOn, lang)} with power", "${compactHours(a.hoursOn, lang)} mit Strom",
                                    "通電 ${compactHours(a.hoursOn, lang)}", "${compactHours(a.hoursOn, lang)} كهرباء",
                                    "${compactHours(a.hoursOn, lang)} עם חשמל"
                                )
                            )
                            Spacer(Modifier.width(16.dp))
                            StatChip(
                                color = c.danger,
                                text = lang.tr(
                                    "${compactHours(a.hoursOut, lang)} без света", "${compactHours(a.hoursOut, lang)} без світла",
                                    "${compactHours(a.hoursOut, lang)} without", "${compactHours(a.hoursOut, lang)} ohne Strom",
                                    "停電 ${compactHours(a.hoursOut, lang)}", "${compactHours(a.hoursOut, lang)} انقطاع",
                                    "${compactHours(a.hoursOut, lang)} בלי חשמל"
                                )
                            )
                        }


                        // Реальный свет дома — по датчику (второй телефон на зарядке).
                        if (sensorWatching) {
                            Spacer(Modifier.height(10.dp))
                            HomeSensorRow(homeSensor)
                        }

                        // 5. Сверка с реальностью (если включена): «как у вас сейчас?» — одна отметка в касание.
                        if (showReports) {
                            Spacer(Modifier.height(12.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(ritmTint(0.08f)))
                            Spacer(Modifier.height(10.dp))
                            ReportRow(recentReport = recentReport, onReport = onReport)
                        }
                    }
                }
            }

            val hero: @Composable () -> Unit = {
                if (calm) CalmCard(
                    tomorrow = tomorrowSlots != null,
                    about = (placeLabel?.let { "$it · $queue" } ?: "${strings.queueTitle} $queue") +
                        (if (syncing) strings.refreshing else freshness).let { if (it.isBlank()) "" else " · " + strings.mid(it) },
                    sensor = if (sensorWatching) ({ HomeSensorRow(homeSensor) }) else null,
                    onOpen = onOpenLight
                ) else full()
            }

            if (board != null) {
                item(key = "board") { board(hero, listState::dispatchRawDelta) }
                return@LazyColumn
            }

            // Остальное — в порядке из настроек («Порядок плиток»); баннеры выше всегда остаются сверху.
            homeOrder.forEach { id ->
                when (id) {
                    "hero" -> item(key = "hero_ring") { hero() }
                    // «Полтава сейчас»: погода, воздух, тревога, транспорт — вместо дубля графика (он на вкладке «Свет»).
                    "city_now" -> if (cityNow != null) item(key = "city_now") { cityNow() }
                    "welcome", "prices", "phones" -> item(key = id) { extra(id) }
                }
            }

        }
    }
}

/** Свет весь день — одна строка вместо таймера, который отсчитывает до полуночи. */
@Composable
private fun CalmCard(tomorrow: Boolean, about: String, sensor: (@Composable () -> Unit)?, onOpen: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    GlassCard(Modifier.fillMaxWidth().livePress(RoundedCornerShape(24.dp), onOpen, rim = false, growDp = 2f), raised = true) {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(c.ok))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (tomorrow) lang.tr("Сегодня и завтра без отключений", "Сьогодні й завтра без вимкнень", "No outages today or tomorrow")
                    else lang.tr("Отключений сегодня нет", "Вимкнень сьогодні немає", "No outages today"),
                    color = c.textPrimary, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(about, color = c.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (sensor != null) {
            Spacer(Modifier.height(10.dp))
            sensor()
        }
    }
}

/** «Разрешите работу в фоне»: без этого на многих телефонах напоминания опаздывают. Закрывается на неделю. */
@Composable
private fun BatteryHintCard(onFix: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.warning.copy(alpha = 0.14f))
            .border(1.dp, c.warning.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(RitmIcon.BELL, c.warning, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                lang.tr("Напоминания могут опаздывать", "Нагадування можуть запізнюватися", "Reminders may be late",
                    "Erinnerungen können sich verspäten", "通知が遅れる可能性があります", "قد تتأخر التذكيرات", "תזכורות עלולות לאחר"),
                color = c.warning, fontSize = 13.sp, fontWeight = FontWeight.Bold
            )
            Text(
                lang.tr("Android ограничивает «Ритм» в фоне.", "Android обмежує «Ритм» у фоні.", "Android restricts Rytm in the background.",
                    "Android schränkt Rytm im Hintergrund ein.", "Androidがリトムのバックグラウンド動作を制限しています。",
                    "يقيّد Android تطبيق ريتم في الخلفية.", "Android מגביל את ריתם ברקע."),
                color = c.textPrimary.copy(alpha = 0.9f), fontSize = 13.sp
            )
            Text(
                lang.tr("Разрешить работу в фоне", "Дозволити роботу у фоні", "Allow background activity",
                    "Hintergrundaktivität erlauben", "バックグラウンド動作を許可", "السماح بالعمل في الخلفية", "לאפשר פעילות ברקע"),
                color = c.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .livePress(RoundedCornerShape(8.dp), onFix, rim = false)
                    .padding(vertical = 4.dp)
            )
        }
        Box(
            Modifier.size(40.dp).livePress(CircleShape, onDismiss, rim = false)
                .semantics { contentDescription = stringsFor(lang).close },
            contentAlignment = Alignment.Center
        ) { Text("✕", color = c.textSecondary, fontSize = 15.sp) }
    }
}

@Composable
private fun BannerCard(icon: RitmIcon, color: Color, title: String, text: String) {
    val c = LocalRitmColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(icon, color, Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(text, color = c.textPrimary.copy(alpha = 0.9f), fontSize = 13.sp)
        }
    }
}


/** Часы коротко: «12 год», «13,5 год» (шаг графика — полчаса). */
internal fun compactHours(hours: Float, lang: AppLanguage): String {
    val half = Math.round(hours * 2)
    // Десятичный разделитель: запятая в ru/uk/de, точка в остальных.
    val sep = if (lang == AppLanguage.RU || lang == AppLanguage.UK || lang == AppLanguage.DE) "," else "."
    val num = if (half % 2 == 0) "${half / 2}" else "${half / 2}${sep}5"
    return when (lang) {
        AppLanguage.RU -> "$num ч"
        AppLanguage.UK -> "$num год"
        AppLanguage.EN -> "$num h"
        AppLanguage.DE -> "$num Std."
        AppLanguage.JA -> "${num}時間"
        AppLanguage.AR -> "$num س"
        AppLanguage.HE -> "$num שע׳"
    }
}

/** Таймер для главной карточки: «3:23:47», а меньше часа — «45:10». */
internal fun heroCountdown(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** Совет «что сделать сейчас»: короткий заголовок в цвете акцента и одна-две строки пояснения. */
@Composable
private fun TipColumn(tip: HeroTip, modifier: Modifier = Modifier) {
    // Новый совет плавно проявляется и чуть всплывает снизу — видно, что подсказка сменилась.
    AnimatedContent(
        targetState = tip,
        modifier = modifier.animateContentSize(),
        transitionSpec = {
            (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 5 }) togetherWith fadeOut(tween(140))
        },
        label = "heroTip"
    ) { shown ->
        TipContent(shown)
    }
}

/**
 * Таймер главной: 46sp, если помещается, иначе мельче (до 26sp) — по реальной ширине колонки.
 * Размер пересчитывается только при смене ширины или числа символов, а не каждую секунду.
 */
@Composable
private fun FitCountdownText(text: String, color: Color) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxPx = constraints.maxWidth
        fun style(size: Float) = TextStyle(
            fontFamily = FixelFamily,
            fontSize = size.sp,
            lineHeight = (size * 1.09f).sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1).sp
        )
        val size = remember(maxPx, text.length, density.fontScale) {
            // Цифры одинаковой ширины — размер не дёргается посекундно.
            var s = 46f
            while (s > 26f && steadyWidth(measurer, text, style(s)) > maxPx) s -= 2f
            s
        }
        SteadyDigits(text, color, style(size))
    }
}

/** «🏠 Вдома за датчиком: світло є · з 18:02» — реальный свет дома, а не только по графику. */
@Composable
private fun HomeSensorRow(state: SensorState?) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    fun hm(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(KYIV_ZONE).let { "%02d:%02d".format(it.hour, it.minute) }
    val stale = state?.isStale() == true
    val color = when {
        state == null || stale -> c.textSecondary
        state.powerOn -> c.ok
        else -> c.danger
    }
    val text = when {
        state == null -> lang.tr("Дома по датчику: проверяем…", "Вдома за датчиком: перевіряємо…", "Home sensor: checking…")
        stale -> lang.tr("Датчик дома не на связи с ${hm(state.lastSeenMs)}", "Датчик удома не на зв'язку з ${hm(state.lastSeenMs)}", "Home sensor offline since ${hm(state.lastSeenMs)}")
        state.powerOn -> lang.tr("Дома по датчику: свет есть · с ${hm(state.sinceMs)}", "Вдома за датчиком: світло є · з ${hm(state.sinceMs)}", "Home sensor: power on · since ${hm(state.sinceMs)}")
        else -> lang.tr("Дома по датчику: света нет · с ${hm(state.sinceMs)}", "Вдома за датчиком: світла немає · з ${hm(state.sinceMs)}", "Home sensor: no power · since ${hm(state.sinceMs)}")
    }
    // Вторая строка: заряд датчика (⚡ — заряжается, 🔋 — от батареи) и когда он последний раз был на связи.
    val detail = state?.let { s ->
        val battery = s.battery?.let { b -> (if (s.powerOn && !stale) "⚡ " else "🔋 ") + "$b%" }
        val seen = if (stale) {
            s.battery?.let { lang.tr("последний заряд", "останній заряд", "last charge") }
        } else {
            lang.tr("на связи в ${hm(s.lastSeenMs)}", "на зв'язку о ${hm(s.lastSeenMs)}", "seen at ${hm(s.lastSeenMs)}")
        }
        when {
            s.batteryLow && !stale -> "$battery — " + lang.tr("датчик скоро разрядится", "датчик скоро розрядиться", "sensor battery is low")
            stale -> listOfNotNull(seen, s.battery?.let { "$it%" }).joinToString(" ")
            else -> listOfNotNull(battery, seen).joinToString(" · ")
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(RitmIcon.HOUSE, color, Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(text, color = if (state == null || stale) c.textSecondary else c.textPrimary, fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold)
            if (!detail.isNullOrBlank()) {
                Text(detail, color = if (state?.batteryLow == true && !stale) c.warning else c.textSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun TipContent(tip: HeroTip) {
    val c = LocalRitmColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Заголовок по возможности в одну строку: шрифт уменьшается до 9sp по реальной ширине.
            // Если и так не влезает (узкий экран, крупный системный шрифт) — перенос по словам, без «…».
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
                val maxPx = constraints.maxWidth
                fun style(size: Float) = TextStyle(fontFamily = FixelFamily, fontSize = size.sp, lineHeight = (size + 3f).sp, fontWeight = FontWeight.Bold)
                val size = remember(tip.title, maxPx) {
                    var s = 13f
                    while (s > 9f && measurer.measure(tip.title, style(s)).size.width > maxPx) s -= 0.5f
                    s
                }
                Text(tip.title, color = c.textPrimary, maxLines = 2, style = style(size))
            }
        }
        Text(tip.text, color = c.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
    }
}

/**
 * «Как у вас сейчас?» + две кнопки. После отметки — что она значит относительно графика
 * («Свет дали на 20 мин раньше графика»). Отметки остаются на телефоне.
 */
@Composable
private fun ReportRow(recentReport: PowerReport?, onReport: (SlotState) -> Unit) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            lang.tr("Как у вас сейчас?", "Як у вас зараз?", "What's it like now?", "Wie ist es bei dir?",
                "今の状況は？", "ما الوضع لديك الآن؟", "מה המצב אצלכם?"),
            color = c.textSecondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        ReportButton(
            lang.tr("Свет есть", "Є світло", "Power on", "Strom da", "通電", "متوفرة", "יש חשמל"),
            c.ok, recentReport?.state == SlotState.ON
        ) { onReport(SlotState.ON) }
        Spacer(Modifier.width(6.dp))
        ReportButton(
            lang.tr("Нет", "Немає", "Off", "Kein", "停電", "مقطوعة", "אין"),
            c.danger, recentReport?.state == SlotState.OUT
        ) { onReport(SlotState.OUT) }
    }
    if (recentReport != null) {
        val time = java.time.Instant.ofEpochMilli(recentReport.atMs).atZone(KYIV_ZONE)
        val hhmm = "%02d:%02d".format(time.hour, time.minute)
        Spacer(Modifier.height(6.dp))
        Text(
            "$hhmm · " + UserReports.describe(recentReport, strings),
            color = if (recentReport.kind == ReportKind.MATCH) c.textSecondary else c.textPrimary.copy(alpha = 0.85f),
            fontSize = 13.sp
        )
    }
}

@Composable
private fun ReportButton(text: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .livePress(shape, onClick, rim = false)
            .background(if (selected) color.copy(alpha = 0.18f) else ritmTint(0.06f))
            .border(1.dp, if (selected) color.copy(alpha = 0.5f) else Color.Transparent, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, color = if (selected) color else c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Плашка статуса: пульсирующая точка и подпись в цвете состояния. */
@Composable
private fun StatePill(text: String, color: Color) {
    val pulse = rememberInfiniteTransition(label = "statePulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "statePulseAlpha"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(8.dp)
                .graphicsLayer { alpha = dotAlpha }
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * День одной гладкой полосой: отрезки состояний вместо 48 кубиков,
 * прошедшая часть приглушена, «сейчас» — точка с обводкой.
 */
@Composable
private fun HeroDayBar(runs: List<OutageInterval>, now: LocalTime, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    val ink = ritmInkColor()
    val nowFraction = (now.toSecondOfDay() / 86_400f).coerceIn(0f, 1f)
    Canvas(modifier) {
        val h = size.height
        val gap = 3.dp.toPx()
        val radius = CornerRadius(h / 2f, h / 2f)
        val nowX = size.width * nowFraction
        for (run in runs) {
            val color = when (run.state) {
                SlotState.ON -> c.ok
                SlotState.OUT -> c.danger
                SlotState.MAYBE -> c.warning
            }
            val left = size.width * run.startSlot / SLOTS_PER_DAY + if (run.startSlot > 0) gap / 2f else 0f
            val right = size.width * run.endSlot / SLOTS_PER_DAY - if (run.endSlot < SLOTS_PER_DAY) gap / 2f else 0f
            if (right <= left) continue
            // Прошедшее — тусклее, будущее — ярко.
            val pastRight = nowX.coerceIn(left, right)
            if (pastRight > left) {
                drawRoundRect(c.muted(color), Offset(left, 0f), Size(right - left, h), radius)
            }
            if (right > pastRight) {
                clipRect(left = pastRight) {
                    drawRoundRect(color, Offset(left, 0f), Size(right - left, h), radius)
                }
            }
        }
        // «Сейчас» — тонкая черта, как на вкладке «Свет»: одинаково аккуратно в светлой и тёмной теме.
        val over = 5.dp.toPx()
        drawLine(ink, Offset(nowX, -over), Offset(nowX, h + over), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** Итог дня: цветная точка и текст. */
@Composable
private fun StatChip(color: Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, color = LocalRitmColors.current.textPrimary, fontSize = 13.sp, maxLines = 1)
    }
}



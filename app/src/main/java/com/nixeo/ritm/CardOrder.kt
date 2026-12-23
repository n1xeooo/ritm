package com.nixeo.ritm

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** Где переставляются плитки: карточки главной, карточки «Міста» и квадраты «Полтава зараз». */
enum class OrderArea(val prefKey: String, val defaults: List<String>) {
    HOME("order_home", listOf("hero", "city_now", "currency")),
    CITY("order_city", listOf("alert", "services", "grid", "transport", "cinema")),
    NOW("order_now", listOf("weather", "air", "alert", "transport"));

    fun title(lang: AppLanguage): String = when (this) {
        HOME -> lang.tr("Главная", "Головна")
        CITY -> lang.tr("Полтава", "Полтава")
        NOW -> lang.tr("Плитки «Полтава сейчас»", "Плитки «Полтава зараз»")
    }

    fun label(id: String, lang: AppLanguage): String = when (this) {
        HOME -> when (id) {
            "hero" -> lang.tr("Свет сейчас и таймер", "Світло зараз і таймер")
            "city_now" -> lang.tr("Полтава сейчас", "Полтава зараз")
            else -> lang.tr("Курсы валют", "Курси валют")
        }
        CITY -> when (id) {
            "alert" -> lang.tr("Тревога и укрытия", "Тривога й укриття")
            "services" -> lang.tr("Город под рукой", "Місто під рукою")
            "grid" -> lang.tr("Укрэнерго", "Укренерго")
            "places" -> lang.tr("Свет в моих местах", "Світло в моїх місцях")
            "transport" -> lang.tr("Транспорт", "Транспорт")
            "shelters" -> lang.tr("Укрытия", "Укриття")
            else -> lang.tr("Кино", "Кіно")
        }
        NOW -> when (id) {
            "weather" -> lang.tr("Погода", "Погода")
            "air" -> lang.tr("Воздух", "Повітря")
            "alert" -> lang.tr("Тревога", "Тривога")
            else -> lang.tr("Транспорт", "Транспорт")
        }
    }

    fun icon(id: String): RitmIcon = when (id) {
        "hero" -> RitmIcon.CLOCK
        "city_now", "places" -> RitmIcon.PIN
        "currency" -> RitmIcon.CHART
        "alert" -> RitmIcon.WARNING
        "services" -> RitmIcon.GRID
        "grid" -> RitmIcon.BULB
        "transport" -> RitmIcon.BUS
        "shelters" -> RitmIcon.HOUSE
        "cinema" -> RitmIcon.FILM
        "weather" -> RitmIcon.MOON
        "air" -> RitmIcon.DROP
        else -> RitmIcon.STAR
    }
}

object CardOrder {
    /** Сохранённый порядок, дополненный тем, чего в нём нет (новые плитки — на своё место в конце). */
    fun normalize(area: OrderArea, saved: List<String>): List<String> {
        val known = saved.filter { it in area.defaults }.distinct()
        return known + area.defaults.filterNot { it in known }
    }

    fun load(storage: RitmStorage, area: OrderArea): List<String> =
        normalize(area, storage.prefs.getString(area.prefKey, null).orEmpty().split(',').filter { it.isNotBlank() })

    fun save(storage: RitmStorage, area: OrderArea, order: List<String>) {
        storage.prefs.edit().putString(area.prefKey, order.joinToString(",")).apply()
    }

    fun loadHidden(storage: RitmStorage, area: OrderArea): Set<String> =
        cleanHidden(area, storage.prefs.getString(area.prefKey + "_hidden", null).orEmpty().split(','))

    /** Только известные плитки и только те, что можно прятать: иначе экран мог бы остаться пустым. */
    internal fun cleanHidden(area: OrderArea, saved: List<String>): Set<String> =
        saved.fold(emptySet()) { done, id -> if (id in area.defaults && canHide(area, id, done)) done + id else done }

    fun saveHidden(storage: RitmStorage, area: OrderArea, hidden: Set<String>) {
        storage.prefs.edit().putString(area.prefKey + "_hidden", hidden.joinToString(",")).apply()
    }

    /** Карточку света не прячем (с неё открывается график), последнюю видимую — тоже. */
    fun canHide(area: OrderArea, id: String, hidden: Set<String>): Boolean =
        !(area == OrderArea.HOME && id == "hero") && (area.defaults - hidden - id).isNotEmpty()

    /** Сдвинуть плитку на [delta] позиций (−1 — выше, +1 — ниже). */
    fun move(order: List<String>, id: String, delta: Int): List<String> {
        val from = order.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in order.indices) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
}

/**
 * Режим «Порядок плиток» прямо на вкладке: карточки сворачиваются в компактные плашки,
 * их можно взять пальцем и перетащить. На главной — ещё и плитки «Полтава зараз» сеткой 2×2.
 */
@Composable
fun CardOrderEditor(vm: RitmViewModel, area: OrderArea, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            lang.tr("Перетащите плитку, чтобы поменять порядок. Глаз прячет плитку и возвращает её. Затем нажмите ✓ вверху.",
                "Перетягніть плитку, щоб змінити порядок. Око ховає плитку й повертає її. Потім натисніть ✓ угорі."),
            color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp
        )
        OrderSection(vm, area, columns = 1, itemHeight = 54.dp)
        if (area == OrderArea.HOME) OrderSection(vm, OrderArea.NOW, columns = 2, itemHeight = 64.dp)
    }
}

@Composable
private fun OrderSection(vm: RitmViewModel, area: OrderArea, columns: Int, itemHeight: Dp) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val order = vm.cardOrder(area)
    val hidden = vm.hiddenCards(area)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(area.title(lang), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f))
            if (order != area.defaults || hidden.isNotEmpty()) {
                Text(
                    lang.tr("Сбросить", "Скинути"), color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.livePress(RoundedCornerShape(8.dp), { vm.resetCardOrder(area) }, rim = false)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        ReorderGrid(
            items = order,
            columns = columns,
            itemHeight = itemHeight,
            onOrderChange = { vm.setCardOrder(area, it) }
        ) { id, lifted ->
            CompactTile(
                area.icon(id), area.label(id, lang), lifted, compact = columns > 1, hidden = id in hidden,
                onToggle = if (id in hidden || CardOrder.canHide(area, id, hidden)) ({ vm.toggleCard(area, id) }) else null
            )
        }
    }
}

/**
 * Сетка, которую можно переставлять пальцем: плашка следует за пальцем, остальные плавно
 * разъезжаются, лёгкая вибрация при подъёме и при каждом обмене местами.
 */
@Composable
private fun ReorderGrid(
    items: List<String>,
    columns: Int,
    itemHeight: Dp,
    onOrderChange: (List<String>) -> Unit,
    content: @Composable (id: String, lifted: Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val gap = 8.dp
    // Пока тянем — порядок живёт здесь; после отпускания уходит в настройки.
    var order by remember { mutableStateOf(items) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    if (dragging == null && order != items) order = items

    val rows = (items.size + columns - 1) / columns
    BoxWithConstraints(Modifier.fillMaxWidth().height(itemHeight * rows + gap * (rows - 1).coerceAtLeast(0))) {
        val cellW = (maxWidth - gap * (columns - 1)) / columns
        val cellWPx = with(density) { cellW.toPx() }
        val cellHPx = with(density) { itemHeight.toPx() }
        val gapPx = with(density) { gap.toPx() }
        fun slot(i: Int) = Offset((i % columns) * (cellWPx + gapPx), (i / columns) * (cellHPx + gapPx))
        fun indexAt(center: Offset): Int {
            val col = (center.x / (cellWPx + gapPx)).toInt().coerceIn(0, columns - 1)
            val row = (center.y / (cellHPx + gapPx)).toInt().coerceIn(0, rows - 1)
            return (row * columns + col).coerceIn(0, order.lastIndex)
        }

        order.forEach { id ->
            key(id) {
                val isDragged = dragging == id
                val target = slot(order.indexOf(id))
                val x by animateFloatAsState(target.x, spring(stiffness = Spring.StiffnessMediumLow), label = "tileX")
                val y by animateFloatAsState(target.y, spring(stiffness = Spring.StiffnessMediumLow), label = "tileY")
                val lift by animateFloatAsState(if (isDragged) 1f else 0f, label = "tileLift")
                Box(
                    Modifier
                        .offset {
                            if (isDragged) IntOffset(dragPos.x.roundToInt(), dragPos.y.roundToInt())
                            else IntOffset(x.roundToInt(), y.roundToInt())
                        }
                        .size(cellW, itemHeight)
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer { scaleX = 1f + 0.04f * lift; scaleY = 1f + 0.04f * lift }
                        .pointerInput(id) {
                            detectDragGestures(
                                onDragStart = {
                                    dragging = id
                                    dragPos = slot(order.indexOf(id))
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragPos += amount
                                    val to = indexAt(dragPos + Offset(cellWPx / 2, cellHPx / 2))
                                    val from = order.indexOf(id)
                                    if (to != from) {
                                        order = order.toMutableList().apply { add(to, removeAt(from)) }
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDragEnd = {
                                    dragging = null
                                    onOrderChange(order)
                                },
                                onDragCancel = {
                                    dragging = null
                                    onOrderChange(order)
                                }
                            )
                        }
                ) {
                    content(id, isDragged)
                }
            }
        }
    }
}

/** Компактная плашка карточки: значок, название и «ручка» ≡ — видно, что её можно тянуть. */
@Composable
private fun CompactTile(icon: RitmIcon, label: String, lifted: Boolean, compact: Boolean, hidden: Boolean, onToggle: (() -> Unit)?) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val dim = if (hidden) 0.45f else 1f
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxSize()
            .shadow(if (lifted) 10.dp else 0.dp, shape)
            .clip(shape)
            .background(if (lifted) c.accent.copy(alpha = 0.16f) else ritmTint(0.07f))
            .border(1.dp, if (lifted) c.accent.copy(alpha = 0.7f) else ritmTint(0.10f), shape)
            .padding(start = 12.dp, end = if (compact) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(icon, if (lifted) c.accent else c.textSecondary.copy(alpha = dim), Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            label, color = c.textPrimary.copy(alpha = dim), fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.Medium,
            maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
        )
        if (onToggle != null) {
            val what = if (hidden) lang.tr("Показать «$label»", "Показати «$label»") else lang.tr("Спрятать «$label»", "Сховати «$label»")
            Box(
                Modifier.size(40.dp).livePress(RoundedCornerShape(50), onToggle, rim = false),
                contentAlignment = Alignment.Center
            ) {
                RitmIconView(if (hidden) RitmIcon.EYE_OFF else RitmIcon.EYE, if (hidden) c.textSecondary else c.accent, Modifier.size(20.dp), what)
            }
        }
        // В узкой плитке места под «ручку» нет — тянуть можно за саму плитку.
        if (!compact) {
            Spacer(Modifier.width(6.dp))
            DragHandle(if (lifted) c.accent else c.textSecondary.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun DragHandle(color: androidx.compose.ui.graphics.Color) {
    Canvas(Modifier.size(width = 16.dp, height = 12.dp)) {
        val w = size.width
        listOf(0.1f, 0.5f, 0.9f).forEach { f ->
            val y = size.height * f
            drawLine(color, Offset(0f, y), Offset(w, y), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

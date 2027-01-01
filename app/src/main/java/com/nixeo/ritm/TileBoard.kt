package com.nixeo.ritm

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** Где стоят плитки: своя высота у каждой, [columns] в ряд. Чистая математика — без экрана. */
internal object TileLayout {
    fun slots(order: List<String>, heights: Map<String, Int>, columns: Int, cellWidth: Int, gap: Int): Map<String, Offset> {
        val out = HashMap<String, Offset>()
        var y = 0
        order.chunked(columns).forEach { row ->
            row.forEachIndexed { i, id -> out[id] = Offset((i * (cellWidth + gap)).toFloat(), y.toFloat()) }
            y += row.maxOf { heights[it] ?: 0 } + gap
        }
        return out
    }

    /** Новый порядок, когда плитку [id] держат левым верхним углом в точке [at]. */
    fun reorder(order: List<String>, id: String, at: Offset, heights: Map<String, Int>, columns: Int, cellWidth: Int, gap: Int): List<String> {
        val from = order.indexOf(id)
        if (from < 0) return order
        if (columns > 1) {
            val slots = slots(order, heights, columns, cellWidth, gap)
            val to = order.indices.minByOrNull { (slots.getValue(order[it]) - at).getDistanceSquared() } ?: from
            return if (to == from) order else order.toMutableList().apply { add(to, removeAt(from)) }
        }
        // В один столбик: меняемся, когда край плитки перешёл середину соседа, — разные высоты не «дребезжат».
        var now = order
        while (true) {
            val slots = slots(now, heights, 1, cellWidth, gap)
            val i = now.indexOf(id)
            val height = heights[id] ?: 0
            fun middle(k: Int) = slots.getValue(now[k]).y + (heights[now[k]] ?: 0) / 2f
            val to = when {
                i < now.lastIndex && at.y + height > middle(i + 1) -> i + 1
                i > 0 && at.y < middle(i - 1) -> i - 1
                else -> return now
            }
            val next = now.toMutableList().apply { add(to, removeAt(i)) }
            if (next == order) return order
            now = next
        }
    }
}

@Stable
private class BoardState(initial: List<String>) {
    var order by mutableStateOf(initial)
    var dragging by mutableStateOf<String?>(null)
    /** Где сейчас левый верхний угол плитки, которую держат. */
    var held by mutableStateOf(Offset.Zero)
    /** Сдвиги плиток, которые ещё доезжают до своего места. */
    val shifts = HashMap<String, androidx.compose.runtime.MutableState<Offset>>()
    var clock by mutableFloatStateOf(0f)
    val heights = HashMap<String, Int>()
    var cellWidth = 0
    var gap = 0
    var columns = 1
    var top = 0f

    fun shift(id: String) = shifts.getOrPut(id) { mutableStateOf(Offset.Zero) }
    fun slots(of: List<String> = order) = TileLayout.slots(of, heights, columns, cellWidth, gap)

    /** Меняет порядок, а плитки плавно съезжаются со старых мест на новые. */
    fun rearrange(next: List<String>) {
        if (next == order) return
        val before = slots()
        val after = slots(next)
        next.forEach { id ->
            val a = before[id]
            if (a != null && id != dragging && id in heights) shift(id).value += a - after.getValue(id)
        }
        order = next
    }

    fun follow() = dragging?.let { rearrange(TileLayout.reorder(order, it, held, heights, columns, cellWidth, gap)) }

    fun settle(dt: Float) {
        val keep = exp(-dt * 13f)
        shifts.values.forEach { s ->
            if (s.value != Offset.Zero) s.value = (s.value * keep).let { if (it.getDistance() < 0.5f) Offset.Zero else it }
        }
    }
}

/**
 * Правка плиток: настоящие карточки чуть меньше обычного и дрожат. За кнопку справа вверху плитку
 * перетаскивают, крестик слева вверху её прячет. Нажатия внутри самих карточек в это время не работают.
 */
@Composable
fun TileBoard(
    ids: List<String>,
    label: (String) -> String,
    onOrder: (List<String>) -> Unit,
    canHide: (String) -> Boolean,
    onHide: (String) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 1,
    /** Прокрутка экрана, когда плитку подвели к краю; возвращает, на сколько прокрутилось. */
    scrollBy: (Float) -> Float = { 0f },
    /** Плитка, внутри которой своя доска: её нажатия не перекрываем. */
    nested: (String) -> Boolean = { false },
    tile: @Composable (String) -> Unit
) {
    val lang = LocalRitmStrings.current.lang
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val view = LocalView.current
    val state = remember { BoardState(ids) }
    val currentIds by rememberUpdatedState(ids)
    val currentOnOrder by rememberUpdatedState(onOrder)
    val currentScroll by rememberUpdatedState(scrollBy)
    // Анимации выключены в системе — плитки не дрожат, но двигаются.
    val calm = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    LaunchedEffect(ids) { if (state.dragging == null) state.rearrange(ids) }
    LaunchedEffect(Unit) {
        var last = 0L
        val edge = with(density) { 130.dp.toPx() }
        while (true) withFrameNanos { now ->
            val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            state.clock += dt
            state.settle(dt)
            val id = state.dragging
            if (id != null) {
                // У края экрана страница едет сама, плитка остаётся под пальцем (кнопка — у её верха).
                val y = state.top + state.held.y
                val speed = when {
                    y < edge -> (y - edge) / edge
                    y > view.height - edge * 1.4f -> (y - (view.height - edge * 1.4f)) / edge
                    else -> 0f
                }.coerceIn(-1f, 1f)
                if (speed != 0f) {
                    val moved = currentScroll(speed * dt * edge * 5f)
                    if (moved != 0f) { state.held += Offset(0f, moved); state.follow() }
                }
            }
        }
    }

    Layout(
        modifier = modifier.fillMaxWidth().onGloballyPositioned { state.top = it.positionInRoot().y },
        content = {
            // Порядок в разметке постоянный, а место задаёт раскладка: иначе перетаскивание прервалось бы.
            ids.sorted().forEach { id ->
                key(id) {
                    val held = state.dragging == id
                    val phase = remember { (id.hashCode() and 0xff) / 40f }
                    Box(
                        Modifier.layoutId(id).graphicsLayer {
                            val t = state.clock
                            val ease = 1f - (1f - (t / 0.3f).coerceAtMost(1f)).let { it * it * it }
                            val s = if (held) 1.02f else 1f - SHRINK * ease
                            scaleX = s
                            scaleY = s
                            // Широкая карточка качается слабее, чтобы её края не прыгали.
                            if (!held && !calm) rotationZ = ease * (if (columns > 1) 1.1f else 0.55f) * sin(t * 2f * PI.toFloat() / 0.42f + phase)
                        }
                    ) {
                        val name = label(id)
                        Box(if (nested(id)) Modifier else Modifier.clearAndSetSemantics { contentDescription = name }) { tile(id) }
                        if (!nested(id)) Box(Modifier.matchParentSize().pointerInput(Unit) {})
                        if (canHide(id)) CornerButton(
                            RitmIcon.CROSS, lang.tr("Спрятать «$name»", "Сховати «$name»", "Hide “$name”"), small = true,
                            Modifier.align(Alignment.TopStart).offset(if (columns > 1) (-16).dp else (-10).dp, if (columns > 1) (-17).dp else (-12).dp)
                                .pointerInput(id) { detectTap { onHide(id) } }
                        ) { onHide(id) }
                        CornerButton(
                            RitmIcon.MOVE, lang.tr("Перетащить «$name»", "Перетягнути «$name»", "Drag “$name”"), small = columns > 1,
                            Modifier.align(Alignment.TopEnd).offset(10.dp, (-12).dp)
                                .semantics {
                                    fun step(d: Int): Boolean {
                                        val next = CardOrder.move(state.order, id, d)
                                        if (next == state.order) return false
                                        state.rearrange(next); currentOnOrder(next)
                                        return true
                                    }
                                    customActions = listOf(
                                        CustomAccessibilityAction(lang.tr("Раньше", "Раніше", "Earlier")) { step(-1) },
                                        CustomAccessibilityAction(lang.tr("Позже", "Пізніше", "Later")) { step(1) }
                                    )
                                }
                                .pointerInput(id) {
                                    fun drop() {
                                        if (state.dragging != id) return
                                        state.shift(id).value = state.held - (state.slots()[id] ?: state.held)
                                        state.dragging = null
                                        currentOnOrder(state.order)
                                    }
                                    detectDragGestures(
                                        onDragStart = {
                                            if (state.dragging == null) {
                                                state.held = (state.slots()[id] ?: Offset.Zero) + state.shift(id).value
                                                state.shift(id).value = Offset.Zero
                                                state.dragging = id
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            if (state.dragging == id) {
                                                state.held += amount
                                                val was = state.order
                                                state.follow()
                                                if (was != state.order) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        },
                                        onDragEnd = ::drop,
                                        onDragCancel = ::drop
                                    )
                                }
                        )
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val gap = 14.dp.roundToPx()
        val cell = (constraints.maxWidth - gap * (columns - 1)) / columns
        state.gap = gap
        state.columns = columns
        state.cellWidth = cell
        val tiles = measurables.associate { it.layoutId as String to it.measure(Constraints.fixedWidth(cell)) }
        tiles.forEach { (id, p) -> state.heights[id] = p.height }
        val order = state.order.filter { it in tiles } + currentIds.filterNot { it in state.order }
        val slots = state.slots(order)
        val bottom = order.maxOfOrNull { slots.getValue(it).y.roundToInt() + tiles.getValue(it).height } ?: 0
        layout(constraints.maxWidth, bottom) {
            tiles.forEach { (id, p) ->
                val held = state.dragging == id
                val at = if (held) state.held else (slots[id] ?: Offset.Zero) + state.shift(id).value
                p.place(at.x.roundToInt(), at.y.roundToInt(), if (held) 1f else 0f)
            }
        }
    }
}

private const val SHRINK = 0.05f

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectTap(onTap: () -> Unit) =
    detectTapGestures(onTap = { onTap() })

/** Круглая кнопка в углу плитки. */
@Composable
private fun CornerButton(icon: RitmIcon, spoken: String, small: Boolean, modifier: Modifier, action: (() -> Unit)? = null) {
    val c = LocalRitmColors.current
    val move = icon == RitmIcon.MOVE
    // Область касания больше самого кружка.
    Box(
        modifier.size(if (small) 40.dp else 48.dp).semantics {
            contentDescription = spoken
            if (action != null) onClick { action(); true }
        },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(if (move) (if (small) 30.dp else 38.dp) else 26.dp)
                .shadow(6.dp, CircleShape)
                .background(if (move) c.accent else if (c.light) Color.White else Color(0xFF243244), CircleShape)
                .border(1.dp, if (move) Color.Transparent else ritmTint(0.2f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            RitmIconView(icon, if (move) c.onAccent else c.textPrimary, Modifier.size(if (move) (if (small) 18.dp else 22.dp) else 14.dp))
        }
    }
}

/** Правка целой вкладки: пояснение, спрятанные плитки и сама доска. */
@Composable
fun AreaBoard(vm: RitmViewModel, area: OrderArea, scrollBy: (Float) -> Float, tile: @Composable (String) -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val areas = if (area == OrderArea.HOME) listOf(OrderArea.HOME, OrderArea.NOW) else listOf(area)
    val hidden = areas.flatMap { a -> vm.cardOrder(a).filter { it in vm.hiddenCards(a) }.map { a to it } }
    val changed = hidden.isNotEmpty() || areas.any { vm.cardOrder(it) != it.defaults }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                lang.tr("Тяните плитку за кнопку справа вверху. Крестик прячет её.", "Тягніть плитку за кнопку праворуч угорі. Хрестик ховає її.", "Drag a tile by the button at the top right. The cross hides it."),
                color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f)
            )
            if (changed) {
                Spacer(Modifier.width(10.dp))
                Chip(lang.tr("Сбросить", "Скинути", "Reset"), false, { areas.forEach(vm::resetCardOrder) })
            }
        }
        if (hidden.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            ChipScroll {
                hidden.forEach { (a, id) -> Chip("+ " + a.label(id, lang), false, { vm.toggleCard(a, id) }) }
            }
        }
        Spacer(Modifier.height(14.dp))
        TilesOf(vm, area, 1, scrollBy, nested = { it == "city_now" }, tile)
        Spacer(Modifier.height(16.dp))
    }
}

/** Доска одной области: видимые плитки, а спрятанные остаются в конце порядка. */
@Composable
fun TilesOf(
    vm: RitmViewModel, area: OrderArea, columns: Int, scrollBy: (Float) -> Float,
    nested: (String) -> Boolean = { false }, tile: @Composable (String) -> Unit
) {
    val lang = LocalRitmStrings.current.lang
    val hidden = vm.hiddenCards(area)
    TileBoard(
        ids = vm.visibleCards(area), label = { area.label(it, lang) }, columns = columns, scrollBy = scrollBy, nested = nested,
        onOrder = { vm.setCardOrder(area, it + hidden) },
        canHide = { CardOrder.canHide(area, it, hidden) }, onHide = { vm.toggleCard(area, it) }, tile = tile
    )
}

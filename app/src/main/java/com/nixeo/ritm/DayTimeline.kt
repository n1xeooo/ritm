package com.nixeo.ritm

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Полоса суток: сплошная лента со скруглёнными концами, отрезки света и без света,
 * белая точка текущего времени с подписью и интерактивный просмотр любого 30-мин слота.
 */
@Composable
fun DayTimeline(
    slots: List<SlotState>,
    nowSlot: Int?,
    nowLabel: String?,
    modifier: Modifier = Modifier,
    interactive: Boolean = true
) {
    // Ось времени всегда слева направо, даже в арабском и иврите: 00 слева, 24 справа.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        DayTimelineLtr(slots, nowSlot, nowLabel, modifier, interactive)
    }
}

@Composable
private fun DayTimelineLtr(
    slots: List<SlotState>,
    nowSlot: Int?,
    nowLabel: String?,
    modifier: Modifier,
    interactive: Boolean
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val safeSlots = remember(slots) { normalizeSlots(slots) }
    val runs = remember(safeSlots) { runsOf(safeSlots) }
    // Отключение — тем же красным, что в легенде, на главной и в списке интервалов.
    val offColor = c.danger
    var inspectedSlot by remember(safeSlots) { mutableStateOf<Int?>(null) }

    fun colorOf(state: SlotState): Color = when (state) {
        SlotState.ON -> c.ok
        SlotState.OUT -> offColor
        SlotState.MAYBE -> c.warning
    }

    // Ровная шкала через 6 часов: точные времена переключений — в списке интервалов и по касанию.
    val marks = remember { (0..4).map { i -> i / 4f to "%02d".format(i * 6) } }

    val density = LocalDensity.current

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val totalW = maxWidth
        val activeSlot = inspectedSlot ?: nowSlot
        val markerFrac = activeSlot?.let { (it + 0.5f) / SLOTS_PER_DAY }

        val badgeText: String?
        val badgeDot: Color
        if (inspectedSlot != null) {
            val s = inspectedSlot!!
            val st = safeSlots[s]
            badgeText = "${timeRange(slotToTime(s), slotToTime(s + 1))} · ${strings.mid(strings.stateLabel(st))}"
            badgeDot = colorOf(st)
        } else if (nowSlot != null && nowLabel != null) {
            badgeText = nowLabel
            badgeDot = colorOf(safeSlots[nowSlot])
        } else {
            badgeText = null
            badgeDot = c.ok
        }

        Column {
            // Подпись над маркером: спокойная нейтральная плашка с цветной точкой состояния.
            Box(Modifier.fillMaxWidth().height(24.dp)) {
                if (markerFrac != null && badgeText != null) {
                    val estBadgeWidthDp = if (inspectedSlot != null) 176.dp else 96.dp
                    val leftDp = (totalW * markerFrac - estBadgeWidthDp / 2f)
                        .coerceIn(0.dp, (totalW - estBadgeWidthDp).coerceAtLeast(0.dp))
                    val leftPx = with(density) { leftDp.roundToPx() }
                    Row(
                        modifier = Modifier
                            .offset { IntOffset(leftPx, 0) }
                            .clip(RoundedCornerShape(50))
                            .background(ritmTint(0.12f))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(badgeDot))
                        Text(
                            text = badgeText,
                            color = c.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            val interactionMod = if (interactive) {
                Modifier
                    .pointerInput(safeSlots) {
                        detectTapGestures { offset ->
                            if (size.width <= 0) return@detectTapGestures
                            val tapped = ((offset.x / size.width) * SLOTS_PER_DAY)
                                .toInt()
                                .coerceIn(0, SLOTS_PER_DAY - 1)
                            inspectedSlot = if (inspectedSlot == tapped) null else tapped
                        }
                    }
                    .pointerInput(safeSlots) {
                        detectHorizontalDragGestures(
                            onDragEnd = { inspectedSlot = null },
                            onDragCancel = { inspectedSlot = null }
                        ) { change, _ ->
                            if (size.width <= 0) return@detectHorizontalDragGestures
                            val dragged = ((change.position.x / size.width) * SLOTS_PER_DAY)
                                .toInt()
                                .coerceIn(0, SLOTS_PER_DAY - 1)
                            inspectedSlot = dragged
                        }
                    }
            } else {
                Modifier
            }

            val inkColor = ritmInkColor()
            // Высота области касания больше самой ленты: по тонкой полосе удобно водить пальцем.
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .then(interactionMod)
            ) {
                val w = size.width
                val barH = 12.dp.toPx()
                val top = (size.height - barH) / 2f
                val radius = CornerRadius(barH / 2f, barH / 2f)
                val gap = 3.dp.toPx()
                val nowX = nowSlot?.let { (it + 0.5f) * w / SLOTS_PER_DAY }

                // Каждый отрезок — отдельная «таблетка»; прошедшая часть дня приглушена.
                runs.forEach { run ->
                    val left = run.startSlot * w / SLOTS_PER_DAY + if (run.startSlot > 0) gap / 2f else 0f
                    val right = run.endSlot * w / SLOTS_PER_DAY - if (run.endSlot < SLOTS_PER_DAY) gap / 2f else 0f
                    if (right <= left) return@forEach
                    val color = colorOf(run.state)
                    val pastRight = nowX?.coerceIn(left, right) ?: left
                    val segment = Path().apply {
                        addRoundRect(RoundRect(left, top, right, top + barH, radius))
                    }
                    clipPath(segment) {
                        if (pastRight > left) {
                            drawRect(c.muted(color), Offset(left, top), Size(pastRight - left, barH))
                        }
                        if (right > pastRight) {
                            drawRect(color, Offset(pastRight, top), Size(right - pastRight, barH))
                        }
                    }
                }

                // «Сейчас» — тонкая вертикальная черта выше и ниже ленты.
                if (nowX != null && inspectedSlot == null) {
                    drawLine(inkColor, Offset(nowX, 0f), Offset(nowX, size.height), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }

                inspectedSlot?.let { sel ->
                    val sx = (sel + 0.5f) * w / SLOTS_PER_DAY
                    drawLine(c.accent, Offset(sx, 0f), Offset(sx, size.height), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                }
            }

            Spacer(Modifier.height(4.dp))
            TimelineAxisLabels(marks = marks, color = c.textSecondary)
        }
    }
}

@Composable
private fun TimelineAxisLabels(marks: List<Pair<Float, String>>, color: Color) {
    Layout(
        content = {
            marks.forEach { (_, text) ->
                Text(text, color = color, fontSize = 10.sp, maxLines = 1)
            }
        }
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints()) }
        val totalWidth = constraints.maxWidth
        val height = (placeables.maxOfOrNull { it.height } ?: 0).coerceAtLeast(1)
        if (placeables.isEmpty()) return@Layout layout(totalWidth, height) {}

        val minGap = 6.dp.roundToPx()
        val xs = placeables.mapIndexed { i, placeable ->
            (marks[i].first * totalWidth - placeable.width / 2f).roundToInt()
                .coerceIn(0, (totalWidth - placeable.width).coerceAtLeast(0))
        }
        // «00:00» и «24:00» видны всегда; промежуточные — только если не налезают на соседей.
        val last = placeables.lastIndex
        val visible = mutableListOf(0)
        var occupiedRight = xs[0] + placeables[0].width
        for (i in 1 until last) {
            val clearOfLeft = xs[i] >= occupiedRight + minGap
            val clearOfEnd = xs[i] + placeables[i].width + minGap <= xs[last]
            if (clearOfLeft && clearOfEnd) {
                visible += i
                occupiedRight = xs[i] + placeables[i].width
            }
        }
        if (last > 0) visible += last

        layout(totalWidth, height) {
            visible.forEach { i -> placeables[i].placeRelative(xs[i], 0) }
        }
    }
}


package com.nixeo.ritm

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalTime

/*
 * Главная в стиле LGrow: «табло» с точечными цифрами, сегментная полоса дня,
 * бенто-плитки (что дальше, круговой индикатор часов со светом), совет и тепловая карта по часам.
 */

/** Цвет состояния в текущей палитре. */
@Composable
private fun stateTint(state: SlotState): Color {
    val c = LocalRitmColors.current
    return when (state) {
        SlotState.ON -> c.ok
        SlotState.OUT -> c.danger
        SlotState.MAYBE -> c.warning
    }
}

/** Свечение карточки «Зараз» — по состоянию: свет есть — синее, нет — розовое, возможно — оранжевое. */
private fun toneFor(state: SlotState) = when (state) {
    SlotState.ON -> CardTone.BLUE
    SlotState.OUT -> CardTone.SALMON
    SlotState.MAYBE -> CardTone.LIME
}

/**
 * Главная карточка «Зараз»: подпись-капс, состояние, большой точечный таймер,
 * сегментная полоса дня с отметкой «сейчас», легенда и белая кнопка графика.
 */
@Composable
fun PowerNowCard(
    modifier: Modifier,
    title: String,
    state: SlotState,
    countdown: String,
    caption: String,
    freshness: String,
    runs: List<OutageInterval>,
    now: LocalTime,
    onText: String,
    outText: String,
    staleText: String?,
    onRefresh: () -> Unit,
    onOpenSchedule: () -> Unit
) {
    val lang = LocalRitmStrings.current.lang
    GlassCard(modifier, radius = 28.dp, tone = toneFor(state)) {
        val c = LocalRitmColors.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(stateTint(state)))
            Spacer(Modifier.width(8.dp))
            CapsLabel(lang.tr("Сейчас", "Зараз"), Modifier.weight(1f))
            if (freshness.isNotBlank()) Text(freshness, color = c.textSecondary, fontSize = 11.sp, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Text(title, color = c.textPrimary, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp)

        if (staleText != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                staleText, color = LgYellow, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).livePress(RoundedCornerShape(10.dp), onRefresh, rim = false)
                    .background(LgYellow.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        Spacer(Modifier.height(18.dp))
        // Точечное табло по центру, подпись — под ним.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                DotMatrixText(countdown, dot = if (countdown.length > 7) 6.dp else 7.dp)
            }
            Spacer(Modifier.height(10.dp))
            Text(caption, color = c.textSecondary, fontSize = 14.sp)
        }

        Spacer(Modifier.height(20.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            SegmentDayBar(runs, now, Modifier.fillMaxWidth().height(34.dp))
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                listOf("0", "6", "12", "18", "24").forEachIndexed { i, l ->
                    if (i > 0) Spacer(Modifier.weight(1f))
                    Text(l, color = c.textSecondary, fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LegendSquare(c.ok, onText)
            LegendSquare(c.danger, outText)
        }
        Spacer(Modifier.height(16.dp))
        WhitePillButton(lang.tr("График, места и сравнение", "Графік, місця й порівняння"), RitmIcon.CALENDAR, onOpenSchedule)
    }
}

@Composable
private fun LegendSquare(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, color = LocalRitmColors.current.textSecondary, fontSize = 12.sp, maxLines = 1)
    }
}

/** Белая кнопка LGrow во всю ширину (как «Workout Now» / «Confirm»). */
@Composable
fun WhitePillButton(text: String, icon: RitmIcon, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val bg = if (c.light) AbcInk else Color.White
    val fg = if (c.light) Color.White else AbcInk
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .livePress(RoundedCornerShape(16.dp), onClick, glow = bg, glowAlpha = 0.2f, rim = false)
            .background(bg).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(icon, fg, Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
        RitmIconView(RitmIcon.CHEVRON_DOWN, fg, Modifier.size(16.dp).rotate(-90f))
    }
}

/** Полоса дня блоками (как «Daily Process»): прошедшее приглушено, «сейчас» — белая черта. */
@Composable
fun SegmentDayBar(runs: List<OutageInterval>, now: LocalTime, modifier: Modifier) {
    val c = LocalRitmColors.current
    val ink = if (c.light && c.tone == CardTone.PLAIN) AbcInk else Color.White
    val nowFr = (now.toSecondOfDay() / 86_400f).coerceIn(0f, 1f)
    Canvas(modifier) {
        val h = size.height
        val gap = 3.dp.toPx()
        val r = CornerRadius(7.dp.toPx())
        val nowX = size.width * nowFr
        for (run in runs) {
            val col = when (run.state) {
                SlotState.ON -> c.ok
                SlotState.OUT -> c.danger
                SlotState.MAYBE -> c.warning
            }
            val left = size.width * run.startSlot / SLOTS_PER_DAY + gap / 2
            val right = size.width * run.endSlot / SLOTS_PER_DAY - gap / 2
            if (right <= left) continue
            drawRoundRect(c.muted(col), Offset(left, 0f), Size(right - left, h), r)
            val futureLeft = nowX.coerceIn(left, right)
            if (right > futureLeft) {
                clipRect(left = futureLeft) {
                    drawRoundRect(col, Offset(left, 0f), Size(right - left, h), r)
                }
            }
        }
        drawLine(ink, Offset(nowX, -4.dp.toPx()), Offset(nowX, h + 4.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
    }
}

/** Плитка «Далі»: время ближайшего переключения точечными цифрами и что произойдёт. */
@Composable
fun NextChangeTile(modifier: Modifier, time: String, what: String) {
    GlassCard(modifier, radius = 24.dp) {
        val c = LocalRitmColors.current
        CapsLabel(LocalRitmStrings.current.lang.tr("Дальше", "Далі"))
        Spacer(Modifier.weight(1f).height(14.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            DotMatrixText(time, dot = 4.dp, color = c.accent.takeIf { !c.light } ?: c.textPrimary)
        }
        Spacer(Modifier.height(8.dp))
        Text(what, color = c.textSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Плитка с круговым индикатором: сколько часов со светом сегодня. */
@Composable
fun DayGaugeTile(modifier: Modifier, hoursOn: Float, label: String) {
    GlassCard(modifier, radius = 24.dp) {
        val c = LocalRitmColors.current
        CapsLabel(LocalRitmStrings.current.lang.tr("Свет сегодня", "Світло сьогодні"))
        Spacer(Modifier.height(8.dp))
        TickGauge(
            fraction = (hoursOn / 24f).coerceIn(0f, 1f),
            color = c.ok,
            modifier = Modifier.align(Alignment.CenterHorizontally).size(118.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val num = if (hoursOn % 1f == 0f) hoursOn.toInt().toString() else "%.1f".format(hoursOn).replace('.', ',')
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    DotMatrixText(num, dot = 2.8.dp)
                }
                Spacer(Modifier.height(4.dp))
                Text(label, color = c.textSecondary, fontSize = 10.sp)
            }
        }
    }
}

/** Совет дня — компактная плитка с оранжевым свечением (как «You Beat Your Limit!»). */
@Composable
fun TipTile(tip: HeroTip) {
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp, tone = CardTone.LIME) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(LgOrange.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) { RitmIconView(RitmIcon.BULB, LgOrange, Modifier.size(22.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tip.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(tip.text, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, lineHeight = 17.sp)
            }
        }
    }
}

/**
 * Тепловая карта по часам (как календарь тренировок LGrow): две строки — сегодня и завтра,
 * 24 колонки; каждый час — два получасовых квадратика. Прошедшее сегодня приглушено.
 */
@Composable
fun DayHeatmapCard(today: List<SlotState>, tomorrow: List<SlotState>?, nowSlot: Int) {
    val lang = LocalRitmStrings.current.lang
    GlassCard(Modifier.fillMaxWidth(), radius = 24.dp) {
        val c = LocalRitmColors.current
        CapsLabel(lang.tr("По часам", "По годинах"))
        Spacer(Modifier.height(12.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            HeatRow(lang.tr("Сегодня", "Сьогодні"), today, nowSlot)
            Spacer(Modifier.height(8.dp))
            HeatRow(lang.tr("Завтра", "Завтра"), tomorrow, -1)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().padding(start = 64.dp)) {
                listOf("0", "6", "12", "18", "24").forEachIndexed { i, l ->
                    if (i > 0) Spacer(Modifier.weight(1f))
                    Text(l, color = c.textSecondary, fontSize = 10.sp)
                }
            }
        }
        if (tomorrow == null) {
            Spacer(Modifier.height(8.dp))
            Text(lang.tr("График на завтра ещё не опубликован", "Графік на завтра ще не опублікований"), color = c.textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun HeatRow(label: String, slots: List<SlotState>?, nowSlot: Int) {
    val c = LocalRitmColors.current
    val empty = if (c.light && c.tone == CardTone.PLAIN) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.07f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.width(64.dp), maxLines = 1)
        Canvas(Modifier.weight(1f).height(22.dp)) {
            val hourW = size.width / 24f
            val gap = 2.dp.toPx()
            val halfW = (hourW - gap) / 2f
            val r = CornerRadius(3.dp.toPx())
            for (s in 0 until SLOTS_PER_DAY) {
                val x = (s / 2) * hourW + (s % 2) * halfW
                val st = slots?.getOrNull(s)
                val col = when (st) {
                    null -> empty
                    SlotState.ON -> c.ok
                    SlotState.OUT -> c.danger
                    SlotState.MAYBE -> c.warning
                }
                drawRoundRect(if (st != null && s < nowSlot) c.muted(col) else col, Offset(x, 0f), Size(halfW - 0.5f, size.height), r)
            }
        }
    }
}

/** Ряд быстрых действий — тёмные «таблетки» со значком (как фильтры «Gym · Cardio · Yoga»). */
@Composable
fun QuickChipsRow(items: List<Triple<RitmIcon, String, () -> Unit>>) {
    val c = LocalRitmColors.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEachIndexed { i, (icon, label, onClick) ->
            // Первая — выделенная (белая), остальные — тёмные.
            val first = i == 0
            val bg = when {
                first && c.light -> AbcInk
                first -> Color.White
                else -> c.surface
            }
            val fg = when {
                first && c.light -> Color.White
                first -> AbcInk
                else -> c.textPrimary
            }
            Row(
                Modifier.clip(RoundedCornerShape(50)).livePress(RoundedCornerShape(50), onClick, rim = false)
                    .background(bg).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RitmIconView(icon, fg, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

/** Ячейка-обёртка для двух плиток одной высоты. */
@Composable
fun BentoRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** Модификатор плитки в [BentoRow]: половина ширины и вся высота ряда. */
fun androidx.compose.foundation.layout.RowScope.bentoCell(): Modifier = Modifier.weight(1f).fillMaxHeight()

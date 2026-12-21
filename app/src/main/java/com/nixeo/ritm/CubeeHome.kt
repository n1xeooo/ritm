package com.nixeo.ritm

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Главная в стиле Cubee: подпись и огромный светлый таймер по центру, под ним — светящийся «куб энергии»
 * (цвет по состоянию), бенто из дуги-индикатора и двух плиток, строка «что дальше» со стрелками,
 * уведомление-совет и ступенчатый график по часам с переключателем «Сегодня / Завтра».
 */

/** Цвет состояния в текущей палитре. */
@Composable
fun stateTint(state: SlotState?): Color {
    val c = LocalRitmColors.current
    return when (state) {
        SlotState.ON -> c.ok
        SlotState.OUT -> c.danger
        SlotState.MAYBE -> c.warning
        null -> c.textSecondary
    }
}

/**
 * Герой главной: «Світло є · до 21:00 ›», огромный таймер с градиентом и светящийся куб.
 * Нажатие на подпись открывает график.
 */
@Composable
fun PowerHero(
    modifier: Modifier,
    title: String,
    state: SlotState,
    countdown: String,
    caption: String,
    freshness: String,
    staleText: String?,
    onRefresh: () -> Unit,
    onOpenSchedule: () -> Unit
) {
    val c = LocalRitmColors.current
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).livePress(RoundedCornerShape(50), onOpenSchedule, rim = false)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(stateTint(state)))
            Spacer(Modifier.width(7.dp))
            Text(title, color = c.textSecondary, fontSize = 14.sp)
            Spacer(Modifier.width(6.dp))
            Text(caption, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            RitmIconView(RitmIcon.CHEVRON_DOWN, c.textPrimary, Modifier.size(14.dp).rotate(-90f))
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            GlowNumber(countdown, fontSize = if (countdown.length > 5) 64.sp else 78.sp)
        }
        EnergyCube(state, Modifier.padding(top = 2.dp).size(width = 170.dp, height = 132.dp))
        if (freshness.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(freshness, color = c.textSecondary, fontSize = 11.sp)
        }
        if (staleText != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                staleText, color = c.warning, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).livePress(RoundedCornerShape(12.dp), onRefresh, rim = false)
                    .background(c.warning.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
    }
}

/**
 * «Куб энергии» на матовой подставке (как коробка Cubee): изометрический куб светится цветом состояния.
 * Свет есть — дышит изумрудным, нет — тусклый с коралловым отсветом, «возможно» — жёлтый.
 */
@Composable
fun EnergyCube(state: SlotState, modifier: Modifier) {
    val c = LocalRitmColors.current
    val target = when (state) {
        SlotState.ON -> Color(0xFF5BE89A)
        SlotState.OUT -> EnergyCoral
        SlotState.MAYBE -> EnergyYellow
    }
    val col by animateColorAsState(target, tween(500), label = "cubeColor")
    val breath = rememberInfiniteTransition(label = "cube")
    val pulse by breath.animateFloat(
        initialValue = 0.75f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "cubePulse"
    )
    val lit = state != SlotState.OUT
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // Подставка: скруглённый матовый блок с кромкой.
        val boxW = w * 0.82f
        val boxH = h * 0.9f
        val boxTl = Offset((w - boxW) / 2f, h - boxH)
        val r = androidx.compose.ui.geometry.CornerRadius(boxW * 0.2f)
        val glass = if (c.light) Color(0xFF0F1D16) else Color(0xFF16231C)
        drawRoundRect(Brush.verticalGradient(listOf(glass.copy(alpha = 0.95f), glass.copy(alpha = 0.55f)), boxTl.y, h), boxTl, Size(boxW, boxH), r)
        drawRoundRect(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.02f)), boxTl.y, h),
            boxTl, Size(boxW, boxH), r, style = Stroke(1.2.dp.toPx())
        )
        // Свечение под кубом.
        val cx = w / 2f
        val cy = boxTl.y + boxH * 0.52f
        val glowA = (if (lit) 0.55f else 0.28f) * pulse
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = glowA), Color.Transparent), Offset(cx, cy), boxW * 0.42f), boxW * 0.42f, Offset(cx, cy))
        // Изометрический куб: верх, левая и правая грани.
        val s = boxH * 0.30f
        val dx = s * 0.866f
        val top = Offset(cx, cy - s)
        val left = Offset(cx - dx, cy - s / 2f)
        val right = Offset(cx + dx, cy - s / 2f)
        val mid = Offset(cx, cy)
        val bl = Offset(cx - dx, cy + s / 2f)
        val br = Offset(cx + dx, cy + s / 2f)
        val bottom = Offset(cx, cy + s)
        fun face(vararg q: Float): Path = Path().apply { moveTo(q[0], q[1]); var i = 2; while (i < q.size) { lineTo(q[i], q[i + 1]); i += 2 }; close() }
        val dim = if (lit) 1f else 0.45f
        drawPath(face(top.x, top.y, right.x, right.y, mid.x, mid.y, left.x, left.y), Brush.linearGradient(listOf(Color(0xFF2B3A33), Color(0xFF1A2620)), left, right))
        drawPath(face(left.x, left.y, mid.x, mid.y, bottom.x, bottom.y, bl.x, bl.y), Brush.verticalGradient(listOf(col.copy(alpha = 0.55f * dim), col.copy(alpha = 0.25f * dim)), left.y, bottom.y))
        drawPath(face(mid.x, mid.y, right.x, right.y, br.x, br.y, bottom.x, bottom.y), Brush.verticalGradient(listOf(col.copy(alpha = 1f * dim), Color.White.copy(alpha = 0.55f * dim)), mid.y, bottom.y))
        // Яркая кромка на гранях.
        drawPath(face(top.x, top.y, right.x, right.y, br.x, br.y, bottom.x, bottom.y, bl.x, bl.y, left.x, left.y), Color.White.copy(alpha = 0.18f), style = Stroke(1.dp.toPx()))
    }
}

/** Плитка с дугой: сколько часов со светом сегодня (как «82% Powered by your solar today»). */
@Composable
fun GaugeTile(modifier: Modifier, hoursOn: Float, unit: String, caption: String) {
    GlassCard(modifier, radius = 22.dp) {
        val c = LocalRitmColors.current
        Spacer(Modifier.weight(1f))
        ArcGauge(
            fraction = (hoursOn / 24f).coerceIn(0f, 1f),
            color = c.ok,
            modifier = Modifier.align(Alignment.CenterHorizontally).size(112.dp)
        ) {
            val num = if (hoursOn % 1f == 0f) hoursOn.toInt().toString() else "%.1f".format(hoursOn).replace('.', ',')
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                GlowNumber(num, fontSize = 32.sp, unit = unit, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Text(
            caption, color = c.textSecondary, fontSize = 12.sp, lineHeight = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
        )
        Spacer(Modifier.weight(1f))
    }
}

/** Маленькая плитка: подпись и число (как «Producing 12.4 kW»). */
@Composable
fun StatTile(modifier: Modifier, label: String, value: String, unit: String? = null, sub: String? = null) {
    GlassCard(modifier, radius = 20.dp) {
        val c = LocalRitmColors.current
        SmallLabel(label)
        Spacer(Modifier.height(4.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            GlowNumber(value, fontSize = 26.sp, unit = unit)
        }
        if (sub != null) Text(sub, color = c.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Шаг в строке «Свет дальше»: значок состояния, время и подпись. */
data class FlowStep(val state: SlotState?, val time: String, val caption: String, val icon: RitmIcon)

/** Строка «Свет дальше» со стрелками между шагами (как «Energy right now»). */
@Composable
fun EnergyFlowCard(title: String, steps: List<FlowStep>, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().livePress(RoundedCornerShape(22.dp), onClick, rim = false), radius = 22.dp) {
        val c = LocalRitmColors.current
        SmallLabel(title)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            steps.forEachIndexed { i, step ->
                if (i > 0) {
                    RitmIconView(
                        RitmIcon.CHEVRON_DOWN, c.textSecondary.copy(alpha = 0.6f),
                        Modifier.padding(top = 9.dp).size(14.dp).rotate(-90f)
                    )
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val tint = stateTint(step.state)
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) { RitmIconView(step.icon, tint, Modifier.size(17.dp)) }
                    Spacer(Modifier.height(6.dp))
                    Text(step.time, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(step.caption, color = c.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Уведомление-полоска (как «Sold surplus at €89/MWh · 2h ago»): значок, текст, приписка справа. */
@Composable
fun NoticePill(icon: RitmIcon, title: String, text: String, trailing: String? = null) {
    val c = LocalRitmColors.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (c.light) Color.White else Color.White.copy(alpha = 0.05f))
            .border(1.dp, if (c.light) Color.Black.copy(alpha = 0.05f) else Color(0xFFB9F7D3).copy(alpha = 0.12f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(c.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) { RitmIconView(icon, c.accent, Modifier.size(18.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(text, color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, color = c.textSecondary, fontSize = 11.sp)
        }
    }
}

/**
 * Переключатель-сегменты Cubee («Flow · Savings · Appliances»): капсула, выбранный — белая таблетка.
 */
@Composable
fun SegmentedTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    val selBg = if (c.light && c.tone == CardTone.PLAIN) InkDark else Color.White
    val selFg = if (c.light && c.tone == CardTone.PLAIN) Color.White else InkDark
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(50))
            .background(if (c.light && c.tone == CardTone.PLAIN) Color.Black.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.07f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            val bg by animateColorAsState(if (active) selBg else Color.Transparent, tween(200), label = "segBg")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(50))
                    .livePress(RoundedCornerShape(50), { onSelect(i) }, rim = false)
                    .background(bg).padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label, color = if (active) selFg else c.textSecondary, fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal, maxLines = 1
                )
            }
        }
    }
}

/**
 * Ступенчатый график по часам (как аналитика Cubee): уровень — состояние (свет — вверху, нет — внизу),
 * под линией — мягкая заливка цвета состояния. Сегодня/завтра — переключателем. Прошедшее приглушено.
 */
@Composable
fun StepChartCard(today: List<SlotState>, tomorrow: List<SlotState>?, nowSlot: Int) {
    val lang = LocalRitmStrings.current.lang
    var day by remember { mutableIntStateOf(0) }
    GlassCard(Modifier.fillMaxWidth(), radius = 22.dp) {
        val c = LocalRitmColors.current
        SegmentedTabs(listOf(lang.tr("Сегодня", "Сьогодні"), lang.tr("Завтра", "Завтра")), day, { day = it })
        Spacer(Modifier.height(14.dp))
        val slots = if (day == 0) today else tomorrow
        if (slots == null) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                Text(
                    lang.tr("График на завтра ещё не опубликован", "Графік на завтра ще не опублікований"),
                    color = c.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center
                )
            }
        } else {
            val on = slots.count { it == SlotState.ON } / 2f
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    SmallLabel(lang.tr("Со светом", "Зі світлом"))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        GlowNumber(compactHours(on, lang).substringBefore(' '), fontSize = 34.sp, unit = compactHours(on, lang).substringAfter(' ', ""))
                    }
                }
                LegendDot(c.ok, lang.tr("Свет", "Світло"))
                Spacer(Modifier.width(10.dp))
                LegendDot(c.danger, lang.tr("Нет", "Немає"))
            }
            Spacer(Modifier.height(10.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                StepChart(slots, if (day == 0) nowSlot else -1, Modifier.fillMaxWidth().height(110.dp))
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
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(text, color = LocalRitmColors.current.textSecondary, fontSize = 11.sp)
    }
}

/** Сам ступенчатый график. [nowSlot] < 0 — без отметки «сейчас». */
@Composable
fun StepChart(slots: List<SlotState>, nowSlot: Int, modifier: Modifier) {
    val c = LocalRitmColors.current
    val ink = if (c.light && c.tone == CardTone.PLAIN) InkDark else Color.White
    val runs = runsOf(slots)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun level(s: SlotState) = when (s) {
            SlotState.ON -> h * 0.12f
            SlotState.MAYBE -> h * 0.5f
            SlotState.OUT -> h * 0.86f
        }
        // Сетка.
        for (i in 1..3) drawLine(ink.copy(alpha = 0.06f), Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1.dp.toPx())
        val nowX = if (nowSlot >= 0) w * nowSlot / SLOTS_PER_DAY else -1f
        val line = Path()
        runs.forEachIndexed { idx, run ->
            val l = w * run.startSlot / SLOTS_PER_DAY
            val r = w * run.endSlot / SLOTS_PER_DAY
            val y = level(run.state)
            val col = when (run.state) {
                SlotState.ON -> c.ok
                SlotState.OUT -> c.danger
                SlotState.MAYBE -> c.warning
            }
            drawRect(Brush.verticalGradient(listOf(col.copy(alpha = 0.42f), col.copy(alpha = 0.02f)), y, h), Offset(l, y), Size(r - l, h - y))
            if (idx == 0) line.moveTo(l, y) else line.lineTo(l, y)
            line.lineTo(r, y)
        }
        drawPath(line, ink.copy(alpha = 0.9f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        if (nowX >= 0f) {
            // Прошедшее — затемнено поверх.
            clipRect(right = nowX) { drawRect((if (c.light && c.tone == CardTone.PLAIN) Color.White else Color.Black).copy(alpha = 0.45f)) }
            drawLine(ink.copy(alpha = 0.5f), Offset(nowX, 0f), Offset(nowX, h), 1.dp.toPx())
            val cur = runs.firstOrNull { nowSlot in it.startSlot until it.endSlot }
            if (cur != null) {
                val y = level(cur.state)
                drawCircle(ink, 5.dp.toPx(), Offset(nowX, y))
                drawCircle(stateColorOf(cur.state, c), 3.dp.toPx(), Offset(nowX, y))
            }
        }
    }
}

private fun stateColorOf(s: SlotState, c: RitmThemeColors) = when (s) {
    SlotState.ON -> c.ok
    SlotState.OUT -> c.danger
    SlotState.MAYBE -> c.warning
}

/** Ряд быстрых действий — квадратные плитки со значком и подписью (как кнопки устройств Cubee). */
@Composable
fun QuickChipsRow(items: List<Triple<RitmIcon, String, () -> Unit>>) {
    val c = LocalRitmColors.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { (icon, label, onClick) ->
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier.width(84.dp).clip(shape).livePress(shape, onClick, rim = false)
                    .background(if (c.light) Color.White else Color.White.copy(alpha = 0.05f))
                    .border(1.dp, if (c.light) Color.Black.copy(alpha = 0.05f) else Color(0xFFB9F7D3).copy(alpha = 0.12f), shape)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) { RitmIconView(icon, c.accent, Modifier.size(19.dp)) }
                Spacer(Modifier.height(8.dp))
                Text(
                    label, color = c.textPrimary, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 2,
                    textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Ряд из плиток одной высоты. */
@Composable
fun BentoRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** Модификатор плитки в [BentoRow]: половина ширины и вся высота ряда. */
fun RowScope.bentoCell(): Modifier = Modifier.weight(1f).fillMaxHeight()

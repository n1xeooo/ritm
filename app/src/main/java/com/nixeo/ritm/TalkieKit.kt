package com.nixeo.ritm

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Набор Talkie: персонаж-огонёк «Іскра» и простые плоские детали — оливковая кнопка, пастельные
 * значки, «пилюли» показателей, сегменты, столбики по часам.
 */

/** Настроение огонька: свет есть — радуется, нет — спит, «возможно» — волнуется, тревога — испуган. */
enum class BuddyMood { HAPPY, SLEEPY, WORRIED, ALARMED, CALM }

fun moodFor(state: SlotState?, alert: Boolean = false): BuddyMood = when {
    alert -> BuddyMood.ALARMED
    state == SlotState.ON -> BuddyMood.HAPPY
    state == SlotState.OUT -> BuddyMood.SLEEPY
    state == SlotState.MAYBE -> BuddyMood.WORRIED
    else -> BuddyMood.CALM
}

/**
 * Огонёк «Іскра» — свой персонаж «Ритма»: круглое коралловое тельце с молнией-хохолком,
 * лицо меняется по настроению. Слегка покачивается и моргает.
 */
@Composable
fun SparkBuddy(mood: BuddyMood, modifier: Modifier = Modifier) {
    val body by animateColorAsState(
        when (mood) {
            BuddyMood.SLEEPY -> Color(0xFFE88A7C)
            else -> TalkieCoral
        }, tween(500), label = "buddyBody"
    )
    val bolt by animateColorAsState(
        when (mood) {
            BuddyMood.SLEEPY -> Color(0xFFB9BDB3)
            BuddyMood.ALARMED -> Color(0xFFFF3B30)
            else -> Color(0xFFFFCF3F)
        }, tween(500), label = "buddyBolt"
    )
    val anim = rememberInfiniteTransition(label = "buddy")
    val bob by anim.animateFloat(
        0f, 1f, infiniteRepeatable(tween(if (mood == BuddyMood.ALARMED) 380 else 1800), RepeatMode.Reverse), label = "bob"
    )
    val blink by anim.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 3600
            1f at 0
            1f at 3300
            0.1f at 3420
            1f at 3540
        }), label = "blink"
    )
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val r = minOf(w, h) * 0.36f
        val lift = (if (mood == BuddyMood.SLEEPY) 0.012f else 0.035f) * h * bob
        val cx = w / 2f
        val cy = h * 0.56f - lift
        // Тень на «полу».
        drawOval(
            Color.Black.copy(alpha = 0.10f - bob * 0.03f),
            Offset(cx - r * (0.8f - bob * 0.08f), h * 0.93f - r * 0.09f),
            Size(r * 2f * (0.8f - bob * 0.08f), r * 0.18f)
        )
        // Молния-хохолок.
        val bx = cx + r * 0.18f
        val by = cy - r * 0.92f
        val s = r * 0.42f
        val boltPath = Path().apply {
            moveTo(bx + s * 0.10f, by - s * 0.95f)
            lineTo(bx - s * 0.42f, by + s * 0.05f)
            lineTo(bx - s * 0.02f, by + s * 0.05f)
            lineTo(bx - s * 0.18f, by + s * 0.80f)
            lineTo(bx + s * 0.42f, by - s * 0.22f)
            lineTo(bx + s * 0.02f, by - s * 0.22f)
            close()
        }
        drawPath(boltPath, bolt)
        // Тельце: круг, чуть сплющенный снизу.
        drawOval(body, Offset(cx - r, cy - r * 0.96f), Size(r * 2f, r * 1.92f))
        // Блик.
        drawOval(Color.White.copy(alpha = 0.22f), Offset(cx - r * 0.62f, cy - r * 0.72f), Size(r * 0.42f, r * 0.26f))
        // Румянец.
        if (mood == BuddyMood.HAPPY || mood == BuddyMood.CALM) {
            drawCircle(Color(0xFFFF9C8A), r * 0.13f, Offset(cx - r * 0.55f, cy + r * 0.18f))
            drawCircle(Color(0xFFFF9C8A), r * 0.13f, Offset(cx + r * 0.55f, cy + r * 0.18f))
        }
        drawFace(mood, cx, cy, r, blink)
    }
}

private fun DrawScope.drawFace(mood: BuddyMood, cx: Float, cy: Float, r: Float, blink: Float) {
    val ink = TalkieInk
    val sw = r * 0.085f
    val ex = r * 0.36f
    val ey = cy - r * 0.08f
    val stroke = Stroke(sw, cap = StrokeCap.Round)
    when (mood) {
        BuddyMood.HAPPY -> {
            // Глаза-дужки «◠ ◠» и широкая улыбка.
            for (sx in listOf(-1, 1)) {
                drawArc(ink, 200f, 140f, false, Offset(cx + sx * ex - r * 0.14f, ey - r * 0.08f), Size(r * 0.28f, r * 0.26f), style = stroke)
            }
            drawArc(ink, 20f, 140f, false, Offset(cx - r * 0.26f, cy + r * 0.02f), Size(r * 0.52f, r * 0.36f), style = stroke)
        }
        BuddyMood.CALM -> {
            for (sx in listOf(-1, 1)) {
                drawOval(ink, Offset(cx + sx * ex - r * 0.07f, ey - r * 0.1f * blink), Size(r * 0.14f, r * 0.2f * blink))
            }
            drawArc(ink, 30f, 120f, false, Offset(cx - r * 0.2f, cy + r * 0.06f), Size(r * 0.4f, r * 0.26f), style = stroke)
        }
        BuddyMood.SLEEPY -> {
            // Закрытые глаза «‿ ‿», маленький рот и «z».
            for (sx in listOf(-1, 1)) {
                drawArc(ink, 20f, 140f, false, Offset(cx + sx * ex - r * 0.15f, ey - r * 0.12f), Size(r * 0.3f, r * 0.2f), style = stroke)
            }
            drawCircle(ink, r * 0.06f, Offset(cx, cy + r * 0.28f))
            val zx = cx + r * 0.95f
            val zy = cy - r * 0.95f
            for ((i, k) in listOf(0.22f, 0.15f).withIndex()) {
                val ox = zx + i * r * 0.32f
                val oy = zy - i * r * 0.36f
                val zs = r * k
                val p = Path().apply {
                    moveTo(ox, oy); lineTo(ox + zs, oy); lineTo(ox, oy + zs); lineTo(ox + zs, oy + zs)
                }
                drawPath(p, ink.copy(alpha = 0.55f), style = Stroke(sw * 0.7f, cap = StrokeCap.Round))
            }
        }
        BuddyMood.WORRIED -> {
            // Глаза-точки, бровки домиком, волнистый рот.
            for (sx in listOf(-1, 1)) {
                drawOval(ink, Offset(cx + sx * ex - r * 0.07f, ey - r * 0.09f * blink), Size(r * 0.14f, r * 0.18f * blink))
                drawLine(ink, Offset(cx + sx * (ex - r * 0.14f), ey - r * 0.26f), Offset(cx + sx * (ex + r * 0.12f), ey - r * 0.34f), sw * 0.8f, StrokeCap.Round)
            }
            val m = Path().apply {
                moveTo(cx - r * 0.24f, cy + r * 0.26f)
                quadraticTo(cx - r * 0.12f, cy + r * 0.16f, cx, cy + r * 0.26f)
                quadraticTo(cx + r * 0.12f, cy + r * 0.36f, cx + r * 0.24f, cy + r * 0.26f)
            }
            drawPath(m, ink, style = stroke)
        }
        BuddyMood.ALARMED -> {
            // Круглые глаза с белками, рот «О», капелька.
            for (sx in listOf(-1, 1)) {
                drawCircle(Color.White, r * 0.17f, Offset(cx + sx * ex, ey))
                drawCircle(ink, r * 0.08f, Offset(cx + sx * ex, ey + r * 0.02f))
            }
            drawOval(ink, Offset(cx - r * 0.1f, cy + r * 0.16f), Size(r * 0.2f, r * 0.24f))
            val dx = cx + r * 0.78f
            val dy = cy - r * 0.42f
            val drop = Path().apply {
                moveTo(dx, dy - r * 0.16f)
                quadraticTo(dx + r * 0.12f, dy + r * 0.02f, dx, dy + r * 0.08f)
                quadraticTo(dx - r * 0.12f, dy + r * 0.02f, dx, dy - r * 0.16f)
            }
            drawPath(drop, Color(0xFF8FD3F4))
        }
    }
}

/** Оливковая кнопка Talkie во всю ширину («Let's start», «Continue»). */
@Composable
fun OliveButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: RitmIcon? = null) {
    val c = LocalRitmColors.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.heightIn(min = 52.dp).clip(shape).livePress(shape, onClick, rim = false)
            .background(c.button).padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            RitmIconView(icon, c.onButton, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = c.onButton, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Маленькая оливковая кнопка («Unlock», «Start quiz ›»). */
@Composable
fun OliveChipButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, arrow: Boolean = true) {
    val c = LocalRitmColors.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier.clip(shape).livePress(shape, onClick, rim = false).background(c.button)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = c.onButton, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        if (arrow) {
            Spacer(Modifier.width(4.dp))
            RitmIconView(RitmIcon.CHEVRON_DOWN, c.onButton, Modifier.size(14.dp).rotate(-90f))
        }
    }
}

/** Значок в пастельном скруглённом квадрате цвета тона. */
@Composable
fun TonedIcon(icon: RitmIcon, tone: CardTone, modifier: Modifier = Modifier, size: Int = 40) {
    val c = LocalRitmColors.current
    val bg = if (c.light) tone.bg else tone.darkBg
    val ink = if (c.light) tone.bg2 else lerp(tone.bg2, Color.White, 0.35f)
    Box(modifier.size(size.dp).clip(RoundedCornerShape((size * 0.32f).dp)).background(bg), contentAlignment = Alignment.Center) {
        RitmIconView(icon, ink, Modifier.size((size * 0.5f).dp))
    }
}

/** «Пилюля» показателя (как «⚡ 15» на экране поздравления Talkie): значок цвета тона и число. */
@Composable
fun StatPill(icon: RitmIcon, value: String, label: String, tone: CardTone, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(c.surface).padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RitmIconView(icon, if (c.light) tone.bg2 else lerp(tone.bg2, Color.White, 0.35f), Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(value, color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1)
        }
        Text(label, color = c.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Сегменты Talkie: светлая подложка, выбранный — оливковая плашка с белым текстом. */
@Composable
fun SegmentedTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (c.tone == CardTone.PLAIN) c.surface else c.surfaceAlt).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            val bg by animateColorAsState(if (active) c.button else Color.Transparent, tween(200), label = "segBg")
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .livePress(RoundedCornerShape(12.dp), { onSelect(i) }, rim = false)
                    .background(bg).padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label, color = if (active) c.onButton else c.textSecondary, fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1
                )
            }
        }
    }
}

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

/** Пастельный тон карточки по состоянию света. */
fun toneFor(state: SlotState?): CardTone = when (state) {
    SlotState.ON -> CardTone.LIME
    SlotState.OUT -> CardTone.SALMON
    SlotState.MAYBE -> CardTone.SUN
    null -> CardTone.LAVENDER
}

/**
 * Столбики по часам: 24 скруглённых столбика, высота — состояние (свет — высокий, нет — низкий),
 * прошедшие часы бледнее, текущий — с точкой сверху. Подписи 0 · 6 · 12 · 18 · 24 снизу.
 */
@Composable
fun HourBars(slots: List<SlotState>, nowSlot: Int, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(92.dp)) {
            val n = 24
            val gap = 3.dp.toPx()
            val bw = (size.width - gap * (n - 1)) / n
            val h = size.height - 10.dp.toPx()
            for (hr in 0 until n) {
                // Состояние часа — по худшему из двух получасов.
                val a = slots.getOrNull(hr * 2)
                val b = slots.getOrNull(hr * 2 + 1)
                val st = listOfNotNull(a, b).maxByOrNull { when (it) { SlotState.OUT -> 2; SlotState.MAYBE -> 1; SlotState.ON -> 0 } }
                val col = when (st) {
                    SlotState.ON -> c.ok
                    SlotState.OUT -> c.danger
                    SlotState.MAYBE -> c.warning
                    null -> c.surfaceAlt
                }
                val frac = when (st) { SlotState.ON -> 1f; SlotState.MAYBE -> 0.6f; SlotState.OUT -> 0.28f; null -> 0.2f }
                val past = nowSlot >= 0 && (hr * 2 + 1) < nowSlot
                val bh = h * frac
                val x = hr * (bw + gap)
                drawRoundRect(if (past) c.muted(col) else col, Offset(x, size.height - bh), Size(bw, bh), CornerRadius(bw / 2f))
                if (nowSlot >= 0 && nowSlot / 2 == hr) {
                    drawCircle(c.textPrimary, 3.dp.toPx(), Offset(x + bw / 2f, size.height - bh - 7.dp.toPx()))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("0", "6", "12", "18", "24").forEachIndexed { i, l ->
                if (i > 0) Spacer(Modifier.weight(1f))
                Text(l, color = c.textSecondary, fontSize = 10.sp)
            }
        }
    }
}

/** Ряд из плиток одной высоты. */
@Composable
fun BentoRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/** Модификатор плитки в [BentoRow]: доля ширины и вся высота ряда. */
fun RowScope.bentoCell(): Modifier = Modifier.weight(1f).fillMaxHeight()

/** «5:07» или «1:05:07» — таймер до смены состояния. */
internal fun heroCountdown(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

/** «3,5 год» — часы с точностью до получаса. */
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

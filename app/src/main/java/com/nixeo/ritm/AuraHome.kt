package com.nixeo.ritm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope

/*
 * Элементы главной в духе Aura: ряд цветных ярлыков и иллюстрация-«пейзаж» для карточки света.
 */

/** Ряд ярлыков (как «How are you feeling today?» в Aura): самые частые действия в одно касание. */
@Composable
fun QuickActionsRow(
    onSchedule: () -> Unit,
    onTomorrow: () -> Unit,
    onShelter: () -> Unit,
    onTransport: () -> Unit,
    onCinema: () -> Unit
) {
    val lang = LocalRitmStrings.current.lang
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AuraTile(RitmIcon.CALENDAR, lang.tr("Сегодня", "Сьогодні"), CardTone.BLUE, onSchedule, Modifier.weight(1f))
        AuraTile(RitmIcon.MOON, lang.tr("Завтра", "Завтра"), CardTone.LAVENDER, onTomorrow, Modifier.weight(1f))
        AuraTile(RitmIcon.HOUSE, lang.tr("Укрытия", "Укриття"), CardTone.SALMON, onShelter, Modifier.weight(1f))
        AuraTile(RitmIcon.BUS, lang.tr("Транспорт", "Транспорт"), CardTone.LIME, onTransport, Modifier.weight(1f))
        AuraTile(RitmIcon.FILM, lang.tr("Кино", "Кіно"), CardTone.INK, onCinema, Modifier.weight(1f))
    }
}

/**
 * Пейзаж для карточки света: небо, луна или закат, холмы и дома.
 * Свет есть — окна тёпло светятся, сумеречное фиалковое небо; нет — окна тёмные, ночь и луна;
 * «возможно» — пурпурное небо, светится часть окон.
 * [horizonPx] — где стоят дома (px от верха карточки); ниже — тёмный холм, на нём читается текст.
 */
fun DrawScope.drawPowerScene(state: SlotState, horizonPx: Float) {
    val w = size.width
    val h = size.height
    val hy = if (horizonPx > 0f) horizonPx.coerceAtMost(h) else h * 0.55f
    val dp = density
    val sky = when (state) {
        SlotState.ON -> listOf(Color(0xFF2E33A0), Color(0xFF5E58D6), Color(0xFFB28EEE))
        SlotState.OUT -> listOf(Color(0xFF070A26), Color(0xFF131850), Color(0xFF262B78))
        SlotState.MAYBE -> listOf(Color(0xFF241A66), Color(0xFF5038A8), Color(0xFF9468DC))
    }
    drawRect(Brush.verticalGradient(sky, startY = 0f, endY = hy))

    // Звёзды — фиксированные, чтобы картинка не «мерцала» при перерисовке каждую секунду.
    val rnd = java.util.Random(11)
    val starAlpha = if (state == SlotState.ON) 0.3f else 0.75f
    repeat(30) {
        val x = rnd.nextFloat() * w
        val y = rnd.nextFloat() * hy * 0.85f
        drawCircle(Color.White.copy(alpha = starAlpha * (0.4f + rnd.nextFloat() * 0.6f)), radius = (0.6f + rnd.nextFloat()) * dp, center = Offset(x, y))
    }

    // Светило: со светом — тёплое солнце у горизонта, без света — серп луны.
    if (state == SlotState.ON) {
        val sun = Offset(w * 0.78f, hy - 26f * dp)
        drawCircle(Brush.radialGradient(listOf(Color(0x66FFD9A0), Color.Transparent), sun, 120f * dp), 120f * dp, sun)
        drawCircle(Color(0xFFFFDDA8), 26f * dp, sun)
    } else {
        val moon = Offset(w * 0.80f, hy - 60f * dp)
        val r = 20f * dp
        drawCircle(Brush.radialGradient(listOf(Color(0x40DCE0FF), Color.Transparent), moon, r * 4f), r * 4f, moon)
        drawCircle(Color(0xFFF1F0FF), r, moon)
        // Тень, превращающая круг в серп, — цвет неба на этой высоте.
        drawCircle(sky[1], r * 0.9f, moon + Offset(r * 0.5f, -r * 0.3f))
    }

    fun hill(top: Float, amp: Float, color: Color, phase: Float, freq: Float) {
        val p = Path()
        p.moveTo(0f, h)
        val steps = 32
        for (i in 0..steps) {
            val x = w * i / steps
            val y = top - kotlin.math.sin((i.toFloat() / steps) * 6.28f * freq + phase) * amp
            if (i == 0) p.lineTo(0f, y) else p.lineTo(x, y)
        }
        p.lineTo(w, h)
        p.close()
        drawPath(p, color)
    }
    val far = when (state) {
        SlotState.ON -> Color(0xFF443A9E)
        SlotState.OUT -> Color(0xFF141850)
        SlotState.MAYBE -> Color(0xFF382882)
    }
    val near = when (state) {
        SlotState.ON -> Color(0xFF1E1A62)
        SlotState.OUT -> Color(0xFF0A0D30)
        SlotState.MAYBE -> Color(0xFF1A1452)
    }
    hill(hy - 18f * dp, 10f * dp, far, 0.6f, 1.3f)

    // Дома на горизонте: силуэты с окнами (размеры — в dp, чтобы не зависели от высоты карточки).
    val lit = Color(0xFFFFD27A)
    val dark = Color(0xFF2A2F6E)
    val houses = listOf(0.04f to 46f, 0.15f to 34f, 0.25f to 56f, 0.39f to 38f, 0.50f to 50f, 0.63f to 36f, 0.74f to 54f, 0.87f to 40f)
    houses.forEachIndexed { i, (x0, bwDp) ->
        val left = w * x0
        val bw = bwDp * dp
        val bh = (30f + (i % 3) * 14f) * dp
        val top = hy - bh
        drawRect(near, Offset(left, top), Size(bw, bh + 4f * dp))
        val roof = Path().apply {
            moveTo(left - 3f * dp, top)
            lineTo(left + bw / 2f, top - bh * 0.32f)
            lineTo(left + bw + 3f * dp, top)
            close()
        }
        drawPath(roof, near)
        val ww = 7f * dp
        val floors = if (bh > 40f * dp) 2 else 1
        for (f in 0 until floors) for (k in 0..1) {
            val on = when (state) {
                SlotState.ON -> true
                SlotState.OUT -> false
                SlotState.MAYBE -> (i + f + k) % 2 == 0
            }
            val wx = left + bw * (0.22f + k * 0.38f)
            val wy = top + 8f * dp + f * 15f * dp
            val cc = Offset(wx + ww / 2, wy + ww / 2)
            if (on) drawCircle(Brush.radialGradient(listOf(Color(0x66FFD27A), Color.Transparent), cc, ww * 2.2f), ww * 2.2f, cc)
            drawRect(if (on) lit else dark, Offset(wx, wy), Size(ww, ww))
        }
    }
    // Ближний холм — от горизонта до низа карточки: на нём полоса дня и кнопка.
    hill(hy + 2f * dp, 6f * dp, near, 2.2f, 0.8f)
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x80050820)), startY = hy, endY = h))
    // Лёгкое затемнение сверху — белый заголовок читается и на светлом закате.
    drawRect(Brush.verticalGradient(listOf(Color(0x55000000), Color.Transparent), startY = 0f, endY = hy * 0.6f))
}

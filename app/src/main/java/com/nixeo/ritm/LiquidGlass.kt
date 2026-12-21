package com.nixeo.ritm

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Фон приложения (имя файла осталось от «жидкого стекла»). Стиль LGrow: чистый чёрный
 * и мягкий синий «прожектор» сверху; в светлой теме — светло-серый с лёгким синим отсветом.
 */

/** Настройка «жидкого стекла» больше ни на что не влияет; оставлена, чтобы не ломать вызовы. */
val LocalGlassEnabled = staticCompositionLocalOf { false }

/** Корневой фон: заливка темы и синее свечение сверху по центру. Рисуется один раз (кэш). */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = LocalRitmColors.current
    Box(
        modifier.drawWithCache {
            val w = size.width
            val glow = Brush.radialGradient(
                listOf(LgBlue.copy(alpha = if (c.light) 0.10f else 0.32f), Color.Transparent),
                center = Offset(w / 2f, -w * 0.15f), radius = w * 0.95f
            )
            onDrawBehind {
                drawRect(c.bgBrush)
                drawRect(glow)
            }
        },
        content = content
    )
}

/** Плоская заливка со скруглёнными углами (бывшее стекло): рисуется [fallback]. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun Modifier.liquidGlass(
    cornerRadius: Dp,
    tint: Color,
    fallback: Brush,
    blur: Dp = 22.dp
): Modifier = this.drawWithCache {
    val r = CornerRadius(cornerRadius.toPx())
    onDrawBehind { drawRoundRect(fallback, cornerRadius = r) }
}

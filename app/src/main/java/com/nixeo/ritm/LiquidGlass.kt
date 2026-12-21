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
 * Фон приложения (имя файла осталось от «жидкого стекла»). Стиль Cubee: почти чёрный с изумрудным
 * свечением, поднимающимся снизу, и слабым отсветом сверху; в светлой теме — мятный туман.
 */

/** Настройка «жидкого стекла» больше ни на что не влияет; оставлена, чтобы не ломать вызовы. */
val LocalGlassEnabled = staticCompositionLocalOf { false }

/** Корневой фон: заливка темы и зелёное свечение снизу. Рисуется один раз (кэш). */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = LocalRitmColors.current
    Box(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val green = if (c.light) Color(0xFF7FD9A6) else Color(0xFF0F7A45)
            val bottom = Brush.radialGradient(
                listOf(green.copy(alpha = if (c.light) 0.45f else 0.55f), green.copy(alpha = 0.12f), Color.Transparent),
                center = Offset(w / 2f, h * 1.02f), radius = maxOf(w * 1.1f, h * 0.55f)
            )
            val top = Brush.radialGradient(
                listOf(green.copy(alpha = if (c.light) 0.18f else 0.16f), Color.Transparent),
                center = Offset(w / 2f, -w * 0.2f), radius = w * 0.9f
            )
            onDrawBehind {
                drawRect(c.bgBrush)
                drawRect(bottom)
                drawRect(top)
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

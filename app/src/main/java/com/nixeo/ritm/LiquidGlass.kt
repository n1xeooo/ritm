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
 * Фон приложения (имя файла осталось от «жидкого стекла»). Стиль Talkie: ровная пастельная заливка без свечения.
 */

/** Настройка «жидкого стекла» больше ни на что не влияет; оставлена, чтобы не ломать вызовы. */
val LocalGlassEnabled = staticCompositionLocalOf { false }

/** Корневой фон: ровная заливка темы. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = LocalRitmColors.current
    Box(modifier.drawWithCache { onDrawBehind { drawRect(c.bgBrush) } }, content = content)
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

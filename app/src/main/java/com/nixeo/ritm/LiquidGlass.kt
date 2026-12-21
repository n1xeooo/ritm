package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Раньше здесь было «жидкое стекло». В стиле ABC фон плоский, карточки — сплошные,
 * поэтому остались только простые обёртки с прежними именами (их вызывают экраны).
 */

/** Настройка «жидкого стекла» больше ни на что не влияет; оставлена, чтобы не ломать вызовы. */
val LocalGlassEnabled = staticCompositionLocalOf { false }

/** Корневой фон приложения — один ровный цвет темы. */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.background(LocalRitmColors.current.background), content = content)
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

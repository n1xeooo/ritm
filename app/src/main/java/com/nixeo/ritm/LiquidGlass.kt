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

/**
 * Корневой фон приложения в духе Aura: ночной градиент, мягкое фиалковое свечение и редкие звёзды.
 * В светлой теме — утреннее сиреневое небо без звёзд. Рисуется один раз (кэш), без анимации.
 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = LocalRitmColors.current
    Box(
        modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val glowA = Brush.radialGradient(
                listOf(Color(0xFF7C80F2).copy(alpha = if (c.light) 0.22f else if (c.amoled) 0.16f else 0.30f), Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(w * 0.85f, h * 0.08f), radius = w * 0.9f
            )
            val glowB = Brush.radialGradient(
                listOf(Color(0xFFB07CF2).copy(alpha = if (c.light) 0.14f else if (c.amoled) 0.08f else 0.16f), Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(w * 0.05f, h * 0.72f), radius = w * 0.8f
            )
            // Звёзды — по фиксированному зерну: на каждом запуске одно и то же небо.
            val rnd = java.util.Random(7)
            val stars = if (c.light) emptyList() else List(46) {
                Triple(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.7f, 0.6f + rnd.nextFloat() * 1.6f)
            }
            onDrawBehind {
                drawRect(c.bgBrush)
                drawRect(glowA)
                drawRect(glowB)
                stars.forEachIndexed { i, (x, y, r) ->
                    drawCircle(Color.White.copy(alpha = 0.18f + (i % 5) * 0.08f), radius = r * density, center = androidx.compose.ui.geometry.Offset(x, y))
                }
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

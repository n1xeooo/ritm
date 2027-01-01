package com.nixeo.ritm

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import kotlin.math.ceil
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Іконки намальовано кодом у системі координат 24×24 у єдиному округленому duotone-стилі. */
enum class RitmIcon {
    BULB,
    MOON,
    CALENDAR,
    BUS,
    SLIDERS,
    REFRESH,
    BELL,
    CLOCK,
    HOUSE,
    EYE,
    DROP,
    GLASS,
    EMPTY,
    SHARE,
    WARNING,
    STAR,
    PIN,
    PLUS,
    MINUS,
    SEARCH,
    PAUSE,
    PLAY,
    CHECK,
    CHEVRON_DOWN,
    CROSSHAIR,
    CHART,
    KEY,
    GRID,
    PENCIL,
    FILM,
    GAMEPAD,
    CART,
    TICKET,
    PHONE,
    NEWS,
    GLOBE,
    TELEGRAM,
    MOVE,
    CROSS,
    MENU,
    CUP,
    HELP,
    INFO
}

private class IconPaths(
    val fill: Path? = null,
    val primary: Path? = null,
    val secondary: Path? = null
)

@Composable
fun RitmIconView(
    icon: RitmIcon,
    color: Color,
    modifier: Modifier = Modifier.size(24.dp),
    contentDescription: String? = null
) {
    val semanticsMod = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    Box(
        semanticsMod.drawAsPicture {
            val k = size.width / 24f
            scale(k, pivot = Offset.Zero) {
                drawRitmIcon(icon, color, buildIconPaths(icon))
            }
        }
    )
}

/**
 * Рисует значок в свою картинку и показывает её. Тонкие контуры рендер Android держит в общем кэше
 * видеопамяти, и когда кэш сбивался (например, эмулятор открыли из сохранённого состояния),
 * от значков оставалась одна заливка без линий. Картинка от этого кэша не зависит.
 */
internal fun Modifier.drawAsPicture(draw: DrawScope.() -> Unit): Modifier = drawWithCache {
    val w = ceil(size.width).toInt()
    val h = ceil(size.height).toInt()
    if (w <= 0 || h <= 0) return@drawWithCache onDrawBehind {}
    val picture = ImageBitmap(w, h)
    CanvasDrawScope().draw(this, layoutDirection, Canvas(picture), size, draw)
    onDrawBehind { drawImage(picture) }
}

@Composable
fun IconChip(
    icon: RitmIcon,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    spinning: Boolean = false,
    contentDescription: String? = null
) {
    val c = LocalRitmColors.current
    val rotation = if (spinning) {
        val transition = rememberInfiniteTransition(label = "iconSpin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "spinAngle"
        )
        angle
    } else {
        0f
    }

    Box(
        modifier = modifier
            .livePress(RoundedCornerShape(14.dp), onClick, rim = false)
            .background(if (selected || spinning) c.accent.copy(alpha = 0.22f) else ritmTint(0.06f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        RitmIconView(
            icon = icon,
            color = if (selected || spinning) c.accent else c.textPrimary,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer { rotationZ = rotation },
            contentDescription = contentDescription
        )
    }
}

@Composable
fun SectionHeader(text: String) = SectionTitle(text)

private fun buildIconPaths(icon: RitmIcon): IconPaths = when (icon) {
    RitmIcon.BULB -> IconPaths(
        fill = Path().apply {
            moveTo(9.3f, 16.4f)
            cubicTo(9.3f, 14.9f, 6.4f, 13.4f, 6.4f, 9.7f)
            cubicTo(6.4f, 6.5f, 8.9f, 4.1f, 12f, 4.1f)
            cubicTo(15.1f, 4.1f, 17.6f, 6.5f, 17.6f, 9.7f)
            cubicTo(17.6f, 13.4f, 14.7f, 14.9f, 14.7f, 16.4f)
            close()
        },
        secondary = Path().apply {
            moveTo(10.3f, 10.8f)
            lineTo(12f, 12.6f)
            lineTo(13.7f, 10.8f)
            moveTo(12f, 12.6f)
            lineTo(12f, 16.2f)
        }
    )

    RitmIcon.MOON -> IconPaths(
        fill = Path().apply {
            moveTo(14.8f, 3.8f)
            cubicTo(9.8f, 4.3f, 6.0f, 8.4f, 6.0f, 13.2f)
            cubicTo(6.0f, 17.9f, 9.8f, 21.0f, 14.5f, 20.4f)
            cubicTo(16.5f, 20.1f, 18.2f, 19.2f, 19.4f, 17.8f)
            cubicTo(16.1f, 18.2f, 12.6f, 15.9f, 12.3f, 12.2f)
            cubicTo(12.0f, 8.8f, 14.1f, 5.6f, 17.2f, 4.3f)
            cubicTo(16.4f, 4.0f, 15.6f, 3.7f, 14.8f, 3.8f)
            close()
        },
        secondary = Path().apply {
            moveTo(18.6f, 5.2f)
            lineTo(19.1f, 6.7f)
            lineTo(20.6f, 7.2f)
            lineTo(19.1f, 7.7f)
            lineTo(18.6f, 9.2f)
            lineTo(18.1f, 7.7f)
            lineTo(16.6f, 7.2f)
            lineTo(18.1f, 6.7f)
            close()
        }
    )

    RitmIcon.CALENDAR -> IconPaths(
        fill = Path().apply {
            moveTo(3.2f, 8.4f)
            cubicTo(3.2f, 6.3f, 4.6f, 4.9f, 6.7f, 4.9f)
            lineTo(17.3f, 4.9f)
            cubicTo(19.4f, 4.9f, 20.8f, 6.3f, 20.8f, 8.4f)
            lineTo(20.8f, 10.2f)
            lineTo(3.2f, 10.2f)
            close()
        }
    )

    RitmIcon.REFRESH -> IconPaths(
        primary = Path().apply {
            moveTo(16.3f, 7.8f)
            lineTo(19.8f, 7.8f)
            lineTo(19.8f, 4.3f)
            moveTo(7.7f, 16.2f)
            lineTo(4.2f, 16.2f)
            lineTo(4.2f, 19.7f)
        }
    )

    RitmIcon.BELL -> IconPaths(
        fill = Path().apply {
            moveTo(6.3f, 16.2f)
            lineTo(6.3f, 11.1f)
            cubicTo(6.3f, 7.7f, 8.7f, 5.2f, 12f, 5.2f)
            cubicTo(15.3f, 5.2f, 17.7f, 7.7f, 17.7f, 11.1f)
            lineTo(17.7f, 16.2f)
            cubicTo(18.6f, 16.6f, 19.3f, 17.1f, 19.4f, 17.6f)
            lineTo(4.6f, 17.6f)
            cubicTo(4.7f, 17.1f, 5.4f, 16.6f, 6.3f, 16.2f)
            close()
        }
    )

    RitmIcon.HOUSE -> IconPaths(
        fill = Path().apply {
            moveTo(5.6f, 10.6f)
            lineTo(12f, 5.1f)
            lineTo(18.4f, 10.6f)
            lineTo(18.4f, 18.8f)
            cubicTo(18.4f, 19.5f, 17.8f, 20.1f, 17.1f, 20.1f)
            lineTo(6.9f, 20.1f)
            cubicTo(6.2f, 20.1f, 5.6f, 19.5f, 5.6f, 18.8f)
            close()
        },
        primary = Path().apply {
            moveTo(2.9f, 11.3f)
            lineTo(12f, 3.6f)
            lineTo(21.1f, 11.3f)
            moveTo(5.6f, 9.6f)
            lineTo(5.6f, 18.7f)
            cubicTo(5.6f, 19.5f, 6.2f, 20.1f, 7.0f, 20.1f)
            lineTo(17.0f, 20.1f)
            cubicTo(17.8f, 20.1f, 18.4f, 19.5f, 18.4f, 18.7f)
            lineTo(18.4f, 9.6f)
        },
        secondary = Path().apply {
            moveTo(9.8f, 20.1f)
            lineTo(9.8f, 14.9f)
            cubicTo(9.8f, 13.7f, 10.8f, 12.9f, 12f, 12.9f)
            cubicTo(13.2f, 12.9f, 14.2f, 13.7f, 14.2f, 14.9f)
            lineTo(14.2f, 20.1f)
        }
    )

    RitmIcon.EYE -> IconPaths(
        fill = Path().apply {
            moveTo(2.4f, 12f)
            cubicTo(5.2f, 7.3f, 8.6f, 5.6f, 12f, 5.6f)
            cubicTo(15.4f, 5.6f, 18.8f, 7.3f, 21.6f, 12f)
            cubicTo(18.8f, 16.7f, 15.4f, 18.4f, 12f, 18.4f)
            cubicTo(8.6f, 18.4f, 5.2f, 16.7f, 2.4f, 12f)
            close()
        }
    )

    RitmIcon.DROP -> IconPaths(
        fill = Path().apply {
            moveTo(12f, 3.2f)
            cubicTo(12f, 3.2f, 5.6f, 10.2f, 5.6f, 14.4f)
            cubicTo(5.6f, 18.1f, 8.5f, 20.9f, 12f, 20.9f)
            cubicTo(15.5f, 20.9f, 18.4f, 18.1f, 18.4f, 14.4f)
            cubicTo(18.4f, 10.2f, 12f, 3.2f, 12f, 3.2f)
            close()
        },
        secondary = Path().apply {
            moveTo(9.0f, 14.8f)
            cubicTo(9.0f, 16.3f, 10.0f, 17.5f, 11.4f, 17.8f)
        }
    )

    RitmIcon.GLASS -> IconPaths(
        primary = Path().apply {
            moveTo(9.2f, 6.6f)
            lineTo(9.2f, 5.4f)
            cubicTo(9.2f, 4.1f, 10.2f, 3.2f, 11.5f, 3.2f)
            lineTo(18.5f, 3.2f)
            cubicTo(19.8f, 3.2f, 20.8f, 4.1f, 20.8f, 5.4f)
            lineTo(20.8f, 12.6f)
            cubicTo(20.8f, 13.9f, 19.8f, 14.8f, 18.5f, 14.8f)
            lineTo(17.4f, 14.8f)
        }
    )

    RitmIcon.EMPTY -> IconPaths(
        fill = Path().apply {
            moveTo(3.4f, 14.2f)
            lineTo(8.1f, 14.2f)
            cubicTo(8.7f, 14.2f, 9.2f, 16.2f, 10.5f, 16.2f)
            lineTo(13.5f, 16.2f)
            cubicTo(14.8f, 16.2f, 15.3f, 14.2f, 15.9f, 14.2f)
            lineTo(20.6f, 14.2f)
            lineTo(20.6f, 17.8f)
            cubicTo(20.6f, 19.3f, 19.4f, 20.4f, 17.9f, 20.4f)
            lineTo(6.1f, 20.4f)
            cubicTo(4.6f, 20.4f, 3.4f, 19.3f, 3.4f, 17.8f)
            close()
        },
        primary = Path().apply {
            moveTo(3.4f, 14.2f)
            lineTo(8.1f, 14.2f)
            cubicTo(8.7f, 14.2f, 9.2f, 16.2f, 10.5f, 16.2f)
            lineTo(13.5f, 16.2f)
            cubicTo(14.8f, 16.2f, 15.3f, 14.2f, 15.9f, 14.2f)
            lineTo(20.6f, 14.2f)
        }
    )

    RitmIcon.WARNING -> IconPaths(
        fill = Path().apply {
            moveTo(10.6f, 4.7f)
            cubicTo(11.2f, 3.6f, 12.8f, 3.6f, 13.4f, 4.7f)
            lineTo(20.5f, 17.4f)
            cubicTo(21.1f, 18.5f, 20.3f, 19.8f, 19.0f, 19.8f)
            lineTo(5.0f, 19.8f)
            cubicTo(3.7f, 19.8f, 2.9f, 18.5f, 3.5f, 17.4f)
            close()
        }
    )

    RitmIcon.STAR -> IconPaths(
        fill = Path().apply {
            moveTo(12f, 3.2f)
            lineTo(14.6f, 8.4f)
            lineTo(20.4f, 9.3f)
            lineTo(16.2f, 13.4f)
            lineTo(17.2f, 19.2f)
            lineTo(12f, 16.5f)
            lineTo(6.8f, 19.2f)
            lineTo(7.8f, 13.4f)
            lineTo(3.6f, 9.3f)
            lineTo(9.4f, 8.4f)
            close()
        }
    )

    RitmIcon.PIN -> IconPaths(
        fill = Path().apply {
            moveTo(12f, 20.8f)
            cubicTo(12f, 20.8f, 18.2f, 14.6f, 18.2f, 9.8f)
            cubicTo(18.2f, 6.2f, 15.4f, 3.5f, 12f, 3.5f)
            cubicTo(8.6f, 3.5f, 5.8f, 6.2f, 5.8f, 9.8f)
            cubicTo(5.8f, 14.6f, 12f, 20.8f, 12f, 20.8f)
            close()
        }
    )

    RitmIcon.PLAY -> IconPaths(
        fill = Path().apply {
            moveTo(7.4f, 5.9f)
            cubicTo(7.4f, 4.9f, 8.5f, 4.3f, 9.4f, 4.8f)
            lineTo(18.6f, 10.6f)
            cubicTo(19.4f, 11.1f, 19.4f, 12.9f, 18.6f, 13.4f)
            lineTo(9.4f, 19.2f)
            cubicTo(8.5f, 19.7f, 7.4f, 19.1f, 7.4f, 18.1f)
            close()
        }
    )

    RitmIcon.CHECK -> IconPaths(
        primary = Path().apply {
            moveTo(4.8f, 12.6f)
            lineTo(9.6f, 17.4f)
            lineTo(19.2f, 6.8f)
        }
    )

    RitmIcon.CHEVRON_DOWN -> IconPaths(
        primary = Path().apply {
            moveTo(6.5f, 9.4f)
            lineTo(12f, 15f)
            lineTo(17.5f, 9.4f)
        }
    )

    RitmIcon.KEY -> IconPaths(
        primary = Path().apply {
            moveTo(12.2f, 11.8f)
            lineTo(20.6f, 11.8f)
            moveTo(19.8f, 11.8f)
            lineTo(19.8f, 15.2f)
            moveTo(16.6f, 11.8f)
            lineTo(16.6f, 14.4f)
        }
    )

    else -> IconPaths()
}

private fun DrawScope.drawRitmIcon(icon: RitmIcon, color: Color, paths: IconPaths) {
    val st = Stroke(width = 1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val softTint = color.copy(alpha = 0.17f)

    when (icon) {
        RitmIcon.BULB -> {
            paths.fill?.let {
                drawPath(it, softTint)
                drawPath(it, color, style = st)
            }
            paths.secondary?.let { drawPath(it, color.copy(alpha = 0.8f), style = Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            drawLine(color, Offset(9.8f, 18.8f), Offset(14.2f, 18.8f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(10.8f, 21f), Offset(13.2f, 21f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(12f, 1.8f), Offset(12f, 2.4f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(4.8f, 4.9f), Offset(5.7f, 5.7f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(19.2f, 4.9f), Offset(18.3f, 5.7f), strokeWidth = 1.85f, cap = StrokeCap.Round)
        }

        RitmIcon.MOON -> {
            paths.fill?.let {
                drawPath(it, softTint)
                drawPath(it, color, style = st)
            }
            paths.secondary?.let {
                drawPath(it, color)
            }
        }

        RitmIcon.CALENDAR -> {
            paths.fill?.let { drawPath(it, softTint) }
            drawRoundRect(color, Offset(3.2f, 4.9f), Size(17.6f, 15.8f), CornerRadius(3.6f, 3.6f), style = st)
            drawLine(color, Offset(3.4f, 10.2f), Offset(20.6f, 10.2f), strokeWidth = 1.75f, cap = StrokeCap.Round)
            drawLine(color, Offset(8f, 2.9f), Offset(8f, 6.2f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawLine(color, Offset(16f, 2.9f), Offset(16f, 6.2f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawCircle(color, radius = 1.25f, center = Offset(8.2f, 13.7f))
            drawCircle(color, radius = 1.25f, center = Offset(12f, 13.7f))
            drawCircle(color, radius = 1.25f, center = Offset(15.8f, 13.7f))
            drawCircle(color, radius = 1.25f, center = Offset(8.2f, 17.1f))
            drawCircle(color.copy(alpha = 0.55f), radius = 1.25f, center = Offset(12f, 17.1f))
        }

        RitmIcon.BUS -> {
            drawRoundRect(softTint, Offset(4.8f, 4.0f), Size(14.4f, 14.8f), CornerRadius(3.8f, 3.8f))
            drawRoundRect(color, Offset(4.8f, 4.0f), Size(14.4f, 14.8f), CornerRadius(3.8f, 3.8f), style = st)
            drawRoundRect(softTint, Offset(6.5f, 6.8f), Size(11f, 5.4f), CornerRadius(1.8f, 1.8f))
            drawRoundRect(color, Offset(6.5f, 6.8f), Size(11f, 5.4f), CornerRadius(1.8f, 1.8f), style = Stroke(1.5f))
            drawLine(color, Offset(9.5f, 5.4f), Offset(14.5f, 5.4f), strokeWidth = 1.5f, cap = StrokeCap.Round)
            drawCircle(color, radius = 1.35f, center = Offset(8.0f, 15.4f))
            drawCircle(color, radius = 1.35f, center = Offset(16.0f, 15.4f))
            drawLine(color, Offset(7.4f, 18.9f), Offset(7.4f, 20.6f), strokeWidth = 2.2f, cap = StrokeCap.Round)
            drawLine(color, Offset(16.6f, 18.9f), Offset(16.6f, 20.6f), strokeWidth = 2.2f, cap = StrokeCap.Round)
        }

        RitmIcon.SLIDERS -> {
            drawLine(color, Offset(3.5f, 6.5f), Offset(6.4f, 6.5f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(11.6f, 6.5f), Offset(20.5f, 6.5f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawCircle(softTint, radius = 2.5f, center = Offset(9f, 6.5f))
            drawCircle(color, radius = 2.5f, center = Offset(9f, 6.5f), style = st)

            drawLine(color, Offset(3.5f, 12f), Offset(12.4f, 12f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(17.6f, 12f), Offset(20.5f, 12f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawCircle(softTint, radius = 2.5f, center = Offset(15f, 12f))
            drawCircle(color, radius = 2.5f, center = Offset(15f, 12f), style = st)

            drawLine(color, Offset(3.5f, 17.5f), Offset(6.9f, 17.5f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(12.1f, 17.5f), Offset(20.5f, 17.5f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawCircle(softTint, radius = 2.5f, center = Offset(9.5f, 17.5f))
            drawCircle(color, radius = 2.5f, center = Offset(9.5f, 17.5f), style = st)
        }

        RitmIcon.REFRESH -> {
            drawArc(
                color, startAngle = -155f, sweepAngle = 122f, useCenter = false,
                topLeft = Offset(4.2f, 4.2f), size = Size(15.6f, 15.6f), style = st
            )
            drawArc(
                color, startAngle = 25f, sweepAngle = 122f, useCenter = false,
                topLeft = Offset(4.2f, 4.2f), size = Size(15.6f, 15.6f), style = st
            )
            paths.primary?.let { drawPath(it, color, style = st) }
        }

        RitmIcon.BELL -> {
            drawCircle(color, radius = 1.3f, center = Offset(12f, 3.8f), style = st)
            paths.fill?.let {
                drawPath(it, softTint)
                drawPath(it, color, style = st)
            }
            drawArc(
                color, startAngle = 20f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(9.6f, 17.4f), size = Size(4.8f, 3.6f), style = st
            )
        }

        RitmIcon.CLOCK -> {
            drawCircle(softTint, radius = 8.8f, center = Offset(12f, 12f))
            drawCircle(color, radius = 8.8f, center = Offset(12f, 12f), style = st)
            drawLine(color, Offset(12f, 7.2f), Offset(12f, 12f), strokeWidth = 1.9f, cap = StrokeCap.Round)
            drawLine(color, Offset(12f, 12f), Offset(15.4f, 14.0f), strokeWidth = 1.9f, cap = StrokeCap.Round)
            drawCircle(color, radius = 1.25f, center = Offset(12f, 12f))
        }

        RitmIcon.HOUSE -> {
            paths.fill?.let { drawPath(it, softTint) }
            paths.primary?.let { drawPath(it, color, style = st) }
            paths.secondary?.let { drawPath(it, color, style = st) }
        }

        RitmIcon.EYE -> {
            paths.fill?.let {
                drawPath(it, softTint)
                drawPath(it, color, style = st)
            }
            drawCircle(color, radius = 3.2f, center = Offset(12f, 12f), style = st)
            drawCircle(color, radius = 1.2f, center = Offset(12f, 12f))
        }

        RitmIcon.DROP -> {
            paths.fill?.let {
                drawPath(it, softTint)
                drawPath(it, color, style = st)
            }
            paths.secondary?.let { drawPath(it, color.copy(alpha = 0.7f), style = Stroke(1.5f, cap = StrokeCap.Round)) }
        }

        RitmIcon.GLASS -> {
            paths.primary?.let { drawPath(it, color.copy(alpha = 0.7f), style = st) }
            drawRoundRect(softTint, Offset(3.4f, 6.8f), Size(14f, 14f), CornerRadius(3.5f, 3.5f))
            drawRoundRect(color, Offset(3.4f, 6.8f), Size(14f, 14f), CornerRadius(3.5f, 3.5f), style = st)
            drawLine(color.copy(alpha = 0.85f), Offset(7.0f, 12.2f), Offset(10.6f, 8.8f), strokeWidth = 1.7f, cap = StrokeCap.Round)
            drawLine(color.copy(alpha = 0.85f), Offset(10.2f, 17.6f), Offset(14.0f, 13.8f), strokeWidth = 1.7f, cap = StrokeCap.Round)
        }

        RitmIcon.EMPTY -> {
            paths.fill?.let { drawPath(it, softTint) }
            drawRoundRect(color, Offset(3.4f, 4.2f), Size(17.2f, 16.2f), CornerRadius(3.5f, 3.5f), style = st)
            paths.primary?.let { drawPath(it, color, style = st) }
            drawCircle(color.copy(alpha = 0.65f), radius = 1.1f, center = Offset(8.5f, 9.2f))
            drawCircle(color.copy(alpha = 0.65f), radius = 1.1f, center = Offset(15.5f, 9.2f))
        }

        RitmIcon.SHARE -> {
            drawLine(color, Offset(8.4f, 10.6f), Offset(15.1f, 6.9f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(8.4f, 13.4f), Offset(15.1f, 17.1f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawCircle(softTint, radius = 2.7f, center = Offset(17.5f, 5.6f))
            drawCircle(color, radius = 2.7f, center = Offset(17.5f, 5.6f), style = st)
            drawCircle(softTint, radius = 2.7f, center = Offset(6.1f, 12f))
            drawCircle(color, radius = 2.7f, center = Offset(6.1f, 12f), style = st)
            drawCircle(softTint, radius = 2.7f, center = Offset(17.5f, 18.4f))
            drawCircle(color, radius = 2.7f, center = Offset(17.5f, 18.4f), style = st)
        }

        RitmIcon.WARNING -> {
            paths.fill?.let {
                drawPath(it, softTint)
                drawPath(it, color, style = st)
            }
            drawLine(color, Offset(12f, 9.2f), Offset(12f, 13.8f), strokeWidth = 2f, cap = StrokeCap.Round)
            drawCircle(color, radius = 1.15f, center = Offset(12f, 16.7f))
        }

        RitmIcon.STAR, RitmIcon.PLAY -> {
            paths.fill?.let {
                drawPath(it, softTint)
                drawPath(it, color, style = st)
            }
        }

        RitmIcon.PIN -> {
            paths.fill?.let {
                drawPath(it, softTint)
                drawPath(it, color, style = st)
            }
            drawCircle(color, radius = 2.4f, center = Offset(12f, 9.9f), style = st)
        }

        RitmIcon.PLUS -> {
            drawCircle(softTint, radius = 8.5f, center = Offset(12f, 12f))
            drawLine(color, Offset(12f, 6.2f), Offset(12f, 17.8f), strokeWidth = 2.1f, cap = StrokeCap.Round)
            drawLine(color, Offset(6.2f, 12f), Offset(17.8f, 12f), strokeWidth = 2.1f, cap = StrokeCap.Round)
        }

        RitmIcon.MINUS -> {
            drawCircle(softTint, radius = 8.5f, center = Offset(12f, 12f))
            drawLine(color, Offset(6.2f, 12f), Offset(17.8f, 12f), strokeWidth = 2.1f, cap = StrokeCap.Round)
        }

        RitmIcon.SEARCH -> {
            drawCircle(softTint, radius = 6.4f, center = Offset(10.4f, 10.4f))
            drawCircle(color, radius = 6.4f, center = Offset(10.4f, 10.4f), style = st)
            drawLine(color, Offset(15.2f, 15.2f), Offset(19.8f, 19.8f), strokeWidth = 2.2f, cap = StrokeCap.Round)
        }

        RitmIcon.PAUSE -> {
            drawRoundRect(softTint, Offset(6.2f, 5.2f), Size(3.8f, 13.6f), CornerRadius(1.6f, 1.6f))
            drawRoundRect(color, Offset(6.2f, 5.2f), Size(3.8f, 13.6f), CornerRadius(1.6f, 1.6f), style = st)
            drawRoundRect(softTint, Offset(14.0f, 5.2f), Size(3.8f, 13.6f), CornerRadius(1.6f, 1.6f))
            drawRoundRect(color, Offset(14.0f, 5.2f), Size(3.8f, 13.6f), CornerRadius(1.6f, 1.6f), style = st)
        }

        RitmIcon.CHECK, RitmIcon.CHEVRON_DOWN -> {
            paths.primary?.let { drawPath(it, color, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }

        RitmIcon.CROSSHAIR -> {
            drawCircle(softTint, radius = 3.2f, center = Offset(12f, 12f))
            drawCircle(color, radius = 6.5f, center = Offset(12f, 12f), style = st)
            drawCircle(color, radius = 1.6f, center = Offset(12f, 12f))
            drawLine(color, Offset(12f, 2.6f), Offset(12f, 5.6f), strokeWidth = 1.9f, cap = StrokeCap.Round)
            drawLine(color, Offset(12f, 18.4f), Offset(12f, 21.4f), strokeWidth = 1.9f, cap = StrokeCap.Round)
            drawLine(color, Offset(2.6f, 12f), Offset(5.6f, 12f), strokeWidth = 1.9f, cap = StrokeCap.Round)
            drawLine(color, Offset(18.4f, 12f), Offset(21.4f, 12f), strokeWidth = 1.9f, cap = StrokeCap.Round)
        }

        RitmIcon.CHART -> {
            drawRoundRect(softTint, Offset(4f, 12.6f), Size(3.4f, 6.4f), CornerRadius(1.2f, 1.2f))
            drawRoundRect(color, Offset(4f, 12.6f), Size(3.4f, 6.4f), CornerRadius(1.2f, 1.2f), style = st)
            drawRoundRect(softTint, Offset(10.3f, 8.2f), Size(3.4f, 10.8f), CornerRadius(1.2f, 1.2f))
            drawRoundRect(color, Offset(10.3f, 8.2f), Size(3.4f, 10.8f), CornerRadius(1.2f, 1.2f), style = st)
            drawRoundRect(softTint, Offset(16.6f, 4.6f), Size(3.4f, 14.4f), CornerRadius(1.2f, 1.2f))
            drawRoundRect(color, Offset(16.6f, 4.6f), Size(3.4f, 14.4f), CornerRadius(1.2f, 1.2f), style = st)
        }

        RitmIcon.KEY -> {
            drawCircle(softTint, radius = 4.2f, center = Offset(8.0f, 11.8f))
            drawCircle(color, radius = 4.2f, center = Offset(8.0f, 11.8f), style = st)
            drawCircle(color, radius = 1.1f, center = Offset(7.4f, 11.8f))
            paths.primary?.let { drawPath(it, color, style = st) }
        }

        // Карандаш — «редактировать».
        RitmIcon.PENCIL -> {
            val body = Path().apply {
                moveTo(15.4f, 4.4f); lineTo(19.6f, 8.6f); lineTo(8.8f, 19.4f); lineTo(4.6f, 15.2f); close()
            }
            drawPath(body, softTint)
            drawPath(body, color, style = st)
            val tip = Path().apply { moveTo(4.6f, 15.2f); lineTo(3.8f, 20.2f); lineTo(8.8f, 19.4f) }
            drawPath(tip, color, style = st)
            drawLine(color, Offset(13.2f, 6.6f), Offset(17.4f, 10.8f), strokeWidth = 1.85f, cap = StrokeCap.Round)
        }

        // Геймпад — мини-игры.
        RitmIcon.GAMEPAD -> {
            val body = Path().apply {
                moveTo(7.2f, 7.4f); lineTo(16.8f, 7.4f)
                cubicTo(19.6f, 7.4f, 21.2f, 9.6f, 21.6f, 13.2f)
                cubicTo(22.0f, 16.6f, 20.6f, 18.4f, 18.8f, 18.4f)
                cubicTo(17.2f, 18.4f, 16.4f, 16.2f, 15.0f, 15.4f); lineTo(9.0f, 15.4f)
                cubicTo(7.6f, 16.2f, 6.8f, 18.4f, 5.2f, 18.4f)
                cubicTo(3.4f, 18.4f, 2.0f, 16.6f, 2.4f, 13.2f)
                cubicTo(2.8f, 9.6f, 4.4f, 7.4f, 7.2f, 7.4f); close()
            }
            drawPath(body, softTint)
            drawPath(body, color, style = st)
            drawLine(color, Offset(7.4f, 9.8f), Offset(7.4f, 13.4f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(5.6f, 11.6f), Offset(9.2f, 11.6f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawCircle(color, radius = 1.15f, center = Offset(16.2f, 10.4f))
            drawCircle(color, radius = 1.15f, center = Offset(18.0f, 12.8f))
        }

        // Тележка — цены в магазинах.
        RitmIcon.CART -> {
            val body = Path().apply { moveTo(6.2f, 7.2f); lineTo(20.4f, 7.2f); lineTo(18.6f, 14.8f); lineTo(7.8f, 14.8f); close() }
            drawPath(body, softTint)
            drawPath(body, color, style = st)
            drawLine(color, Offset(2.8f, 4.2f), Offset(5.4f, 4.2f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(5.4f, 4.2f), Offset(6.2f, 7.2f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawCircle(color, radius = 1.5f, center = Offset(9.2f, 18.8f))
            drawCircle(color, radius = 1.5f, center = Offset(17.0f, 18.8f))
        }

        // Билет — афиша.
        RitmIcon.TICKET -> {
            val body = Path().apply {
                moveTo(3.4f, 6.4f); lineTo(20.6f, 6.4f); lineTo(20.6f, 9.8f)
                cubicTo(18.2f, 10.2f, 18.2f, 13.8f, 20.6f, 14.2f); lineTo(20.6f, 17.6f); lineTo(3.4f, 17.6f); lineTo(3.4f, 14.2f)
                cubicTo(5.8f, 13.8f, 5.8f, 10.2f, 3.4f, 9.8f); close()
            }
            drawPath(body, softTint)
            drawPath(body, color, style = st)
            listOf(9f, 12f, 15f).forEach { drawCircle(color, radius = 0.9f, center = Offset(14.4f, it)) }
        }

        // Трубка — телефоны служб.
        RitmIcon.PHONE -> {
            val body = Path().apply {
                moveTo(7.4f, 3.8f); lineTo(9.8f, 8.6f); lineTo(7.8f, 10.4f)
                cubicTo(9.0f, 13.0f, 11.0f, 15.0f, 13.6f, 16.2f); lineTo(15.4f, 14.2f); lineTo(20.2f, 16.6f)
                cubicTo(20.0f, 19.0f, 18.4f, 20.4f, 16.4f, 20.2f)
                cubicTo(9.6f, 19.4f, 4.6f, 14.4f, 3.8f, 7.6f)
                cubicTo(3.6f, 5.6f, 5.0f, 4.0f, 7.4f, 3.8f); close()
            }
            drawPath(body, softTint)
            drawPath(body, color, style = st)
        }

        // Газета — новости.
        // Четыре стрелки — кнопка, за которую перетаскивают плитку.
        RitmIcon.MOVE -> {
            val arrows = Path().apply {
                moveTo(12f, 3f); lineTo(12f, 21f); moveTo(3f, 12f); lineTo(21f, 12f)
                moveTo(9.4f, 5.6f); lineTo(12f, 3f); lineTo(14.6f, 5.6f)
                moveTo(9.4f, 18.4f); lineTo(12f, 21f); lineTo(14.6f, 18.4f)
                moveTo(5.6f, 9.4f); lineTo(3f, 12f); lineTo(5.6f, 14.6f)
                moveTo(18.4f, 9.4f); lineTo(21f, 12f); lineTo(18.4f, 14.6f)
            }
            drawPath(arrows, color, style = Stroke(2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        RitmIcon.MENU -> listOf(6.4f, 12f, 17.6f).forEach { y ->
            drawLine(color, Offset(4f, y), Offset(20f, y), strokeWidth = 1.9f, cap = StrokeCap.Round)
        }

        // Чашка — заведения.
        RitmIcon.CUP -> {
            val cup = Path().apply {
                moveTo(5f, 9f); lineTo(16f, 9f); lineTo(16f, 14f)
                cubicTo(16f, 17f, 14f, 19.2f, 10.5f, 19.2f); cubicTo(7f, 19.2f, 5f, 17f, 5f, 14f); close()
            }
            drawPath(cup, softTint)
            drawPath(cup, color, style = st)
            drawPath(Path().apply { moveTo(16f, 10.4f); lineTo(17.4f, 10.4f); cubicTo(20.8f, 10.4f, 20.8f, 15.4f, 17.4f, 15.4f); lineTo(16f, 15.4f) }, color, style = st)
            drawLine(color, Offset(8.4f, 3.6f), Offset(8.4f, 6f), strokeWidth = 1.7f, cap = StrokeCap.Round)
            drawLine(color, Offset(12.4f, 3.6f), Offset(12.4f, 6f), strokeWidth = 1.7f, cap = StrokeCap.Round)
        }

        RitmIcon.HELP -> {
            drawCircle(softTint, 8.8f, Offset(12f, 12f))
            drawCircle(color, 8.8f, Offset(12f, 12f), style = st)
            drawPath(Path().apply { moveTo(9.4f, 9.6f); cubicTo(9.6f, 6.4f, 14.8f, 6.6f, 14.6f, 9.8f); cubicTo(14.5f, 11.8f, 12f, 11.8f, 12f, 13.8f) }, color, style = st)
            drawCircle(color, 1.15f, Offset(12f, 16.6f))
        }

        RitmIcon.INFO -> {
            drawCircle(softTint, 8.8f, Offset(12f, 12f))
            drawCircle(color, 8.8f, Offset(12f, 12f), style = st)
            drawCircle(color, 1.15f, Offset(12f, 7.7f))
            drawLine(color, Offset(12f, 11.2f), Offset(12f, 16.6f), strokeWidth = 1.9f, cap = StrokeCap.Round)
        }

        RitmIcon.CROSS -> {
            drawLine(color, Offset(4.5f, 4.5f), Offset(19.5f, 19.5f), strokeWidth = 3.4f, cap = StrokeCap.Round)
            drawLine(color, Offset(19.5f, 4.5f), Offset(4.5f, 19.5f), strokeWidth = 3.4f, cap = StrokeCap.Round)
        }

        // Глобус — сайт.
        RitmIcon.GLOBE -> {
            drawCircle(softTint, 8.8f, Offset(12f, 12f))
            drawCircle(color, 8.8f, Offset(12f, 12f), style = st)
            drawOval(color, Offset(8.2f, 3.2f), Size(7.6f, 17.6f), style = st)
            drawLine(color, Offset(3.4f, 12f), Offset(20.6f, 12f), strokeWidth = 1.7f, cap = StrokeCap.Round)
        }

        // Бумажный самолётик — Telegram-бот.
        RitmIcon.TELEGRAM -> {
            val plane = Path().apply { moveTo(3.2f, 11.4f); lineTo(20.8f, 4.2f); lineTo(17.6f, 19.8f); lineTo(10.4f, 14.4f); close() }
            drawPath(plane, softTint)
            drawPath(plane, color, style = st)
            drawPath(Path().apply { moveTo(20.8f, 4.2f); lineTo(10.4f, 14.4f); lineTo(10.4f, 19.4f); lineTo(13.4f, 16.6f) }, color, style = st)
        }

        RitmIcon.NEWS -> {
            drawRoundRect(softTint, Offset(3.6f, 4.4f), Size(16.8f, 15.2f), CornerRadius(2.4f, 2.4f))
            drawRoundRect(color, Offset(3.6f, 4.4f), Size(16.8f, 15.2f), CornerRadius(2.4f, 2.4f), style = st)
            drawRoundRect(color, Offset(6.8f, 8.0f), Size(4.2f, 4.2f), CornerRadius(0.8f, 0.8f), style = st)
            drawLine(color, Offset(13.8f, 8.4f), Offset(17.2f, 8.4f), strokeWidth = 1.7f, cap = StrokeCap.Round)
            drawLine(color, Offset(13.8f, 11.8f), Offset(17.2f, 11.8f), strokeWidth = 1.7f, cap = StrokeCap.Round)
            drawLine(color, Offset(6.8f, 15.8f), Offset(17.2f, 15.8f), strokeWidth = 1.7f, cap = StrokeCap.Round)
        }

        // Хлопушка — кино.
        RitmIcon.FILM -> {
            drawRoundRect(softTint, Offset(3.6f, 10.2f), Size(16.8f, 9.6f), CornerRadius(1.8f, 1.8f))
            drawRoundRect(color, Offset(3.6f, 10.2f), Size(16.8f, 9.6f), CornerRadius(1.8f, 1.8f), style = st)
            val clap = Path().apply { moveTo(3.4f, 9.2f); lineTo(19.8f, 6.4f); lineTo(19.2f, 3.2f); lineTo(2.8f, 6.0f); close() }
            drawPath(clap, color, style = st)
            drawLine(color, Offset(7.4f, 5.4f), Offset(8.6f, 8.4f), strokeWidth = 1.85f, cap = StrokeCap.Round)
            drawLine(color, Offset(12.6f, 4.5f), Offset(13.8f, 7.5f), strokeWidth = 1.85f, cap = StrokeCap.Round)
        }

        // Четыре плитки 2×2 — «порядок плиток».
        RitmIcon.GRID -> {
            listOf(Offset(4f, 4f), Offset(13f, 4f), Offset(4f, 13f), Offset(13f, 13f)).forEachIndexed { i, o ->
                if (i == 0) drawRoundRect(softTint, o, Size(7f, 7f), CornerRadius(2f, 2f))
                drawRoundRect(color, o, Size(7f, 7f), CornerRadius(2f, 2f), style = st)
            }
        }
    }
}


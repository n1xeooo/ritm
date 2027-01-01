package com.nixeo.ritm

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.tanh

/**
 * «Живая» кнопка:
 *  - при нажатии чуть вырастает (≈6 dp с каждой стороны), чтобы края были видны из-под пальца;
 *  - размер и сдвиг идут по пружине, без рывков;
 *  - под пальцем мягкое светлое пятно, которое следует за ним;
 *  - если вести палец, кнопка немного тянется за ним и пружинит назад после отпускания;
 *  - [rim] — тонкая светлая линия по краю, чтобы кнопка не выглядела наклейкой.
 * Прокрутку не ломает: если список забрал жест, нажатие отменяется.
 */
fun Modifier.livePress(
    shape: Shape,
    onClick: () -> Unit,
    glow: Color = Color.White,
    glowAlpha: Float = 0.28f,
    rim: Boolean = true,
    growDp: Float = 6f,
    role: Role = Role.Button
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scale = remember { Animatable(1f) }
    val stretch = remember { Animatable(0f) }
    val shiftX = remember { Animatable(0f) }
    val shiftY = remember { Animatable(0f) }
    val light = remember { Animatable(0f) }
    val touch = remember { mutableStateOf(Offset.Zero) }
    val growPx = with(density) { growDp.dp.toPx() }
    val pullPx = with(density) { 8.dp.toPx() }
    val farPx = with(density) { 90.dp.toPx() }
    val springy = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)

    fun release() {
        scope.launch { scale.animateTo(1f, springy) }
        scope.launch { stretch.animateTo(0f, springy) }
        scope.launch { shiftX.animateTo(0f, springy) }
        scope.launch { shiftY.animateTo(0f, springy) }
        scope.launch { light.animateTo(0f, tween(260)) }
    }

    this
        .semantics {
            this.role = role
            onClick { onClick(); true }
        }
        .graphicsLayer {
            val target = scale.value
            scaleX = target * (1f + stretch.value)
            scaleY = target / (1f + stretch.value * 0.6f)
            translationX = shiftX.value
            translationY = shiftY.value
            this.shape = shape
            clip = true
        }
        .drawWithContent {
            drawContent()
            val a = light.value
            if (a > 0.001f) {
                val r = maxOf(size.minDimension * 1.4f, 120f)
                drawRect(
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = glowAlpha * a), Color.Transparent),
                        center = touch.value, radius = r
                    )
                )
            }
        }
        .then(if (rim) Modifier.border(0.6.dp, Color.White.copy(alpha = 0.32f), shape) else Modifier)
        .pointerInput(onClick) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val start = down.position
                touch.value = start
                val w = size.width.toFloat().coerceAtLeast(1f)
                val h = size.height.toFloat().coerceAtLeast(1f)
                // Рост в dp: широкой кнопке хватает 3%, маленькой — до 14%.
                val grow = (1f + 2f * growPx / minOf(w, h * 4f)).coerceIn(1.02f, 1.14f)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch { scale.animateTo(grow, springy) }
                scope.launch { light.animateTo(1f, tween(140)) }

                var cancelled = false
                var up = false
                while (!up && !cancelled) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) { cancelled = true; break }
                    if (!change.pressed) { up = true; break }
                    val p = change.position
                    touch.value = p
                    val dx = p.x - start.x
                    val dy = p.y - start.y
                    val far = hypot(dx, dy)
                    // Ушёл далеко за край — это уже не нажатие.
                    if (p.x < -w * 0.3f || p.x > w * 1.3f || p.y < -h - farPx * 0.5f || p.y > 2 * h + farPx * 0.5f) {
                        cancelled = true; break
                    }
                    val k = if (far > 0f) pullPx * tanh(far / farPx) / far else 0f
                    scope.launch { shiftX.snapTo(dx * k) }
                    scope.launch { shiftY.snapTo(dy * k * 0.5f) }
                    scope.launch { stretch.snapTo(0.04f * tanh(abs(dx) / farPx)) }
                    // Список забрал жест (прокрутка) — отменяем нажатие.
                    val fin = awaitPointerEvent(PointerEventPass.Final)
                    if (fin.changes.any { it.isConsumed }) { cancelled = true; break }
                }
                release()
                if (up && !cancelled) onClick()
            }
        }
}

/**
 * Кнопка «как у Apple» на замену material Button: те же параметры, но круглые края, живой отклик
 * на палец и светлая линия по краю. Форма всегда «пилюля» — параметр shape оставлен для совместимости.
 */
@androidx.compose.runtime.Composable
fun LiveButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") shape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    colors: androidx.compose.material3.ButtonColors = androidx.compose.material3.ButtonDefaults.buttonColors(),
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val pill = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    val bg = if (enabled) colors.containerColor else colors.disabledContainerColor
    val fg = if (enabled) colors.contentColor else colors.disabledContentColor
    androidx.compose.foundation.layout.Row(
        modifier
            .heightIn(min = 48.dp)
            .then(if (enabled) Modifier.livePress(pill, onClick) else Modifier.clip(pill))
            .background(bg)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides fg,
            content = { content() }
        )
    }
}

/** Вторичная кнопка-«пилюля»: прозрачная, с тонкой рамкой; живой отклик как у [LiveButton]. */
@androidx.compose.runtime.Composable
fun LiveOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") shape: Shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val c = LocalRitmColors.current
    val pill = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    androidx.compose.foundation.layout.Row(
        modifier
            .heightIn(min = 48.dp)
            .then(if (enabled) Modifier.livePress(pill, onClick, glow = c.accent, glowAlpha = 0.18f, rim = false) else Modifier.clip(pill))
            .border(1.dp, c.textSecondary.copy(alpha = if (enabled) 0.35f else 0.15f), pill)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides c.textPrimary.copy(alpha = if (enabled) 1f else 0.4f),
            content = { content() }
        )
    }
}

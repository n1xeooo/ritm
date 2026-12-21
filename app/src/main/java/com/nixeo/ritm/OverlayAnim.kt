package com.nixeo.ritm

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Анимация всплывающего окна: при открытии панель «вырастает» из центра (0.86 → 1, лёгкая пружина),
 * при закрытии — сжимается и тает, и только потом окно убирается. Затемнение под ним — в такт.
 */
class OverlayAnim internal constructor(
    internal val progress: Animatable<Float, *>,
    private val scope: CoroutineScope
) {
    private var closing = false

    /** Обёртка над закрытием: сначала анимация, потом [onClose]. Повторные нажатия игнорируются. */
    fun closing(onClose: () -> Unit): () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                progress.animateTo(0f, tween(170, easing = FastOutLinearInEasing))
                onClose()
            }
        }
    }
}

@Composable
fun rememberOverlayAnim(): OverlayAnim {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { progress.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) }
    return remember { OverlayAnim(progress, scope) }
}

/** Панель окна: масштаб и прозрачность по ходу анимации (ставить до clip). */
fun Modifier.expandIn(anim: OverlayAnim): Modifier = graphicsLayer {
    val v = anim.progress.value
    val s = 0.86f + 0.14f * v
    scaleX = s
    scaleY = s
    alpha = v.coerceIn(0f, 1f)
}

/** Затемнение под окном. */
fun Modifier.scrimIn(anim: OverlayAnim, maxAlpha: Float = 0.5f): Modifier = drawBehind {
    drawRect(Color.Black.copy(alpha = maxAlpha * anim.progress.value.coerceIn(0f, 1f)))
}

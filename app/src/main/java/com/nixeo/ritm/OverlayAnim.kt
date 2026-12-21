package com.nixeo.ritm

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Окно «вырастает» из центра при открытии: масштаб 0.86 → 1 с лёгкой пружиной и проявление.
 * Ставится на панель окна (до clip), один раз при появлении.
 */
fun Modifier.expandIn(): Modifier = composed {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)) }
    graphicsLayer {
        val v = p.value
        val s = 0.86f + 0.14f * v
        scaleX = s
        scaleY = s
        alpha = v.coerceIn(0f, 1f)
    }
}

/** Затемнение под окном плавно появляется вместе с ним. */
fun Modifier.scrimIn(maxAlpha: Float = 0.5f): Modifier = composed {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(maxAlpha, tween(220)) }
    background(Color.Black.copy(alpha = a.value))
}

package com.nixeo.ritm

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Где сейчас вкладки: 0 — первая, 1,5 — на полпути от второй к третьей. Подложка нижней панели и сами экраны
 * читают одно и то же положение, поэтому едут вместе — и за пальцем, и после нажатия.
 */
@Stable
class TabSlide(start: Int, private val last: Int = Tabs.order.lastIndex) {
    /** Границы обязательны: после резкого рывка пружина по инерции проскакивает за крайнюю вкладку. */
    val pos = Animatable(start.toFloat()).apply { updateBounds(0f, last.toFloat()) }
    var dragging by mutableStateOf(false)

    /** Нажали на дальнюю вкладку: едем с экрана на экран напрямую, а не через все промежуточные. */
    internal var jump by mutableStateOf<Pair<Int, Int>?>(null)

    suspend fun follow(target: Float) {
        jump = null
        pos.animateTo(target, spring(stiffness = Spring.StiffnessHigh))
    }

    suspend fun settle(index: Int) {
        if (jump?.second != index) {
            jump = if (abs(pos.value - index) > 1.01f) pos.value.roundToInt() to index else null
        }
        pos.animateTo(index.toFloat(), spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.001f))
        jump = null
    }

    /** Экраны, которые сейчас видны: один в покое, два в движении. */
    internal fun visible(): List<Int> {
        jump?.let { return listOf(it.first, it.second) }
        return pagesAt(pos.value, last)
    }

    companion object {
        internal fun pagesAt(pos: Float, last: Int): List<Int> {
            val left = floor(pos).toInt().coerceIn(0, last)
            val right = ceil(pos).toInt().coerceIn(0, last)
            return if (left == right) listOf(left) else listOf(left, right)
        }
    }

    /** Сдвиг экрана [index] в его ширинах: 0 — на месте, 1 — целиком справа. */
    internal fun shift(index: Int): Float {
        val (from, to) = jump ?: return index - pos.value
        val done = ((pos.value - from) / (to - from)).coerceIn(0f, 1f)
        val side = (to - from).sign
        return if (index == from) -done * side else (1f - done) * side
    }
}

/** Экраны вкладок по порядку нижней панели. [page] получает номер вкладки из [Tabs]; настройки живут на месте «Ще». */
@Composable
fun TabPages(slide: TabSlide, tab: Int, modifier: Modifier = Modifier, page: @Composable (Int) -> Unit) {
    val visible by remember(slide) { derivedStateOf { slide.visible() } }
    // Уходим с настроек — они и уезжают, а не превращаются на ходу в «Ще».
    val more = remember { intArrayOf(Tabs.MORE) }
    if (tab == Tabs.MORE || tab == Tabs.SETTINGS) more[0] = tab
    Box(modifier) {
        visible.forEach { i ->
            key(i) {
                Box(Modifier.fillMaxSize().graphicsLayer { translationX = slide.shift(i) * (size.width + 32.dp.toPx()) }) {
                    if (Tabs.order[i] != Tabs.MORE) page(Tabs.order[i])
                    else AnimatedContent(more[0], transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) }, label = "more") { page(it) }
                }
            }
        }
    }
}

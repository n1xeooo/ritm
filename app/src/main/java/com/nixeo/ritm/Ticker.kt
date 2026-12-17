package com.nixeo.ritm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * Тикает раз в [periodMs], только пока экран виден: свёрнули приложение — тики останавливаются,
 * вернулись — сразу тик и дальше по расписанию. Процесс «Ритма» может жить в фоне (служба
 * датчика), и обычный `while (true) { delay() }` будил бы телефон впустую.
 * [alignToPeriod] — тикать на границе периода (например, ровно в начале минуты).
 */
@Composable
fun TickWhileVisible(periodMs: Long, alignToPeriod: Boolean = false, onTick: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val tick = rememberUpdatedState(onTick)
    LaunchedEffect(lifecycleOwner, periodMs) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            tick.value()
            while (true) {
                delay(if (alignToPeriod) periodMs - System.currentTimeMillis() % periodMs else periodMs)
                tick.value()
            }
        }
    }
}

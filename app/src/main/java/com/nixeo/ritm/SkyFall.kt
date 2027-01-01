package com.nixeo.ritm

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.sin
import kotlin.random.Random

/** Осадки на фоне главной: по погоде, всегда одно или выключено. */
enum class SkyMode(val key: String) {
    AUTO("auto"), SNOW("snow"), RAIN("rain"), OFF("off");

    fun title(lang: AppLanguage): String = when (this) {
        AUTO -> lang.tr("По погоде", "За погодою", "By weather")
        SNOW -> lang.tr("Снег", "Сніг", "Snow")
        RAIN -> lang.tr("Дождь", "Дощ", "Rain")
        OFF -> lang.tr("Выкл.", "Вимк.", "Off")
    }

    companion object {
        fun of(key: String?): SkyMode = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class Fall { NONE, SNOW, RAIN }

/** «По погоде»: то, что идёт на улице; когда сухо, зимой — снег, в остальное время — ничего. */
fun fallFor(mode: SkyMode, weatherCode: Int?, month: Int): Fall = when (mode) {
    SkyMode.OFF -> Fall.NONE
    SkyMode.SNOW -> Fall.SNOW
    SkyMode.RAIN -> Fall.RAIN
    SkyMode.AUTO -> when (weatherCode) {
        in 71..77, 85, 86 -> Fall.SNOW
        in 51..67, in 80..82, 95, 96, 99 -> Fall.RAIN
        else -> if (month == 12 || month <= 2) Fall.SNOW else Fall.NONE
    }
}

private class Drop(var x: Float, var y: Float, val depth: Float, val phase: Float)

/** Анимацию не включаем при экономии заряда и если анимации выключены в системе. */
private fun motionAllowed(context: Context): Boolean {
    val saving = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
    val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    return !saving && scale > 0f
}

@Composable
fun SkyFall(fall: Fall, modifier: Modifier = Modifier) {
    if (fall == Fall.NONE) return
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val light = LocalRitmColors.current.light
    val drops = remember { List(36) { Drop(Random.nextFloat(), Random.nextFloat(), 0.4f + Random.nextFloat() * 0.6f, Random.nextFloat() * 6.28f) } }
    var allowed by remember { mutableStateOf(false) }
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(fall, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            allowed = motionAllowed(context)
            var last = 0L
            while (allowed) withFrameMillis { now ->
                // 30 кадров в секунду хватает, а батарея целее.
                if (now - last < 32) return@withFrameMillis
                val dt = if (last == 0L) 0f else ((now - last) / 1000f).coerceAtMost(0.1f)
                last = now
                drops.forEach { d ->
                    d.y += dt * d.depth * if (fall == Fall.SNOW) 0.07f else 0.75f
                    if (d.y > 1.05f) { d.y = -0.05f; d.x = Random.nextFloat() }
                }
                time = now
            }
        }
    }
    if (!allowed) return
    // В светлой теме серые хлопья похожи на пыль — снег белый и плотнее.
    val color = when {
        !light -> Color(0xFF9CC4E4)
        fall == Fall.SNOW -> Color.White
        else -> Color(0xFF6D8FB0)
    }
    val snowAlpha = if (light) 0.95f else 0.55f
    Canvas(modifier) {
        val t = time // чтение состояния здесь: перерисовывается только этот слой
        drops.forEach { d ->
            val y = d.y * size.height
            if (fall == Fall.SNOW) {
                val x = d.x * size.width + sin(t / 1400f + d.phase) * 18.dp.toPx()
                drawCircle(color.copy(alpha = d.depth * snowAlpha), d.depth * 2.6.dp.toPx(), Offset(x, y))
            } else {
                val x = d.x * size.width - d.y * 40.dp.toPx()
                drawLine(
                    color.copy(alpha = d.depth * 0.4f), Offset(x, y), Offset(x - 3.dp.toPx(), y + 16.dp.toPx() * d.depth),
                    d.depth * 1.4.dp.toPx(), StrokeCap.Round
                )
            }
        }
    }
}

package com.nixeo.ritm

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Liquid Glass — стекло, которое по-настоящему преломляет то, что под ним.
 *
 * Как устроено:
 *  1. GlassBackground рисует цветной фон приложения в GraphicsLayer (снимок «того, что под стеклом»).
 *  2. Каждая стеклянная поверхность (Modifier.liquidGlass) берёт из снимка ровно свой участок —
 *     по своему положению на экране — и рисует его через цепочку RenderEffect:
 *       размытие → усиление насыщенности (vibrancy) → AGSL-линза (Android 13+),
 *     которая у краёв преломляет фон внутрь с лёгкой хроматической аберрацией.
 *  3. Сверху — тонкая тонировка для читаемости, блик по краю (specular rim) и мягкий отсвет сверху.
 * При прокрутке участок снимка сдвигается вместе с карточкой, поэтому фон «течёт» под стеклом.
 *
 * Android 12 (API 31–32): размытие и насыщенность без линзы. Android 9–11: прежнее полупрозрачное стекло.
 * Эффект можно выключить в настройках («Дополнительно» → «Эффект жидкого стекла»).
 */

/** Снимок фона для стекла; null — стекло рисуется по-старому (без снимка). */
val LocalGlassBackdrop = staticCompositionLocalOf<GraphicsLayer?> { null }

/** Включён ли эффект жидкого стекла (настройка пользователя). */
val LocalGlassEnabled = staticCompositionLocalOf { true }

/** Поддерживает ли устройство настоящее стекло (RenderEffect — с Android 12). */
val glassSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Цветной фон приложения: основной градиент и мягкие цветные пятна — именно их «видно» сквозь стекло. */
fun DrawScope.drawGlassBackground(colors: RitmThemeColors) {
    drawRect(colors.bgBrush)
    val w = size.width
    val h = size.height
    val dim = when {
        colors.light -> 0.85f
        colors.amoled -> 0.45f
        else -> 1f
    }
    fun blob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
        drawCircle(
            brush = Brush.radialGradient(
                listOf(color.copy(alpha = alpha * dim), color.copy(alpha = 0f)),
                center = Offset(cx, cy),
                radius = r
            ),
            radius = r,
            center = Offset(cx, cy)
        )
    }
    blob(colors.accent, w * 0.12f, h * 0.10f, w * 0.75f, 0.42f)
    blob(Color(0xFF8B5CF6), w * 0.95f, h * 0.30f, w * 0.70f, 0.34f)
    blob(Color(0xFFF59E0B), w * 0.05f, h * 0.62f, w * 0.65f, 0.24f)
    blob(Color(0xFF14B8A6), w * 0.90f, h * 0.88f, w * 0.70f, 0.30f)
    blob(Color(0xFFEC4899), w * 0.45f, h * 0.45f, w * 0.45f, 0.14f)
}

/**
 * Корневой фон приложения. Рисует цветной фон и сохраняет его снимок, который стеклянные
 * поверхности внутри [content] берут для преломления.
 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val colors = LocalRitmColors.current
    val enabled = LocalGlassEnabled.current && glassSupported
    val layer = rememberGraphicsLayer()
    Box(modifier) {
        Spacer(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    onDrawBehind {
                        layer.record { drawGlassBackground(colors) }
                        drawLayer(layer)
                    }
                }
        )
        CompositionLocalProvider(LocalGlassBackdrop provides if (enabled) layer else null) {
            content()
        }
    }
}

/** AGSL: у краёв скруглённого прямоугольника фон преломляется внутрь, как в толстом стекле. */
private const val LENS_SHADER = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float depth;
uniform float band;

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 p = coord - halfSize;
    float d = sdRoundBox(p, halfSize, radius);
    float2 grad = float2(
        sdRoundBox(p + float2(1.0, 0.0), halfSize, radius) - sdRoundBox(p - float2(1.0, 0.0), halfSize, radius),
        sdRoundBox(p + float2(0.0, 1.0), halfSize, radius) - sdRoundBox(p - float2(0.0, 1.0), halfSize, radius)
    );
    float len = length(grad);
    float2 n = len > 0.0001 ? grad / len : float2(0.0, 0.0);
    float t = clamp(1.0 + d / band, 0.0, 1.0);
    float2 off = n * (t * t * depth);
    half4 r = content.eval(coord - off * 1.08);
    half4 g = content.eval(coord - off);
    half4 b = content.eval(coord - off * 0.92);
    return half4(r.r, g.g, b.b, g.a);
}
"""

/** Размытие + насыщенность (vibrancy); на Android 13+ поверх — линза-преломление. */
@RequiresApi(Build.VERSION_CODES.S)
private fun glassEffect(
    width: Float,
    height: Float,
    radiusPx: Float,
    blurPx: Float,
    lens: Any?
): RenderEffect {
    val blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
    val vibrancy = RenderEffect.createColorFilterEffect(
        ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.7f) }),
        blur
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && lens is RuntimeShader) {
        return lensEffect(lens, vibrancy, width, height, radiusPx)
    }
    return vibrancy
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun lensEffect(lens: RuntimeShader, input: RenderEffect, width: Float, height: Float, radiusPx: Float): RenderEffect {
    val minSide = minOf(width, height)
    lens.setFloatUniform("size", width, height)
    lens.setFloatUniform("radius", radiusPx.coerceAtMost(minSide / 2f))
    lens.setFloatUniform("depth", minSide * 0.10f)
    lens.setFloatUniform("band", minSide * 0.22f)
    val refraction = RenderEffect.createRuntimeShaderEffect(lens, "content")
    // createChainEffect(outer, inner): сначала размытие с насыщенностью (inner), затем линза (outer).
    return RenderEffect.createChainEffect(refraction, input)
}

/**
 * Жидкое стекло для любой поверхности со скруглёнными углами [cornerRadius].
 * [tint] — тонировка поверх преломлённого фона (для читаемости текста).
 * Если стекло недоступно или выключено, рисуется [fallback] — прежняя полупрозрачная заливка.
 */
@Composable
fun Modifier.liquidGlass(
    cornerRadius: Dp,
    tint: Color,
    fallback: Brush,
    blur: Dp = 22.dp
): Modifier {
    val colors = LocalRitmColors.current
    val backdrop = LocalGlassBackdrop.current
    if (backdrop == null || !glassSupported) {
        return this.drawWithCache {
            val r = CornerRadius(cornerRadius.toPx())
            onDrawBehind { drawRoundRect(fallback, cornerRadius = r) }
        }
    }
    val cardLayer = rememberGraphicsLayer()
    val lens = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) runCatching { RuntimeShader(LENS_SHADER) }.getOrNull() else null
    }
    val origin = remember { OriginHolder() }
    val rimTop = if (colors.light) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.55f)
    val rimBottom = if (colors.light) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.16f)
    val sheen = if (colors.light) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f)

    return this
        .onGloballyPositioned { origin.value = it.positionInRoot() }
        .drawWithCache {
            val r = cornerRadius.toPx()
            val corner = CornerRadius(r)
            val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                glassEffect(size.width, size.height, r, blur.toPx(), lens).asComposeRenderEffect()
            } else {
                null
            }
            val stroke = 1.dp.toPx()
            val rim = Brush.linearGradient(
                listOf(rimTop, Color.Transparent, rimBottom),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            val sheenBrush = Brush.verticalGradient(
                listOf(sheen, Color.Transparent),
                startY = 0f,
                endY = size.height * 0.45f
            )
            onDrawBehind {
                // Участок фона ровно под этой поверхностью — через размытие, насыщенность и линзу.
                val at = origin.value
                cardLayer.renderEffect = effect
                cardLayer.record {
                    translate(-at.x, -at.y) { drawLayer(backdrop) }
                }
                drawLayer(cardLayer)
                drawRoundRect(tint, cornerRadius = corner)
                drawRoundRect(sheenBrush, cornerRadius = corner)
                drawRoundRect(
                    rim,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(r - stroke / 2),
                    style = Stroke(width = stroke)
                )
            }
        }
}

/** Положение поверхности на экране. Читается только при отрисовке — прокрутка не вызывает перекомпозицию. */
private class OriginHolder {
    var value by mutableStateOf(Offset.Zero)
}

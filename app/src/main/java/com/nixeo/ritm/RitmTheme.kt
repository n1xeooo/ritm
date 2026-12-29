package com.nixeo.ritm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Акцентные цвета. [lightColor] — вариант для светлой темы: тот же оттенок, но насыщеннее и темнее,
 * чтобы текст и обводки читались на белом (а не просто затемнение до «грязного» цвета).
 */
enum class AccentPreset(val title: String, val color: Color, val lightColor: Color) {
    CYAN("Неон", Color(0xFF38BDF8), Color(0xFF0284C7)),
    AMBER("Янтарь", Color(0xFFF59E0B), Color(0xFFD97706)),
    EMERALD("Изумруд", Color(0xFF34D399), Color(0xFF059669)),
    PINK("Розовый", Color(0xFFF472B6), Color(0xFFDB2777)),
    ORANGE("Оранжевый", Color(0xFFFB923C), Color(0xFFEA580C))
}

data class RitmThemeColors(
    val amoled: Boolean,
    val bgBrush: Brush,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val danger: Color,
    val warning: Color,
    val ok: Color,
    /** Светлая тема. По умолчанию выключена. */
    val light: Boolean = false
) {
    /** Текст и значки на кнопках цвета акцента: в светлой теме акцент затемнён, поэтому белый. */
    val onAccent: Color get() = if (light) Color.White else Color.Black

    /**
     * Приглушённый вариант цвета состояния (прошедшая часть дня).
     * В тёмной теме — полупрозрачный; в светлой прозрачность даёт «пастель», поэтому
     * цвет смешивается с нейтральным серым и остаётся непрозрачным.
     */
    fun muted(color: Color): Color =
        if (light) lerp(color, Color(0xFFD5DBE3), 0.84f) else color.copy(alpha = 0.35f)
}

/**
 * Палитра приложения. [light] — светлая тема (стекло на светлом фоне),
 * иначе тёмная: AMOLED-чёрный или стеклянный в зависимости от [amoled].
 */
/** Тема: как в системе (по умолчанию), всегда светлая или всегда тёмная. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Светлая ли тема сейчас — с учётом системной настройки для ThemeMode.SYSTEM. */
fun ThemeMode.isLight(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.LIGHT -> true
    ThemeMode.DARK -> false
    ThemeMode.SYSTEM -> !systemDark
}

fun buildRitmColors(amoled: Boolean, accentIndex: Int, light: Boolean = false): RitmThemeColors {
    val preset = AccentPreset.entries.getOrElse(accentIndex) { AccentPreset.CYAN }
    if (light) {
        return RitmThemeColors(
            amoled = false,
            bgBrush = Brush.verticalGradient(listOf(Color(0xFFEAF4FF), Color(0xFFD3E7FA), Color(0xFFF5F9FE))),
            textPrimary = Color(0xFF0B1B2E),
            textSecondary = Color(0xFF4A5F78),
            accent = preset.lightColor,
            // Чистые насыщенные цвета состояний: на белом они не выглядят блёкло и не путаются с акцентом.
            danger = Color(0xFFDC2626),
            warning = Color(0xFFCA8A04),
            ok = Color(0xFF16A34A),
            light = true
        )
    }
    return RitmThemeColors(
        amoled = amoled,
        bgBrush = if (amoled) {
            Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xFF04070D), Color(0xFF000000)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFF071122), Color(0xFF0E2240), Color(0xFF060E1C)))
        },
        textPrimary = Color(0xFFF8FAFC),
        textSecondary = if (amoled) Color(0xFFA3B3C6) else Color(0xFFB6CCE4),
        accent = preset.color,
        danger = Color(0xFFFF6B35),
        warning = Color(0xFFFBBF24),
        ok = Color(0xFF22C55E),
        light = false
    )
}

val LocalRitmColors = staticCompositionLocalOf { buildRitmColors(amoled = true, accentIndex = 0) }

@Composable
fun RitmRootTheme(
    colors: RitmThemeColors,
    strings: RitmStrings = LocalRitmStrings.current,
    content: @Composable () -> Unit
) {
    val scheme = if (colors.light) {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            outline = colors.textSecondary.copy(alpha = 0.55f),
            onSurfaceVariant = colors.textSecondary,
            surfaceVariant = Color(0xFFD7E6F5),
            background = Color(0xFFEAF4FF),
            surface = Color(0xFFEAF4FF),
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary
        )
    } else {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            outline = colors.textSecondary.copy(alpha = 0.45f),
            onSurfaceVariant = colors.textSecondary,
            background = Color.Black,
            surface = Color.Black,
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary
        )
    }
    CompositionLocalProvider(
        LocalRitmColors provides colors,
        LocalRitmStrings provides strings,
        // Арабский и иврит — справа налево. Язык выбирается в приложении, а не в системе, поэтому задаём явно.
        androidx.compose.ui.platform.LocalLayoutDirection provides
            if (strings.lang.isRtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = RitmTypography,
            content = content
        )
    }
}

/** Стеклянная карточка. На AMOLED — почти чёрная с тонкой обводкой, на светлой — молочное стекло. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    raised: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalRitmColors.current
    val shape = RoundedCornerShape(radius)
    val fill = when {
        colors.light -> Brush.verticalGradient(listOf(Color(0xE6FFFFFF), Color(0xD9F2F8FF)))
        colors.amoled && raised -> Brush.verticalGradient(listOf(Color(0xF2121926), Color(0xE6080C12)))
        colors.amoled -> Brush.verticalGradient(listOf(Color(0xE60B1018), Color(0xD905080D)))
        raised -> Brush.verticalGradient(listOf(Color(0xBA22395E), Color(0x8E12223B)))
        else -> Brush.verticalGradient(listOf(Color(0x99172946), Color(0x780D192C)))
    }
    val border = when {
        colors.light -> Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color(0x332B6CB0)))
        colors.amoled -> Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF)))
        else -> Brush.verticalGradient(listOf(Color(0x66BAE6FD), Color(0x267DD3FC)))
    }
    // Тонировка поверх жидкого стекла: ровно столько, чтобы текст читался на цветном фоне.
    val tint = when {
        colors.light -> if (raised) Color(0x99FFFFFF) else Color(0x80FFFFFF)
        colors.amoled -> if (raised) Color(0xA6050810) else Color(0x8C050810)
        else -> if (raised) Color(0x73132443) else Color(0x5C0F1D36)
    }
    val glass = LocalGlassBackdrop.current != null && glassSupported
    Column(
        modifier = modifier
            .clip(shape)
            .liquidGlass(cornerRadius = radius, tint = tint, fallback = fill)
            .then(if (glass) Modifier else Modifier.border(BorderStroke(1.dp, border), shape))
            .padding(14.dp),
        content = content
    )
}

/** Логотип «Кольцо ритма» со знаком времени года внутри — как на иконке приложения. */
@Composable
fun OrbitArcLogo(accent: Color, modifier: Modifier = Modifier) {
    val season = seasonIndex(java.time.LocalDate.now(KYIV_ZONE).monthValue)
    val sign = androidx.compose.ui.res.painterResource(
        intArrayOf(R.drawable.ic_season_winter, R.drawable.ic_season_spring, R.drawable.ic_season_summer, R.drawable.ic_season_autumn)[season]
    )
    // Белая снежинка на светлом фоне не видна — красим её в цвет дуги.
    val tint = if (season == 0 && LocalRitmColors.current.light) androidx.compose.ui.graphics.ColorFilter.tint(accent) else null
    Canvas(modifier = modifier) {
        val sw = size.minDimension * 0.145f
        drawCircle(
            color = accent.copy(alpha = 0.12f),
            radius = (size.minDimension - sw) * 0.48f,
            center = Offset(size.width / 2f, size.height / 2f)
        )
        drawArc(
            color = accent,
            startAngle = 35f,
            sweepAngle = 285f,
            useCenter = false,
            topLeft = Offset(sw / 2f, sw / 2f),
            size = Size(size.width - sw, size.height - sw),
            style = Stroke(width = sw, cap = StrokeCap.Round)
        )
        val orbCenter = Offset(size.width * 0.82f, size.height * 0.24f)
        drawCircle(color = Color(0x44FBBF24), radius = sw * 1.05f, center = orbCenter)
        drawCircle(color = Color(0xFFFBBF24), radius = sw * 0.62f, center = orbCenter)
        // Знак нарисован для иконки 108×108, где логотип занимает 45 единиц по центру.
        val full = size * (108f / 45f)
        translate((size.width - full.width) / 2f, (size.height - full.height) / 2f) {
            with(sign) { draw(full, colorFilter = tint) }
        }
    }
}

/** Цвет «чернил» для подложек и маркеров: белый в тёмной теме, тёмно-синий в светлой. */
@Composable
@ReadOnlyComposable
fun ritmInkColor(): Color =
    if (LocalRitmColors.current.light) Color(0xFF0B1B2E) else Color.White

/** Полупрозрачная подложка в цвете «чернил» (плашки, дорожки, фон чипов). */
@Composable
@ReadOnlyComposable
fun ritmTint(alpha: Float): Color = ritmInkColor().copy(alpha = alpha)

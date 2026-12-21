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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Акцентные цвета. [lightColor] — вариант для светлой темы: тот же оттенок, но насыщеннее и темнее,
 * чтобы текст и обводки читались на белом (а не просто затемнение до «грязного» цвета).
 */
enum class AccentPreset(val title: String, val color: Color, val lightColor: Color) {
    // Индексы сохранены (хранятся в настройках), цвета — из палитры ABC.
    CYAN("Синій", Color(0xFF8E9BF5), Color(0xFF4558C8)),
    AMBER("Лосось", Color(0xFFFF8A66), Color(0xFFD9481F)),
    EMERALD("Смарагд", Color(0xFF5BD69A), Color(0xFF1E8A4C)),
    PINK("Лаванда", Color(0xFFC9A6F2), Color(0xFF7B4FC4)),
    ORANGE("Графіт", Color(0xFFF4F4F2), Color(0xFF292B2D))
}

/** Цветные карточки в духе ABC: синяя, лососевая, лаймовая, лавандовая; PLAIN — обычная поверхность. */
enum class CardTone(val bg: Color, val on: Color) {
    PLAIN(Color.Unspecified, Color.Unspecified),
    BLUE(Color(0xFF4558C8), Color.White),
    SALMON(Color(0xFFEE5E37), Color.White),
    LIME(Color(0xFFDDEB72), Color(0xFF292B2D)),
    LAVENDER(Color(0xFFD8B9F2), Color(0xFF292B2D)),
    INK(Color(0xFF292B2D), Color(0xFFF4F4F2))
}

/** Основной тёмный цвет ABC (Jet Black): текст в светлой теме, панель вкладок. */
val AbcInk = Color(0xFF292B2D)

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
    val light: Boolean = false,
    /** Фон экрана (одним цветом). */
    val background: Color = Color.Black,
    /** Обычная карточка. */
    val surface: Color = Color(0xFF1E2023),
    /** Вложенные плашки и чипы внутри карточки. */
    val surfaceAlt: Color = Color(0xFF2A2C30),
    /** Внутри цветной карточки (тон не PLAIN) — цвета уже подменены под тон. */
    val tone: CardTone = CardTone.PLAIN
) {
    /** Текст и значки на кнопках цвета акцента: тёмный на светлом акценте и наоборот. */
    val onAccent: Color get() = if (accent.luminance() > 0.5f) AbcInk else Color.White

    /** Палитра для содержимого цветной карточки: текст и акцент — цвета «на тоне». */
    fun forTone(t: CardTone): RitmThemeColors {
        if (t == CardTone.PLAIN) return this
        val darkText = t.on.luminance() < 0.5f
        return copy(
            textPrimary = t.on,
            textSecondary = t.on.copy(alpha = 0.72f),
            accent = t.on,
            // На цветном фоне красный/зелёный теряются — состояния рисуем оттенками цвета текста.
            ok = t.on,
            danger = t.on.copy(alpha = 0.3f),
            warning = t.on.copy(alpha = 0.6f),
            light = darkText,
            surface = t.bg,
            surfaceAlt = t.on.copy(alpha = 0.12f).compositeOver(t.bg),
            tone = t
        )
    }

    /**
     * Приглушённый вариант цвета состояния (прошедшая часть дня).
     * В тёмной теме — полупрозрачный; в светлой прозрачность даёт «пастель», поэтому
     * цвет смешивается с нейтральным серым и остаётся непрозрачным.
     */
    fun muted(color: Color): Color =
        if (tone != CardTone.PLAIN) color.copy(alpha = color.alpha * 0.4f)
        else if (light)lerp(color, Color(0xFFE0E0DC), 0.8f) else color.copy(alpha = 0.35f)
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
        val bg = Color(0xFFF2F2EF)
        return RitmThemeColors(
            amoled = false,
            bgBrush = SolidColor(bg),
            textPrimary = AbcInk,
            textSecondary = Color(0xFF6B6E73),
            accent = preset.lightColor,
            danger = Color(0xFFD9481F),
            warning = Color(0xFFB07A00),
            ok = Color(0xFF1E8A4C),
            light = true,
            background = bg,
            surface = Color.White,
            surfaceAlt = Color(0xFFEDEDEA)
        )
    }
    val bg = if (amoled) Color.Black else Color(0xFF141517)
    return RitmThemeColors(
        amoled = amoled,
        bgBrush = SolidColor(bg),
        textPrimary = Color(0xFFF4F4F2),
        textSecondary = Color(0xFFA3A6AB),
        accent = preset.color,
        danger = Color(0xFFFF7A52),
        warning = Color(0xFFF2C14E),
        ok = Color(0xFF4ED18A),
        light = false,
        background = bg,
        surface = if (amoled) Color(0xFF141518) else Color(0xFF1F2124),
        surfaceAlt = if (amoled) Color(0xFF202226) else Color(0xFF2B2D31)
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
            surfaceVariant = colors.surfaceAlt,
            background = colors.background,
            surface = colors.background,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface,
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary
        )
    } else {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            outline = colors.textSecondary.copy(alpha = 0.45f),
            onSurfaceVariant = colors.textSecondary,
            surfaceVariant = colors.surfaceAlt,
            background = colors.background,
            surface = colors.background,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.surface,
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
            content = content
        )
    }
}

/**
 * Карточка в стиле ABC: плоская, сильно скруглённая, без обводки.
 * [tone] — цветная карточка (синяя, лососевая…); всё внутри получает подходящие цвета текста.
 * [raised] оставлен для совместимости: «приподнятая» карточка — на вложенной поверхности.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 28.dp,
    raised: Boolean = false,
    tone: CardTone = CardTone.PLAIN,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalRitmColors.current
    val shape = RoundedCornerShape(radius)
    val fill = when {
        tone != CardTone.PLAIN -> tone.bg
        // Карточка внутри цветной карточки — лёгкая подложка того же тона.
        colors.tone != CardTone.PLAIN -> colors.surfaceAlt
        // «Приподнятая» карточка в плоском стиле — такая же белая (серая на сером фоне смотрится грязно).
        else -> colors.surface
    }
    CompositionLocalProvider(LocalRitmColors provides colors.forTone(tone)) {
        Column(
            modifier = modifier
                .clip(shape)
                .background(fill)
                .padding(16.dp),
            content = content
        )
    }
}

/** Пилюля с обводкой (как «Intermediate · 26 words» в ABC). */
@Composable
fun OutlinePill(text: String, modifier: Modifier = Modifier, color: Color = LocalRitmColors.current.textPrimary) {
    androidx.compose.material3.Text(
        text,
        color = color,
        fontSize = 12.sp,
        maxLines = 1,
        modifier = modifier
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    )
}

/** Круглая кнопка-стрелка в углу карточки (чёрная на светлых тонах, белая на тёмных). */
@Composable
fun ArrowDot(modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    val bg = if (c.light) AbcInk else Color.White
    val fg = if (c.light) Color.White else AbcInk
    androidx.compose.foundation.layout.Box(
        modifier.size(32.dp).clip(CircleShape).background(bg),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        RitmIconView(RitmIcon.CHEVRON_DOWN, fg, Modifier.size(18.dp).rotate(-90f))
    }
}

/** Логотип «Кольцо ритма». */
@Composable
fun OrbitArcLogo(accent: Color, modifier: Modifier = Modifier) {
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
    }
}

/** Цвет «чернил» для подложек и маркеров: белый в тёмной теме, тёмно-синий в светлой. */
@Composable
@ReadOnlyComposable
fun ritmInkColor(): Color =
    if (LocalRitmColors.current.light) AbcInk else Color.White

/** Полупрозрачная подложка в цвете «чернил» (плашки, дорожки, фон чипов). */
@Composable
@ReadOnlyComposable
fun ritmTint(alpha: Float): Color = ritmInkColor().copy(alpha = alpha)

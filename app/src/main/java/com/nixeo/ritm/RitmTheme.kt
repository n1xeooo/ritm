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
import androidx.compose.ui.draw.drawBehind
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
    // Индексы сохранены (хранятся в настройках), цвета — из палитры Aura.
    CYAN("Фіалковий", Color(0xFF8E92FF), Color(0xFF5A5EE0)),
    AMBER("Кораловий", Color(0xFFFF7D96), Color(0xFFD93B5C)),
    EMERALD("Бірюзовий", Color(0xFF4FD8C4), Color(0xFF14917F)),
    PINK("Бузковий", Color(0xFFC1A2FF), Color(0xFF7A4FD8)),
    ORANGE("Блакитний", Color(0xFF7CC4FF), Color(0xFF2B7BD0))
}

/**
 * Цветные карточки в духе Aura: насыщенные градиенты с белым текстом.
 * Имена остались от прежнего дизайна (их вызывают экраны): BLUE — фиалковая, SALMON — коралловая,
 * LIME — бирюзовая, LAVENDER — сиреневая, INK — глубокий ночной синий. PLAIN — обычная «стеклянная» карточка.
 */
enum class CardTone(val bg: Color, val bg2: Color, val on: Color) {
    PLAIN(Color.Unspecified, Color.Unspecified, Color.Unspecified),
    BLUE(Color(0xFF4F55D8), Color(0xFF7F85F5), Color.White),
    SALMON(Color(0xFFE0435F), Color(0xFFF7809A), Color.White),
    LIME(Color(0xFF138E86), Color(0xFF2FC2AE), Color.White),
    LAVENDER(Color(0xFF6A49D6), Color(0xFFA48AF5), Color.White),
    INK(Color(0xFF1A1F55), Color(0xFF2D3480), Color.White);

    /** Градиент слева направо, как у карточек программ в Aura. */
    val brush: Brush get() = Brush.linearGradient(listOf(bg, bg2))
}

/** Тёмные «чернила» (ночной синий): текст в светлой теме, текст на белых кнопках. */
val AbcInk = Color(0xFF14183D)

/** Фиалковый акцент Aura — центральная кнопка, выбранные чипы. */
val AuraViolet = Color(0xFF7C80F2)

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
        else if (light) lerp(color, Color(0xFFDCDDF2), 0.8f) else color.copy(alpha = 0.35f)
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
        // Светлый вариант Aura: бледно-сиреневое утро, белые карточки, ночной синий текст.
        val bg = Color(0xFFEFF0FF)
        return RitmThemeColors(
            amoled = false,
            bgBrush = Brush.verticalGradient(listOf(Color(0xFFE4E6FF), Color(0xFFF3F3FF), Color(0xFFF7F6FF))),
            textPrimary = AbcInk,
            textSecondary = Color(0xFF5E638F),
            accent = preset.lightColor,
            danger = Color(0xFFD93B5C),
            warning = Color(0xFFB27B00),
            ok = Color(0xFF14917F),
            light = true,
            background = bg,
            surface = Color.White,
            surfaceAlt = Color(0xFFECEDFC)
        )
    }
    // Тёмный — «ночное небо» Aura: глубокий синий с фиалковым свечением.
    val bg = if (amoled) Color.Black else Color(0xFF080B22)
    return RitmThemeColors(
        amoled = amoled,
        bgBrush = if (amoled) SolidColor(bg)
        else Brush.verticalGradient(listOf(Color(0xFF0B0F2E), Color(0xFF0A0D28), Color(0xFF06081A))),
        textPrimary = Color(0xFFF2F3FF),
        textSecondary = Color(0xFF9DA2D3),
        accent = preset.color,
        danger = Color(0xFFFF6F8B),
        warning = Color(0xFFFFC857),
        ok = Color(0xFF4FD8C4),
        light = false,
        background = bg,
        surface = if (amoled) Color(0xFF0E1130) else Color(0xFF151A45),
        surfaceAlt = if (amoled) Color(0xFF181C45) else Color(0xFF1F2558)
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
 * Карточка в стиле Aura: полупрозрачная «ночная» панель с тонкой светлой кромкой,
 * либо насыщенный градиент ([tone]) — тогда всё внутри получает белый текст.
 * [backdrop] — своя картинка-фон (иллюстрация), рисуется внутри скругления вместо заливки.
 * [raised] оставлен для совместимости вызовов.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 26.dp,
    @Suppress("UNUSED_PARAMETER") raised: Boolean = false,
    tone: CardTone = CardTone.PLAIN,
    backdrop: (androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalRitmColors.current
    val shape = RoundedCornerShape(radius)
    val fill: Brush = when {
        tone != CardTone.PLAIN -> tone.brush
        // Карточка внутри цветной карточки — лёгкая подложка того же тона.
        colors.tone != CardTone.PLAIN -> SolidColor(Color.White.copy(alpha = 0.12f))
        colors.light -> SolidColor(colors.surface)
        else -> Brush.verticalGradient(listOf(colors.surface.copy(alpha = 0.92f), colors.surface.copy(alpha = 0.78f)))
    }
    // Тонкая кромка: в тёмной теме — светлая, в светлой — фиалковая дымка.
    val rim = when {
        tone != CardTone.PLAIN || colors.tone != CardTone.PLAIN -> Color.White.copy(alpha = 0.10f)
        colors.light -> Color(0x1A5A5EE0)
        else -> Color.White.copy(alpha = 0.07f)
    }
    CompositionLocalProvider(LocalRitmColors provides colors.forTone(tone)) {
        Column(
            modifier = modifier
                .clip(shape)
                .then(
                    if (backdrop != null) Modifier.drawBehind { backdrop() }
                    else Modifier.background(fill)
                )
                .border(1.dp, rim, shape)
                .padding(16.dp),
            content = content
        )
    }
}

/** Плитка-ярлык Aura: цветной «сквиркл» со значком и подписью под ним. */
@Composable
fun AuraTile(
    icon: RitmIcon,
    label: String,
    tone: CardTone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Column(
        modifier.livePress(RoundedCornerShape(18.dp), onClick, rim = false).padding(vertical = 4.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(tone.brush)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp)),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            RitmIconView(icon, Color.White, Modifier.size(26.dp))
        }
        androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        androidx.compose.material3.Text(
            label, color = c.textPrimary, fontSize = 12.sp, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

/** Заголовок раздела Aura: крупно, а под ним — приглушённая подпись. */
@Composable
fun AuraSectionTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Column(modifier.padding(start = 4.dp, top = 6.dp)) {
        androidx.compose.material3.Text(
            title, color = c.textPrimary, fontSize = 21.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, letterSpacing = (-0.2).sp
        )
        if (subtitle != null) {
            androidx.compose.material3.Text(subtitle, color = c.textSecondary, fontSize = 13.sp)
        }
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

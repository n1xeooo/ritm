package com.nixeo.ritm

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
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


/*
 * Дизайн «Cubee» (домашняя энергия): почти чёрный фон с изумрудным свечением снизу,
 * полупрозрачные зеленоватые плитки с тонкой светлой кромкой, крупные светлые числа с градиентом,
 * плавные дуги-индикаторы и плавающая панель квадратных кнопок.
 */

/**
 * Акцентные цвета. [lightColor] — вариант для светлой темы: тот же оттенок, но насыщеннее и темнее.
 */
enum class AccentPreset(val title: String, val color: Color, val lightColor: Color) {
    // Индексы сохранены (хранятся в настройках).
    CYAN("Смарагдовий", Color(0xFF6CF0A8), Color(0xFF0E9F5A)),
    AMBER("Помаранчевий", Color(0xFFFFA95C), Color(0xFFD9690F)),
    EMERALD("Бірюзовий", Color(0xFF5CE6DA), Color(0xFF0D9488)),
    PINK("Рожевий", Color(0xFFFF86A6), Color(0xFFD6336C)),
    ORANGE("Жовтий", Color(0xFFFFD36E), Color(0xFFB07D00))
}

/**
 * Плитки-тоны: тёмная зеленоватая основа и мягкое свечение цвета тона снизу.
 * Имена тонов остались от прежних дизайнов: BLUE — изумрудное свечение, SALMON — коралловое (тревога),
 * LIME — янтарное, LAVENDER — бирюзовое, INK — без свечения. Текст в них белый в любой теме.
 */
enum class CardTone(val bg: Color, val bg2: Color, val on: Color) {
    PLAIN(Color.Unspecified, Color.Unspecified, Color.Unspecified),
    BLUE(Color(0xFF0A1510), Color(0xFF1FBF6E), Color.White),
    SALMON(Color(0xFF160D0D), Color(0xFFF0505A), Color.White),
    LIME(Color(0xFF15120A), Color(0xFFF2A33A), Color.White),
    LAVENDER(Color(0xFF0A1414), Color(0xFF2EC4B6), Color.White),
    INK(Color(0xFF0C1310), Color(0xFF1C2622), Color.White);

    /** Заливка для мест, где нужна одна кисть (значки, кнопки): цвет свечения. */
    val brush: Brush get() = Brush.linearGradient(listOf(bg2, bg2.copy(alpha = 0.75f)))
}

/** Тёмные «чернила»: почти чёрный с зеленью — текст в светлой теме и на белых кнопках. */
val InkDark = Color(0xFF07130D)

/** Цвета энергии: свет есть — изумрудный, нет — коралловый, «возможно» — жёлтый. */
val EnergyGreen = Color(0xFF22C373)
val EnergyAmber = Color(0xFFF2A33A)
val EnergyCoral = Color(0xFFFF6464)
val EnergyYellow = Color(0xFFFFC857)
/** Светлый мятный — верх градиента больших чисел. */
val EnergyMint = Color(0xFFB9F7D3)

/** Мягкое свечение цвета снизу плитки. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBottomGlow(color: Color, strength: Float = 0.5f) {
    val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 1.1f)
    val r = maxOf(size.width * 0.8f, size.height * 0.95f)
    drawRect(Brush.radialGradient(listOf(color.copy(alpha = strength), color.copy(alpha = strength * 0.22f), Color.Transparent), c, r))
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
    val light: Boolean = false,
    /** Фон экрана (одним цветом). */
    val background: Color = Color.Black,
    /** Обычная плитка. */
    val surface: Color = Color(0xFF0D1712),
    /** Вложенные плашки и чипы внутри плитки. */
    val surfaceAlt: Color = Color(0xFF17241D),
    /** Внутри цветной плитки (тон не PLAIN) — цвета уже подменены под тон. */
    val tone: CardTone = CardTone.PLAIN
) {
    /** Текст и значки на кнопках цвета акцента: тёмный на светлом акценте и наоборот. */
    val onAccent: Color get() = if (accent.luminance() > 0.5f) InkDark else Color.White

    /** Палитра для содержимого плитки-тона: тёмная основа, белый текст, яркие цвета состояний. */
    fun forTone(t: CardTone): RitmThemeColors {
        if (t == CardTone.PLAIN) return this
        return copy(
            textPrimary = Color.White,
            textSecondary = Color.White.copy(alpha = 0.62f),
            accent = if (light) EnergyMint else accent,
            ok = Color(0xFF5BE89A),
            danger = EnergyCoral,
            warning = EnergyYellow,
            light = false,
            surface = t.bg,
            surfaceAlt = Color.White.copy(alpha = 0.08f).compositeOver(t.bg),
            tone = t
        )
    }

    /** Приглушённый цвет состояния (прошедшая часть дня). */
    fun muted(color: Color): Color =
        if (light && tone == CardTone.PLAIN) lerp(color, Color(0xFFDDE8E2), 0.78f) else color.copy(alpha = color.alpha * 0.3f)

    /** Градиент больших чисел: сверху светлее, снизу — цвет акцента (как цифры Cubee). */
    val numberBrush: Brush get() =
        if (light && tone == CardTone.PLAIN) Brush.verticalGradient(listOf(InkDark, Color(0xFF0E7A47)))
        else Brush.verticalGradient(listOf(Color.White, EnergyMint, Color(0xFF6FD9A0)))
}


/** Тема: как в системе (по умолчанию), всегда светлая или всегда тёмная. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Светлая ли тема сейчас — с учётом системной настройки для ThemeMode.SYSTEM. */
fun ThemeMode.isLight(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.LIGHT -> true
    ThemeMode.DARK -> false
    ThemeMode.SYSTEM -> !systemDark
}


/**
 * Палитра Cubee. Тёмная: почти чёрный фон, зеленоватые плитки. Светлая: мятный туман и белые плитки.
 * Свет есть — изумрудный, нет — коралловый, «возможно» — жёлтый.
 */
fun buildRitmColors(amoled: Boolean, accentIndex: Int, light: Boolean = false): RitmThemeColors {
    val preset = AccentPreset.entries.getOrElse(accentIndex) { AccentPreset.CYAN }
    if (light) {
        val bg = Color(0xFFEAF2ED)
        return RitmThemeColors(
            amoled = false,
            bgBrush = SolidColor(bg),
            textPrimary = InkDark,
            textSecondary = Color(0xFF5E7166),
            accent = preset.lightColor,
            danger = Color(0xFFD93A3A),
            warning = Color(0xFFB07D00),
            ok = Color(0xFF0E9F5A),
            light = true,
            background = bg,
            surface = Color.White,
            surfaceAlt = Color(0xFFE1ECE5)
        )
    }
    val bg = if (amoled) Color.Black else Color(0xFF040806)
    return RitmThemeColors(
        amoled = amoled,
        bgBrush = SolidColor(bg),
        textPrimary = Color.White,
        textSecondary = Color(0xFF8DA597),
        accent = preset.color,
        danger = EnergyCoral,
        warning = EnergyYellow,
        ok = Color(0xFF5BE89A),
        light = false,
        background = bg,
        surface = Color(0xFF0D1712),
        surfaceAlt = Color(0xFF18261F)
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
 * Плитка Cubee: полупрозрачная зеленоватая заливка (сверху чуть светлее) и тонкая светлая кромка.
 * [tone] — плитка со свечением цвета тона снизу, белый текст в любой теме.
 * [backdrop] — своя отрисовка фона вместо заливки. [raised] оставлен для совместимости вызовов.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 22.dp,
    @Suppress("UNUSED_PARAMETER") raised: Boolean = false,
    tone: CardTone = CardTone.PLAIN,
    backdrop: (androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalRitmColors.current
    val shape = RoundedCornerShape(radius)
    val nested = tone == CardTone.PLAIN && colors.tone != CardTone.PLAIN
    val base = when {
        tone != CardTone.PLAIN -> tone.bg
        nested -> colors.surfaceAlt
        else -> colors.surface
    }
    val lightPlain = colors.light && tone == CardTone.PLAIN && !nested
    val rim = if (lightPlain) {
        Brush.verticalGradient(listOf(Color(0xFF0E9F5A).copy(alpha = 0.16f), Color.Black.copy(alpha = 0.04f)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFB9F7D3).copy(alpha = 0.20f), Color.White.copy(alpha = 0.04f)))
    }
    CompositionLocalProvider(LocalRitmColors provides colors.forTone(tone)) {
        Column(
            modifier = modifier
                .clip(shape)
                .drawBehind {
                    if (backdrop != null) backdrop() else {
                        drawRect(base)
                        // Лёгкий отсвет сверху — эффект матового стекла.
                        if (!lightPlain) drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.045f), Color.Transparent)))
                        if (tone != CardTone.PLAIN && tone != CardTone.INK) drawBottomGlow(tone.bg2)
                    }
                }
                .border(1.dp, rim, shape)
                .padding(16.dp),
            content = content
        )
    }
}

/**
 * Крупное светлое число с вертикальным градиентом (как «€75» и «45.8 kWh» у Cubee).
 * [unit] — мелкая приписка справа («год», «%»).
 */
@Composable
fun GlowNumber(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 40.sp,
    unit: String? = null,
    color: Color? = null
) {
    val c = LocalRitmColors.current
    val base = androidx.compose.ui.text.TextStyle(
        fontSize = fontSize,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
        letterSpacing = (-0.04f * fontSize.value).sp,
        fontFeatureSettings = "tnum"
    )
    val style = if (color == null) base.merge(androidx.compose.ui.text.TextStyle(brush = c.numberBrush)) else base.copy(color = color)
    androidx.compose.foundation.layout.Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
        androidx.compose.material3.Text(text, style = style, maxLines = 1)
        if (unit != null) {
            androidx.compose.material3.Text(
                " $unit", color = c.textSecondary, fontSize = (fontSize.value * 0.36f).coerceAtLeast(11f).sp,
                modifier = Modifier.padding(bottom = (fontSize.value * 0.14f).dp), maxLines = 1
            )
        }
    }
}

/**
 * Дуга-индикатор Cubee: плавная дуга на 240° с градиентом, заполненная на [fraction].
 * Внутри — [content] (обычно число и подпись).
 */
@Composable
fun ArcGauge(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {}
) {
    val c = LocalRitmColors.current
    val track = if (c.light && c.tone == CardTone.PLAIN) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.10f)
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val sw = size.minDimension * 0.075f
            val d = size.minDimension - sw
            val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
            val start = 150f
            val sweep = 240f
            drawArc(track, start, sweep, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round))
            val f = fraction.coerceIn(0f, 1f)
            if (f > 0f) {
                drawArc(
                    Brush.sweepGradient(
                        0f to color.copy(alpha = 0.55f), 0.42f to color, 0.67f to Color.White.copy(alpha = 0.9f), 1f to color.copy(alpha = 0.55f),
                        center = Offset(size.width / 2f, size.height / 2f)
                    ),
                    start, sweep * f, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

/** Круглая кнопка-значок (профиль, колокольчик, «назад»). */
@Composable
fun RoundIconButton(icon: RitmIcon, onClick: () -> Unit, modifier: Modifier = Modifier, contentDescription: String? = null, rotate: Float = 0f) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Box(
        modifier.size(44.dp).livePress(CircleShape, onClick, rim = false).background(c.surface)
            .border(1.dp, if (c.light) Color.Black.copy(alpha = 0.06f) else Color(0xFFB9F7D3).copy(alpha = 0.14f), CircleShape),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        RitmIconView(icon, c.textPrimary, Modifier.size(20.dp).rotate(rotate), contentDescription = contentDescription)
    }
}

/** Мелкая подпись над значением («Сэкономлено за месяц», «Сейчас»). */
@Composable
fun SmallLabel(text: String, modifier: Modifier = Modifier, color: Color = LocalRitmColors.current.textSecondary) {
    androidx.compose.material3.Text(
        text, color = color, fontSize = 13.sp, modifier = modifier, maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
    )
}

/** Заголовок раздела: слева название, справа — «Все ›» (как «Other devices · See all»). */
@Composable
fun SectionHeading(title: String, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, end = 2.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        androidx.compose.material3.Text(
            title, color = c.textPrimary, fontSize = 17.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, modifier = Modifier.weight(1f)
        )
        if (onMore != null) {
            androidx.compose.foundation.layout.Row(
                Modifier.livePress(RoundedCornerShape(50), onMore, rim = false).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                androidx.compose.material3.Text(
                    LocalRitmStrings.current.lang.tr("Все", "Усі"), color = c.textSecondary, fontSize = 13.sp
                )
                RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(14.dp).rotate(-90f))
            }
        }
    }
}

/** Пилюля с обводкой. */
@Composable
fun OutlinePill(text: String, modifier: Modifier = Modifier, color: Color = LocalRitmColors.current.textPrimary) {
    androidx.compose.material3.Text(
        text,
        color = color,
        fontSize = 12.sp,
        maxLines = 1,
        modifier = modifier
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    )
}

/** Круглая кнопка-стрелка в углу плитки. */
@Composable
fun ArrowDot(modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    val bg = if (c.light) InkDark else Color.White
    val fg = if (c.light) Color.White else InkDark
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
    if (LocalRitmColors.current.light) InkDark else Color.White

/** Полупрозрачная подложка в цвете «чернил» (плашки, дорожки, фон чипов). */
@Composable
@ReadOnlyComposable
fun ritmTint(alpha: Float): Color = ritmInkColor().copy(alpha = alpha)

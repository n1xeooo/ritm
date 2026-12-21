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

/**
 * Акцентные цвета. [lightColor] — вариант для светлой темы: тот же оттенок, но насыщеннее и темнее,
 * чтобы текст и обводки читались на белом (а не просто затемнение до «грязного» цвета).
 */
enum class AccentPreset(val title: String, val color: Color, val lightColor: Color) {
    // Индексы сохранены (хранятся в настройках). Палитра LGrow: «электрический» синий и яркие спортивные цвета.
    CYAN("Синій", Color(0xFF7A75FF), Color(0xFF4B45F4)),
    AMBER("Помаранчевий", Color(0xFFFF9A4D), Color(0xFFE56A12)),
    EMERALD("Лаймовий", Color(0xFFB8F04A), Color(0xFF5E9A00)),
    PINK("Рожевий", Color(0xFFFF5C9A), Color(0xFFE0206A)),
    ORANGE("Жовтий", Color(0xFFFFCF4A), Color(0xFFB98A00))
}

/**
 * Карточки LGrow: тёмная основа (#121212) со свечением цвета тона снизу — как «Daily Process».
 * Имена тонов остались от прежних дизайнов (их вызывают экраны): BLUE — синее свечение,
 * SALMON — розовое (тревога, атаки), LIME — оранжевое, LAVENDER — фиолетовое, INK — без свечения.
 * В обеих темах такие карточки тёмные с белым текстом. PLAIN — обычная карточка темы.
 */
enum class CardTone(val bg: Color, val bg2: Color, val on: Color) {
    PLAIN(Color.Unspecified, Color.Unspecified, Color.Unspecified),
    BLUE(Color(0xFF121212), Color(0xFF4B45F4), Color.White),
    SALMON(Color(0xFF121212), Color(0xFFF5307A), Color.White),
    LIME(Color(0xFF121212), Color(0xFFFF8A3D), Color.White),
    LAVENDER(Color(0xFF121212), Color(0xFF8E5CF7), Color.White),
    INK(Color(0xFF121212), Color(0xFF2A2A2A), Color.White);

    /** Заливка для мест, где нужна одна кисть (значки, кнопки): цвет свечения. */
    val brush: Brush get() = Brush.linearGradient(listOf(bg2, bg2.copy(alpha = 0.75f)))
}

/** Тёмные «чернила»: почти чёрный, текст в светлой теме и на белых кнопках. */
val AbcInk = Color(0xFF121212)

/** Электрический синий LGrow (Blue Glow #4B45F4). */
val LgBlue = Color(0xFF4B45F4)
val LgOrange = Color(0xFFFF8A3D)
val LgPink = Color(0xFFF5307A)
val LgYellow = Color(0xFFFFC93C)

/** Свечение цвета снизу карточки — фирменный приём LGrow. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBottomGlow(color: Color, strength: Float = 0.55f) {
    val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 1.05f)
    val r = maxOf(size.width * 0.75f, size.height * 0.9f)
    drawRect(Brush.radialGradient(listOf(color.copy(alpha = strength), color.copy(alpha = strength * 0.25f), Color.Transparent), c, r))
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
    /** Обычная карточка. */
    val surface: Color = Color(0xFF1E2023),
    /** Вложенные плашки и чипы внутри карточки. */
    val surfaceAlt: Color = Color(0xFF2A2C30),
    /** Внутри цветной карточки (тон не PLAIN) — цвета уже подменены под тон. */
    val tone: CardTone = CardTone.PLAIN
) {
    /** Текст и значки на кнопках цвета акцента: тёмный на светлом акценте и наоборот. */
    val onAccent: Color get() = if (accent.luminance() > 0.5f) AbcInk else Color.White

    /** Палитра для содержимого карточки-тона: тёмная основа, белый текст, яркие цвета состояний. */
    fun forTone(t: CardTone): RitmThemeColors {
        if (t == CardTone.PLAIN) return this
        return copy(
            textPrimary = Color.White,
            textSecondary = Color.White.copy(alpha = 0.62f),
            accent = Color.White,
            ok = Color(0xFF6C66FF),
            danger = LgPink,
            warning = LgYellow,
            light = false,
            surface = t.bg,
            surfaceAlt = Color(0xFF242424),
            tone = t
        )
    }

    /** Приглушённый цвет состояния (прошедшая часть дня). */
    fun muted(color: Color): Color =
        if (light && tone == CardTone.PLAIN) lerp(color, Color(0xFFE2E2E6), 0.78f) else color.copy(alpha = color.alpha * 0.32f)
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
 * Палитра LGrow. Тёмная: чистый чёрный фон, карточки #121212, вложенные #242424.
 * Светлая: светло-серый фон и белые карточки; «светящиеся» карточки остаются тёмными.
 * Свет есть — синий, нет — розовый, «возможно» — жёлтый (цвета сегментов LGrow).
 */
fun buildRitmColors(amoled: Boolean, accentIndex: Int, light: Boolean = false): RitmThemeColors {
    val preset = AccentPreset.entries.getOrElse(accentIndex) { AccentPreset.CYAN }
    if (light) {
        val bg = Color(0xFFF1F1F4)
        return RitmThemeColors(
            amoled = false,
            bgBrush = SolidColor(bg),
            textPrimary = AbcInk,
            textSecondary = Color(0xFF6E6E76),
            accent = preset.lightColor,
            danger = Color(0xFFE0206A),
            warning = Color(0xFFC08A00),
            ok = LgBlue,
            light = true,
            background = bg,
            surface = Color.White,
            surfaceAlt = Color(0xFFEAEAEE)
        )
    }
    val bg = Color.Black
    return RitmThemeColors(
        amoled = amoled,
        bgBrush = SolidColor(bg),
        textPrimary = Color.White,
        textSecondary = Color(0xFF9A9AA2),
        accent = preset.color,
        danger = LgPink,
        warning = LgYellow,
        ok = Color(0xFF6C66FF),
        light = false,
        background = bg,
        surface = Color(0xFF121212),
        surfaceAlt = Color(0xFF242424)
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
 * Карточка LGrow: тёмная (или белая в светлой теме) с тонкой кромкой.
 * [tone] — «светящаяся» карточка: тёмная основа и свечение цвета тона снизу, белый текст в любой теме.
 * [backdrop] — своя отрисовка фона вместо заливки. [raised] оставлен для совместимости вызовов.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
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
    val rim = when {
        tone != CardTone.PLAIN || nested || !colors.light -> Color.White.copy(alpha = 0.08f)
        else -> Color.Black.copy(alpha = 0.06f)
    }
    CompositionLocalProvider(LocalRitmColors provides colors.forTone(tone)) {
        Column(
            modifier = modifier
                .clip(shape)
                .drawBehind {
                    if (backdrop != null) backdrop() else {
                        drawRect(base)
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
 * Цифры «точечного табло», как у LGrow (93.2, 22.5): каждый символ — сетка 5×7 круглых точек.
 * Поддерживаются цифры, «:», «.», «,», «-», «+», «°», «%» и пробел. Горящие точки — [color],
 * погашенные — едва заметные (видна сетка табло). Высота символа — [dot] × 7 + промежутки.
 */
@Composable
fun DotMatrixText(
    text: String,
    modifier: Modifier = Modifier,
    dot: Dp = 5.dp,
    color: Color = LocalRitmColors.current.textPrimary,
    showOff: Boolean = false
) {
    val gap = dot * 0.35f
    val cell = dot + gap
    val cols = text.sumOf { dotGlyph(it).first }
    val width = cell * (cols + (text.length - 1).coerceAtLeast(0)).toFloat()
    val height = cell * 7f
    Canvas(modifier.size(width, height)) {
        val cPx = cell.toPx()
        val r = dot.toPx() / 2f
        var x0 = 0f
        text.forEach { ch ->
            val (w, rows) = dotGlyph(ch)
            for (row in 0 until 7) for (col in 0 until w) {
                val on = (rows[row] shr (w - 1 - col)) and 1 == 1
                if (!on && !showOff) continue
                drawCircle(
                    if (on) color else color.copy(alpha = 0.07f),
                    r,
                    Offset(x0 + col * cPx + r, row * cPx + r)
                )
            }
            x0 += (w + 1) * cPx
        }
    }
}

/** Глиф табло: ширина в точках и 7 строк-битовых масок (старший бит — левая точка). */
private fun dotGlyph(ch: Char): Pair<Int, IntArray> = when (ch) {
    '0' -> 5 to intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110)
    '1' -> 5 to intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110)
    '2' -> 5 to intArrayOf(0b01110, 0b10001, 0b00001, 0b00010, 0b00100, 0b01000, 0b11111)
    '3' -> 5 to intArrayOf(0b11110, 0b00001, 0b00001, 0b01110, 0b00001, 0b00001, 0b11110)
    '4' -> 5 to intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010)
    '5' -> 5 to intArrayOf(0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110)
    '6' -> 5 to intArrayOf(0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110)
    '7' -> 5 to intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000)
    '8' -> 5 to intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110)
    '9' -> 5 to intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00010, 0b01100)
    ':' -> 1 to intArrayOf(0, 0, 1, 0, 1, 0, 0)
    '.', ',' -> 1 to intArrayOf(0, 0, 0, 0, 0, 0, 1)
    '-', '−' -> 3 to intArrayOf(0, 0, 0, 0b111, 0, 0, 0)
    '+' -> 3 to intArrayOf(0, 0, 0b010, 0b111, 0b010, 0, 0)
    '°' -> 3 to intArrayOf(0b111, 0b101, 0b111, 0, 0, 0, 0)
    '%' -> 5 to intArrayOf(0b11001, 0b11010, 0b00010, 0b00100, 0b01000, 0b01011, 0b10011)
    else -> 2 to IntArray(7)
}

/**
 * Круглый индикатор LGrow: дуга из делений-штрихов, заполненная на [fraction].
 * Внутри — [content] (обычно число и подпись).
 */
@Composable
fun TickGauge(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {}
) {
    val track = LocalRitmColors.current.let { if (it.light && it.tone == CardTone.PLAIN) Color.Black.copy(alpha = 0.1f) else Color.White.copy(alpha = 0.12f) }
    androidx.compose.foundation.layout.Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val ticks = 40
            val sweep = 270f
            val start = 135f
            val rOuter = size.minDimension / 2f
            val len = rOuter * 0.18f
            val center = Offset(size.width / 2f, size.height / 2f)
            for (i in 0 until ticks) {
                val t = i / (ticks - 1f)
                val ang = Math.toRadians((start + sweep * t).toDouble())
                val cos = kotlin.math.cos(ang).toFloat()
                val sin = kotlin.math.sin(ang).toFloat()
                val on = t <= fraction
                drawLine(
                    if (on) color else track,
                    Offset(center.x + cos * (rOuter - len), center.y + sin * (rOuter - len)),
                    Offset(center.x + cos * rOuter, center.y + sin * rOuter),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        content()
    }
}

/** Круглая кнопка-значок LGrow (колокольчик, «назад», стрелка). */
@Composable
fun RoundIconButton(icon: RitmIcon, onClick: () -> Unit, modifier: Modifier = Modifier, contentDescription: String? = null, rotate: Float = 0f) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Box(
        modifier.size(44.dp).livePress(CircleShape, onClick, rim = false).background(c.surface)
            .border(1.dp, if (c.light) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.08f), CircleShape),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        RitmIconView(icon, c.textPrimary, Modifier.size(20.dp).rotate(rotate), contentDescription = contentDescription)
    }
}

/** Мелкая надпись капсом (как «DAILY PROCESS», «STREAK DAYS»). */
@Composable
fun CapsLabel(text: String, modifier: Modifier = Modifier, color: Color = LocalRitmColors.current.textSecondary) {
    androidx.compose.material3.Text(
        text.uppercase(), color = color, fontSize = 11.sp, letterSpacing = 1.2.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = modifier, maxLines = 1
    )
}

/** Заголовок раздела: слева крупно, справа — стрелка-кнопка (как «Discover New Exercises ›»). */
@Composable
fun SectionHeading(title: String, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, end = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        androidx.compose.material3.Text(
            title, color = c.textPrimary, fontSize = 20.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, modifier = Modifier.weight(1f)
        )
        if (onMore != null) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(30.dp).livePress(CircleShape, onMore, rim = false),
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) { RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(18.dp).rotate(-90f)) }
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

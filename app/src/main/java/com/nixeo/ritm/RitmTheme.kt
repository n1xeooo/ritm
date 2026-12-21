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
 * Дизайн «Talkie» (behance: Talkie — Language Learning app): светлый пастельный фон, плоские цветные карточки
 * без рамок и свечения, крупный жирный шрифт, оливковые кнопки, коралловый акцент и живой персонаж-огонёк
 * (`SparkBuddy`), который меняет настроение вместе со светом.
 */

/** Акцентные цвета. [lightColor] — вариант для светлой темы (насыщеннее), [color] — для тёмной. */
enum class AccentPreset(val title: String, val color: Color, val lightColor: Color) {
    // Индексы сохранены (хранятся в настройках).
    CYAN("Кораловий", Color(0xFFFF7A66), Color(0xFFF0553F)),
    AMBER("Помаранчевий", Color(0xFFFF9F4D), Color(0xFFE5720F)),
    EMERALD("Зелений", Color(0xFF6CCB86), Color(0xFF2E9A55)),
    PINK("Лавандовий", Color(0xFF9D92FF), Color(0xFF5B4FE0)),
    ORANGE("Жовтий", Color(0xFFFFD25A), Color(0xFFC08F00))
}

/**
 * Пастельные карточки Talkie. [bg] — заливка в светлой теме, [bg2] — «чернила» тона (значки, полоски, акценты),
 * [darkBg] — заливка в тёмной теме. Имена BLUE/SALMON/LIME/LAVENDER остались от прежних дизайнов:
 * BLUE — небесная, SALMON — коралловая (тревога), LIME — салатовая (свет есть), LAVENDER — лавандовая,
 * SUN — жёлтая («возможно»), INK — тёмно-оливковая с белым текстом.
 */
enum class CardTone(val bg: Color, val bg2: Color, val darkBg: Color) {
    PLAIN(Color.Unspecified, Color.Unspecified, Color.Unspecified),
    BLUE(Color(0xFFDCEFF7), Color(0xFF2A8DB8), Color(0xFF1C3038)),
    SALMON(Color(0xFFFFE2DA), Color(0xFFF0553F), Color(0xFF3A2420)),
    LIME(Color(0xFFE6F3CE), Color(0xFF4F9A2E), Color(0xFF26301B)),
    LAVENDER(Color(0xFFE8E5FA), Color(0xFF5B4FE0), Color(0xFF27253C)),
    SUN(Color(0xFFFFF0BF), Color(0xFFC08F00), Color(0xFF3A3218)),
    INK(Color(0xFF4E5649), Color(0xFFDDE5D2), Color(0xFF4E5649));

    /** Заливка для мест, где нужна одна кисть (значки, кнопки): цвет «чернил» тона. */
    val brush: Brush get() = SolidColor(bg2)

    /** Совместимость со старыми вызовами: цвет текста в такой карточке. */
    val on: Color get() = if (this == INK) Color.White else TalkieInk
}

/** Почти чёрный с оливковым оттенком — основной текст Talkie. */
val TalkieInk = Color(0xFF1F231D)
/** Оливковый — кнопки «Let's start / Continue». */
val TalkieOlive = Color(0xFF4E5649)
/** Коралловый — цвет персонажа и главный акцент. */
val TalkieCoral = Color(0xFFFF6A55)

/** Старые имена цветов, на которые ссылаются экраны. */
val InkDark = TalkieInk
val EnergyGreen = Color(0xFF3FA25C)
val EnergyAmber = Color(0xFFF0A21B)
val EnergyCoral = TalkieCoral
val EnergyYellow = Color(0xFFF2B51B)
val EnergyMint = Color(0xFFE6F3CE)

/** Раньше — свечение снизу карточки; в плоском дизайне Talkie ничего не рисует. */
@Suppress("UNUSED_PARAMETER", "UnusedReceiverParameter")
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBottomGlow(color: Color, strength: Float = 0.5f) {}

data class RitmThemeColors(
    val amoled: Boolean,
    val bgBrush: Brush,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val danger: Color,
    val warning: Color,
    val ok: Color,
    /** Светлая тема. */
    val light: Boolean = true,
    /** Фон экрана (одним цветом). */
    val background: Color = Color(0xFFF3F4EE),
    /** Обычная карточка. */
    val surface: Color = Color.White,
    /** Вложенные плашки и чипы внутри карточки. */
    val surfaceAlt: Color = Color(0xFFECEEE6),
    /** Кнопки (оливковые в Talkie) и текст на них. */
    val button: Color = TalkieOlive,
    val onButton: Color = Color.White,
    /** Внутри цветной карточки (тон не PLAIN) — цвета уже подменены под тон. */
    val tone: CardTone = CardTone.PLAIN
) {
    /** Текст и значки на кнопках цвета акцента: тёмный на светлом акценте и наоборот. */
    val onAccent: Color get() = if (accent.luminance() > 0.55f) TalkieInk else Color.White

    /** Палитра для содержимого пастельной карточки. */
    fun forTone(t: CardTone): RitmThemeColors {
        if (t == CardTone.PLAIN) return this
        if (t == CardTone.INK) {
            return copy(
                textPrimary = Color.White, textSecondary = Color.White.copy(alpha = 0.7f),
                accent = Color(0xFFDDE5D2), ok = Color(0xFFA8E07E), danger = Color(0xFFFF9C8C), warning = Color(0xFFFFD66B),
                light = false, surface = t.bg, surfaceAlt = Color.White.copy(alpha = 0.12f).compositeOver(t.bg),
                button = Color.White, onButton = TalkieInk, tone = t
            )
        }
        val fill = if (light) t.bg else t.darkBg
        return copy(
            textSecondary = if (light) lerp(textSecondary, t.bg2, 0.25f) else textSecondary,
            accent = if (light) t.bg2 else lerp(t.bg2, Color.White, 0.35f),
            surface = fill,
            surfaceAlt = if (light) Color.White.copy(alpha = 0.65f).compositeOver(fill) else Color.White.copy(alpha = 0.08f).compositeOver(fill),
            tone = t
        )
    }

    /** Приглушённый цвет состояния (прошедшая часть дня). */
    fun muted(color: Color): Color =
        if (light) lerp(color, surface, 0.72f) else color.copy(alpha = color.alpha * 0.32f)

    /** Кисть для крупных чисел — в Talkie они сплошные, цвета текста. */
    val numberBrush: Brush get() = SolidColor(textPrimary)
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
 * Палитра Talkie. Светлая: пастельно-оливковый фон, белые карточки, тёмный текст, оливковые кнопки.
 * Тёмная: тёплый графит с оливковым оттенком и те же пастельные тона, только приглушённые.
 * Свет есть — зелёный, нет — коралловый, «возможно» — жёлтый.
 */
fun buildRitmColors(amoled: Boolean, accentIndex: Int, light: Boolean = true): RitmThemeColors {
    val preset = AccentPreset.entries.getOrElse(accentIndex) { AccentPreset.CYAN }
    if (light) {
        val bg = Color(0xFFF3F4EE)
        return RitmThemeColors(
            amoled = false,
            bgBrush = SolidColor(bg),
            textPrimary = TalkieInk,
            textSecondary = Color(0xFF6E7468),
            accent = preset.lightColor,
            danger = Color(0xFFE8503B),
            warning = Color(0xFFC99300),
            ok = Color(0xFF3A9A55),
            light = true,
            background = bg,
            surface = Color.White,
            surfaceAlt = Color(0xFFECEEE6),
            button = TalkieOlive,
            onButton = Color.White
        )
    }
    val bg = if (amoled) Color.Black else Color(0xFF171915)
    return RitmThemeColors(
        amoled = amoled,
        bgBrush = SolidColor(bg),
        textPrimary = Color(0xFFF2F4EC),
        textSecondary = Color(0xFFA3A99C),
        accent = preset.color,
        danger = Color(0xFFFF7A66),
        warning = Color(0xFFFFCB4D),
        ok = Color(0xFF7CCB8E),
        light = false,
        background = bg,
        surface = if (amoled) Color(0xFF151713) else Color(0xFF22251F),
        surfaceAlt = if (amoled) Color(0xFF22251F) else Color(0xFF2E3229),
        button = Color(0xFFDDE5D2),
        onButton = TalkieInk
    )
}

val LocalRitmColors = staticCompositionLocalOf { buildRitmColors(amoled = false, accentIndex = 0) }

@Composable
fun RitmRootTheme(
    colors: RitmThemeColors,
    strings: RitmStrings = LocalRitmStrings.current,
    content: @Composable () -> Unit
) {
    // Кнопки и переключатели Material — оливковые, как в Talkie.
    val scheme = if (colors.light) {
        lightColorScheme(
            primary = colors.button,
            onPrimary = colors.onButton,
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
    } else {
        darkColorScheme(
            primary = colors.button,
            onPrimary = colors.onButton,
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
 * Карточка Talkie: плоская, скруглённая, без рамки и теней. [tone] — пастельная заливка
 * (небесная, коралловая, салатовая, лавандовая, жёлтая или тёмно-оливковая).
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
    val inner = colors.forTone(tone)
    val base = when {
        tone != CardTone.PLAIN -> inner.surface
        nested -> colors.surfaceAlt
        else -> colors.surface
    }
    CompositionLocalProvider(LocalRitmColors provides inner) {
        Column(
            modifier = modifier
                .clip(shape)
                .drawBehind { if (backdrop != null) backdrop() else drawRect(base) }
                .padding(16.dp),
            content = content
        )
    }
}

/** Крупное жирное число (как «1 day streak», «13:00» у Talkie). [unit] — мелкая приписка справа. */
@Composable
fun GlowNumber(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 40.sp,
    unit: String? = null,
    color: Color? = null
) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Row(modifier, verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
        androidx.compose.material3.Text(
            text,
            color = color ?: c.textPrimary,
            fontSize = fontSize,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
            letterSpacing = (-0.03f * fontSize.value).sp,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1
        )
        if (unit != null) {
            androidx.compose.material3.Text(
                " $unit", color = c.textSecondary, fontSize = (fontSize.value * 0.38f).coerceAtLeast(12f).sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                modifier = Modifier.padding(bottom = (fontSize.value * 0.14f).dp), maxLines = 1
            )
        }
    }
}

/** Круглая кнопка-значок: белый круг (или чуть темнее фона в пастельной карточке). */
@Composable
fun RoundIconButton(icon: RitmIcon, onClick: () -> Unit, modifier: Modifier = Modifier, contentDescription: String? = null, rotate: Float = 0f) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Box(
        modifier.size(44.dp).livePress(CircleShape, onClick, rim = false)
            .background(if (c.tone == CardTone.PLAIN) c.surface else c.surfaceAlt),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        RitmIconView(icon, c.textPrimary, Modifier.size(20.dp).rotate(rotate), contentDescription = contentDescription)
    }
}

/** Мелкая подпись над значением. */
@Composable
fun SmallLabel(text: String, modifier: Modifier = Modifier, color: Color = LocalRitmColors.current.textSecondary) {
    androidx.compose.material3.Text(
        text, color = color, fontSize = 13.sp, modifier = modifier, maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
    )
}

/** Заголовок раздела Talkie: жирное название слева и «Усі» цвета акцента справа (как «Your vocabulary · See all»). */
@Composable
fun SectionHeading(title: String, modifier: Modifier = Modifier, onMore: (() -> Unit)? = null) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp, end = 4.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        androidx.compose.material3.Text(
            title, color = c.textPrimary, fontSize = 20.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, modifier = Modifier.weight(1f)
        )
        if (onMore != null) {
            androidx.compose.material3.Text(
                LocalRitmStrings.current.lang.tr("Все", "Усі"), color = c.accent, fontSize = 14.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).livePress(RoundedCornerShape(50), onMore, rim = false)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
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
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    )
}

/** Круглая оливковая кнопка-стрелка в углу карточки. */
@Composable
fun ArrowDot(modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    androidx.compose.foundation.layout.Box(
        modifier.size(34.dp).clip(CircleShape).background(c.button),
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.onButton, Modifier.size(18.dp).rotate(-90f))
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

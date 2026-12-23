package com.nixeo.ritm

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Fixel от MacPaw (SIL OFL 1.1, текст лицензии — `assets/licenses/Fixel-OFL.txt`), как на портале:
 * обычный и полужирный — для текста, жирный — для заголовков и цифр.
 * В виджетах остаётся системный шрифт. Стиль, заданный с нуля через TextStyle(...), должен указать его сам.
 */
val FixelFamily = FontFamily(
    Font(R.font.fixel_text_regular, FontWeight.Normal),
    Font(R.font.fixel_text_semibold, FontWeight.SemiBold),
    Font(R.font.fixel_display_bold, FontWeight.Bold)
)

val RitmTypography: Typography = Typography().run {
    // Стандартная разрядка рассчитана на Roboto, Fixel и так просторнее.
    fun TextStyle.fixel() = copy(fontFamily = FixelFamily, letterSpacing = 0.sp)
    Typography(
        displayLarge.fixel(), displayMedium.fixel(), displaySmall.fixel(), headlineLarge.fixel(), headlineMedium.fixel(), headlineSmall.fixel(),
        titleLarge.fixel(), titleMedium.fixel(), titleSmall.fixel(), bodyLarge.fixel(), bodyMedium.fixel(), bodySmall.fixel(),
        labelLarge.fixel(), labelMedium.fixel(), labelSmall.fixel()
    )
}

/**
 * Отсчёт времени: каждая цифра стоит в ячейке одной ширины, поэтому строка не дёргается каждую секунду.
 * Моноширинные цифры самого Fixel ("tnum") не берём — у них перечёркнутый ноль.
 */
@Composable
fun SteadyDigits(text: String, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val cell = remember(style, density) { with(density) { digitWidth(measurer, style).toDp() } }
    Row(modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEach { ch ->
            Box(if (ch.isDigit()) Modifier.width(cell) else Modifier, contentAlignment = Alignment.Center) {
                Text(ch.toString(), color = color, style = style, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** Ширина самой широкой цифры в пикселях. */
fun digitWidth(measurer: TextMeasurer, style: TextStyle): Int = ('0'..'9').maxOf { measurer.measure(it.toString(), style).size.width }

/** Ширина строки, набранной через [SteadyDigits]. */
fun steadyWidth(measurer: TextMeasurer, text: String, style: TextStyle): Int {
    val digit = digitWidth(measurer, style)
    return text.sumOf { if (it.isDigit()) digit else measurer.measure(it.toString(), style).size.width }
}

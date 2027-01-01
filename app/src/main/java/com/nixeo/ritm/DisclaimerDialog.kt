package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Предупреждение о точности данных: после первой установки и после каждого обновления.
 * Закрывается только кнопкой — чтобы его точно прочитали.
 */
@Composable
fun DisclaimerDialog(onAccept: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val paragraphs = listOf(
        lang.tr(
            "«Ритм» — неофициальное приложение. Его разрабатывает один человек в частном порядке; оно не связано с Полтаваоблэнерго, Укрэнерго или государственными органами.",
            "«Ритм» — неофіційний застосунок. Його розробляє одна людина в приватному порядку; він не пов'язаний із Полтаваобленерго, Укренерго чи державними органами.", "Rytm is an unofficial app. It is developed privately by one person and is not affiliated with Poltavaoblenergo, Ukrenergo or any government body."
        ),
        lang.tr(
            "Графики, тревоги и другие сведения берутся из открытых источников и могут быть неточными, неполными или запаздывать.",
            "Графіки, тривоги та інші відомості беруться з відкритих джерел і можуть бути неточними, неповними або запізнюватися.", "Schedules, alerts and other information come from open sources and may be inaccurate, incomplete or late."
        ),
        lang.tr(
            "Не используйте «Ритм» как единственный источник информации. Для важных решений сверяйтесь с официальными источниками: сайтом и каналами облэнерго, приложением «Повітряна тривога».",
            "Не використовуйте «Ритм» як єдине джерело інформації. Для важливих рішень звіряйтеся з офіційними джерелами: сайтом і каналами обленерго, застосунком «Повітряна тривога».", "Don't rely on Rytm as your only source of information. For important decisions check official sources: the power company's site and channels and the official “Povitriana Tryvoha” app."
        ),
        lang.tr(
            "Разработчик не несёт ответственности за последствия решений, принятых на основе данных приложения.",
            "Розробник не несе відповідальності за наслідки рішень, ухвалених на підставі даних застосунку.", "The developer is not liable for the consequences of decisions made on the basis of the app's data."
        )
    )
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(c.bgBrush)
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(c.warning.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) { RitmIconView(RitmIcon.WARNING, c.warning, Modifier.size(20.dp)) }
                Spacer(Modifier.width(12.dp))
                Text(
                    lang.tr("Важно знать", "Важливо знати", "Please note"),
                    color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                paragraphs.forEach { p ->
                    Text(p, color = c.textPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .livePress(RoundedCornerShape(50), onAccept)
                    .background(c.accent),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    lang.tr("Понятно", "Зрозуміло", "Got it"),
                    color = c.onAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

package com.nixeo.ritm

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

val DATE_LABEL_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Самая свежая версия графика для очереди на дату. */
fun latestFor(versions: List<ScheduleVersion>, queue: String, date: LocalDate): ScheduleVersion? {
    val label = date.format(DATE_LABEL_FMT)
    return versions
        .filter { it.dateLabel == label && queue in it.availableQueues }
        .maxByOrNull { it.updatedAtEpochMillis }
}

/** Все сохранённые версии для очереди на дату (от новых к старым). */
fun versionsForDay(versions: List<ScheduleVersion>, queue: String, date: LocalDate): List<ScheduleVersion> {
    val label = date.format(DATE_LABEL_FMT)
    return versions
        .filter { it.dateLabel == label && queue in it.availableQueues }
        .sortedByDescending { it.updatedAtEpochMillis }
}

fun shareScheduleText(context: Context, subject: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, subject))
}

@Composable
fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalRitmColors.current
    // LGrow: выбранный — белая «таблетка» (в светлой теме — чёрная), остальные — тёмная подложка.
    val onTone = c.tone != CardTone.PLAIN
    val selBg = if (onTone || !c.light) Color.White else InkDark
    val selFg = if (onTone || !c.light) InkDark else Color.White
    Box(
        modifier = modifier
            .livePress(RoundedCornerShape(50), onClick, glow = selBg, glowAlpha = 0.18f, rim = false)
            .background(if (selected) selBg else if (onTone) Color.White.copy(alpha = 0.14f) else c.surfaceAlt)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) selFg else c.textPrimary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        color = LocalRitmColors.current.textSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium
    )
}

@Composable
fun StatusPillBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    val readableText = androidx.compose.ui.graphics.lerp(color, ritmInkColor(), 0.45f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(color.copy(alpha = 0.22f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = readableText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}


/**
 * Выбор источника графика: сайт облэнерго или «Лапка». Второй всегда остаётся запасным.
 * Используется в настройках и на экране знакомства.
 */
@Composable
fun ScheduleSourcePicker(value: String, onChange: (String) -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RitmIconView(RitmIcon.REFRESH, c.textSecondary, Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Text(lang.tr("Откуда брать график", "Звідки брати графік"), color = c.textPrimary, fontSize = 15.sp)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(lang.tr("Облэнерго", "Обленерго"), value == RitmStorage.SOURCE_POE, { onChange(RitmStorage.SOURCE_POE) }, Modifier.weight(1f))
            Chip("«Лапка»", value == RitmStorage.SOURCE_LAPKA, { onChange(RitmStorage.SOURCE_LAPKA) }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (value == RitmStorage.SOURCE_LAPKA)
                lang.tr("«Лапки Света» — сводка графиков операторов. Не ответит — возьмём с сайта облэнерго.",
                    "«Лапки Світла» — зведення графіків операторів. Не відповість — візьмемо із сайту обленерго.")
            else
                lang.tr("Официальный сайт Полтаваоблэнерго. Не ответит — возьмём из «Лапки».",
                    "Офіційний сайт Полтаваобленерго. Не відповість — візьмемо з «Лапки»."),
            color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp
        )
    }
}

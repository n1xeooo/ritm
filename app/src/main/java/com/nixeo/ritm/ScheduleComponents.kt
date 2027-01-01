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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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

/** Кнопка или фильтр: выбранное залито тёмным, остальное — нейтральная подложка. Одно из нескольких — [Segmented]. */
@Composable
fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalRitmColors.current
    PlainButton(text, if (selected) c.textPrimary else ritmTint(0.07f), if (!selected) c.textPrimary else if (c.light) Color.White else Color.Black, selected, onClick, modifier)
}

/** Главное действие на карточке: сплошной цвет акцента. Второстепенные — [Chip] без выбора. */
@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    PlainButton(text, c.accent, c.onAccent, true, onClick, modifier)
}

@Composable
private fun PlainButton(text: String, fill: Color, ink: Color, strong: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier = modifier
            .livePress(RoundedCornerShape(10.dp), onClick, rim = false)
            .background(fill)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = ink, fontSize = 13.sp, fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
    }
}

/** Одно из нескольких: общий ряд, выбранное лежит на светлой подложке. [fill] — на всю ширину поровну. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, fill: Boolean = true) {
    val c = LocalRitmColors.current
    Row(modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).clip(RoundedCornerShape(12.dp)).background(ritmTint(0.08f)).padding(3.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                (if (fill) Modifier.weight(1f) else Modifier)
                    .livePress(RoundedCornerShape(9.dp), { if (!on) onSelect(i) }, rim = false, role = Role.Tab)
                    .background(if (!on) Color.Transparent else if (c.light) Color.White else Color.White.copy(alpha = 0.2f))
                    .semantics { this.selected = on }
                    .padding(horizontal = if (fill) 4.dp else 12.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (on) c.textPrimary else c.textSecondary, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        color = LocalRitmColors.current.textPrimary,
        fontSize = 17.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
fun StatusPillBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    val readableText = androidx.compose.ui.graphics.lerp(color, ritmInkColor(), 0.45f)
    Text(text, color = readableText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = modifier)
}


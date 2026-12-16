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

/** 48 слотов в одну полоску. nowSlot — белая отметка текущего времени. */
@Composable
fun SlotBar(slots: List<SlotState>, nowSlot: Int?, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    val safe = normalizeSlots(slots)
    val inkColor = ritmInkColor()
    Canvas(modifier) {
        val gap = 2f
        val w = (size.width - gap * (SLOTS_PER_DAY - 1)) / SLOTS_PER_DAY
        for (i in 0 until SLOTS_PER_DAY) {
            val color = when (safe[i]) {
                SlotState.ON -> c.ok.copy(alpha = 0.78f)
                SlotState.OUT -> c.danger
                SlotState.MAYBE -> c.warning.copy(alpha = 0.6f)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(i * (w + gap), 0f),
                size = Size(w, size.height),
                cornerRadius = CornerRadius(3f, 3f)
            )
        }
        nowSlot?.let { s ->
            val x = s * (w + gap) + w / 2f
            drawLine(inkColor, Offset(x, -4f), Offset(x, size.height + 4f), strokeWidth = 3f)
        }
    }
}

@Composable
fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalRitmColors.current
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) c.accent.copy(alpha = 0.22f) else ritmTint(0.06f))
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) c.accent.copy(alpha = 0.5f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) c.accent else c.textPrimary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text = text,
        color = LocalRitmColors.current.textSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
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

@Composable
fun IntervalLine(
    interval: OutageInterval,
    isCurrent: Boolean = false,
    isNext: Boolean = false,
    isPast: Boolean = false
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val dot = when (interval.state) {
        SlotState.ON -> c.ok
        SlotState.OUT -> c.danger
        SlotState.MAYBE -> c.warning
    }
    val rowModifier = if (isCurrent) {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(dot.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (isPast) 0.48f else 1f }
            .padding(vertical = 7.dp)
    }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = timeRange(interval.startText, interval.endText),
                    color = c.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (isCurrent) {
                    StatusPillBadge(strings.nowBadge, dot)
                } else if (isNext) {
                    StatusPillBadge(strings.nextBadge, c.accent)
                }
            }
            Text(
                text = strings.stateLabel(interval.state),
                color = if (isCurrent) androidx.compose.ui.graphics.lerp(dot, c.textPrimary, 0.38f) else c.textSecondary,
                fontSize = 11.sp
            )
        }
        Text(
            text = strings.formatDuration(interval.durationMinutes),
            color = if (isCurrent) c.textPrimary else c.textSecondary,
            fontSize = 13.sp,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}


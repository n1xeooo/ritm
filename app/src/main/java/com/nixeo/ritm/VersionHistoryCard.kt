package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val VERSIONS_COLLAPSED = 3

/**
 * История изменений графика за день: версии от новой к старой, у каждой — что именно поменялось
 * по сравнению с предыдущей, простыми словами («Новое отключение 13:00–15:00»).
 */
@Composable
fun VersionHistoryCard(dayVersions: List<ScheduleVersion>, queue: String, dayKey: String) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    var expanded by rememberSaveable(queue, dayKey) { mutableStateOf(false) }

    val all = dayVersions.take(10)
    val shown = if (expanded) all else all.take(VERSIONS_COLLAPSED)

    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(RitmIcon.REFRESH, strings.versionHistory)
        if (all.size == 1) {
            Spacer(Modifier.height(8.dp))
            Text(
                lang.tr("График на этот день не менялся.", "Графік на цей день не змінювався.", "This day's schedule hasn't changed."),
                color = c.textSecondary,
                fontSize = 13.sp
            )
        }
        shown.forEachIndexed { idx, v ->
            val slots = v.queues[queue].orEmpty()
            val older = all.getOrNull(idx + 1)?.queues?.get(queue)
            Spacer(Modifier.height(if (idx == 0) 10.dp else 14.dp))

            // Заголовок версии: время публикации, «актуальный» у последней, сколько часов без света.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (idx == 0) c.accent else c.textSecondary.copy(alpha = 0.5f))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    v.updatedAt.ifBlank { v.dateLabel },
                    color = if (idx == 0) c.textPrimary else c.textPrimary.copy(alpha = 0.8f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (idx == 0 && all.size > 1) {
                    Spacer(Modifier.width(8.dp))
                    StatusPillBadge(lang.tr("актуальный", "актуальний", "up to date"), c.accent)
                }
                Spacer(Modifier.weight(1f))
                val outMinutes = slots.count { it == SlotState.OUT } * 30
                Text(
                    lang.tr("без света ", "без світла ", "without power: ") + strings.formatDuration(outMinutes),
                    color = c.textSecondary,
                    fontSize = 12.sp
                )
            }

            // Что поменялось относительно предыдущей версии.
            Column(Modifier.padding(start = 16.dp, top = 4.dp)) {
                when {
                    older == null -> if (all.size > 1) ChangeText(
                        lang.tr("Первый график на этот день", "Перший графік на цей день", "The first schedule for this day"), null
                    )
                    else -> {
                        val changes = describeScheduleChanges(older, slots, strings)
                        if (changes.isEmpty()) {
                            ChangeText(lang.tr("Без изменений по вашей очереди", "Без змін для вашої черги", "No changes for your group"), null)
                        } else {
                            changes.forEach { ch ->
                                ChangeText(
                                    ch.text,
                                    when (ch.tone) {
                                        -1 -> c.danger
                                        1 -> c.ok
                                        else -> c.warning
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (all.size > VERSIONS_COLLAPSED) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (expanded) lang.tr("Свернуть", "Згорнути", "Collapse")
                else lang.tr("Показать ещё ${all.size - VERSIONS_COLLAPSED}", "Показати ще ${all.size - VERSIONS_COLLAPSED}", "Show ${all.size - VERSIONS_COLLAPSED} more"),
                color = c.accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .livePress(CircleShape, { expanded = !expanded }, rim = false)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun ChangeText(text: String, dot: androidx.compose.ui.graphics.Color?) {
    val c = LocalRitmColors.current
    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = if (dot != null) c.textPrimary else c.textSecondary, fontSize = 13.sp)
    }
}

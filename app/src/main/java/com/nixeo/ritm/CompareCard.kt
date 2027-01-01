package com.nixeo.ritm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/**
 * Сравнение своего графика с другой очередью на выбранный день: когда свет есть у обоих.
 * Например, чтобы понять, когда ехать заряжаться к родителям или созвониться с теми, у кого тоже есть свет.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompareCard(
    versions: List<ScheduleVersion>,
    queue: String,
    mySlots: List<SlotState>,
    favorites: List<FavoritePlace>,
    date: LocalDate,
    nowSlot: Int?,
    loadingQueue: String?,
    onLoad: (String, LocalDate) -> Unit
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang

    var other by rememberSaveable(queue) { mutableStateOf<String?>(null) }
    var showAll by rememberSaveable(queue) { mutableStateOf(false) }
    val places = favorites.filter { it.queue != queue }
    fun nameOf(q: String): String =
        favorites.firstOrNull { it.queue == q }?.label?.takeIf { it.isNotBlank() } ?: "${strings.queueTitle} $q"

    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(RitmIcon.BULB, lang.tr("Сравнить с другим графиком", "Порівняти з іншим графіком", "Compare with another schedule"))
        Spacer(Modifier.height(4.dp))
        Text(
            lang.tr(
                "Общие часы со светом: удобно созвониться, поработать или зайти в гости.",
                "Спільні години зі світлом: зручно бути на зв'язку, попрацювати чи зайти в гості.", "Shared hours of power: a good time to call, work or visit."
            ),
            color = c.textSecondary,
            fontSize = 12.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))

        // Сначала свои места (Дом, Работа, Родители), затем — любая очередь.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            places.forEach { place ->
                Chip(
                    text = if (place.label.isNotBlank()) "${place.label} · ${place.queue}" else place.queue,
                    selected = other == place.queue,
                    onClick = { other = if (other == place.queue) null else place.queue }
                )
            }
            val pickedOther = other?.takeIf { q -> places.none { it.queue == q } }
            Chip(
                text = (if (pickedOther != null) "${strings.queueTitle} $pickedOther" else lang.tr("Другая очередь", "Інша черга", "Another group")) +
                    if (showAll) " ▴" else " ▾",
                selected = showAll || (other != null && places.none { it.queue == other }),
                onClick = { showAll = !showAll }
            )
        }
        if (showAll) {
            Spacer(Modifier.height(8.dp))
            ALL_QUEUES.filter { it != queue }.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { q ->
                        Chip(
                            text = q,
                            selected = other == q,
                            onClick = {
                                other = q
                                showAll = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        val target = other ?: return@GlassCard
        val otherSlots = latestFor(versions, target, date)?.queues?.get(target)
        LaunchedEffect(target, date, otherSlots == null) {
            if (otherSlots == null) onLoad(target, date)
        }

        Spacer(Modifier.height(12.dp))
        if (otherSlots == null) {
            Text(
                if (loadingQueue == target) lang.tr("Загружаем график очереди $target…", "Завантажуємо графік черги $target…", "Loading the schedule for group $target…")
                else lang.tr("Для очереди $target графика на этот день пока нет.", "Для черги $target графіка на цей день поки немає.", "No schedule for group $target on this day yet."),
                color = c.textSecondary,
                fontSize = 13.sp
            )
            if (loadingQueue != target) {
                Spacer(Modifier.height(8.dp))
                Chip(strings.refreshAction, selected = true, onClick = { onLoad(target, date) })
            }
            return@GlassCard
        }

        val mine = remember(mySlots) { normalizeSlots(mySlots) }
        val theirs = remember(otherSlots) { normalizeSlots(otherSlots) }
        val overlap = remember(mine, theirs) { ScheduleOverlapCalc.compare(mine, theirs) }

        Spacer(Modifier.height(4.dp))
        if (overlap.hasOverlap) {
            Text(
                lang.tr("Свет у обоих (${strings.formatDuration(overlap.bothOnMinutes)}):",
                    "Світло в обох (${strings.formatDuration(overlap.bothOnMinutes)}):", "Both have power (${strings.formatDuration(overlap.bothOnMinutes)}):"),
                color = c.textSecondary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                overlap.bothOn.joinToString(", ") { timeRange(it.startText, it.endText) },
                color = c.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 22.sp
            )
            if (nowSlot != null) {
                val next = overlap.nextBothOn(nowSlot)
                Spacer(Modifier.height(6.dp))
                val text = when {
                    next == null -> lang.tr("Сегодня общих окон со светом больше нет.", "Сьогодні спільних вікон зі світлом більше немає.", "No more shared windows with power today.")
                    nowSlot >= next.startSlot -> lang.tr("Сейчас свет у обоих — до ${next.endText}", "Зараз світло в обох — до ${next.endText}", "Both have power now, until ${next.endText}")
                    else -> lang.tr("Ближайшее общее окно: ", "Найближче спільне вікно: ", "Next shared window: ") + timeRange(next.startText, next.endText)
                }
                Text(
                    text,
                    color = if (next != null && nowSlot >= next.startSlot) c.ok else c.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            Text(
                lang.tr("Пересечений по свету нет", "Спільних годин зі світлом немає", "No shared hours of power"),
                color = c.warning,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                lang.tr("Свет ни разу не совпадает: когда он есть у вас, там его нет, и наоборот.",
                    "Світло жодного разу не збігається: коли воно є у вас, там його немає, і навпаки.", "The power never overlaps: when it's on at yours, it's off there, and vice versa."),
                color = c.textSecondary,
                fontSize = 12.sp
            )
        }
    }
}

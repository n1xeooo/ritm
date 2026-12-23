package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private fun sampleVersions(): List<ScheduleVersion> {
    val today = LocalDate.now(KYIV_ZONE)
    val tomorrow = today.plusDays(1)
    val todaySlots = List(SLOTS_PER_DAY) { i ->
        if (i in 12..19 || i in 28..35) SlotState.OUT else SlotState.ON
    }
    val tomorrowSlots = List(SLOTS_PER_DAY) { i ->
        if (i in 4..11 || i in 24..31) SlotState.OUT else SlotState.ON
    }
    val prevSlots = List(SLOTS_PER_DAY) { i ->
        if (i in 12..17 || i in 28..35) SlotState.OUT else SlotState.ON
    }
    val nowMs = System.currentTimeMillis()
    return listOf(
        ScheduleVersion(
            id = "prev",
            dayKey = "today",
            dateLabel = today.format(DATE_LABEL_FMT),
            updatedAt = "08:10",
            source = DEFAULT_SOURCE_NAME,
            queues = mapOf("4.2" to prevSlots),
            availableQueues = setOf("4.2"),
            updatedAtEpochMillis = nowMs - 3_600_000L
        ),
        ScheduleVersion(
            id = "today",
            dayKey = "today",
            dateLabel = today.format(DATE_LABEL_FMT),
            updatedAt = "12:15",
            source = DEFAULT_SOURCE_NAME,
            queues = mapOf("4.2" to todaySlots),
            availableQueues = setOf("4.2"),
            updatedAtEpochMillis = nowMs - 300_000L
        ),
        ScheduleVersion(
            id = "tomorrow",
            dayKey = "tomorrow",
            dateLabel = tomorrow.format(DATE_LABEL_FMT),
            updatedAt = "19:30",
            source = DEFAULT_SOURCE_NAME,
            queues = mapOf("4.2" to tomorrowSlots),
            availableQueues = setOf("4.2"),
            updatedAtEpochMillis = nowMs - 120_000L
        )
    )
}

@Preview(name = "Статус — AMOLED", widthDp = 390, heightDp = 820)
@Composable
fun StatusScreenAmoledPreview() {
    val colors = buildRitmColors(amoled = true, accentIndex = 0)
    RitmRootTheme(colors, ruStrings()) {
        Box(Modifier.fillMaxSize().background(colors.bgBrush).safeDrawingPadding().padding(16.dp)) {
            StatusScreen(
                versions = sampleVersions(),
                queue = "4.2",
                favorites = listOf(FavoritePlace("4.2", "Дом"), FavoritePlace("2.1", "Работа")),
                displayMode = 0,
                syncing = false,
                syncMessage = null,
                lastSyncAtMs = System.currentTimeMillis() - 180_000L,
                demoMode = false,
                onRefresh = {},
                onSelectQueue = {},
                onOpenQueuePicker = {},
                onSyncAllPlaces = {},
                onEnableDemo = {},
                onShare = { _, _, _ -> }
            )
        }
    }
}

@Preview(name = "График — Glass", widthDp = 390, heightDp = 820)
@Composable
fun ScheduleScreenGlassPreview() {
    val colors = buildRitmColors(amoled = false, accentIndex = 1)
    RitmRootTheme(colors, ukStrings()) {
        Box(Modifier.fillMaxSize().background(colors.bgBrush).safeDrawingPadding().padding(16.dp)) {
            ScheduleScreen(
                versions = sampleVersions(),
                queue = "4.2",
                placeLabel = "Дім",
                displayMode = 0,
                selectedDayOffset = 0,
                syncing = false,
                onRefresh = {},
                onDayOffsetChange = {},
                onShare = { _, _, _ -> }
            )
        }
    }
}

@Preview(name = "Онбординг", widthDp = 390, heightDp = 820)
@Composable
fun OnboardingPreview() {
    val colors = buildRitmColors(amoled = false, accentIndex = 0)
    RitmRootTheme(colors, ruStrings()) {
        OnboardingOverlay(
            initialQueue = "4.2",
            initialLanguage = AppLanguage.RU,
            hasApiKey = true,
            onLanguageChange = {},
            onComplete = { _, _, _, _, _ -> }
        )
    }
}


package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSwitcherSheet(
    currentQueue: String,
    favorites: List<FavoritePlace>,
    versions: List<ScheduleVersion>,
    onSelectQueue: (String) -> Unit,
    /** Открывает «Новое место»: очередь выбирается для места, основная не меняется. */
    onAddPlace: () -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onFindByAddress: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = remember { LocalDate.now(KYIV_ZONE) }
    val now = remember { nowKyiv() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = when {
            c.light -> Color(0xFFF2F7FD)
            c.amoled -> Color(0xFF0A0F18)
            else -> Color(0xFF0E1D36)
        },
        contentColor = c.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(strings.chooseQueueTitle, color = c.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Button(
                onClick = onFindByAddress,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
            ) {
                RitmIconView(RitmIcon.SEARCH, c.onAccent, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    strings.tr("Найти очередь по адресу", "Знайти чергу за адресою", "Find group by address",
                        "Gruppe nach Adresse suchen", "住所でグループを探す", "ابحث عن المجموعة بالعنوان", "חיפוש קבוצה לפי כתובת"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (favorites.isNotEmpty()) {
                SectionHeader(RitmIcon.STAR, strings.myPlacesTitle)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    favorites.forEach { place ->
                        val v = latestFor(versions, place.queue, today)
                        val slots = v?.queues?.get(place.queue)
                        val state = slots?.let { normalizeSlots(it)[currentSlotIndex(now)] }
                        val stateColor = when (state) {
                            SlotState.ON -> c.ok
                            SlotState.OUT -> c.danger
                            SlotState.MAYBE -> c.warning
                            null -> c.textSecondary
                        }
                        val active = place.queue == currentQueue
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) c.accent.copy(alpha = 0.16f) else ritmTint(0.05f))
                                .clickable {
                                    onSelectQueue(place.queue)
                                    onDismiss()
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(stateColor))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = if (place.label.isNotBlank()) "${place.label} · ${place.queue}" else "${strings.queueTitle} ${place.queue}",
                                    color = if (active) c.accent else c.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = state?.let { strings.stateLabel(it) } ?: strings.scheduleMissingToday,
                                    color = c.textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = "✕",
                                color = c.textSecondary,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onRemoveFavorite(place.queue) }
                                    .padding(8.dp)
                            )
                        }
                    }
                }
            }

            SectionHeader(RitmIcon.HOUSE, strings.settingsQueueSection)
            ALL_QUEUES.chunked(4).forEach { rowQueues ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowQueues.forEach { q ->
                        Chip(
                            text = q,
                            selected = q == currentQueue,
                            onClick = {
                                onSelectQueue(q)
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.accent.copy(alpha = 0.12f))
                    .clickable(onClick = onAddPlace)
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                RitmIconView(RitmIcon.STAR, c.accent, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.addPlace, color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * «Новое место»: очередь выбирается только для сохраняемого места — основная очередь не меняется.
 * Очередь можно найти по адресу (onFindByAddress) или отметить вручную.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPlaceSheet(
    favorites: List<FavoritePlace>,
    onSave: (queue: String, label: String) -> Unit,
    onFindByAddress: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var queue by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf("") }
    val existing = favorites.firstOrNull { it.queue == queue }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = when {
            c.light -> Color(0xFFF2F7FD)
            c.amoled -> Color(0xFF0A0F18)
            else -> Color(0xFF0E1D36)
        },
        contentColor = c.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(t("Новое место", "Нове місце", "New place", "Neuer Ort", "新しい場所", "مكان جديد", "מקום חדש"), color = c.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                t("Например, работа или родители. Основная очередь не изменится.", "Наприклад, робота чи батьки. Основна черга не зміниться.", "For example, work or parents. Your main group won't change.", "Zum Beispiel Arbeit oder Eltern. Deine Hauptgruppe bleibt gleich.", "例：職場や実家。メイングループは変わりません。", "مثل العمل أو الأهل. لن تتغير مجموعتك الرئيسية.", "למשל עבודה או הורים. הקבוצה הראשית לא תשתנה."),
                color = c.textSecondary,
                fontSize = 14.sp
            )

            OutlinedTextField(
                value = label,
                onValueChange = { label = it.take(24) },
                label = { Text(strings.placeLabelHint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.accent,
                    unfocusedBorderColor = c.textSecondary.copy(alpha = 0.4f),
                    focusedTextColor = c.textPrimary,
                    unfocusedTextColor = c.textPrimary,
                    focusedLabelColor = c.accent,
                    unfocusedLabelColor = c.textSecondary
                )
            )

            Button(
                onClick = onFindByAddress,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
            ) {
                RitmIconView(RitmIcon.SEARCH, c.onAccent, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("Найти очередь места по адресу", "Знайти чергу місця за адресою", "Find this place's group by address", "Gruppe des Orts über Adresse finden", "住所でこの場所のグループを探す", "ابحث عن مجموعة المكان بالعنوان", "מצאו את קבוצת המקום לפי כתובת"), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }

            SectionHeader(RitmIcon.STAR, t("Или выберите очередь места", "Або оберіть чергу місця", "Or choose the place's group", "Oder wähle die Gruppe des Orts", "またはグループを選択", "أو اختر مجموعة المكان", "או בחרו את קבוצת המקום"))
            ALL_QUEUES.chunked(4).forEach { rowQueues ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowQueues.forEach { q ->
                        Chip(
                            text = q,
                            selected = q == queue,
                            onClick = { queue = q },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            if (existing != null) {
                Text(
                    t("Очередь ${existing.queue} уже сохранена как «${existing.label.ifBlank { existing.queue }}» — название обновится.", "Черга ${existing.queue} уже збережена як «${existing.label.ifBlank { existing.queue }}» — назва оновиться.", "Group ${existing.queue} is already saved as «${existing.label.ifBlank { existing.queue }}» — the name will be updated.", "Gruppe ${existing.queue} ist schon als «${existing.label.ifBlank { existing.queue }}» gespeichert — der Name wird aktualisiert.", "グループ ${existing.queue} は「${existing.label.ifBlank { existing.queue }}」として保存済みです。名前が更新されます。", "المجموعة ${existing.queue} محفوظة باسم «${existing.label.ifBlank { existing.queue }}» — سيُحدّث الاسم.", "הקבוצה ${existing.queue} כבר שמורה בשם «${existing.label.ifBlank { existing.queue }}» — השם יעודכן."),
                    color = c.warning,
                    fontSize = 14.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(strings.cancel, color = c.textPrimary, fontSize = 15.sp)
                }
                Button(
                    onClick = {
                        queue?.let { onSave(it, label) }
                        onDismiss()
                    },
                    enabled = queue != null,
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
                ) {
                    Text(strings.save, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

package com.nixeo.ritm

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Состояние загрузки обновления для карточки. */
data class UpdateUiState(
    /** null — не качается, 0..1 — доля, -1 — размер неизвестен. */
    val progress: Float? = null,
    val ready: Boolean = false,
    val error: String? = null
)

/** «0,4 из 4,7 МБ» — размер APK понятным языком. */
private fun megabytes(bytes: Long): String = "%.1f".format(bytes / 1_048_576.0).replace('.', ',')

/**
 * Карточка «Доступна новая версия»: что нового и одна кнопка, которая ведёт до конца —
 * скачать → установить. Во время загрузки — полоса прогресса и «Отменить».
 */
@Composable
fun UpdateCard(
    update: AppUpdate,
    state: UpdateUiState,
    onUpdate: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (c.light) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f) else ritmTint(0.1f))
            .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            RitmIconView(RitmIcon.REFRESH, c.accent, Modifier.padding(top = 1.dp).size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    lang.tr("Доступна версия ${UpdateChecker.display(update.versionName)}", "Доступна версія ${UpdateChecker.display(update.versionName)}", "Version ${UpdateChecker.display(update.versionName)} is available"),
                    color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold
                )
                Text(
                    lang.tr("Сейчас установлена ${UpdateChecker.installedDisplay}", "Зараз встановлено ${UpdateChecker.installedDisplay}", "Installed: ${UpdateChecker.installedDisplay}") +
                        if (update.apkSize > 0) " · ${lang.units(megabytes(update.apkSize))} " + lang.tr("МБ", "МБ", "MB") else "",
                    color = c.textSecondary, fontSize = 13.sp
                )
            }
            if (state.progress == null) {
                Box(
                    Modifier.size(40.dp).livePress(CircleShape, onDismiss, rim = false)
                        .semantics { contentDescription = lang.tr("Позже", "Пізніше", "Later") },
                    contentAlignment = Alignment.Center
                ) { Text("✕", color = c.textSecondary, fontSize = 15.sp) }
            }
        }

        Column(Modifier.padding(start = 30.dp, end = 10.dp)) {
            if (update.notes.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                // Список изменений: сначала 6 строк, по кнопке — целиком.
                var expanded by androidx.compose.runtime.saveable.rememberSaveable(update.versionName) { androidx.compose.runtime.mutableStateOf(false) }
                var overflows by androidx.compose.runtime.remember(update.versionName) { androidx.compose.runtime.mutableStateOf(false) }
                Text(
                    update.notes, color = c.textPrimary.copy(alpha = 0.9f), fontSize = 13.sp, lineHeight = 18.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 6,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow }
                )
                if (overflows || expanded) {
                    Text(
                        if (expanded) lang.tr("Свернуть", "Згорнути", "Collapse") else lang.tr("Показать всё", "Показати все", "Show all"),
                        color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp).livePress(RoundedCornerShape(8.dp), { expanded = !expanded }, rim = false)
                            .padding(vertical = 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            val progress = state.progress
            if (progress != null) {
                if (progress >= 0f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = c.accent,
                        trackColor = ritmTint(0.12f)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = c.accent,
                        trackColor = ritmTint(0.12f)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        lang.tr("Загрузка", "Завантаження", "Loading") +
                            if (progress >= 0f) " ${(progress * 100).toInt()}%" else "…",
                        color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f)
                    )
                    Text(
                        lang.tr("Отменить", "Скасувати", "Cancel"),
                        color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.livePress(RoundedCornerShape(8.dp), onCancel, rim = false)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            } else {
                // Кнопка — заливкой, чтобы было видно, что это действие.
                Row(
                    Modifier
                        .heightIn(min = 40.dp)
                        .livePress(RoundedCornerShape(14.dp), onUpdate, rim = false)
                        .background(c.accent)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        if (state.ready) lang.tr("Установить", "Встановити", "Install")
                        else if (state.error != null) lang.tr("Повторить", "Повторити", "Retry")
                        else lang.tr("Обновить", "Оновити", "Update"),
                        color = c.onAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold
                    )
                }
                if (state.error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(state.error, color = c.danger, fontSize = 13.sp)
                }
            }
        }
    }
}

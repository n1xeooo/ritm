package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** Свет в месте сейчас: состояние и время следующего переключения. */
data class PlaceStatus(val place: FavoritePlace, val state: SlotState?, val nextChangeTime: String?)

fun placeStatuses(places: List<FavoritePlace>, versions: List<ScheduleVersion>): List<PlaceStatus> {
    val today = LocalDate.now(KYIV_ZONE)
    val now = nowKyiv()
    return places.map { p ->
        val slots = latestFor(versions, p.queue, today)?.queues?.get(p.queue)
        if (slots == null) PlaceStatus(p, null, null) else {
            val tomorrow = latestFor(versions, p.queue, today.plusDays(1))?.queues?.get(p.queue)
            val a = analyzeContinuity(slots, tomorrow, now)
            PlaceStatus(p, a.currentState, a.nextChangeTime)
        }
    }
}

private fun statusLine(s: PlaceStatus, strings: RitmStrings): String {
    val l = strings.lang
    val state = s.state?.let { strings.stateLabel(it) } ?: l.tr("нет графика", "немає графіка", "no schedule")
    return state + (s.nextChangeTime?.let { l.tr(" до $it", " до $it", " until $it") } ?: "")
}

/** Карточка на вкладке «Місто»: свет во всех ваших местах сразу, просто текстом. */
@Composable
fun PlacesCard(vm: RitmViewModel) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    val statuses = remember(vm.favorites, vm.versions) { placeStatuses(vm.favorites, vm.versions) }
    // Для только что добавленного места графика ещё нет — догружаем все места один раз на набор мест.
    LaunchedEffect(vm.favorites.map { it.queue }) {
        if (statuses.any { it.state == null }) vm.syncAllPlaces()
    }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(RitmIcon.PIN, lang.tr("Свет в моих местах", "Світло в моїх місцях", "Power at my places"))
        Spacer(Modifier.height(8.dp))
        if (statuses.isEmpty()) {
            Text(
                lang.tr("Добавьте места (Дом, Работа, Родители): нажмите на очередь вверху этой вкладки → «Добавить место». Здесь будет видно, где сейчас есть свет.",
                    "Додайте місця (Дім, Робота, Батьки): натисніть на чергу вгорі цієї вкладки → «Додати місце». Тут буде видно, де зараз є світло.", "Add places (Home, Work, Parents): tap the group at the top of this tab → “Add place”. You'll see here where the power is on right now."),
                color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp
            )
            return@GlassCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            statuses.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(stateColor(s.state, c)))
                    Spacer(Modifier.width(10.dp))
                    Text(s.place.label.ifBlank { "${strings.queueTitle} ${s.place.queue}" }, color = c.textPrimary,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(statusLine(s, strings), color = c.textSecondary, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Цвет точки состояния: свет есть / нет / возможно / графика нет. */
fun stateColor(state: SlotState?, c: RitmThemeColors): Color = when (state) {
    SlotState.ON -> c.ok
    SlotState.OUT -> c.danger
    SlotState.MAYBE -> c.warning
    null -> c.textSecondary
}


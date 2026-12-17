package com.nixeo.ritm

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Где переставляются плитки: карточки главной, карточки «Міста» и квадраты «Полтава зараз». */
enum class OrderArea(val prefKey: String, val defaults: List<String>) {
    HOME("order_home", listOf("hero", "city_now", "currency", "news")),
    CITY("order_city", listOf("alert", "grid", "places", "transport", "shelters", "cinema")),
    NOW("order_now", listOf("weather", "air", "alert", "transport"));

    fun title(lang: AppLanguage): String = when (this) {
        HOME -> lang.tr("Главная", "Головна")
        CITY -> lang.tr("Город", "Місто")
        NOW -> lang.tr("Плитки «Полтава сейчас»", "Плитки «Полтава зараз»")
    }

    fun label(id: String, lang: AppLanguage): String = when (this) {
        HOME -> when (id) {
            "hero" -> lang.tr("Свет сейчас и таймер", "Світло зараз і таймер")
            "city_now" -> lang.tr("Полтава сейчас", "Полтава зараз")
            "currency" -> lang.tr("Курсы валют", "Курси валют")
            else -> lang.tr("Новости Полтавы", "Новини Полтави")
        }
        CITY -> when (id) {
            "alert" -> lang.tr("Тревога", "Тривога")
            "grid" -> lang.tr("Укрэнерго", "Укренерго")
            "places" -> lang.tr("Свет в моих местах", "Світло в моїх місцях")
            "transport" -> lang.tr("Транспорт", "Транспорт")
            "shelters" -> lang.tr("Укрытия", "Укриття")
            else -> lang.tr("Кино", "Кіно")
        }
        NOW -> when (id) {
            "weather" -> lang.tr("Погода", "Погода")
            "air" -> lang.tr("Воздух", "Повітря")
            "alert" -> lang.tr("Тревога", "Тривога")
            else -> lang.tr("Транспорт", "Транспорт")
        }
    }
}

object CardOrder {
    /** Сохранённый порядок, дополненный тем, чего в нём нет (новые плитки — на своё место в конце). */
    fun normalize(area: OrderArea, saved: List<String>): List<String> {
        val known = saved.filter { it in area.defaults }.distinct()
        return known + area.defaults.filterNot { it in known }
    }

    fun load(storage: RitmStorage, area: OrderArea): List<String> =
        normalize(area, storage.prefs.getString(area.prefKey, null).orEmpty().split(',').filter { it.isNotBlank() })

    fun save(storage: RitmStorage, area: OrderArea, order: List<String>) {
        storage.prefs.edit().putString(area.prefKey, order.joinToString(",")).apply()
    }

    /** Сдвинуть плитку на [delta] позиций (−1 — выше, +1 — ниже). */
    fun move(order: List<String>, id: String, delta: Int): List<String> {
        val from = order.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in order.indices) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
}

/** «Порядок плиток»: три списка, каждую плитку можно поднять или опустить. */
@Composable
fun CardOrderOverlay(vm: RitmViewModel, onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    BackHandler(onBack = onClose)
    Column(
        Modifier.fillMaxSize().background(c.bgBrush).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lang.tr("Порядок плиток", "Порядок плиток"), color = c.textPrimary, fontSize = 22.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            CircleCloseButton(onClick = onClose)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                lang.tr("Стрелками поднимите выше то, что смотрите чаще.", "Стрілками підніміть вище те, що дивитеся частіше."),
                color = c.textSecondary, fontSize = 13.sp
            )
            OrderArea.entries.forEach { area ->
                val order = vm.cardOrder(area)
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(area.title(lang), color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f))
                        if (order != area.defaults) {
                            Text(
                                lang.tr("Сбросить", "Скинути"), color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { vm.resetCardOrder(area) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        order.forEachIndexed { i, id ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(ritmTint(0.05f))
                                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${i + 1}", color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.width(22.dp))
                                Text(area.label(id, lang), color = c.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                MoveButton(up = true, enabled = i > 0, lang = lang) { vm.moveCard(area, id, -1) }
                                MoveButton(up = false, enabled = i < order.lastIndex, lang = lang) { vm.moveCard(area, id, +1) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoveButton(up: Boolean, enabled: Boolean, lang: AppLanguage, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        RitmIconView(
            RitmIcon.CHEVRON_DOWN,
            if (enabled) c.accent else c.textSecondary.copy(alpha = 0.3f),
            Modifier.size(20.dp).rotate(if (up) 180f else 0f),
            contentDescription = if (up) lang.tr("Выше", "Вище") else lang.tr("Ниже", "Нижче")
        )
    }
}

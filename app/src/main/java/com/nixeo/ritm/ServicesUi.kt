package com.nixeo.ritm

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Разделы города, которые открываются отдельным экраном. */
enum class CityService(val icon: RitmIcon) {
    PRICES(RitmIcon.CART), EVENTS(RitmIcon.TICKET), NEWS(RitmIcon.NEWS), DIRECTORY(RitmIcon.PHONE), STATS(RitmIcon.CHART),
    WEATHER(RitmIcon.MOON);

    fun title(lang: AppLanguage): String = when (this) {
        PRICES -> lang.tr("Цены", "Ціни")
        EVENTS -> lang.tr("Афиша", "Афіша")
        NEWS -> lang.tr("Новости", "Новини")
        DIRECTORY -> lang.tr("Справочник", "Довідник")
        STATS -> lang.tr("Статистика света", "Статистика світла")
        WEATHER -> lang.tr("Погода в Полтаве", "Погода в Полтаві")
    }

    fun about(lang: AppLanguage): String = when (this) {
        PRICES -> lang.tr("Где дешевле: «Сільпо», АТБ, METRO", "Де дешевше: «Сільпо», АТБ, METRO")
        EVENTS -> lang.tr("Кино, концерты, театр, детям", "Кіно, концерти, театр, дітям")
        NEWS -> lang.tr("Четыре издания, рубрики, поиск", "Чотири видання, рубрики, пошук")
        DIRECTORY -> lang.tr("Телефоны служб, аптеки, больницы", "Телефони служб, аптеки, лікарні")
        STATS -> lang.tr("Часы без света за 7–30 дней", "Години без світла за 7–30 днів")
        WEATHER -> lang.tr("По часам и на 10 дней", "Погодинно й на 10 днів")
    }
}

/** Карточка на вкладке «Полтава»: вход в городские разделы. */
@Composable
fun ServicesCard(onOpen: (CityService) -> Unit) {
    val lang = LocalRitmStrings.current.lang
    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(RitmIcon.GRID, lang.tr("Город под рукой", "Місто під рукою"))
        Spacer(Modifier.height(6.dp))
        // Статистика света живёт на экране «Світло», погода — на плитке главной.
        CityService.entries.filter { it != CityService.STATS && it != CityService.WEATHER }.forEach { s -> ServiceRow(s) { onOpen(s) } }
    }
}

/** Строка-вход в раздел: иконка, название, пояснение и стрелка. */
@Composable
fun ServiceRow(s: CityService, onOpen: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Row(
        Modifier.fillMaxWidth().livePress(RoundedCornerShape(14.dp), onOpen, rim = false).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(c.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            RitmIconView(s.icon, c.accent, Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(s.title(lang), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(s.about(lang), color = c.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.accent, Modifier.size(18.dp).rotate(-90f))
    }
}

/** Картинка из сети; пока её нет (или не загрузилась) — мягкая плашка с иконкой. */
@Composable
fun NetImage(url: String?, modifier: Modifier, icon: RitmIcon, maxSide: Dp, fit: ContentScale = ContentScale.Crop) {
    val c = LocalRitmColors.current
    val px = with(LocalDensity.current) { maxSide.roundToPx() }
    var bitmap by remember(url) { mutableStateOf(url?.let { NetImages.cached(it, px) }) }
    LaunchedEffect(url) { if (url != null && bitmap == null) bitmap = NetImages.load(url, px) }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(ritmTint(0.06f)), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) Image(b.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = fit)
        else RitmIconView(icon, c.textSecondary.copy(alpha = 0.5f), Modifier.size(22.dp))
    }
}

@Composable
fun ServiceSearch(value: String, onChange: (String) -> Unit, label: String, placeholder: String) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = value, onValueChange = { onChange(it.take(60)) },
        label = { Text(label, fontSize = 14.sp) }, placeholder = { Text(placeholder, fontSize = 14.sp) },
        singleLine = true, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
        trailingIcon = if (value.isEmpty()) null else {
            {
                Box(Modifier.livePress(RoundedCornerShape(50), { onChange("") }, rim = false).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(lang.tr("Сброс", "Скинути"), color = c.accent, fontSize = 13.sp)
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary, cursorColor = c.accent,
            focusedBorderColor = c.accent, unfocusedBorderColor = c.textSecondary.copy(alpha = 0.4f),
            focusedLabelColor = c.accent, unfocusedLabelColor = c.textSecondary,
            focusedPlaceholderColor = c.textSecondary, unfocusedPlaceholderColor = c.textSecondary,
            focusedContainerColor = ritmTint(0.04f), unfocusedContainerColor = ritmTint(0.04f)
        )
    )
}

@Composable
fun ChipScroll(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

@Composable
fun ServiceNote(text: String, modifier: Modifier = Modifier) {
    Text(text, color = LocalRitmColors.current.textSecondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = modifier)
}

/** Пусто, загрузка или сбой — одной карточкой; [onRetry] — кнопка «Повторить». */
@Composable
fun ServiceState(text: String, onRetry: (() -> Unit)? = null) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    GlassCard(Modifier.fillMaxWidth()) {
        Text(text, color = c.textSecondary, fontSize = 14.sp)
        if (onRetry != null) {
            Spacer(Modifier.height(10.dp))
            Chip(lang.tr("Повторить", "Повторити"), true, onRetry)
        }
    }
}

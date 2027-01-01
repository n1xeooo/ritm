package com.nixeo.ritm

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.graphicsLayer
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
    WEATHER(RitmIcon.MOON), VENUES(RitmIcon.CUP), HELP(RitmIcon.HELP), UTILITIES(RitmIcon.DROP);

    fun title(lang: AppLanguage): String = when (this) {
        PRICES -> lang.tr("Цены", "Ціни", "Prices")
        EVENTS -> lang.tr("Афиша", "Афіша", "Events")
        NEWS -> lang.tr("Новости", "Новини", "News")
        DIRECTORY -> lang.tr("Справочник", "Довідник", "Directory")
        STATS -> lang.tr("Статистика света", "Статистика світла", "Power statistics")
        WEATHER -> lang.tr("Погода в Полтаве", "Погода в Полтаві", "Weather in Poltava")
        VENUES -> lang.tr("Куда пойти", "Куди піти", "Where to go")
        HELP -> lang.tr("Помощь", "Допомога", "Help")
        UTILITIES -> lang.tr("Вода, тепло, газ", "Вода, тепло, газ", "Water, heating, gas")
    }

    fun about(lang: AppLanguage): String = when (this) {
        PRICES -> lang.tr("Где дешевле: «Сільпо», АТБ, METRO", "Де дешевше: «Сільпо», АТБ, METRO", "Where it's cheaper: Silpo, ATB, METRO")
        EVENTS -> lang.tr("Кино, концерты, театр, детям", "Кіно, концерти, театр, дітям", "Cinema, concerts, theatre, for kids")
        NEWS -> lang.tr("Четыре издания, рубрики, поиск", "Чотири видання, рубрики, пошук", "Four outlets, topics, search")
        DIRECTORY -> lang.tr("Телефоны служб, аптеки, больницы", "Телефони служб, аптеки, лікарні", "Service numbers, pharmacies, hospitals")
        STATS -> lang.tr("Часы без света за 7–30 дней", "Години без світла за 7–30 днів", "Hours without power over 7–30 days")
        WEATHER -> lang.tr("По часам и на 10 дней", "Погодинно й на 10 днів", "By hour and for 10 days")
        VENUES -> lang.tr("Кафе, рестораны, досуг", "Кафе, ресторани, дозвілля", "Cafés, restaurants, leisure")
        HELP -> lang.tr("Вопросы и ответы", "Питання та відповіді", "Questions and answers")
        UTILITIES -> lang.tr("Отключения по вашему адресу", "Вимкнення за вашою адресою", "Outages at your address")
    }
}

/** Карточка на вкладке «Ще»: все разделы, для которых нет своей кнопки внизу. */
@Composable
fun ServicesCard(onOpen: (CityService) -> Unit, onGames: () -> Unit, onSettings: () -> Unit, onAbout: () -> Unit) {
    val lang = LocalRitmStrings.current.lang
    GlassCard(Modifier.fillMaxWidth()) {
        listOf(CityService.UTILITIES, CityService.EVENTS, CityService.VENUES, CityService.DIRECTORY).forEach { s -> ServiceRow(s) { onOpen(s) } }
        ServiceLine(RitmIcon.GAMEPAD, lang.tr("Игры", "Ігри", "Games"), lang.tr("Скоротать время без света", "Скоротати час без світла", "Pass the time without power"), onGames)
        ServiceRow(CityService.HELP) { onOpen(CityService.HELP) }
        ServiceLine(RitmIcon.SLIDERS, lang.tr("Настройки", "Налаштування", "Settings"), lang.tr("Очередь, уведомления, вид", "Черга, сповіщення, вигляд", "Group, notifications, look"), onSettings)
        ServiceLine(RitmIcon.INFO, lang.tr("О приложении", "Про застосунок", "About"), lang.tr("Версия и источники данных", "Версія та джерела даних", "Version and data sources"), onAbout)
    }
}

/** Строка-вход в раздел: иконка, название, пояснение и стрелка. */
@Composable
fun ServiceRow(s: CityService, onOpen: () -> Unit) {
    val lang = LocalRitmStrings.current.lang
    ServiceLine(s.icon, s.title(lang), s.about(lang), onOpen)
}

@Composable
fun ServiceLine(icon: RitmIcon, title: String, about: String, onOpen: () -> Unit) {
    val c = LocalRitmColors.current
    Row(
        Modifier.fillMaxWidth().livePress(RoundedCornerShape(18.dp), onOpen, rim = false).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RitmIconView(icon, c.textPrimary, Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(about, color = c.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp).rotate(-90f))
    }
}

/** Картинка из сети; пока её нет (или не загрузилась) — мягкая плашка с иконкой. */
@Composable
fun NetImage(url: String?, modifier: Modifier, icon: RitmIcon, maxSide: Dp, fit: ContentScale = ContentScale.Crop) {
    val c = LocalRitmColors.current
    val px = with(LocalDensity.current) { maxSide.roundToPx() }
    var bitmap by remember(url) { mutableStateOf(url?.let { NetImages.cached(it, px) }) }
    LaunchedEffect(url) { if (url != null && bitmap == null) bitmap = NetImages.load(url, px) }
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(ritmTint(0.06f)), contentAlignment = Alignment.Center) {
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
        label = { Text(label, fontSize = 15.sp) }, placeholder = { Text(placeholder, fontSize = 15.sp) },
        singleLine = true, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth(),
        trailingIcon = if (value.isEmpty()) null else {
            {
                Box(Modifier.livePress(RoundedCornerShape(50), { onChange("") }, rim = false).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(lang.tr("Сброс", "Скинути", "Reset"), color = c.accent, fontSize = 13.sp)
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
    Text(text, color = LocalRitmColors.current.textSecondary, fontSize = 13.sp, lineHeight = 16.sp, modifier = modifier)
}

/** Подробности карточки: плавно разворачиваются под заголовком и так же сворачиваются. */
@Composable
fun ColumnScope.Unfold(open: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = open,
        enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow), expandFrom = Alignment.Top) + fadeIn(tween(220, delayMillis = 60)),
        exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow), shrinkTowards = Alignment.Top) + fadeOut(tween(140))
    ) { Column(content = content) }
}

/** Стрелка карточки: поворачивается вместе с раскрытием. */
@Composable
fun UnfoldArrow(open: Boolean, modifier: Modifier) {
    val turn by animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "arrow")
    RitmIconView(RitmIcon.CHEVRON_DOWN, LocalRitmColors.current.textSecondary, modifier.graphicsLayer { rotationZ = turn })
}

/** Пусто, загрузка или сбой — одной карточкой; [onRetry] — кнопка «Повторить». */
@Composable
fun ServiceState(text: String, onRetry: (() -> Unit)? = null) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    GlassCard(Modifier.fillMaxWidth()) {
        Text(text, color = c.textSecondary, fontSize = 15.sp)
        if (onRetry != null) {
            Spacer(Modifier.height(10.dp))
            MainButton(lang.tr("Повторить", "Повторити", "Retry"), onRetry)
        }
    }
}

package com.nixeo.ritm

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * Подключение своего Telegram-бота: 1) создать бота в @BotFather, 2) вставить токен,
 * 3) написать боту (или в группу с ботом) и найти чат, 4) тест. Всё хранится только на телефоне.
 */
@Composable
fun TelegramSetupOverlay(onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val storage = remember { RitmStorage(context) }
    val saved = remember { TelegramRelay.config(storage) }
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onClose)

    var token by remember { mutableStateOf(saved?.token.orEmpty()) }
    var chat by remember { mutableStateOf(saved?.let { it.chatId to it.chatTitle }) }
    var enabled by remember { mutableStateOf(TelegramRelay.isEnabled(storage)) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // текст, ошибка ли

    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    Column(
        Modifier.fillMaxSize().background(c.bgBrush).statusBarsPadding().navigationBarsPadding().imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lang.tr("Уведомления в Telegram", "Сповіщення в Telegram", "Telegram notifications"), color = c.textPrimary, fontSize = 22.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            CircleCloseButton(onClick = onClose)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                lang.tr(
                    "«Ритм» будет присылать напоминания, изменения графика и тревоги ещё и в Telegram — себе или в семейную группу, чтобы видели все. Нужен свой бот: это бесплатно и займёт пару минут.",
                    "«Ритм» надсилатиме нагадування, зміни графіка й тривоги ще й у Telegram — собі або в сімейну групу, щоб бачили всі. Потрібен свій бот: це безкоштовно й займе пару хвилин.", "Rytm will also send reminders, schedule changes and alerts to Telegram: to you or to a family group so everyone sees them. You need your own bot: it's free and takes a couple of minutes."
                ),
                color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp
            )

            GlassCard(Modifier.fillMaxWidth()) {
                Step(1, lang.tr("Создайте бота", "Створіть бота", "Create a bot"),
                    lang.tr("В @BotFather отправьте /newbot, придумайте имя — и скопируйте токен из ответа.",
                        "У @BotFather надішліть /newbot, придумайте ім'я — і скопіюйте токен із відповіді.", "Send /newbot to @BotFather, choose a name and copy the token from the reply."))
                LinkText(lang.tr("Открыть @BotFather ↗", "Відкрити @BotFather ↗", "Open @BotFather ↗")) { open("https://t.me/BotFather") }
                Spacer(Modifier.height(12.dp))
                Step(2, lang.tr("Вставьте токен", "Вставте токен", "Paste the token"), lang.tr("Вида 123456789:AAE…", "Вигляду 123456789:AAE…", "Looks like 123456789:AAE…"))
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it.trim(); chat = null; message = null },
                    singleLine = true,
                    placeholder = { Text("123456789:AA…") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = c.accent, unfocusedBorderColor = c.textSecondary.copy(alpha = 0.4f),
                        focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary
                    )
                )
                Spacer(Modifier.height(12.dp))
                Step(3, lang.tr("Напишите боту", "Напишіть боту", "Message the bot"),
                    lang.tr("Откройте своего бота и нажмите «Start» — или добавьте его в семейную группу и напишите там что-нибудь. Затем:",
                        "Відкрийте свого бота й натисніть «Start» — або додайте його в сімейну групу й напишіть там будь-що. Потім:", "Open your bot and tap “Start”, or add it to a family group and write anything there. Then:"))
                Spacer(Modifier.height(6.dp))
                ActionButton(
                    if (busy) lang.tr("Ищем…", "Шукаємо…", "Searching…") else lang.tr("Найти чат", "Знайти чат", "Find chat"),
                    enabled = !busy && TelegramRelay.looksLikeToken(token)
                ) {
                    busy = true; message = null
                    scope.launch {
                        val r = TelegramRelay.findChat(token)
                        busy = false
                        r.onSuccess { found ->
                            chat = found
                            message = if (found == null) lang.tr("Боту ещё никто не писал — напишите ему и нажмите снова.", "Боту ще ніхто не писав — напишіть йому й натисніть знову.", "Nobody has written to the bot yet: send it a message and tap again.") to true
                            else lang.tr("Найден чат: ${found.second}", "Знайдено чат: ${found.second}", "Chat found: ${found.second}") to false
                        }.onFailure {
                            val why = if (it.message.orEmpty().contains("Unauthorized", true)) lang.tr("неверный токен — скопируйте его из @BotFather ещё раз", "неправильний токен — скопіюйте його з @BotFather ще раз", "wrong token, copy it from @BotFather again")
                                else it.message.orEmpty()
                            message = lang.tr("Не получилось: ", "Не вийшло: ", "Failed: ") + why to true
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Step(4, lang.tr("Проверьте и включите", "Перевірте й увімкніть", "Check and turn on"), chat?.let { lang.tr("Чат: ${it.second}", "Чат: ${it.second}", "Chat: ${it.second}") }
                    ?: lang.tr("Сначала найдите чат", "Спершу знайдіть чат", "Find the chat first"))
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        ActionButton(lang.tr("Отправить тест", "Надіслати тест", "Send a test"), enabled = chat != null && !busy, secondary = true) {
                            val cfg = TelegramRelay.Config(token, chat!!.first, chat!!.second)
                            busy = true
                            scope.launch {
                                val r = TelegramRelay.sendNow(cfg, lang.tr("✅ «Ритм» подключён: сюда будут приходить уведомления о свете.", "✅ «Ритм» підключено: сюди надходитимуть сповіщення про світло.", "✅ Rytm is connected: power notifications will arrive here."))
                                busy = false
                                message = if (r.isSuccess) lang.tr("Отправлено — проверьте Telegram", "Надіслано — перевірте Telegram", "Sent, check Telegram") to false
                                else lang.tr("Не отправилось: ", "Не надіслалося: ", "Not sent: ") + (r.exceptionOrNull()?.message ?: "") to true
                            }
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        ActionButton(if (enabled) lang.tr("Сохранить", "Зберегти", "Save") else lang.tr("Включить", "Увімкнути", "Turn on"), enabled = chat != null) {
                            TelegramRelay.save(storage, TelegramRelay.Config(token, chat!!.first, chat!!.second), enabled = true)
                            enabled = true
                            message = lang.tr("Включено: уведомления будут дублироваться в «${chat!!.second}»", "Увімкнено: сповіщення дублюватимуться в «${chat!!.second}»", "On: notifications will also go to “${chat!!.second}”") to false
                        }
                    }
                }
                message?.let { (text, isError) ->
                    Spacer(Modifier.height(8.dp))
                    Text(text, color = if (isError) c.danger else c.ok, fontSize = 13.sp)
                }
            }

            if (enabled) {
                LinkText(lang.tr("Отключить Telegram и удалить токен", "Вимкнути Telegram і видалити токен", "Turn off Telegram and delete the token")) {
                    TelegramRelay.save(storage, null, enabled = false)
                    enabled = false; token = ""; chat = null
                    message = lang.tr("Отключено", "Вимкнено", "Off") to false
                }
            }
            Text(
                lang.tr(
                    "Токен хранится только на этом телефоне. Сообщения отправляет телефон, поэтому если он выключен — в Telegram ничего не придёт.",
                    "Токен зберігається лише на цьому телефоні. Повідомлення надсилає телефон, тож якщо він вимкнений — у Telegram нічого не прийде.", "The token is stored only on this phone. The phone sends the messages, so if it's off, nothing will reach Telegram."
                ),
                color = c.textSecondary, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun Step(n: Int, title: String, text: String) {
    val c = LocalRitmColors.current
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Text("$n", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Text(
        text, color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 30.dp).livePress(RoundedCornerShape(8.dp), onClick, rim = false)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    )
}

@Composable
private fun ActionButton(text: String, enabled: Boolean, secondary: Boolean = false, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val bg = when {
        !enabled -> ritmTint(0.06f)
        secondary -> c.accent.copy(alpha = 0.16f)
        else -> c.accent
    }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 44.dp)
            .then(if (enabled) Modifier.livePress(RoundedCornerShape(12.dp), onClick, rim = false) else Modifier.clip(RoundedCornerShape(12.dp)))
            .background(bg).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            color = when {
                !enabled -> c.textSecondary
                secondary -> c.accent
                else -> c.onAccent
            }
        )
    }
}

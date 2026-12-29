package com.nixeo.ritm

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * «Датчик світла вдома». Два режима: этот телефон — датчик (лежит дома на зарядке),
 * или следить за датчиком по коду. Оба можно включить на разных телефонах одной семьи.
 */
@Composable
fun SensorSetupOverlay(vm: RitmViewModel, onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    BackHandler(onBack = onClose)
    var codeInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun share(text: String) = runCatching {
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    Column(
        Modifier.fillMaxSize().background(c.bgBrush).statusBarsPadding().navigationBarsPadding().imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lang.tr("Датчик света дома", "Датчик світла вдома"), color = c.textPrimary, fontSize = 22.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            CircleCloseButton(onClick = onClose)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                lang.tr(
                    "График говорит, когда свет должен быть, а датчик — есть ли он дома на самом деле. Нужен старый телефон: он лежит дома на зарядке, и когда свет пропадает — пропадает и зарядка.",
                    "Графік каже, коли світло має бути, а датчик — чи є воно вдома насправді. Потрібен старий телефон: він лежить удома на зарядці, і коли зникає світло — зникає й зарядка."
                ),
                color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp
            )

            // 1. Этот телефон — датчик.
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(lang.tr("Этот телефон — датчик", "Цей телефон — датчик"), color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(lang.tr("Оставьте его дома на зарядке с мобильным интернетом", "Залиште його вдома на зарядці з мобільним інтернетом"),
                            color = c.textSecondary, fontSize = 12.sp)
                    }
                    Switch(checked = vm.sensorMode, onCheckedChange = vm::updateSensorMode, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                }
                if (vm.sensorMode) {
                    val code = remember { vm.sensorCode() }
                    Spacer(Modifier.height(10.dp))
                    Text(lang.tr("Код датчика — введите его на своём основном телефоне:", "Код датчика — введіть його на своєму основному телефоні:"),
                        color = c.textSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(code, color = c.textPrimary, fontSize = 15.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ritmTint(0.06f)).padding(10.dp))
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(lang.tr("Поделиться кодом", "Поділитися кодом"), false, {
                            share(lang.tr("Код датчика света «Ритм»: $code", "Код датчика світла «Ритм»: $code"))
                        }, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        lang.tr(
                            "Не закрывайте уведомление «Датчик света работает» и разрешите работу в фоне. Сообщения уходят по мобильному интернету — Wi-Fi при отключении тоже пропадает.",
                            "Не закривайте сповіщення «Датчик світла працює» і дозвольте роботу у фоні. Повідомлення йдуть мобільним інтернетом — Wi-Fi під час відключення теж зникає."
                        ),
                        color = c.warning, fontSize = 12.sp, lineHeight = 16.sp
                    )
                }
            }

            // 2. Следить за датчиком.
            GlassCard(Modifier.fillMaxWidth()) {
                Text(lang.tr("Следить за датчиком", "Стежити за датчиком"), color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                val topic = vm.watchTopic
                if (topic == null) {
                    Text(lang.tr("Введите код с телефона-датчика", "Введіть код із телефона-датчика"), color = c.textSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = codeInput, onValueChange = { codeInput = it; error = null }, singleLine = true,
                        placeholder = { Text("ritm-…") }, modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, unfocusedBorderColor = c.textSecondary.copy(alpha = 0.4f),
                            focusedTextColor = c.textPrimary, unfocusedTextColor = c.textPrimary)
                    )
                    Spacer(Modifier.height(8.dp))
                    Chip(lang.tr("Подключить", "Підключити"), true, {
                        if (!vm.connectSensor(codeInput)) error = lang.tr("Это не код датчика: он начинается с «ritm-»", "Це не код датчика: він починається з «ritm-»")
                    }, Modifier.fillMaxWidth())
                    error?.let { Spacer(Modifier.height(6.dp)); Text(it, color = c.danger, fontSize = 12.sp) }
                } else {
                    val s = vm.sensorState
                    Spacer(Modifier.height(6.dp))
                    Text(
                        when {
                            s == null -> lang.tr("Ждём первого сообщения от датчика…", "Чекаємо першого повідомлення від датчика…")
                            s.isStale() -> lang.tr("Датчик давно не на связи", "Датчик давно не на зв'язку")
                            s.powerOn -> lang.tr("Сейчас дома есть свет", "Зараз удома є світло")
                            else -> lang.tr("Сейчас дома нет света", "Зараз удома немає світла")
                        },
                        color = when {
                            s == null || s.isStale() -> c.textSecondary
                            s.powerOn -> c.ok
                            else -> c.danger
                        },
                        fontSize = 15.sp, fontWeight = FontWeight.Bold
                    )
                    // Заряд датчика и когда он последний раз был на связи.
                    if (s != null) {
                        val seen = java.time.Instant.ofEpochMilli(s.lastSeenMs).atZone(KYIV_ZONE).let { "%02d:%02d".format(it.hour, it.minute) }
                        val battery = s.battery?.let { b ->
                            if (s.powerOn && !s.isStale()) lang.tr("⚡ $b% · заряжается", "⚡ $b% · заряджається")
                            else lang.tr("🔋 $b% · от батареи", "🔋 $b% · від батареї")
                        }
                        Text(
                            listOfNotNull(battery, lang.tr("на связи в $seen", "на зв'язку о $seen")).joinToString(" · "),
                            color = if (s.batteryLow) c.warning else c.textSecondary, fontSize = 13.sp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(lang.tr("Уведомлять, когда свет пропал или появился", "Сповіщати, коли світло зникло чи з'явилося"),
                            color = c.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(checked = vm.watchNotify, onCheckedChange = vm::updateWatchNotify, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(lang.tr("Мгновенно, даже когда «Ритм» закрыт", "Миттєво, навіть коли «Ритм» закритий"),
                                color = c.textPrimary, fontSize = 13.sp)
                            Text(lang.tr("Держит связь с датчиком — нужно тихое уведомление", "Тримає зв'язок із датчиком — потрібне тихе сповіщення"),
                                color = c.textSecondary, fontSize = 11.sp)
                        }
                        Switch(checked = vm.watchLive, onCheckedChange = vm::updateWatchLive, colors = SwitchDefaults.colors(checkedTrackColor = c.accent))
                    }
                    Text(
                        lang.tr(
                            "Свет пропал или появился — «Ритм» узнаёт за секунды: датчик сразу отправляет сообщение, а приложение держит с ним связь. Ещё датчик отмечается раз в 10 минут и сообщает свой заряд. Можно подписаться на этот же код и в бесплатном приложении ntfy.",
                            "Світло зникло чи з'явилося — «Ритм» дізнається за секунди: датчик одразу надсилає повідомлення, а застосунок тримає з ним зв'язок. Ще датчик відмічається раз на 10 хвилин і повідомляє свій заряд. Можна підписатися на цей самий код і в безкоштовному застосунку ntfy."
                        ),
                        color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(lang.tr("Мгновенно через ntfy", "Миттєво через ntfy"), false, { open(HomeSensor.webUrl(topic)) }, Modifier.weight(1f))
                        Chip(lang.tr("Отключить", "Від'єднати"), false, vm::disconnectSensor, Modifier.weight(1f))
                    }
                }
            }

            Text(
                lang.tr(
                    "Как это работает: датчик отправляет «свет есть / нет» на открытый сервис ntfy.sh в тему с длинным случайным кодом — без регистрации и личных данных. Кто знает код, тот видит только это.",
                    "Як це працює: датчик надсилає «світло є / немає» на відкритий сервіс ntfy.sh у тему з довгим випадковим кодом — без реєстрації й особистих даних. Хто знає код, той бачить лише це."
                ),
                color = c.textSecondary, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(horizontal = 4.dp)
                    .clickable(role = Role.Button) { open("https://ntfy.sh") }
            )
        }
    }
}

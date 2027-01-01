package com.nixeo.ritm

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Куда присылать сообщения об ошибках. */
object BugReport {
    const val EMAIL = "nixeoj@gmail.com"
    const val TELEGRAM = "n1xeooo"

    /** Данные о телефоне и приложении — то, что обычно приходится переспрашивать. */
    fun deviceInfo(context: Context, storage: RitmStorage = RitmStorage(context)): String {
        val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
        val lastSync = storage.lastSyncAtMs.takeIf { it > 0 }?.let {
            val t = java.time.Instant.ofEpochMilli(it).atZone(KYIV_ZONE)
            "%02d.%02d %02d:%02d".format(t.dayOfMonth, t.monthValue, t.hour, t.minute)
        } ?: "—"
        val yes = "так"
        val no = "ні"
        return buildString {
            appendLine("Телефон: $model")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Ритм: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Черга: ${storage.selectedQueue} · мова: ${storage.language.code}")
            appendLine("Сповіщення: ${if (RitmNotifications.areNotificationsEnabled(context)) yes else no} · точні будильники: ${if (RitmReminderScheduler.canScheduleExactAlarms(context)) yes else no} · обмеження батареї: ${if (BatteryOptimization.isRestricted(context)) yes else no}")
            append("Останнє оновлення графіка: $lastSync")
        }
    }

    /** Заготовка сообщения: что описать + данные о телефоне. */
    fun template(context: Context, lang: AppLanguage, crash: String? = null): String = buildString {
        appendLine(lang.tr("Что случилось:", "Що сталося:", "What happened:"))
        appendLine()
        appendLine(lang.tr("Что я делал(а) перед этим:", "Що я робив(ла) перед цим:", "What I was doing before that:"))
        appendLine()
        appendLine(lang.tr("Что должно было быть:", "Що мало бути:", "What should have happened:"))
        appendLine()
        appendLine("—")
        append(deviceInfo(context))
        if (crash != null) {
            appendLine(); appendLine(); appendLine(lang.tr("Отчёт о сбое:", "Звіт про збій:", "Crash report:")); append(crash)
        }
    }

    fun copy(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Ритм", text))
    }

    /** Письмо сразу в Gmail (если есть), иначе в любое почтовое приложение. */
    fun openEmail(context: Context, lang: AppLanguage, crash: String? = null) {
        val subject = "Ритм ${BuildConfig.VERSION_NAME} — " + lang.tr(if (crash != null) "сбой" else "ошибка", if (crash != null) "збій" else "помилка")
        val uri = Uri.parse("mailto:$EMAIL?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(template(context, lang, crash)))
        val intent = Intent(Intent.ACTION_SENDTO, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = tryStart(context, Intent(intent).setPackage("com.google.android.gm")) || tryStart(context, intent)
        if (!opened) {
            copy(context, EMAIL)
            toast(context, lang.tr("Почтовое приложение не найдено — адрес $EMAIL скопирован", "Поштовий застосунок не знайдено — адресу $EMAIL скопійовано", "No email app found, the address $EMAIL is copied"))
        }
    }

    /**
     * Сразу в чат Telegram. Текст в личный чат передать нельзя, поэтому заготовка с данными
     * о телефоне копируется — её остаётся вставить.
     */
    fun openTelegram(context: Context, lang: AppLanguage, crash: String? = null) {
        copy(context, template(context, lang, crash))
        val tg = Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=$TELEGRAM")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = tryStart(context, Intent(tg).setPackage("org.telegram.messenger")) ||
            tryStart(context, tg) ||
            tryStart(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$TELEGRAM")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        toast(
            context,
            if (opened) lang.tr("Заготовка скопирована — вставьте её в чат и приложите скриншот", "Заготовку скопійовано — вставте її в чат і додайте скриншот", "Draft copied: paste it into the chat and add a screenshot")
            else lang.tr("Telegram не найден — заготовка скопирована", "Telegram не знайдено — заготовку скопійовано", "Telegram not found, the draft is copied")
        )
    }

    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}

/** Экран «Сообщить об ошибке»: что приложить, данные о телефоне и две кнопки — почта и Telegram. */
@Composable
fun BugReportOverlay(onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val info = remember { BugReport.deviceInfo(context) }
    BackHandler(onBack = onClose)

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bgBrush)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                lang.tr("Сообщить об ошибке", "Повідомити про помилку", "Report a bug"),
                color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CircleCloseButton(onClick = onClose)
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    lang.tr("Что прислать, чтобы ошибку быстро исправили", "Що надіслати, щоб помилку швидко виправили", "What to send so the bug gets fixed quickly"),
                    color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(12.dp))
                RuleRow(
                    1,
                    lang.tr("Скриншот или запись экрана", "Скриншот або запис екрана", "Screenshot or screen recording"),
                    lang.tr(
                        "Скриншот — кнопки питания и «громкость вниз» одновременно. Запись экрана — в шторке, плитка «Запись экрана». Покажите, где ошибка.",
                        "Скриншот — кнопки живлення і «гучність вниз» одночасно. Запис екрана — у шторці, плитка «Запис екрана». Покажіть, де помилка.", "Screenshot: press power and volume down together. Screen recording: the “Screen record” tile in the quick settings. Show where the bug is."
                    )
                )
                Spacer(Modifier.height(10.dp))
                RuleRow(
                    2,
                    lang.tr("Описание словами", "Опис словами", "Description"),
                    lang.tr(
                        "Что вы делали, что случилось и что должно было быть.",
                        "Що ви робили, що сталося і що мало бути.", "What you did, what happened and what should have happened."
                    )
                )
                Spacer(Modifier.height(10.dp))
                RuleRow(
                    3,
                    lang.tr("Модель телефона", "Модель телефона", "Phone model"),
                    lang.tr(
                        "Уже подставлена в письмо вместе с версией Android и «Ритма» — ничего искать не нужно.",
                        "Вже підставлена в лист разом із версією Android і «Ритму» — нічого шукати не треба.", "Already added to the email along with the Android and Rytm versions, nothing to look up."
                    )
                )
            }

            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        lang.tr("Ваш телефон", "Ваш телефон", "Your phone"),
                        color = c.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        lang.tr("Копировать", "Копіювати", "Copy"),
                        color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .livePress(RoundedCornerShape(8.dp), { BugReport.copy(context, info)
                                Toast.makeText(context, lang.tr("Скопировано", "Скопійовано", "Copied"), Toast.LENGTH_SHORT).show() }, rim = false)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(info, color = c.textPrimary.copy(alpha = 0.9f), fontSize = 12.sp, lineHeight = 17.sp)
            }

            ContactButton(
                title = lang.tr("Написать на почту", "Написати на пошту", "Send an email"),
                subtitle = BugReport.EMAIL,
                color = Color(0xFFEA4335),
                letter = "@"
            ) { BugReport.openEmail(context, lang) }

            ContactButton(
                title = lang.tr("Написать в Telegram", "Написати в Telegram", "Message on Telegram"),
                subtitle = "@${BugReport.TELEGRAM} · " + lang.tr("заготовка скопируется", "заготовку буде скопійовано", "a draft will be copied"),
                color = Color(0xFF229ED9),
                letter = "tg"
            ) { BugReport.openTelegram(context, lang) }

            Text(
                lang.tr(
                    "Скриншоты и запись экрана прикрепите уже в письме или чате. Спасибо — так «Ритм» становится лучше!",
                    "Скриншоти й запис екрана прикріпіть уже в листі чи чаті. Дякуємо — так «Ритм» стає кращим!", "Attach screenshots and recordings in the email or chat. Thank you, this makes Rytm better!"
                ),
                color = c.textSecondary, fontSize = 12.sp, lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun RuleRow(n: Int, title: String, text: String) {
    val c = LocalRitmColors.current
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) { Text("$n", color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

/** Большая кнопка-контакт: цветной значок, название и адрес. */
@Composable
private fun ContactButton(title: String, subtitle: String, color: Color, letter: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .livePress(shape, onClick, glow = color, glowAlpha = 0.3f, rim = false)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
            if (letter == "tg") TelegramGlyph(Modifier.size(24.dp))
            else Text(letter, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = c.textSecondary, fontSize = 12.sp)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp).rotate(-90f))
    }
}


/** Бумажный самолётик Telegram: белый силуэт со складкой, координаты в сетке 24×24. */
@Composable
private fun TelegramGlyph(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val k = size.minDimension / 24f
        fun p(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * k, y * k)
        val plane = androidx.compose.ui.graphics.Path().apply {
            moveTo(p(3.6f, 11.4f).x, p(3.6f, 11.4f).y)
            lineTo(p(19.6f, 5.2f).x, p(19.6f, 5.2f).y)
            lineTo(p(16.9f, 18.6f).x, p(16.9f, 18.6f).y)
            lineTo(p(12.3f, 15.2f).x, p(12.3f, 15.2f).y)
            lineTo(p(10.0f, 17.4f).x, p(10.0f, 17.4f).y)
            lineTo(p(9.6f, 13.9f).x, p(9.6f, 13.9f).y)
            close()
        }
        drawPath(plane, Color.White)
        drawLine(Color(0xFFB9DDF2), p(9.6f, 13.9f), p(17.2f, 7.6f), strokeWidth = 1.3f * k,
            cap = androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

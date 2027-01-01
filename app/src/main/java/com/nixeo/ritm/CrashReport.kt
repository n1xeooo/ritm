package com.nixeo.ritm

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Приложение: ставит перехват падений до того, как запустится что-либо ещё (экран, виджет, фоновая задача). */
class RitmApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReport.install(this)
    }
}

/**
 * Отчёт о падении без сторонних сервисов: при падении текст ошибки пишется в файл на телефоне,
 * при следующем запуске «Ритм» предлагает отправить его разработчику — только если человек согласится.
 */
object CrashReport {
    private const val FILE = "last_crash.txt"
    private const val MAX_CHARS = 6000

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { File(app.filesDir, FILE).writeText(format(thread, error)) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun format(thread: Thread, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val time = java.time.ZonedDateTime.now(KYIV_ZONE)
        return buildString {
            appendLine("Ритм ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE}")
            appendLine("%02d.%02d.%d %02d:%02d · потік: %s".format(time.dayOfMonth, time.monthValue, time.year, time.hour, time.minute, thread.name))
            append(trace.take(MAX_CHARS))
        }
    }

    /** Текст последнего падения или null. */
    fun pending(context: Context): String? =
        runCatching { File(context.filesDir, FILE).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() } }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }
}

/** «Ритм» неожиданно закрылся: предложить отправить отчёт. Ничего не уходит без нажатия. */
@Composable
fun CrashReportDialog(crash: String, onDone: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    Dialog(onDismissRequest = onDone) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.bgBrush).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(c.danger.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) { RitmIconView(RitmIcon.WARNING, c.danger, Modifier.size(20.dp)) }
                Spacer(Modifier.width(12.dp))
                Text(
                    lang.tr("«Ритм» неожиданно закрылся", "«Ритм» неочікувано закрився", "Rytm closed unexpectedly"),
                    color = c.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold
                )
            }
            Text(
                lang.tr(
                    "Отправьте отчёт — так ошибку быстрее исправят. В нём только техническое описание сбоя и модель телефона, без личных данных. Вы увидите текст перед отправкой.",
                    "Надішліть звіт — так помилку швидше виправлять. У ньому лише технічний опис збою та модель телефона, без особистих даних. Ви побачите текст перед надсиланням.", "Send a report and the bug will be fixed sooner. It contains only a technical description of the crash and the phone model, no personal data. You'll see the text before sending."
                ),
                color = c.textPrimary, fontSize = 14.sp, lineHeight = 20.sp
            )
            Spacer(Modifier.height(4.dp))
            CrashButton(lang.tr("Отправить на почту", "Надіслати на пошту", "Send by email"), Color(0xFFEA4335), filled = true) {
                BugReport.openEmail(context, lang, crash)
                CrashReport.clear(context); onDone()
            }
            CrashButton(lang.tr("Отправить в Telegram", "Надіслати в Telegram", "Send via Telegram"), Color(0xFF229ED9), filled = true) {
                BugReport.openTelegram(context, lang, crash)
                CrashReport.clear(context); onDone()
            }
            CrashButton(lang.tr("Не отправлять", "Не надсилати", "Don't send"), c.textSecondary, filled = false) {
                CrashReport.clear(context); onDone()
            }
        }
    }
}

@Composable
private fun CrashButton(text: String, color: Color, filled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.fillMaxWidth().height(46.dp)
            .livePress(shape, onClick, rim = filled)
            .then(if (filled) Modifier.background(color) else Modifier.border(1.dp, color.copy(alpha = 0.4f), shape)),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (filled) Color.White else color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

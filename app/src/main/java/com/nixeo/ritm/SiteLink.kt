package com.nixeo.ritm

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/*
 * ╔══════════════════════════════════════════════════════════════════╗
 * ║  САЙТ «РИТМА»: когда он появится, впишите адрес между кавычками:  ║
 * ║      const val SITE_URL = "https://example.com"                   ║
 * ║  Больше ничего менять не нужно: кнопка на главной сама начнёт     ║
 * ║  открывать сайт. Пусто ("") — показывается окно «в разработке».   ║
 * ╚══════════════════════════════════════════════════════════════════╝
 */
const val SITE_URL = ""

object SiteLink {
    /** Готовый адрес или null, если сайта ещё нет. Без «https://» в начале тоже поймём. */
    fun resolve(raw: String = SITE_URL): String? {
        val s = raw.trim()
        return when {
            s.isEmpty() -> null
            s.startsWith("https://", ignoreCase = true) || s.startsWith("http://", ignoreCase = true) -> s
            else -> "https://$s"
        }
    }

    /** true — сайт открыт в браузере; false — его ещё нет (или нет браузера). */
    fun open(context: Context): Boolean {
        val url = resolve() ?: return false
        return runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }
}

/** Заглушка, пока [SITE_URL] пуст. */
@Composable
fun SiteSoonDialog(onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.bgBrush).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    RitmIconView(RitmIcon.GLOBE, c.accent, Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(lang.tr("Сайт «Ритма»", "Сайт «Ритму»"), color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                lang.tr(
                    "Сайта пока нет — он в активной разработке. Когда он заработает, эта кнопка будет его открывать.",
                    "Сайту поки немає — він в активній розробці. Коли він запрацює, ця кнопка його відкриватиме."
                ),
                color = c.textPrimary, fontSize = 15.sp, lineHeight = 21.sp
            )
            Spacer(Modifier.height(18.dp))
            LiveButton(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
            ) { Text(lang.tr("Понятно", "Зрозуміло"), fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

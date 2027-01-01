package com.nixeo.ritm

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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

/** «Что нового в 1.2.0» — один раз после обновления. */
@Composable
fun WhatsNewDialog(releases: List<WhatsNew.Release>, onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(c.bgBrush)
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) { RitmIconView(RitmIcon.STAR, c.accent, Modifier.size(20.dp)) }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        lang.tr("Что нового", "Що нового", "What's new"),
                        color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        lang.tr("«Ритм» обновлён до ${UpdateChecker.installedDisplay}", "«Ритм» оновлено до ${UpdateChecker.installedDisplay}", "Rytm updated to ${UpdateChecker.installedDisplay}"),
                        color = c.textSecondary, fontSize = 12.sp
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                releases.forEachIndexed { i, r ->
                    if (releases.size > 1) {
                        Text(
                            lang.tr("Версия ${r.version}", "Версія ${r.version}", "Version ${r.version}"),
                            color = c.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = if (i > 0) 6.dp else 0.dp)
                        )
                    }
                    r.items.forEach { item ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(c.accent)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(lang.tr(item.ru, item.uk), color = c.textPrimary, fontSize = 14.sp, lineHeight = 19.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            LiveButton(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)
            ) {
                Text(lang.tr("Понятно", "Зрозуміло", "Got it"), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

package com.nixeo.ritm

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * «Енергосистема · Укренерго»: итог по последним сообщениям (стабильно / графики / аварийные),
 * самое свежее сообщение и, по нажатию, ещё несколько. Ссылка на канал — для подробностей.
 */
@Composable
fun GridCard(allPosts: List<GridPost>, loading: Boolean, lang: AppLanguage, checked: Boolean = false) {
    val c = LocalRitmColors.current
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Ещё раз по времени: приложение могло висеть открытым, и старые сообщения выпадают из окна.
    val posts = remember(allPosts) { GridStatus.recentOnly(allPosts) }
    val level = GridStatus.level(posts)
    val (levelText, _) = when (level) {
        GridLevel.OK -> lang.tr("Без отключений", "Без відключень") to c.ok
        GridLevel.SCHEDULES -> lang.tr("Действуют графики отключений", "Діють графіки відключень") to c.warning
        GridLevel.ATTACK -> lang.tr("Атаки на энергосистему", "Атаки на енергосистему") to c.danger
        GridLevel.EMERGENCY -> lang.tr("Аварийные отключения", "Аварійні відключення") to c.danger
        GridLevel.UNKNOWN -> lang.tr("Сегодня без особых сообщений", "Сьогодні без особливих повідомлень") to c.textSecondary
    }

    // Лаймовая карточка; при атаках и аварийных — лососевая, чтобы бросалась в глаза.
    val tone = if (level == GridLevel.ATTACK || level == GridLevel.EMERGENCY) CardTone.SALMON else CardTone.LIME
    GlassCard(Modifier.fillMaxWidth().animateContentSize(), tone = tone) {
        @Suppress("NAME_SHADOWING") val c = LocalRitmColors.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(RitmIcon.BULB, lang.tr("Укренерго · Полтавщина", "Укренерго · Полтавщина"))
            Spacer(Modifier.weight(1f))
            if (loading && posts.isEmpty()) Text("…", color = c.textSecondary, fontSize = 12.sp)
            if (posts.isNotEmpty()) {
                // Одна кнопка на всю карточку: свёрнуто — последнее сообщение кратко, развёрнуто — все целиком.
                val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "gridChevron")
                Row(
                    Modifier.livePress(RoundedCornerShape(10.dp), { expanded = !expanded }, rim = false)
                        .background(ritmTint(0.06f))
                        .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (expanded) lang.tr("Свернуть", "Згорнути")
                        else if (posts.size > 1) lang.tr("Все (${posts.size})", "Усі (${posts.size})")
                        else lang.tr("Развернуть", "Розгорнути"),
                        color = c.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
                    )
                    RitmIconView(RitmIcon.CHEVRON_DOWN, c.accent, Modifier.size(16.dp).rotate(rotation))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (posts.isEmpty()) {
            Text(
                when {
                    loading -> lang.tr("Загружаем сообщения…", "Завантажуємо повідомлення…")
                    checked -> lang.tr("Свежих сообщений о Полтавщине нет.", "Свіжих повідомлень про Полтавщину немає.")
                    else -> lang.tr("Не удалось загрузить — нет связи.", "Не вдалося завантажити — немає зв'язку.")
                },
                color = c.textSecondary, fontSize = 13.sp
            )
            return@GlassCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Цвет уровня уже передан цветом карточки — текст крупный, в цвет текста.
            Box(Modifier.size(10.dp).clip(CircleShape).background(c.textPrimary))
            Spacer(Modifier.width(10.dp))
            Text(levelText, color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp, lineHeight = 26.sp)
        }
        if (posts.take(3).any { GridStatus.mentionsPoltava(it.text) }) {
            Spacer(Modifier.height(4.dp))
            Text(
                lang.tr("⚠ Полтавщина упоминается прямо", "⚠ Полтавщину згадано прямо"),
                color = c.warning, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(10.dp))
        val shown = if (expanded) posts else posts.take(1)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { post ->
                GridPostRow(post, full = expanded, lang = lang) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(post.url))) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            Text(
                lang.tr("Канал Укренерго ↗", "Канал Укренерго ↗"),
                color = c.textSecondary, fontSize = 12.sp,
                modifier = Modifier.livePress(RoundedCornerShape(8.dp), {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GridStatus.CHANNEL_URL))) }
                }, rim = false).padding(horizontal = 4.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun GridPostRow(post: GridPost, full: Boolean, lang: AppLanguage, onOpen: () -> Unit) {
    val c = LocalRitmColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .livePress(RoundedCornerShape(12.dp), onOpen, rim = false)
            .background(ritmTint(0.05f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(timeAgo(post.atMs, lang), color = c.textSecondary, fontSize = 11.sp)
        Spacer(Modifier.height(2.dp))
        Text(
            post.text,
            color = c.textPrimary, fontSize = 13.sp, lineHeight = 18.sp,
            maxLines = if (full) 40 else 4, overflow = TextOverflow.Ellipsis
        )
    }
}

/** «12 хв тому», «3 год тому» или дата. */
internal fun timeAgo(atMs: Long, lang: AppLanguage): String {
    if (atMs <= 0) return ""
    val min = ((System.currentTimeMillis() - atMs) / 60_000L).coerceAtLeast(0)
    return when {
        min < 1 -> lang.tr("только что", "щойно")
        min < 60 -> lang.tr("$min мин назад", "$min хв тому")
        min < 24 * 60 -> lang.tr("${min / 60} ч назад", "${min / 60} год тому")
        else -> java.time.Instant.ofEpochMilli(atMs).atZone(KYIV_ZONE).let { "%02d.%02d %02d:%02d".format(it.dayOfMonth, it.monthValue, it.hour, it.minute) }
    }
}

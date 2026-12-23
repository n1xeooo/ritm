package com.nixeo.ritm

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Блок новостей под сводкой по свету. */
@Composable
fun NewsBlock(
    items: List<NewsItem>,
    loading: Boolean,
    nowMs: Long,
    onOpen: (NewsItem) -> Unit,
    /** Полная лента с рубриками и поиском. */
    onOpenAll: () -> Unit = {}
) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang

    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(RitmIcon.EYE, lang.tr("Новости Полтавы", "Новини Полтави", "Poltava news", "Nachrichten aus Poltawa", "ポルタヴァのニュース", "أخبار بولتافا", "חדשות פולטבה"))
        Spacer(Modifier.height(8.dp))
        when {
            items.isEmpty() && loading -> Text(
                lang.tr("Загружаю новости…", "Завантажую новини…", "Loading news…", "Nachrichten werden geladen…", "ニュースを読み込み中…", "جارٍ تحميل الأخبار…", "טוען חדשות…"),
                color = c.textSecondary,
                fontSize = 14.sp
            )
            items.isEmpty() -> Text(
                lang.tr("Новости сейчас недоступны", "Новини зараз недоступні", "News unavailable right now", "Nachrichten derzeit nicht verfügbar", "現在ニュースを取得できません", "الأخبار غير متاحة الآن", "החדשות אינן זמינות כרגע"),
                color = c.textSecondary,
                fontSize = 14.sp
            )
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.take(8).forEach { item ->
                    NewsRow(item = item, nowMs = nowMs, lang = lang, onOpen = { onOpen(item) })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Chip(lang.tr("Все новости", "Усі новини"), true, onOpenAll, Modifier.fillMaxWidth())
    }
}

@Composable
private fun NewsRow(item: NewsItem, nowMs: Long, lang: AppLanguage, onOpen: () -> Unit) {
    val c = LocalRitmColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .livePress(RoundedCornerShape(16.dp), onOpen, rim = false)
            .background(ritmTint(0.05f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.source,
                color = c.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(newsTimeLabel(item.publishedAtMs, nowMs, lang), color = c.textSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            item.title,
            color = c.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Новее — ближе к «только что»; старше суток — дата и время. */
fun newsTimeLabel(publishedMs: Long, nowMs: Long, lang: AppLanguage): String {
    val minutes = ((nowMs - publishedMs) / 60_000L).coerceAtLeast(0L)
    return when {
        minutes < 1 -> lang.tr("только что", "щойно", "just now", "gerade eben", "たった今", "الآن", "עכשיו")
        minutes < 60 -> lang.tr("$minutes мин назад", "$minutes хв тому", "$minutes min ago", "vor $minutes Min.", "$minutes 分前", "قبل $minutes د", "לפני $minutes דק׳")
        minutes < 24 * 60 -> {
            val h = minutes / 60
            lang.tr("$h ч назад", "$h год тому", "$h h ago", "vor $h Std.", "$h 時間前", "قبل $h س", "לפני $h שע׳")
        }
        else -> Instant.ofEpochMilli(publishedMs)
            .atZone(KYIV_ZONE)
            .format(DateTimeFormatter.ofPattern("dd.MM HH:mm"))
    }
}

/**
 * Статья внутри приложения: карточка поверх экрана, не на весь экран.
 * Закрывается круглой кнопкой в правом верхнем углу, нажатием за пределами или кнопкой «Назад».
 */
@Composable
fun ArticleOverlay(article: NewsItem, onClose: () -> Unit) {
    val overlayAnim = rememberOverlayAnim()
    @Suppress("NAME_SHADOWING") val onClose = overlayAnim.closing(onClose)
    val c = LocalRitmColors.current
    var webView by remember { mutableStateOf<WebView?>(null) }

    BackHandler {
        val wv = webView
        if (wv != null && wv.canGoBack()) wv.goBack() else onClose()
    }

    val outerInteraction = remember { MutableInteractionSource() }
    val innerInteraction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(28.dp)

    Box(
        Modifier
            .fillMaxSize()
            .scrimIn(overlayAnim)
            .clickable(interactionSource = outerInteraction, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.84f)
                .expandIn(overlayAnim)
                .clip(shape)
                .background(c.bgBrush)
                .border(1.dp, ritmTint(0.18f), shape)
                .clickable(interactionSource = innerInteraction, indication = null, onClick = {})
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        article.source,
                        color = c.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        article.title,
                        color = c.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(12.dp))
                CircleCloseButton(onClick = onClose)
            }

            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl(article.url)
                        webView = this
                    }
                }
            )
        }
    }
}

@Composable
fun CircleCloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Box(
        modifier
            .size(40.dp)
            .livePress(CircleShape, onClick, glow = c.accent, glowAlpha = 0.2f, rim = false)
            .background(ritmTint(0.14f))
            .border(1.dp, ritmTint(0.24f), CircleShape)
            .semantics { contentDescription = lang.tr("Закрыть", "Закрити", "Close", "Schließen", "閉じる", "إغلاق", "סגירה") },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(16.dp)) {
            drawLine(c.textPrimary, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = 2.6f, cap = StrokeCap.Round)
            drawLine(c.textPrimary, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = 2.6f, cap = StrokeCap.Round)
        }
    }
}

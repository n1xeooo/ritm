package com.nixeo.ritm

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nixeo.ritm.gps.GpsRealtimeRepository
import org.json.JSONObject

/**
 * Транспорт Полтавы (раздел вкладки «Город»): карточка → окно со списком маршрутов → карта выбранного маршрута.
 *
 * Данные берутся теми же запросами, что делает сам сайт gps.poltava.ua:
 *  - online.json — сколько машин на линии по каждому маршруту (Kotlin, для списка);
 *  - routes/pt_{type}{route}.json — машины маршрута: X — широта, Y — долгота, X=10000 — нет координат;
 *  - path.php?act=path&id=… — линия маршрута (direction t — прямой, f — обратный);
 *  - stops.php?act=stops&id=… — остановки.
 * Карта загружается с базовым адресом gps.poltava.ua, поэтому её скрипт обращается к сайту напрямую.
 */

private val TROLLEYBUS_COLOR = Color(0xFF2563EB)
private val BUS_COLOR = Color(0xFFEA580C)

/** Компактная карточка на вкладке «Город»: сколько машин на линии. Нажатие открывает выбор маршрута. */
@Composable
fun TransportSummaryCard(repository: GpsRealtimeRepository, onOpen: () -> Unit, lang: AppLanguage) {
    val c = LocalRitmColors.current
    val state by repository.state.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Сводка online.json обновляется, только пока вкладка «Город» открыта и приложение на экране.
    LaunchedEffect(repository, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            repository.run()
        }
    }

    val lines = remember(state.routes) { PoltavaRoutes.lines(state.routes) }
    val trol = lines.filter { it.route.isTrolleybus }.sumOf { it.online }
    val bus = lines.filter { !it.route.isTrolleybus }.sumOf { it.online }

    GlassCard(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onOpen)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionHeader(RitmIcon.BUS, lang.tr("Транспорт · онлайн", "Транспорт · онлайн", "Transport · live", "Verkehr · live", "交通 · ライブ", "المواصلات · مباشر", "תחבורה · חי"))
                Spacer(Modifier.height(6.dp))
                val headline = when {
                    state.loading && state.routes.isEmpty() -> lang.tr("Загружаю…", "Завантажую…", "Loading…", "Lädt…", "読み込み中…", "جارٍ التحميل…", "טוען…")
                    state.error != null && state.routes.isEmpty() -> lang.tr("Нет связи с gps.poltava.ua", "Немає зв'язку з gps.poltava.ua", "No connection to gps.poltava.ua", "Keine Verbindung zu gps.poltava.ua", "gps.poltava.ua に接続できません", "لا اتصال بـ gps.poltava.ua", "אין חיבור ל‑gps.poltava.ua")
                    else -> (lang.tr("На линии: ", "На лінії: ", "In service: ", "In Betrieb: ", "運行中: ", "في الخدمة: ", "בשירות: ")) + (trol + bus)
                }
                Text(headline, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (state.routes.isEmpty()) (lang.tr("Выберите маршрут и смотрите его на карте", "Оберіть маршрут і дивіться його на карті", "Pick a route and watch it on the map", "Wähle eine Linie und sieh sie auf der Karte", "路線を選んで地図で確認", "اختر خطًا وتابعه على الخريطة", "בחרו קו וצפו בו במפה"))
                    else (lang.tr("Троллейбусов: $trol · автобусов: $bus", "Тролейбусів: $trol · автобусів: $bus", "Trolleybuses: $trol · buses: $bus", "Obusse: $trol · Busse: $bus", "トロリーバス: $trol · バス: $bus", "ترولي باص: $trol · حافلات: $bus", "טרוליבוסים: $trol · אוטובוסים: $bus")),
                    color = c.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            RitmIconView(
                RitmIcon.CHEVRON_DOWN,
                c.accent,
                Modifier.size(20.dp).rotate(-90f),
                contentDescription = lang.tr("Выбрать маршрут", "Обрати маршрут", "Choose route", "Linie wählen", "路線を選択", "اختيار خط", "בחירת קו")
            )
        }
    }
}

/** Окно транспорта: сначала список маршрутов, после выбора — карта этого маршрута. */
@Composable
fun TransportOverlay(repository: GpsRealtimeRepository, onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val state by repository.state.collectAsState()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val route = PoltavaRoutes.byId(selectedId)
    val lines = remember(state.routes) { PoltavaRoutes.lines(state.routes) }

    // «Назад»: с карты — к списку маршрутов, со списка — закрыть окно.
    BackHandler { if (selectedId != null) selectedId = null else onClose() }

    val outerInteraction = remember { MutableInteractionSource() }
    val innerInteraction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(28.dp)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(interactionSource = outerInteraction, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .clip(shape)
                .background(c.bgBrush)
                .border(1.dp, ritmTint(0.18f), shape)
                .clickable(interactionSource = innerInteraction, indication = null, onClick = {})
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (route != null) 8.dp else 18.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (route != null) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { selectedId = null },
                        contentAlignment = Alignment.Center
                    ) {
                        RitmIconView(
                            RitmIcon.CHEVRON_DOWN,
                            c.textPrimary,
                            Modifier.size(22.dp).rotate(90f),
                            contentDescription = lang.tr("К списку маршрутов", "До списку маршрутів", "Back to routes", "Zur Linienliste", "路線一覧へ", "إلى قائمة الخطوط", "לרשימת הקווים")
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (route == null) {
                        Text(
                            lang.tr("Транспорт Полтавы", "Транспорт Полтави", "Poltava transport", "Verkehr in Poltawa", "ポルタヴァの交通", "مواصلات بولتافا", "תחבורה בפולטבה"),
                            color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            lang.tr("Выберите маршрут", "Оберіть маршрут", "Choose a route", "Wähle eine Linie", "路線を選んでください", "اختر خطًا", "בחרו קו"),
                            color = c.textSecondary, fontSize = 12.sp
                        )
                    } else {
                        val online = lines.firstOrNull { it.route.id == route.id }?.online ?: 0
                        Text(
                            "${route.kind(lang)} ${route.number}",
                            color = c.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            route.name(lang) + " · " + (lang.tr("на линии: ", "на лінії: ", "in service: ", "in Betrieb: ", "運行中: ", "في الخدمة: ", "בשירות: ")) + online,
                            color = c.textSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                CircleCloseButton(onClick = onClose)
            }

            if (route == null) {
                RouteList(
                    lines = lines,
                    loading = state.loading && state.routes.isEmpty(),
                    lang = lang,
                    onPick = { selectedId = it.id },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            } else {
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(Color(0xFF16A34A))
                    Spacer(Modifier.width(4.dp))
                    Text(lang.tr("прямое направление", "прямий напрямок", "outbound", "Hinfahrt", "往路", "الاتجاه الذهاب", "כיוון הלוך"), color = c.textSecondary, fontSize = 11.sp)
                    Spacer(Modifier.width(12.dp))
                    LegendDot(Color(0xFF0284C7))
                    Spacer(Modifier.width(4.dp))
                    Text(lang.tr("обратное", "зворотний", "inbound", "Rückfahrt", "復路", "الإياب", "חזור"), color = c.textSecondary, fontSize = 11.sp)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(10.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.dp, ritmTint(0.18f), RoundedCornerShape(20.dp))
                ) {
                    TransportMap(selectedId = route.id, lang = lang)
                }
            }
        }
    }
}

/** Список действующих маршрутов: тролейбусы, затем автобусы. */
@Composable
private fun RouteList(
    lines: List<TransportLine>,
    loading: Boolean,
    lang: AppLanguage,
    onPick: (PoltavaRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalRitmColors.current
    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (loading) {
            Text(
                lang.tr("Загружаю данные о машинах на линии…", "Завантажую дані про машини на лінії…", "Loading vehicles in service…", "Fahrzeuge in Betrieb werden geladen…", "運行中の車両を読み込み中…", "جارٍ تحميل المركبات العاملة…", "טוען כלי רכב בשירות…"),
                color = c.textSecondary, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
        listOf(true, false).forEach { trolleybus ->
            val group = lines.filter { it.route.isTrolleybus == trolleybus }
            if (group.isEmpty()) return@forEach
            Text(
                if (trolleybus) (lang.tr("Троллейбусы", "Тролейбуси", "Trolleybuses", "Obusse", "トロリーバス", "الترولي باص", "טרוליבוסים")) else (lang.tr("Автобусы", "Автобуси", "Buses", "Busse", "バス", "الحافلات", "אוטובוסים")),
                color = c.textSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp)
            )
            group.forEach { line -> RouteRow(line = line, lang = lang, onClick = { onPick(line.route) }) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun RouteRow(line: TransportLine, lang: AppLanguage, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val active = line.online > 0
    val badge = if (line.route.isTrolleybus) TROLLEYBUS_COLOR else BUS_COLOR
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ritmTint(0.05f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(width = 46.dp, height = 34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (active) badge else badge.copy(alpha = 0.4f)),
            contentAlignment = Alignment.Center
        ) {
            Text(line.route.number, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                line.route.name(lang),
                color = c.textPrimary,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (active) (lang.tr("На линии: ${line.online}", "На лінії: ${line.online}", "In service: ${line.online}", "In Betrieb: ${line.online}", "運行中: ${line.online}", "في الخدمة: ${line.online}", "בשירות: ${line.online}"))
                else (lang.tr("Сейчас нет на линии", "Зараз немає на лінії", "None in service now", "Derzeit nicht in Betrieb", "現在運行なし", "لا شيء في الخدمة الآن", "אין כרגע בשירות")),
                color = if (active) Color(0xFF16A34A) else c.textSecondary,
                fontSize = 12.sp
            )
        }
        RitmIconView(
            RitmIcon.CHEVRON_DOWN,
            c.textSecondary,
            Modifier.size(18.dp).rotate(-90f),
            contentDescription = null
        )
    }
}

@Composable
private fun LegendDot(color: Color) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}

/** WebView с картой; при смене маршрута вызывает в странице ritmSelect(id) без перезагрузки карты. */
@Composable
private fun TransportMap(selectedId: String?, lang: AppLanguage) {
    val holder = remember { MapHolder() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val html = remember(lang) { transportMapHtml(lang) }

    // Свёрнутое приложение не опрашивает сайт: таймеры страницы на паузе.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = holder.webView ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    wv.onPause()
                    wv.pauseTimers()
                }
                Lifecycle.Event.ON_RESUME -> {
                    wv.resumeTimers()
                    wv.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            holder.webView?.destroy()
            holder.webView = null
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        holder.ready = true
                        holder.apply(view)
                    }
                }
                holder.webView = this
                holder.selected = selectedId
                // Базовый адрес — сайт gps.poltava.ua: скрипт карты обращается к его данным напрямую.
                loadDataWithBaseURL("https://gps.poltava.ua/", html, "text/html", "utf-8", null)
            }
        },
        update = { view ->
            if (holder.selected != selectedId || !holder.applied) {
                holder.selected = selectedId
                holder.apply(view)
            }
        }
    )
}

private class MapHolder {
    var webView: WebView? = null
    var ready = false
    var applied = false
    var selected: String? = null

    fun apply(view: WebView) {
        if (!ready) return
        val arg = selected?.let { JSONObject.quote(it) } ?: "null"
        view.evaluateJavascript("window.fixSize && window.fixSize(); window.ritmSelect && window.ritmSelect($arg);", null)
        applied = true
    }
}

/** Страница карты: OpenStreetMap + Leaflet, данные — с gps.poltava.ua. */
private fun transportMapHtml(lang: AppLanguage): String {
    val t = JSONObject().apply {
        put("trol", lang.tr("Троллейбус", "Тролейбус", "Trolleybus", "Oberleitungsbus", "トロリーバス", "ترولي باص", "טרוליבוס"))
        put("bus", lang.tr("Автобус", "Автобус", "Bus", "Bus", "バス", "حافلة", "אוטובוס"))
        put("board", lang.tr("борт", "борт", "vehicle", "Fahrzeug", "車両", "مركبة", "רכב"))
        put("speed", lang.tr("км/ч", "км/год", "km/h", "km/h", "km/h", "كم/س", "קמ״ש"))
        put("updated", lang.tr("Обновлено", "Оновлено", "Updated", "Aktualisiert", "更新", "تم التحديث", "עודכן"))
        put("signal", lang.tr("сигнал", "сигнал", "signal", "Signal", "信号", "الإشارة", "אות"))
        put("offline", lang.tr("Нет связи с gps.poltava.ua, повторяю…", "Немає зв'язку з gps.poltava.ua, повторюю…", "No connection to gps.poltava.ua, retrying…", "Keine Verbindung zu gps.poltava.ua, neuer Versuch…", "gps.poltava.ua に接続できません。再試行中…", "لا اتصال بـ gps.poltava.ua، جارٍ إعادة المحاولة…", "אין חיבור ל‑gps.poltava.ua, מנסה שוב…"))
        put("noCars", lang.tr("Машин с координатами сейчас нет", "Машин з координатами зараз немає", "No vehicles with coordinates right now", "Derzeit keine Fahrzeuge mit Koordinaten", "現在、位置情報のある車両はありません", "لا مركبات بإحداثيات حاليًا", "אין כרגע כלי רכב עם מיקום"))
        put("loading", lang.tr("Загружаю…", "Завантажую…", "Loading…", "Lädt…", "読み込み中…", "جارٍ التحميل…", "טוען…"))
        put("tiles", lang.tr("Плитки карты не загружаются — проверьте интернет", "Плитки карти не завантажуються — перевірте інтернет", "Map tiles aren't loading — check your connection", "Kartenkacheln laden nicht — Verbindung prüfen", "地図タイルを読み込めません。接続を確認してください", "لا تُحمَّل مربعات الخريطة — تحقق من الاتصال", "אריחי המפה לא נטענים — בדקו את החיבור"))
    }.toString()
    return """<!doctype html>
<html><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>
  html, body { height: 100%; margin: 0; background: #e5e7eb; }
  #map { position: absolute !important; top: 0; left: 0; right: 0; bottom: 0; background: #e5e7eb; }
  #status { position: absolute; z-index: 1000; left: 8px; top: 8px; max-width: 70%;
            padding: 4px 10px; border-radius: 10px; background: rgba(15,23,42,.78); color: #fff;
            font: 12px/1.3 sans-serif; pointer-events: none; }
  .veh { width: 26px; height: 26px; border-radius: 50%; border: 2px solid #fff; box-sizing: border-box;
         color: #fff; font: 700 10px/22px sans-serif; text-align: center; box-shadow: 0 1px 4px rgba(0,0,0,.45);
         position: relative; }
  .veh .arr { position: absolute; left: 50%; top: 50%; width: 0; height: 0; margin: -19px 0 0 -5px;
              border-left: 5px solid transparent; border-right: 5px solid transparent; border-bottom: 7px solid #111827;
              transform-origin: 5px 19px; }
  .p { font: 13px/1.35 sans-serif; }
  .p b { font-size: 14px; }
</style>
</head><body>
<div id="map"></div><div id="status"></div>
<script>
var T = __LABELS__;
var map = L.map('map', { zoomControl: true }).setView([49.5883, 34.5514], 13);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
  maxZoom: 19, attribution: '&copy; OpenStreetMap'
}).on('tileerror', function () { status(T.tiles); }).addTo(map);

/* WebView мог получить размер уже после создания карты — пересчитываем размер. */
function fixSize() {
  try {
    var m = document.getElementById('map');
    if (m.clientHeight === 0 && innerHeight > 0) {
      m.style.position = 'absolute';
      m.style.top = '0'; m.style.left = '0';
      m.style.width = innerWidth + 'px'; m.style.height = innerHeight + 'px';
    }
    map.invalidateSize(false);
  } catch (e) {}
}
window.addEventListener('resize', fixSize);
if (window.ResizeObserver) { new ResizeObserver(fixSize).observe(document.getElementById('map')); }
[100, 400, 1000, 2500].forEach(function (ms) { setTimeout(fixSize, ms); });
window.onerror = function (msg) { status('JS: ' + msg); };

var pathLayer = L.layerGroup().addTo(map);
var stopLayer = L.layerGroup().addTo(map);
var carLayer = L.layerGroup().addTo(map);
var current = undefined;   // выбранный маршрут (id) или null — все
var timer = null;
var generation = 0;        // защита от ответов для уже не выбранного маршрута

var lastStatus = '';
function diagText() {
  try {
    var m = document.getElementById('map'), cs = getComputedStyle(m);
    return 'b5 L' + L.version + ' win ' + innerWidth + 'x' + innerHeight + ' map ' + m.clientWidth + 'x' + m.clientHeight +
      ' css ' + (cs.overflow === 'hidden' ? 'ok' : 'NO') + ' tiles ' + document.querySelectorAll('.leaflet-tile-loaded').length + '/' +
      document.querySelectorAll('.leaflet-tile').length + ' ctrl ' + document.querySelectorAll('.leaflet-control-zoom').length;
  } catch (e) { return 'diag err ' + e; }
}
function status(text) {
  if (text !== undefined) lastStatus = text || '';
  var el = document.getElementById('status');
  var m = document.getElementById('map');
  var broken = m.clientHeight === 0 || document.querySelectorAll('.leaflet-tile-loaded').length === 0;
  if (m.clientHeight === 0) fixSize();
  el.textContent = lastStatus + (broken ? '\n' + diagText() : '');
  el.style.whiteSpace = 'pre-line';
  el.style.display = el.textContent ? 'block' : 'none';
}
setInterval(function () { status(); }, 1000);
function esc(s) {
  return String(s).replace(/[&<>"]/g, function (ch) {
    return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[ch];
  });
}
function hhmmss(d) { return d.toTimeString().slice(0, 8); }
function getJson(url) {
  return fetch(url, { cache: 'no-store' }).then(function (r) {
    if (!r.ok) throw new Error('HTTP ' + r.status);
    return r.json();
  });
}
function kindOf(id) { return id.indexOf('pt_trol') === 0 ? 'trol' : 'bus'; }
function numberOf(id) { return id.replace(/^pt_(trol|bus)/, ''); }
function colorOf(row) {
  if (row.color === 'green') return '#16a34a';
  if (row.color === 'blue') return '#0284c7';
  return '#6b7280';
}

/** Машины с действительными координатами: X — широта, Y — долгота; X=10000 — нет сигнала. */
function validCars(rows) {
  var nowSec = Date.now() / 1000;
  return (rows || []).filter(function (r) {
    var lat = +r.X, lon = +r.Y;
    return lat > 49.3 && lat < 49.8 && lon > 34.3 && lon < 34.8 &&
      (!r.Timestamp || nowSec - r.Timestamp < 15 * 60);
  });
}

function drawCars(list) {
  carLayer.clearLayers();
  list.forEach(function (item) {
    var r = item.row, id = item.id;
    var num = numberOf(id);
    var dir = (+r.Dir || 0);
    var icon = L.divIcon({
      className: '',
      iconSize: [26, 26],
      iconAnchor: [13, 13],
      html: '<div class="veh" style="background:' + colorOf(r) + '">' +
            '<div class="arr" style="transform:rotate(' + dir + 'deg)"></div>' + esc(num) + '</div>'
    });
    var board = String(r.CarName || '').split('_pt').join('');
    var when = r.Timestamp ? hhmmss(new Date(r.Timestamp * 1000)) : '';
    var popup = '<div class="p"><b>' + (kindOf(id) === 'trol' ? T.trol : T.bus) + ' ' + esc(num) + '</b>' +
      (board ? '<br>' + T.board + ' ' + esc(board) : '') +
      '<br>' + Math.round(+r.speed || 0) + ' ' + T.speed +
      (when ? '<br>' + T.signal + ': ' + when : '') + '</div>';
    L.marker([+r.X, +r.Y], { icon: icon, zIndexOffset: 1000 }).addTo(carLayer).bindPopup(popup);
  });
  status(list.length ? T.updated + ' ' + hhmmss(new Date()) : T.noCars);
}

/** Один маршрут: машины раз в 5 секунд, как на сайте. */
function pollRoute(id, gen) {
  getJson('routes/' + id + '.json?time=' + Date.now()).then(function (data) {
    if (gen !== generation) return;
    drawCars(validCars(data.rows).map(function (row) { return { id: id, row: row }; }));
  }).catch(function () {
    if (gen === generation) status(T.offline);
  });
}

/** Все маршруты: сначала сводка online.json, затем машины тех маршрутов, где кто-то на линии. */
function pollAll(gen) {
  getJson('online.json?time=' + Date.now()).then(function (summary) {
    var ids = (summary || []).filter(function (s) {
      return s && s.route && s.online > 0 && (s.type === 'trol' || s.type === 'bus') &&
        s.route.charAt(0) !== '_' && s.route !== 'unk' && s.route !== 'new';
    }).map(function (s) { return 'pt_' + s.type + s.route; });
    return Promise.all(ids.map(function (id) {
      return getJson('routes/' + id + '.json?time=' + Date.now())
        .then(function (d) { return validCars(d.rows).map(function (row) { return { id: id, row: row }; }); })
        .catch(function () { return []; });
    }));
  }).then(function (lists) {
    if (gen !== generation) return;
    drawCars([].concat.apply([], lists));
  }).catch(function () {
    if (gen === generation) status(T.offline);
  });
}

function drawPath(id, gen) {
  getJson('path.php?act=path&id=' + encodeURIComponent(id)).then(function (points) {
    if (gen !== generation) return;
    pathLayer.clearLayers();
    var runs = [], cur = null;
    (points || []).forEach(function (p) {
      var dir = p.direction === 'f' ? 'f' : 't';
      if (!cur || cur.dir !== dir) { cur = { dir: dir, pts: [] }; runs.push(cur); }
      cur.pts.push([+p.lat, +p.lng]);
    });
    var all = [];
    runs.forEach(function (run) {
      L.polyline(run.pts, { color: run.dir === 'f' ? '#0284c7' : '#16a34a', weight: 5, opacity: 0.85 }).addTo(pathLayer);
      all = all.concat(run.pts);
    });
    if (all.length) map.fitBounds(all, { padding: [24, 24] });
  }).catch(function () {});
  getJson('stops.php?act=stops&id=' + encodeURIComponent(id)).then(function (stops) {
    if (gen !== generation) return;
    stopLayer.clearLayers();
    (stops || []).forEach(function (s) {
      L.circleMarker([+s.lat, +s.lng], { radius: 5, color: '#111827', weight: 2, fillColor: '#ffffff', fillOpacity: 1 })
        .addTo(stopLayer).bindPopup('<div class="p"><b>' + esc(s.name) + '</b></div>');
    });
  }).catch(function () {});
}

window.ritmSelect = function (id) {
  if (id === current) return;
  current = id;
  generation++;
  var gen = generation;
  if (timer) clearInterval(timer);
  pathLayer.clearLayers(); stopLayer.clearLayers(); carLayer.clearLayers();
  status(T.loading);
  if (id) {
    drawPath(id, gen);
    pollRoute(id, gen);
    timer = setInterval(function () { pollRoute(id, gen); }, 5000);
  } else {
    map.setView([49.5883, 34.5514], 13);
    pollAll(gen);
    timer = setInterval(function () { pollAll(gen); }, 15000);
  }
};
</script>
</body></html>""".replace("__LABELS__", t)
}

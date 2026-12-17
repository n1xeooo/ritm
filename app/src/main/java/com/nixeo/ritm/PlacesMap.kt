package com.nixeo.ritm

import android.Manifest
import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Свет в месте сейчас: состояние и время следующего переключения. */
data class PlaceStatus(val place: FavoritePlace, val state: SlotState?, val nextChangeTime: String?)

fun placeStatuses(places: List<FavoritePlace>, versions: List<ScheduleVersion>): List<PlaceStatus> {
    val today = LocalDate.now(KYIV_ZONE)
    val now = nowKyiv()
    return places.map { p ->
        val slots = latestFor(versions, p.queue, today)?.queues?.get(p.queue)
        if (slots == null) PlaceStatus(p, null, null) else {
            val tomorrow = latestFor(versions, p.queue, today.plusDays(1))?.queues?.get(p.queue)
            val a = analyzeContinuity(slots, tomorrow, now)
            PlaceStatus(p, a.currentState, a.nextChangeTime)
        }
    }
}

private fun statusLine(s: PlaceStatus, strings: RitmStrings): String {
    val l = strings.lang
    val state = s.state?.let { strings.stateLabel(it) } ?: l.tr("нет графика", "немає графіка")
    return state + (s.nextChangeTime?.let { l.tr(" до $it", " до $it") } ?: "")
}

/** Карточка на вкладке «Місто»: свет во всех ваших местах сразу и кнопка карты. */
@Composable
fun PlacesCard(vm: RitmViewModel, onOpenMap: () -> Unit) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    val statuses = remember(vm.favorites, vm.versions) { placeStatuses(vm.favorites, vm.versions) }
    // Для только что добавленного места графика ещё нет — догружаем все места один раз на набор мест.
    LaunchedEffect(vm.favorites.map { it.queue }) {
        if (statuses.any { it.state == null }) vm.syncAllPlaces()
    }
    GlassCard(Modifier.fillMaxWidth()) {
        SectionHeader(RitmIcon.PIN, lang.tr("Свет в моих местах", "Світло в моїх місцях"))
        Spacer(Modifier.height(8.dp))
        if (statuses.isEmpty()) {
            Text(
                lang.tr("Добавьте места (Дом, Работа, Родители) кнопкой «+» на главной — здесь будет видно, где сейчас есть свет.",
                    "Додайте місця (Дім, Робота, Батьки) кнопкою «+» на головній — тут буде видно, де зараз є світло."),
                color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp
            )
            return@GlassCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            statuses.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(stateColor(s.state, c)))
                    Spacer(Modifier.width(10.dp))
                    Text(s.place.label.ifBlank { "${strings.queueTitle} ${s.place.queue}" }, color = c.textPrimary,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(statusLine(s, strings), color = c.textSecondary, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Chip(lang.tr("Места на карте", "Місця на мапі"), true, onOpenMap, Modifier.fillMaxWidth())
    }
}

private fun stateColor(state: SlotState?, c: RitmThemeColors): Color = when (state) {
    SlotState.ON -> c.ok
    SlotState.OUT -> c.danger
    SlotState.MAYBE -> c.warning
    null -> c.textSecondary
}

/** Мост из карты: нажатие на карту в режиме «отметить место». */
private class PickBridge(val onPick: (Double, Double) -> Unit) {
    @JavascriptInterface
    fun pick(lat: Double, lon: Double) = onPick(lat, lon)
}

/**
 * «Мої місця на мапі»: места цветом текущего света («Дім · світло є до 18:00»).
 * Отметить место — выбрать его внизу и нажать на карту или «Я тут».
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PlacesMapOverlay(vm: RitmViewModel, onClose: () -> Unit) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    val context = LocalContext.current
    BackHandler(onBack = onClose)

    var picking by remember { mutableStateOf<String?>(vm.favorites.firstOrNull { it.lat == null }?.queue) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val statuses = remember(vm.favorites, vm.versions) { placeStatuses(vm.favorites, vm.versions) }

    // Маркеры перерисовываются при каждом изменении мест или графика.
    val markersJson = remember(statuses) {
        JSONArray().apply {
            statuses.filter { it.place.lat != null && it.place.lon != null }.forEach { s ->
                put(JSONObject()
                    .put("la", s.place.lat).put("lo", s.place.lon)
                    .put("name", s.place.label.ifBlank { "${strings.queueTitle} ${s.place.queue}" })
                    .put("text", statusLine(s, strings))
                    .put("color", String.format("#%06X", stateColor(s.state, c).toArgb() and 0xFFFFFF)))
            }
        }.toString()
    }
    LaunchedEffect(markersJson, webView) { webView?.evaluateJavascript("window.ritmPlaces($markersJson)", null) }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) info = lang.tr("Доступ есть — нажмите «Я тут» ещё раз", "Доступ є — натисніть «Я тут» ще раз")
    }

    Column(
        Modifier.fillMaxSize().background(c.bgBrush).statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(lang.tr("Мои места на карте", "Мої місця на мапі"), color = c.textPrimary, fontSize = 22.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            CircleCloseButton(onClick = onClose)
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp)).border(1.dp, ritmTint(0.18f), RoundedCornerShape(20.dp))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        // Без явного размера страница считает высоту окна нулевой и карта остаётся пустой.
                        layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        webChromeClient = object : android.webkit.WebChromeClient() {
                            override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                                android.util.Log.w("RitmMap", "${m.message()} @${m.lineNumber()}")
                                return true
                            }
                        }
                        addJavascriptInterface(PickBridge { lat, lon ->
                            post {
                                val q = picking ?: return@post
                                vm.setPlaceLocation(q, lat, lon)
                                info = lang.tr("Отмечено", "Позначено")
                                picking = vm.favorites.firstOrNull { it.lat == null }?.queue
                            }
                        }, "Android")
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String?) {
                                webView = view
                            }
                        }
                        loadDataWithBaseURL("https://ritm.app/", PLACES_MAP_HTML, "text/html", "utf-8", null)
                    }
                }
            )
        }

        if (vm.favorites.isEmpty()) {
            Text(lang.tr("Сначала добавьте места кнопкой «+» на главной.", "Спершу додайте місця кнопкою «+» на головній."), color = c.textSecondary, fontSize = 13.sp)
        } else {
            Text(
                picking?.let { q ->
                    val name = vm.favorites.firstOrNull { it.queue == q }?.label?.ifBlank { null } ?: "${strings.queueTitle} $q"
                    lang.tr("Нажмите на карту там, где «$name» — или «Я тут».", "Торкніться мапи там, де «$name» — або «Я тут».")
                } ?: info ?: lang.tr("Выберите место, чтобы переставить его на карте.", "Оберіть місце, щоб переставити його на мапі."),
                color = c.textSecondary, fontSize = 13.sp
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                vm.favorites.forEach { p ->
                    Chip(
                        (if (p.lat != null) "📍 " else "") + p.label.ifBlank { "${strings.queueTitle} ${p.queue}" },
                        picking == p.queue,
                        { picking = if (picking == p.queue) null else p.queue }
                    )
                }
            }
            if (picking != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(lang.tr("📍 Я тут", "📍 Я тут"), false, {
                        val q = picking ?: return@Chip
                        if (!hasLocationPermission(context)) {
                            locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        } else {
                            info = lang.tr("Определяю место…", "Визначаю місце…")
                            requestCurrentLocation(context) { loc ->
                                if (loc == null) info = lang.tr("Не удалось определить место", "Не вдалося визначити місце")
                                else {
                                    vm.setPlaceLocation(q, loc.latitude, loc.longitude)
                                    webView?.evaluateJavascript("window.ritmCenter(${loc.latitude}, ${loc.longitude})", null)
                                    info = lang.tr("Отмечено", "Позначено")
                                    picking = vm.favorites.firstOrNull { it.lat == null }?.queue
                                }
                            }
                        }
                    }, Modifier.weight(1f))
                    if (vm.favorites.firstOrNull { it.queue == picking }?.lat != null) {
                        Chip(lang.tr("Убрать с карты", "Прибрати з мапи"), false, {
                            picking?.let { vm.setPlaceLocation(it, null, null) }
                        }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Leaflet + OpenStreetMap: маркеры мест с подписью и нажатие для отметки. */
private val PLACES_MAP_HTML = """<!doctype html>
<html><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>
  html, body { height: 100%; margin: 0; background: #e5e7eb; }
  #map { position: absolute; top: 0; right: 0; bottom: 0; left: 0; }
  .pl { display: flex; align-items: center; gap: 6px; white-space: nowrap; width: max-content; transform: translate(-9px, -9px); }
  .dot { flex: none; width: 18px; height: 18px; border-radius: 50%; border: 3px solid #fff; box-sizing: border-box; box-shadow: 0 1px 5px rgba(0,0,0,.45); }
  .lbl { background: rgba(255,255,255,.95); border-radius: 10px; padding: 3px 8px; font: 600 12px/1.3 sans-serif; color: #111827;
         box-shadow: 0 1px 4px rgba(0,0,0,.3); }
  .lbl span { display: block; font-weight: 400; color: #4b5563; }
</style>
</head><body><div id="map"></div>
<script>
var map = L.map('map', { zoomControl: true }).setView([49.5883, 34.5514], 12);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '&copy; OpenStreetMap' }).addTo(map);
/* WebView получает размер уже после загрузки страницы — пересчитываем карту при каждом изменении размера. */
window.addEventListener('resize', function () { map.invalidateSize(); });
[100, 400, 1000, 2500].forEach(function (ms) { setTimeout(function () { map.invalidateSize(); }, ms); });
var layer = L.layerGroup().addTo(map);
function esc(s) { return String(s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
window.ritmPlaces = function (list) {
  map.invalidateSize();
  layer.clearLayers();
  var pts = [];
  list.forEach(function (p) {
    var html = '<div class="pl"><div class="dot" style="background:' + p.color + '"></div><div class="lbl">' + esc(p.name) + '<span>' + esc(p.text) + '</span></div></div>';
    L.marker([p.la, p.lo], { icon: L.divIcon({ className: '', iconSize: [0, 0], html: html }) }).addTo(layer);
    pts.push([p.la, p.lo]);
  });
  if (pts.length === 1) map.setView(pts[0], 15);
  else if (pts.length > 1) map.fitBounds(pts, { padding: [60, 60], maxZoom: 15 });
};
window.ritmCenter = function (la, lo) { map.setView([la, lo], 16); };
map.on('click', function (e) { if (window.Android) window.Android.pick(e.latlng.lat, e.latlng.lng); });
</script>
</body></html>"""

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
            .livePress(RoundedCornerShape(28.dp), onOpen, rim = false),
        tone = CardTone.BLUE
    ) {
        val c = LocalRitmColors.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionHeader(RitmIcon.BUS, lang.tr("Транспорт · онлайн", "Транспорт · онлайн", "Transport · live", "Verkehr · live", "交通 · ライブ", "المواصلات · مباشر", "תחבורה · חי"))
                Spacer(Modifier.height(6.dp))
                val headline = when {
                    state.loading && state.routes.isEmpty() -> lang.tr("Загружаю…", "Завантажую…", "Loading…", "Lädt…", "読み込み中…", "جارٍ التحميل…", "טוען…")
                    state.error != null && state.routes.isEmpty() -> lang.tr("Нет связи с gps.poltava.ua", "Немає зв'язку з gps.poltava.ua", "No connection to gps.poltava.ua", "Keine Verbindung zu gps.poltava.ua", "gps.poltava.ua に接続できません", "لا اتصال بـ gps.poltava.ua", "אין חיבור ל‑gps.poltava.ua")
                    else -> (lang.tr("На линии: ", "На лінії: ", "In service: ", "In Betrieb: ", "運行中: ", "في الخدمة: ", "בשירות: ")) + (trol + bus)
                }
                if (state.routes.isNotEmpty()) {
                    // LGrow: число — точечным табло.
                    Spacer(Modifier.height(6.dp))
                    GlowNumber("${trol + bus}", fontSize = 44.sp)
                    Spacer(Modifier.height(6.dp))
                } else {
                    Text(headline, color = c.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp)
                }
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
            ArrowDot(
                Modifier.semantics {
                    contentDescription = lang.tr("Выбрать маршрут", "Обрати маршрут", "Choose route", "Linie wählen", "路線を選択", "اختيار خط", "בחירת קו")
                }
            )
        }
    }
}

/** Окно транспорта: сначала список маршрутов, после выбора — карта этого маршрута. */
@Composable
fun TransportOverlay(repository: GpsRealtimeRepository, onClose: () -> Unit) {
    val overlayAnim = rememberOverlayAnim()
    @Suppress("NAME_SHADOWING") val onClose = overlayAnim.closing(onClose)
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
            .scrimIn(overlayAnim)
            .clickable(interactionSource = outerInteraction, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f)
                .expandIn(overlayAnim)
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
                            .livePress(CircleShape, { selectedId = null }, rim = false),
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
                // Легенда, кнопки и статус — внутри карты, чтобы она занимала всё окно.
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp, top = 4.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, ritmTint(0.14f), RoundedCornerShape(22.dp))
                ) {
                    TransportMap(selectedId = route.id, lang = lang, dark = !c.light)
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
            .livePress(RoundedCornerShape(16.dp), onClick, rim = false)
            .background(ritmTint(0.05f))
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

/** WebView с картой; при смене маршрута вызывает в странице ritmSelect(id) без перезагрузки карты. */
@Composable
private fun TransportMap(selectedId: String?, lang: AppLanguage, dark: Boolean) {
    val holder = remember { MapHolder() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val html = remember(lang, dark) { transportMapHtml(lang, dark) }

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
                // Пока страница грузится — цвет фона карты, а не белая вспышка.
                setBackgroundColor(if (dark) 0xFF0E1626.toInt() else 0xFFE9EEF4.toInt())
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) {
                        holder.ready = true
                        holder.apply(view)
                    }
                }
                holder.webView = this
                holder.selected = selectedId
                holder.load(this, html)
            }
        },
        update = { view ->
            if (holder.html != html) {
                // Сменилась тема или язык — перезагружаем страницу, выбранный маршрут восстановится.
                view.setBackgroundColor(if (dark) 0xFF0E1626.toInt() else 0xFFE9EEF4.toInt())
                holder.selected = selectedId
                holder.load(view, html)
            } else if (holder.selected != selectedId || !holder.applied) {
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
    var html: String? = null

    /** Базовый адрес — сайт gps.poltava.ua: скрипт карты обращается к его данным напрямую. */
    fun load(view: WebView, page: String) {
        html = page
        ready = false
        applied = false
        view.loadDataWithBaseURL("https://gps.poltava.ua/", page, "text/html", "utf-8", null)
    }

    fun apply(view: WebView) {
        if (!ready) return
        val arg = selected?.let { JSONObject.quote(it) } ?: "null"
        view.evaluateJavascript("window.fixSize && window.fixSize(); window.ritmSelect && window.ritmSelect($arg);", null)
        applied = true
    }
}

/** Страница карты: OpenStreetMap + Leaflet в стиле приложения, данные — с gps.poltava.ua. */
private fun transportMapHtml(lang: AppLanguage, dark: Boolean): String {
    val t = JSONObject().apply {
        put("trol", lang.tr("Троллейбус", "Тролейбус"))
        put("bus", lang.tr("Автобус", "Автобус"))
        put("board", lang.tr("Борт", "Борт"))
        put("speed", lang.tr("км/ч", "км/год"))
        put("stopped", lang.tr("Стоит", "Стоїть"))
        put("silent", lang.tr("нет сигнала %d мин", "немає сигналу %d хв"))
        put("live", lang.tr("Онлайн", "Наживо"))
        put("signal", lang.tr("Сигнал", "Сигнал"))
        put("offline", lang.tr("Нет связи, повторяю…", "Немає зв'язку, повторюю…"))
        put("noCars", lang.tr("Сейчас нет машин на линии", "Зараз немає машин на лінії"))
        put("loading", lang.tr("Загружаю…", "Завантажую…"))
        put("tiles", lang.tr("Карта не загружается — проверьте интернет", "Мапа не завантажується — перевірте інтернет"))
        put("fwd", lang.tr("Прямое", "Прямий"))
        put("back", lang.tr("Обратное", "Зворотний"))
        put("fit", lang.tr("Показать весь маршрут", "Показати весь маршрут"))
        put("stop", lang.tr("Остановка", "Зупинка"))
    }.toString()
    return """<!doctype html>
<html><head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>
  :root { --bg:#0e1626; --glass:rgba(17,26,42,.78); --solid:#151f31; --fg:#eef2f7; --sub:#94a3b8; --line:rgba(255,255,255,.10);
          --blue:#38bdf8; --green:#22c55e; --case:#0b1220; --stop:#0e1626; }
  body.light { --bg:#e9eef4; --glass:rgba(255,255,255,.86); --solid:#ffffff; --fg:#0f172a; --sub:#64748b; --line:rgba(15,23,42,.08);
          --blue:#0284c7; --green:#16a34a; --case:#ffffff; --stop:#ffffff; }
  html, body { height:100%; margin:0; background:var(--bg); -webkit-tap-highlight-color:transparent;
               font-family: system-ui, Roboto, 'Segoe UI', sans-serif; }
  #map { position:absolute !important; top:0; left:0; right:0; bottom:0; background:var(--bg); }
  /* Подписи и кнопки — fixed: WebView создаётся с нулевой высотой, и «bottom» от тела страницы уезжает за край. */
  /* Тёмная тема: та же карта OSM, но перекрашенная под приложение; светлая — приглушённая, чтобы маршрут читался. */
  body.dark .leaflet-tile-pane { filter: invert(1) hue-rotate(180deg) brightness(.95) contrast(.86) saturate(.45); }
  body.light .leaflet-tile-pane { filter: saturate(.4) contrast(.94) brightness(1.04); }
  .glass { background:var(--glass); color:var(--fg); border:1px solid var(--line);
           -webkit-backdrop-filter:blur(12px); backdrop-filter:blur(12px); box-shadow:0 6px 18px rgba(0,0,0,.22); }
  #legend { position:fixed; z-index:1000; left:10px; top:10px; display:flex; gap:6px; pointer-events:none; }
  .chip { display:flex; align-items:center; gap:6px; padding:6px 11px; border-radius:999px; font-size:12px; font-weight:500; }
  .chip i { width:9px; height:9px; border-radius:50%; display:inline-block; }
  #status { position:fixed; z-index:1000; left:10px; bottom:10px; max-width:62%; pointer-events:none; }
  #status .dot { flex:none; width:8px; height:8px; border-radius:50%; background:var(--sub); }
  #status.live .dot { background:#22c55e; animation:pulse 2s infinite; }
  #status.err .dot { background:#ef4444; }
  #status span { white-space:nowrap; overflow:hidden; text-overflow:ellipsis; }
  @keyframes pulse { 0% { box-shadow:0 0 0 0 rgba(34,197,94,.6); } 70% { box-shadow:0 0 0 7px rgba(34,197,94,0); } 100% { box-shadow:0 0 0 0 rgba(34,197,94,0); } }
  #ctrls { position:fixed; z-index:1000; right:10px; bottom:26px; display:flex; flex-direction:column; border-radius:16px; overflow:hidden; }
  #ctrls button { width:44px; height:44px; border:0; padding:0; background:transparent; color:var(--fg);
                  display:flex; align-items:center; justify-content:center; }
  #ctrls button:active { background:var(--line); }
  #ctrls button + button { border-top:1px solid var(--line); }
  #ctrls svg { width:20px; height:20px; stroke:currentColor; fill:none; stroke-width:2; stroke-linecap:round; stroke-linejoin:round; }
  .leaflet-control-attribution { background:var(--glass) !important; color:var(--sub) !important; font-size:9px !important;
                                 margin:0 16px 6px 0 !important; padding:1px 7px !important; border-radius:8px; }
  .leaflet-control-attribution a { color:var(--sub) !important; }
  .leaflet-popup-content-wrapper, .leaflet-popup-tip { background:var(--solid); color:var(--fg); box-shadow:0 8px 24px rgba(0,0,0,.28); }
  .leaflet-popup-content-wrapper { border-radius:16px; }
  .leaflet-popup-content { margin:12px 16px; }
  .leaflet-container a.leaflet-popup-close-button { color:var(--sub); }
  .p { font-size:13px; line-height:1.45; }
  .p b { font-size:15px; display:block; margin-bottom:2px; }
  .p span { color:var(--sub); }
  /* Машина: круглая метка цвета маршрута, внутри белая стрелка — куда едет; номер — на бирке сбоку.
     Стоит — метка красная, вместо стрелки точка. */
  .veh { width:30px; height:30px; position:relative; }
  .veh .dot { position:absolute; left:3px; top:3px; width:24px; height:24px; box-sizing:border-box; border-radius:50%;
              background:var(--c); border:2px solid #fff; box-shadow:0 1px 5px rgba(0,0,0,.35); }
  .veh .arr { position:absolute; left:3px; top:3px; width:24px; height:24px; }
  /* Стрелка навигатора: острый нос вперёд, выемка сзади — сразу видно, где перед, а где зад. */
  .veh .arr::before { content:''; position:absolute; left:6px; top:5px; width:12px; height:13px; background:#fff;
                      clip-path:polygon(50% 0, 100% 100%, 50% 72%, 0 100%); }
  .veh .stop { position:absolute; left:12px; top:12px; width:6px; height:6px; border-radius:50%; background:#fff; }
  .veh .tag { position:absolute; left:23px; top:-6px; min-width:18px; height:16px; padding:0 4px; box-sizing:border-box;
              border-radius:8px; background:#fff; color:var(--c); border:1.5px solid var(--c);
              font:800 10px/13px system-ui, Roboto, sans-serif; text-align:center; white-space:nowrap;
              box-shadow:0 1px 3px rgba(0,0,0,.25); }
</style>
</head><body class="__THEME__">
<div id="map"></div>
<div id="legend">
  <div class="chip glass"><i id="lf"></i><span id="lft"></span></div>
  <div class="chip glass"><i id="lb"></i><span id="lbt"></span></div>
  <div class="chip glass"><i id="ls"></i><span id="lst"></span></div>
</div>
<div id="status" class="chip glass"><div class="dot"></div><span></span></div>
<div id="ctrls" class="glass">
  <button id="zin" aria-label="+"><svg viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg></button>
  <button id="zout" aria-label="−"><svg viewBox="0 0 24 24"><path d="M5 12h14"/></svg></button>
  <button id="fit"><svg viewBox="0 0 24 24"><path d="M4 9V5h4M20 9V5h-4M4 15v4h4M20 15v4h-4"/><circle cx="12" cy="12" r="2.5"/></svg></button>
</div>
<script>
var T = __LABELS__;
var css = getComputedStyle(document.body);
var BLUE = css.getPropertyValue('--blue').trim(), GREEN = css.getPropertyValue('--green').trim();
var RED = '#e5393b'; // стоящая машина
var CASE = css.getPropertyValue('--case').trim(), STOP = css.getPropertyValue('--stop').trim();
document.getElementById('lf').style.background = GREEN; document.getElementById('lft').textContent = T.fwd;
document.getElementById('lb').style.background = BLUE; document.getElementById('lbt').textContent = T.back;
document.getElementById('ls').style.background = RED; document.getElementById('lst').textContent = T.stopped;
document.getElementById('fit').setAttribute('aria-label', T.fit);

var map = L.map('map', { zoomControl: false, attributionControl: true, zoomSnap: 0.25 }).setView([49.5883, 34.5514], 13);
map.attributionControl.setPrefix(false);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
  maxZoom: 19, attribution: '&copy; OpenStreetMap'
}).on('tileerror', function () { status(T.tiles, 'err'); }).addTo(map);
document.getElementById('zin').onclick = function () { autoFit = false; map.zoomIn(); };
document.getElementById('zout').onclick = function () { autoFit = false; map.zoomOut(); };
document.getElementById('fit').onclick = function () { autoFit = true; fitAll(true); };

/* WebView мог получить размер уже после создания карты — пересчитываем размер. */
function fixSize() {
  try {
    var m = document.getElementById('map');
    if (m.clientHeight === 0 && innerHeight > 0) {
      m.style.width = innerWidth + 'px'; m.style.height = innerHeight + 'px';
    }
    map.invalidateSize(false);
    if (autoFit) fitAll(false);
  } catch (e) {}
}
window.addEventListener('resize', fixSize);
if (window.ResizeObserver) { new ResizeObserver(fixSize).observe(document.getElementById('map')); }
[100, 400, 1000, 2500].forEach(function (ms) { setTimeout(fixSize, ms); });

var pathLayer = L.layerGroup().addTo(map);
var stopLayer = L.layerGroup().addTo(map);
var carLayer = L.layerGroup().addTo(map);
var current = undefined;   // выбранный маршрут (id) или null — все
var headings = {};         // последнее известное направление каждой машины (по бортовому номеру)
var pathSegs = [];         // отрезки линии маршрута с направлением — запасной источник курса

/** Курс (0 — север, по часовой) от точки a к b; расстояние в метрах — приближённо, для города хватает. */
function bearing(aLat, aLon, bLat, bLon) {
  var k = Math.cos(aLat * Math.PI / 180);
  var dx = (bLon - aLon) * k, dy = bLat - aLat;
  return (Math.atan2(dx, dy) * 180 / Math.PI + 360) % 360;
}
function meters(aLat, aLon, bLat, bLon) {
  var k = Math.cos(aLat * Math.PI / 180);
  var dx = (bLon - aLon) * k * 111320, dy = (bLat - aLat) * 111320;
  return Math.sqrt(dx * dx + dy * dy);
}
/** Направление линии маршрута в ближайшем к машине месте (если машина рядом с линией). */
function pathHeading(lat, lon) {
  var best = null, bestD = 60;
  var k = Math.cos(lat * Math.PI / 180) * 111320;
  pathSegs.forEach(function (s) {
    var ax = (s.a[1] - lon) * k, ay = (s.a[0] - lat) * 111320;
    var bx = (s.b[1] - lon) * k, by = (s.b[0] - lat) * 111320;
    var vx = bx - ax, vy = by - ay, len = vx * vx + vy * vy;
    var t = len ? Math.max(0, Math.min(1, -(ax * vx + ay * vy) / len)) : 0;
    var px = ax + vx * t, py = ay + vy * t, d = Math.sqrt(px * px + py * py);
    if (d < bestD) { bestD = d; best = s.h; }
  });
  return best;
}
/**
 * Куда смотрит машина. У стоящей машины сайт присылает Dir = 0 («на север»), поэтому верим ему
 * только в движении; иначе — по сдвигу от прошлой точки, по запомненному курсу или по линии маршрута.
 */
function headingOf(key, r) {
  var lat = +r.X, lon = +r.Y, pLat = +r.pX, pLon = +r.pY, h = null;
  var dir = +r.Dir;
  if ((+r.speed || 0) > 2 && isFinite(dir) && r.Dir !== null && r.Dir !== '') h = dir;
  else if (pLat > 49.3 && pLat < 49.8 && meters(pLat, pLon, lat, lon) > 8) h = bearing(pLat, pLon, lat, lon);
  else if (headings[key] !== undefined) h = headings[key];
  else h = pathHeading(lat, lon);
  if (h !== null) headings[key] = h;
  return h;
}
var timer = null;
var generation = 0;        // защита от ответов для уже не выбранного маршрута
var routeBounds = null;
// Пока человек не двигал карту сам — держим весь маршрут в кадре (и после смены размера окна).
var autoFit = true;
map.on("dragstart", function () { autoFit = false; });

function status(text, kind) {
  var el = document.getElementById('status');
  el.className = 'chip glass ' + (kind || '');
  el.querySelector('span').textContent = text || '';
  el.style.display = text ? 'flex' : 'none';
}
function esc(s) {
  return String(s).replace(/[&<>"]/g, function (ch) {
    return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[ch];
  });
}
function hhmm(d) { return d.toTimeString().slice(0, 5); }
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
  if (row.color === 'green') return GREEN;
  if (row.color === 'blue') return BLUE;
  return '#64748b';
}
function fitAll(animate) {
  if (routeBounds) map.fitBounds(routeBounds, { padding: [40, 40], animate: animate });
  else map.setView([49.5883, 34.5514], 13, { animate: animate });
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
    var heading = headingOf(id + ':' + (r.CarName || r.CarId), r);
    var hasDir = heading !== null;
    var rot = Math.round(heading || 0);
    // «Стоит» — от машины нет свежего сигнала 2 минуты и дольше (на конечной, в депо, связь пропала).
    var silentSec = r.Timestamp ? Date.now() / 1000 - r.Timestamp : 0;
    var stopped = silentSec >= 120;
    var icon = L.divIcon({
      className: '',
      iconSize: [30, 30],
      iconAnchor: [15, 15],
      popupAnchor: [0, -14],
      html: '<div class="veh" style="--c:' + (stopped ? RED : colorOf(r)) + '">' +
            '<div class="dot"></div>' +
            (stopped || !hasDir ? '<div class="stop"></div>'
                                : '<div class="arr" style="transform:rotate(' + rot + 'deg)"></div>') +
            '<div class="tag">' + esc(num) + '</div></div>'
    });
    var board = String(r.CarName || '').split('_pt').join('');
    var when = r.Timestamp ? hhmmss(new Date(r.Timestamp * 1000)) : '';
    var popup = '<div class="p"><b>' + (kindOf(id) === 'trol' ? T.trol : T.bus) + ' ' + esc(num) + '</b>' +
      (board ? '<span>' + T.board + '</span> ' + esc(board) + '<br>' : '') +
      (stopped ? T.stopped + ' · ' + T.silent.replace('%d', Math.round(silentSec / 60)) : Math.round(+r.speed || 0) + ' ' + T.speed) +
      (when ? '<br><span>' + T.signal + '</span> ' + when : '') + '</div>';
    L.marker([+r.X, +r.Y], { icon: icon, zIndexOffset: 1000 }).addTo(carLayer).bindPopup(popup);
  });
  if (list.length) status(T.live + ' · ' + hhmm(new Date()), 'live'); else status(T.noCars, '');
}

/** Один маршрут: машины раз в 5 секунд, как на сайте. */
function pollRoute(id, gen) {
  getJson('routes/' + id + '.json?time=' + Date.now()).then(function (data) {
    if (gen !== generation) return;
    drawCars(validCars(data.rows).map(function (row) { return { id: id, row: row }; }));
  }).catch(function () {
    if (gen === generation) status(T.offline, 'err');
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
    if (gen === generation) status(T.offline, 'err');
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
    // Сначала подложка (обводка) под обоими направлениями, затем цветные линии сверху.
    runs.forEach(function (run) {
      L.polyline(run.pts, { color: CASE, weight: 10, opacity: 0.9, lineCap: 'round', lineJoin: 'round', interactive: false }).addTo(pathLayer);
    });
    runs.forEach(function (run) {
      L.polyline(run.pts, { color: run.dir === 'f' ? BLUE : GREEN, weight: 5, opacity: 1, lineCap: 'round', lineJoin: 'round', interactive: false }).addTo(pathLayer);
      all = all.concat(run.pts);
    });
    pathSegs = [];
    runs.forEach(function (run) {
      for (var i = 1; i < run.pts.length; i++) {
        var a = run.pts[i - 1], b = run.pts[i];
        pathSegs.push({ a: a, b: b, h: bearing(a[0], a[1], b[0], b[1]) });
      }
    });
    routeBounds = all.length ? L.latLngBounds(all) : null;
    fitAll(false);
  }).catch(function () {});
  getJson('stops.php?act=stops&id=' + encodeURIComponent(id)).then(function (stops) {
    if (gen !== generation) return;
    stopLayer.clearLayers();
    (stops || []).forEach(function (s) {
      L.circleMarker([+s.lat, +s.lng], { radius: 4, color: '#64748b', weight: 2, fillColor: STOP, fillOpacity: 1 })
        .addTo(stopLayer).bindPopup('<div class="p"><span>' + T.stop + '</span><b>' + esc(s.name) + '</b></div>');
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
  pathSegs = [];
  routeBounds = null;
  autoFit = true;
  status(T.loading, '');
  if (id) {
    drawPath(id, gen);
    pollRoute(id, gen);
    timer = setInterval(function () { pollRoute(id, gen); }, 5000);
  } else {
    fitAll(false);
    pollAll(gen);
    timer = setInterval(function () { pollAll(gen); }, 15000);
  }
};
</script>
</body></html>""".replace("__LABELS__", t).replace("__THEME__", if (dark) "dark" else "light")
}

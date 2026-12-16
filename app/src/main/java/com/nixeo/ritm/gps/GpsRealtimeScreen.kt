package com.nixeo.ritm.gps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nixeo.ritm.Chip
import com.nixeo.ritm.GlassCard
import com.nixeo.ritm.IconChip
import com.nixeo.ritm.LocalRitmColors
import com.nixeo.ritm.LocalRitmStrings
import com.nixeo.ritm.RitmIcon
import com.nixeo.ritm.RitmIconView
import com.nixeo.ritm.StatusPillBadge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private const val CENTER_LAT = 49.5885
private const val CENTER_LON = 34.5514
private const val BASE_SPAN_LAT = 0.14

private data class MapLandmark(val name: String, val lat: Double, val lon: Double)

private val POLTAVA_LANDMARKS = listOf(
    MapLandmark("Центр", 49.5882, 34.5514),
    MapLandmark("Алмазний", 49.5750, 34.5130),
    MapLandmark("Огнівка", 49.5665, 34.5050),
    MapLandmark("Браїлки", 49.5990, 34.5050),
    MapLandmark("Поділ", 49.5785, 34.5680),
    MapLandmark("Левада", 49.5710, 34.5640),
    MapLandmark("Південний в-л", 49.5780, 34.5815),
    MapLandmark("Київський в-л", 49.6050, 34.5280),
    MapLandmark("Розсошенці", 49.5480, 34.5170)
)

private val VORSKLA_RIVER = listOf(
    LatLng(49.622, 34.590),
    LatLng(49.605, 34.586),
    LatLng(49.588, 34.579),
    LatLng(49.574, 34.573),
    LatLng(49.558, 34.575),
    LatLng(49.540, 34.568)
)

private val MAJOR_ROADS = listOf(
    // Соборності -> Київське шосе
    listOf(LatLng(49.588, 34.551), LatLng(49.597, 34.534), LatLng(49.605, 34.510), LatLng(49.612, 34.480)),
    // Європейська -> Розсошенці
    listOf(LatLng(49.588, 34.551), LatLng(49.577, 34.534), LatLng(49.562, 34.521), LatLng(49.545, 34.515)),
    // Небесної Сотні -> Поділ -> Левада
    listOf(LatLng(49.588, 34.551), LatLng(49.580, 34.565), LatLng(49.570, 34.565)),
    // Великотирнівська (Огнівка -> Алмазний -> Браїлки)
    listOf(LatLng(49.565, 34.502), LatLng(49.576, 34.511), LatLng(49.596, 34.504), LatLng(49.606, 34.522))
)

/**
 * Экран живого транспорта Полтавы:
 * - интерактивная векторная карта с масштабом/панорамированием и ориентирами Полтавы
 * - карточка выбранного борта, фильтр и поиск
 * - режим сводки маршрутов (когда online.json отдаёт сводку по маршрутам)
 * - пауза опроса при сворачивании приложения
 */
@Composable
fun GpsRealtimeScreen(
    repo: GpsRealtimeRepository = remember { GpsRealtimeRepository(fetch = { GpsLiveApi.fetchOnline() }) },
    modifier: Modifier = Modifier
) {
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val state by repo.state.collectAsState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(repo, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            repo.run()
        }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    var modeTab by remember { mutableIntStateOf(0) } // 0 = карта, 1 = маршруты
    var onlyMoving by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCarId by remember { mutableStateOf<Int?>(null) }
    var followSelected by remember { mutableStateOf(false) }

    var zoom by remember { mutableFloatStateOf(1f) }
    var camLat by remember { mutableStateOf(CENTER_LAT) }
    var camLon by remember { mutableStateOf(CENTER_LON) }

    // Если API вернул только сводку маршрутов и 0 машин, предлагаем маршруты автоматически при первом ответе.
    var autoSwitchedToRoutes by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading, state.cars.size, state.routes.size) {
        if (!state.loading && !autoSwitchedToRoutes && state.cars.isEmpty() && state.routes.isNotEmpty()) {
            modeTab = 1
            autoSwitchedToRoutes = true
        }
    }

    val filteredCars = remember(state.cars, searchQuery, onlyMoving) {
        GpsOnlineParser.filterCars(state.cars, searchQuery, onlyMoving)
    }
    val filteredRoutes = remember(state.routes, searchQuery) {
        GpsOnlineParser.filterAndSortRoutes(state.routes, searchQuery)
    }
    val selectedCar = remember(state.cars, selectedCarId) {
        selectedCarId?.let { id -> state.cars.firstOrNull { it.carId == id } }
    }

    LaunchedEffect(selectedCar, followSelected) {
        if (followSelected && selectedCar != null) {
            camLat = selectedCar.position.lat
            camLon = selectedCar.position.lon
        }
    }

    val ageSec = state.updatedAtMs?.let { ((nowMs - it) / 1000).coerceAtLeast(0) }
    val routesOnlineTotal = remember(state.routes) { state.routes.sumOf { it.online } }

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (state.cars.isNotEmpty()) {
                            "${strings.transportTitle} · ${state.cars.size}"
                        } else {
                            strings.transportTitle
                        },
                        color = c.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            state.paused -> strings.transportPaused
                            state.error != null -> "${state.error}"
                            ageSec == null -> strings.transportLoading
                            state.routes.isNotEmpty() ->
                                "${ageSec}s · ${strings.transportOnlineRoutes(routesOnlineTotal)}"
                            else -> strings.transportSignalAge(ageSec)
                        },
                        color = if (state.error != null) c.danger else c.textSecondary,
                        fontSize = 12.sp
                    )
                }
                IconChip(
                    icon = if (state.paused) RitmIcon.PLAY else RitmIcon.PAUSE,
                    selected = state.paused,
                    onClick = { repo.setPaused(!state.paused) },
                    contentDescription = if (state.paused) strings.transportResume else strings.transportPause
                )
                Spacer(Modifier.width(6.dp))
                IconChip(
                    icon = RitmIcon.REFRESH,
                    selected = false,
                    spinning = state.loading,
                    onClick = { scope.launch { repo.refreshOnce() } },
                    contentDescription = strings.refreshAction
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(strings.transportTabMap, modeTab == 0, { modeTab = 0 }, Modifier.weight(1f))
                Chip(
                    text = if (state.routes.isNotEmpty()) "${strings.transportTabRoutes} (${state.routes.size})" else strings.transportTabRoutes,
                    selected = modeTab == 1,
                    onClick = { modeTab = 1 },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RitmIconView(RitmIcon.SEARCH, c.textSecondary, Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(strings.transportSearchHint, color = c.textSecondary, fontSize = 13.sp)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it.take(20) },
                            singleLine = true,
                            textStyle = TextStyle(color = c.textPrimary, fontSize = 13.sp),
                            cursorBrush = SolidColor(c.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (modeTab == 0) {
                    Chip(
                        text = if (onlyMoving) strings.transportFilterMoving else strings.transportFilterAll,
                        selected = onlyMoving,
                        onClick = { onlyMoving = !onlyMoving }
                    )
                }
            }
        }

        if (modeTab == 0) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (c.amoled) Color(0xFF06090F) else Color(0xFF0A172B))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(22.dp))
                    .clipToBounds()
            ) {
                VehicleMap(
                    cars = filteredCars,
                    selectedCarId = selectedCarId,
                    centerLat = camLat,
                    centerLon = camLon,
                    zoom = zoom,
                    accentColor = c.accent,
                    okColor = c.ok,
                    idleColor = c.textSecondary,
                    onTransform = { dLat, dLon, zoomMul ->
                        followSelected = false
                        val newZoom = (zoom * zoomMul).coerceIn(0.6f, 6f)
                        zoom = newZoom
                        camLat = (camLat + dLat).coerceIn(49.45, 49.70)
                        camLon = (camLon + dLon).coerceIn(34.40, 34.70)
                    },
                    onSelectCar = { car ->
                        selectedCarId = if (selectedCarId == car?.carId) null else car?.carId
                        if (selectedCarId == null) followSelected = false
                    }
                )

                if (filteredCars.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = if (state.loading) strings.transportLoading else strings.transportEmptyCars,
                            color = c.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MapControlButton(RitmIcon.PLUS) { zoom = (zoom * 1.35f).coerceIn(0.6f, 6f) }
                    MapControlButton(RitmIcon.MINUS) { zoom = (zoom / 1.35f).coerceIn(0.6f, 6f) }
                    MapControlButton(RitmIcon.CROSSHAIR) {
                        followSelected = false
                        zoom = 1f
                        camLat = CENTER_LAT
                        camLon = CENTER_LON
                    }
                }

                if (selectedCar != null) {
                    val age = ((nowMs / 1000L) - selectedCar.reportedAtEpochSec).coerceAtLeast(0L)
                    val headingText = GpsOnlineParser.compassLabel(selectedCar.headingDeg, strings.lang)
                    GlassCard(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(10.dp),
                        raised = true,
                        radius = 18.dp
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RitmIconView(RitmIcon.BUS, c.accent, Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = strings.transportBoardTitle(selectedCar.boardNumber),
                                    color = c.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = buildString {
                                        if (selectedCar.speedKmh > 2.0) {
                                            append(strings.transportMovingSpeed(selectedCar.speedKmh.roundToInt()))
                                        } else {
                                            append(strings.transportStopped)
                                        }
                                        if (headingText != null) append(" · $headingText")
                                    },
                                    color = if (selectedCar.speedKmh > 2.0) c.ok else c.textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Chip(
                                text = if (followSelected) strings.transportFollowing else strings.transportFollow,
                                selected = followSelected,
                                onClick = { followSelected = !followSelected }
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "✕",
                                color = c.textSecondary,
                                fontSize = 16.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedCarId = null
                                        followSelected = false
                                    }
                                    .padding(6.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.transportSignalAge(age),
                            color = c.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        } else {
            GlassCard(Modifier.weight(1f).fillMaxWidth()) {
                if (filteredRoutes.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (state.loading) strings.transportLoading else strings.transportEmptyRoutes,
                            color = c.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(filteredRoutes, key = { "${it.type}_${it.route}" }) { route ->
                            val kind = GpsOnlineParser.vehicleKindOf(route.type)
                            val kindLabel = GpsOnlineParser.vehicleKindLabel(kind, strings.lang)
                            val activeColor = if (route.online > 0) c.ok else c.textSecondary
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(c.accent.copy(alpha = 0.16f))
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(route.route, color = c.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(kindLabel, color = c.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                StatusPillBadge("${route.online}", activeColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapControlButton(icon: RitmIcon, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.65f))
            .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        RitmIconView(icon, c.textPrimary, Modifier.size(18.dp))
    }
}

@Composable
private fun VehicleMap(
    cars: List<GpsOnlineParser.Car>,
    selectedCarId: Int?,
    centerLat: Double,
    centerLon: Double,
    zoom: Float,
    accentColor: Color,
    okColor: Color,
    idleColor: Color,
    onTransform: (deltaLat: Double, deltaLon: Double, zoomFactor: Float) -> Unit,
    onSelectCar: (GpsOnlineParser.Car?) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val carLabelStyle = TextStyle(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    val landmarkStyle = TextStyle(color = Color(0xFF64748B), fontSize = 10.sp, fontWeight = FontWeight.Medium)
    val riverPath = remember { Path() }
    val roadPath = remember { Path() }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(centerLat, centerLon, zoom) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    val spanLat = BASE_SPAN_LAT / zoom
                    val pxPerLat = size.height / spanLat
                    val pxPerLon = pxPerLat * cos(Math.toRadians(centerLat))
                    val dLat = pan.y / pxPerLat
                    val dLon = -pan.x / pxPerLon
                    onTransform(dLat, dLon, gestureZoom)
                }
            }
            .pointerInput(cars, centerLat, centerLon, zoom) {
                detectTapGestures { tap ->
                    val spanLat = BASE_SPAN_LAT / zoom
                    val pxPerLat = size.height / spanLat
                    val pxPerLon = pxPerLat * cos(Math.toRadians(centerLat))
                    var best: GpsOnlineParser.Car? = null
                    var bestDist = 48f
                    for (car in cars) {
                        val sx = size.width / 2f + ((car.position.lon - centerLon) * pxPerLon).toFloat()
                        val sy = size.height / 2f + ((centerLat - car.position.lat) * pxPerLat).toFloat()
                        val d = hypot(tap.x - sx, tap.y - sy)
                        if (d < bestDist) {
                            bestDist = d
                            best = car
                        }
                    }
                    onSelectCar(best)
                }
            }
    ) {
        val spanLat = BASE_SPAN_LAT / zoom
        val pxPerLat = size.height / spanLat
        val pxPerLon = pxPerLat * cos(Math.toRadians(centerLat))

        fun toScreen(p: LatLng): Offset = Offset(
            x = size.width / 2f + ((p.lon - centerLon) * pxPerLon).toFloat(),
            y = size.height / 2f + ((centerLat - p.lat) * pxPerLat).toFloat()
        )

        // Ворскла (фоновая река)
        riverPath.rewind()
        VORSKLA_RIVER.forEachIndexed { i, pt ->
            val o = toScreen(pt)
            if (i == 0) riverPath.moveTo(o.x, o.y) else riverPath.lineTo(o.x, o.y)
        }
        drawPath(
            path = riverPath,
            color = Color(0xFF0EA5E9).copy(alpha = 0.16f),
            style = Stroke(width = (12f * zoom).coerceIn(8f, 30f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Главные магистрали Полтавы
        MAJOR_ROADS.forEach { road ->
            roadPath.rewind()
            road.forEachIndexed { i, pt ->
                val o = toScreen(pt)
                if (i == 0) roadPath.moveTo(o.x, o.y) else roadPath.lineTo(o.x, o.y)
            }
            drawPath(
                path = roadPath,
                color = Color.White.copy(alpha = 0.08f),
                style = Stroke(width = (3f * zoom).coerceIn(2f, 8f), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Ориентиры районов
        for (lm in POLTAVA_LANDMARKS) {
            val o = toScreen(LatLng(lm.lat, lm.lon))
            if (o.x < -80f || o.x > size.width + 80f || o.y < -40f || o.y > size.height + 40f) continue
            drawCircle(Color(0xFF475569).copy(alpha = 0.5f), radius = 3f, center = o)
            val measured = measurer.measure(lm.name, landmarkStyle)
            drawText(measured, topLeft = Offset(o.x + 6f, o.y - measured.size.height / 2f))
        }

        // Машины
        for (car in cars) {
            val o = toScreen(car.position)
            if (o.x < -30f || o.x > size.width + 30f || o.y < -30f || o.y > size.height + 30f) continue

            val isSelected = car.carId == selectedCarId
            val color = when {
                isSelected -> accentColor
                car.speedKmh > 2.0 -> okColor
                else -> idleColor
            }

            if (isSelected) {
                drawCircle(color = accentColor.copy(alpha = 0.28f), radius = 20f, center = o)
            }

            car.headingDeg?.let { h ->
                val rad = Math.toRadians(h)
                val tip = Offset(o.x + (sin(rad) * 16).toFloat(), o.y - (cos(rad) * 16).toFloat())
                drawLine(color = color, start = o, end = tip, strokeWidth = 3.5f, cap = StrokeCap.Round)
            }

            val r = if (isSelected) 9.5f else 7.5f
            drawCircle(color = color, radius = r, center = o)
            drawCircle(color = Color.Black, radius = r, center = o, style = Stroke(width = 1.6f))

            val label = measurer.measure(car.boardNumber, carLabelStyle)
            drawText(
                textLayoutResult = label,
                topLeft = Offset(o.x + r + 4f, o.y - label.size.height / 2f)
            )
        }
    }
}


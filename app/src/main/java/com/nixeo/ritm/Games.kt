package com.nixeo.ritm

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.random.Random

/** Рекорды мини-игр — только на телефоне. */
private class GameRecords(context: Context) {
    private val prefs = context.getSharedPreferences("ritm_games", Context.MODE_PRIVATE)
    fun get(key: String, default: Long) = prefs.getLong(key, default)
    fun set(key: String, v: Long) = prefs.edit().putLong(key, v).apply()
}

enum class MiniGame { CONNECT, CATCH, REACTION }

fun MiniGame?.title(lang: AppLanguage): String = when (this) {
    MiniGame.CONNECT -> lang.tr("Подключи", "Під'єднай")
    MiniGame.CATCH -> lang.tr("Поймай свет", "Злови світло")
    MiniGame.REACTION -> lang.tr("Реакция", "Реакція")
    null -> lang.tr("Игры", "Ігри")
}

/** Экран «Ігри»: список, а внутри — выбранная игра. Всё работает без интернета. */
@Composable
fun GamesScreen(game: MiniGame?, onOpen: (MiniGame?) -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val records = remember { GameRecords(context) }

    when (game) {
        MiniGame.CONNECT -> ConnectGame(records) { onOpen(null) }
        MiniGame.CATCH -> CatchLightGame(records) { onOpen(null) }
        MiniGame.REACTION -> ReactionGame(records) { onOpen(null) }
        null -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                lang.tr("Чтобы скоротать время без света. Работают без интернета.", "Щоб скоротати час без світла. Працюють без інтернету."),
                color = c.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp)
            )
            GameRow(
                RitmIcon.BULB, Color(0xFFF59E0B),
                lang.tr("Подключи", "Під'єднай"),
                lang.tr("Поверните провода, чтобы свет дошёл до всех домов", "Поверніть дроти, щоб світло дійшло до всіх будинків"),
                lang.tr("Пройдено уровней: ", "Пройдено рівнів: ") + records.get("connect_levels", 0)
            ) { onOpen(MiniGame.CONNECT) }
            GameRow(
                RitmIcon.STAR, Color(0xFF22C55E),
                lang.tr("Поймай свет", "Злови світло"),
                lang.tr("Жмите на лампочки, пока не погасли", "Тисніть на лампочки, поки не згасли"),
                lang.tr("Рекорд: ", "Рекорд: ") + records.get("catch_best", 0)
            ) { onOpen(MiniGame.CATCH) }
            GameRow(
                RitmIcon.CLOCK, Color(0xFFEF4444),
                lang.tr("Реакция", "Реакція"),
                lang.tr("Жмите, как только загорится зелёный", "Тисніть, щойно засвітиться зелене"),
                records.get("reaction_best", 0).let {
                    if (it > 0) lang.tr("Рекорд: $it мс", "Рекорд: $it мс") else lang.tr("Рекорда ещё нет", "Рекорду ще немає")
                }
            ) { onOpen(MiniGame.REACTION) }
        }
    }
}

@Composable
private fun GameRow(icon: RitmIcon, tint: Color, title: String, subtitle: String, record: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth()
            .livePress(shape, onClick, glow = tint, glowAlpha = 0.2f)
            .background(ritmTint(0.06f))
            .border(1.dp, ritmTint(0.12f), shape)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(52.dp).background(tint.copy(alpha = 0.16f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            RitmIconView(icon, tint, Modifier.size(28.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = c.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(4.dp))
            Text(record, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(18.dp).rotate(-90f))
    }
}


/** Строка счёта над полем (название игры и «Назад» — в шапке экрана). */
@Composable
private fun GameTopBar(@Suppress("UNUSED_PARAMETER") title: String, score: String, @Suppress("UNUSED_PARAMETER") onBack: () -> Unit) {
    val c = LocalRitmColors.current
    if (score.isBlank()) return
    Text(score, color = c.textSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), textAlign = TextAlign.Center)
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit) {
    LiveButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ───────────────────────── Реакція ─────────────────────────

private enum class ReactState { IDLE, WAIT, GO, RESULT, EARLY }

@Composable
private fun ReactionGame(records: GameRecords, onBack: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val haptic = LocalHapticFeedback.current
    var state by remember { mutableStateOf(ReactState.IDLE) }
    var goAt by remember { mutableLongStateOf(0L) }
    var result by remember { mutableLongStateOf(0L) }
    var best by remember { mutableLongStateOf(records.get("reaction_best", 0)) }
    var round by remember { mutableIntStateOf(0) }

    LaunchedEffect(state, round) {
        if (state == ReactState.WAIT) {
            delay(Random.nextLong(1500, 4500))
            goAt = System.nanoTime()
            state = ReactState.GO
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val bg = when (state) {
        ReactState.WAIT -> c.danger
        ReactState.GO -> c.ok
        ReactState.EARLY -> c.warning
        else -> c.accent
    }
    val (big, small) = when (state) {
        ReactState.IDLE -> lang.tr("Нажмите, чтобы начать", "Натисніть, щоб почати") to
            lang.tr("Когда экран станет зелёным — жмите как можно быстрее", "Коли екран стане зеленим — тисніть якнайшвидше")
        ReactState.WAIT -> lang.tr("Света нет…", "Світла немає…") to lang.tr("Ждите зелёного", "Чекайте зеленого")
        ReactState.GO -> lang.tr("Свет есть! Жмите!", "Світло є! Тисніть!") to ""
        ReactState.RESULT -> "$result мс" to (
            if (result == best) lang.tr("Новый рекорд! Нажмите, чтобы ещё раз", "Новий рекорд! Натисніть, щоб ще раз")
            else lang.tr("Рекорд: $best мс. Нажмите, чтобы ещё раз", "Рекорд: $best мс. Натисніть, щоб ще раз"))
        ReactState.EARLY -> lang.tr("Рано!", "Зарано!") to lang.tr("Дождитесь зелёного. Нажмите, чтобы ещё раз", "Дочекайтеся зеленого. Натисніть, щоб ще раз")
    }

    Column(Modifier.fillMaxSize()) {
        GameTopBar(lang.tr("Реакция", "Реакція"), if (best > 0) "🏆 $best мс" else "", onBack)
        Box(
            Modifier.fillMaxWidth().weight(1f)
                .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.95f), bg.copy(alpha = 0.7f))), RoundedCornerShape(28.dp))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        when (state) {
                            ReactState.IDLE, ReactState.RESULT, ReactState.EARLY -> { state = ReactState.WAIT; round++ }
                            ReactState.WAIT -> state = ReactState.EARLY
                            ReactState.GO -> {
                                result = (System.nanoTime() - goAt) / 1_000_000
                                if (best == 0L || result < best) { best = result; records.set("reaction_best", result) }
                                state = ReactState.RESULT
                            }
                        }
                    })
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text(big, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                if (small.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(small, color = Color.White.copy(alpha = 0.9f), fontSize = 16.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

// ───────────────────────── Злови світло ─────────────────────────

private class Bulb(val id: Int, val x: Float, val y: Float, val born: Long, val life: Long)

@Composable
private fun CatchLightGame(records: GameRecords, onBack: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val haptic = LocalHapticFeedback.current
    val bulbs = remember { mutableStateListOf<Bulb>() }
    var running by remember { mutableStateOf(false) }
    var over by remember { mutableStateOf(false) }
    var score by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(3) }
    var now by remember { mutableLongStateOf(0L) }
    var best by remember { mutableLongStateOf(records.get("catch_best", 0)) }
    var game by remember { mutableIntStateOf(0) }

    LaunchedEffect(running, game) {
        if (!running) return@LaunchedEffect
        var nextId = 0
        var nextSpawn = 0L
        val start = android.os.SystemClock.uptimeMillis()
        while (running) {
            withFrameMillis { }
            val t = android.os.SystemClock.uptimeMillis() - start
            now = t
            // Темп растёт: лампочки появляются чаще и гаснут быстрее.
            val level = (score / 8).coerceAtMost(10)
            if (t >= nextSpawn) {
                val life = (1700L - level * 110L).coerceAtLeast(600L)
                bulbs += Bulb(nextId++, Random.nextFloat() * 0.8f + 0.1f, Random.nextFloat() * 0.8f + 0.1f, t, life)
                nextSpawn = t + (900L - level * 65L).coerceAtLeast(320L)
            }
            val expired = bulbs.filter { t - it.born > it.life }
            if (expired.isNotEmpty()) {
                bulbs.removeAll(expired)
                lives -= expired.size
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                if (lives <= 0) {
                    lives = 0
                    running = false
                    over = true
                    bulbs.clear()
                    if (score > best) { best = score.toLong(); records.set("catch_best", best) }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        GameTopBar(lang.tr("Поймай свет", "Злови світло"), "★ $score  " + "♥".repeat(lives.coerceAtLeast(0)), onBack)
        Box(
            Modifier.fillMaxWidth().weight(1f)
                .background(Color(0xFF070B14), RoundedCornerShape(28.dp))
                .pointerInput(running) {
                    detectTapGestures(onPress = { p ->
                        if (!running) return@detectTapGestures
                        val w = size.width.toFloat(); val h = size.height.toFloat()
                        val r = minOf(w, h) * 0.09f
                        val hit = bulbs.lastOrNull { hypot(it.x * w - p.x, it.y * h - p.y) < r * 1.5f }
                        if (hit != null) {
                            bulbs.remove(hit)
                            score++
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    })
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = minOf(size.width, size.height) * 0.09f
                bulbs.forEach { b ->
                    val left = 1f - ((now - b.born).toFloat() / b.life).coerceIn(0f, 1f)
                    drawBulb(Offset(b.x * size.width, b.y * size.height), r, left)
                }
            }
            if (!running) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
                    Text(
                        if (over) lang.tr("Свет погас!", "Світло згасло!") else lang.tr("Поймай свет", "Злови світло"),
                        color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (over) lang.tr("Поймано: $score · рекорд: $best", "Спіймано: $score · рекорд: $best")
                        else lang.tr("Жмите на лампочки, пока они не погасли. Пропустили три — игра окончена.", "Тисніть на лампочки, поки вони не згасли. Пропустили три — гру закінчено."),
                        color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(18.dp))
                    BigButton(if (over) lang.tr("Ещё раз", "Ще раз") else lang.tr("Начать", "Почати")) {
                        score = 0; lives = 3; over = false; bulbs.clear(); game++; running = true
                    }
                }
            }
        }
    }
}

/** Лампочка: свечение и колба, тускнеет по мере того, как истекает время. */
private fun DrawScope.drawBulb(center: Offset, r: Float, left: Float) {
    val glow = Color(0xFFFFD54F)
    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.55f * left), Color.Transparent), center, r * 2.2f), r * 2.2f, center)
    drawCircle(glow.copy(alpha = 0.35f + 0.65f * left), r, center)
    drawCircle(Color.White.copy(alpha = 0.5f * left), r * 0.35f, center + Offset(-r * 0.3f, -r * 0.3f))
    // Цоколь.
    drawRoundRect(Color(0xFF9CA3AF), Offset(center.x - r * 0.45f, center.y + r * 0.85f), Size(r * 0.9f, r * 0.5f), CornerRadius(r * 0.15f))
    // Кольцо таймера.
    drawArc(Color.White.copy(alpha = 0.7f), -90f, 360f * left, false, center - Offset(r * 1.25f, r * 1.25f),
        Size(r * 2.5f, r * 2.5f), style = Stroke(width = r * 0.12f, cap = StrokeCap.Round))
}

// ───────────────────────── Під'єднай ─────────────────────────

private const val N = 1; private const val E = 2; private const val S = 4; private const val W = 8

internal fun rotateCw(m: Int) = ((m shl 1) or (m shr 3)) and 15

internal class ConnectLevel(val size: Int, val tiles: IntArray, val source: Int) {
    val houses: Set<Int> = tiles.indices.filter { it != source && Integer.bitCount(tiles[it]) == 1 }.toSet()

    fun powered(): Set<Int> {
        val seen = HashSet<Int>(); val stack = ArrayDeque<Int>()
        stack.add(source); seen.add(source)
        while (stack.isNotEmpty()) {
            val i = stack.removeLast(); val x = i % size; val y = i / size; val m = tiles[i]
            fun go(dir: Int, nx: Int, ny: Int, back: Int) {
                if (m and dir == 0 || nx !in 0 until size || ny !in 0 until size) return
                val j = ny * size + nx
                if (tiles[j] and back != 0 && seen.add(j)) stack.add(j)
            }
            go(N, x, y - 1, S); go(E, x + 1, y, W); go(S, x, y + 1, N); go(W, x - 1, y, E)
        }
        return seen
    }

    companion object {
        /** Случайное дерево проводов из центра, затем каждую клетку поворачиваем наугад. */
        fun generate(size: Int, rnd: Random = Random.Default): ConnectLevel {
            val tiles = IntArray(size * size)
            val source = (size / 2) * size + size / 2
            val visited = BooleanArray(size * size)
            val stack = ArrayDeque<Int>()
            visited[source] = true; stack.add(source)
            while (stack.isNotEmpty()) {
                val i = stack.last(); val x = i % size; val y = i / size
                val options = listOf(
                    Triple(N, S, Pair(x, y - 1)), Triple(E, W, Pair(x + 1, y)),
                    Triple(S, N, Pair(x, y + 1)), Triple(W, E, Pair(x - 1, y))
                ).filter { (_, _, p) -> p.first in 0 until size && p.second in 0 until size && !visited[p.second * size + p.first] }
                // Не даём одной клетке больше трёх выходов — иначе крестики ничего не решают.
                if (options.isEmpty() || Integer.bitCount(tiles[i]) >= 3) { stack.removeLast(); continue }
                val (dir, back, p) = options[rnd.nextInt(options.size)]
                val j = p.second * size + p.first
                tiles[i] = tiles[i] or dir; tiles[j] = tiles[j] or back
                visited[j] = true; stack.add(j)
            }
            // Клетки, до которых не дотянулись из-за ограничения, подключаем к любому соседу.
            for (i in tiles.indices) if (!visited[i]) {
                val x = i % size; val y = i / size
                listOf(Triple(N, S, y - 1 to x), Triple(S, N, y + 1 to x), Triple(W, E, y to x - 1), Triple(E, W, y to x + 1))
                    .firstOrNull { (_, _, p) -> p.first in 0 until size && p.second in 0 until size && visited[p.first * size + p.second] }
                    ?.let { (dir, back, p) -> tiles[i] = tiles[i] or dir; tiles[p.first * size + p.second] = tiles[p.first * size + p.second] or back; visited[i] = true }
            }
            val level = ConnectLevel(size, tiles, source)
            do {
                for (i in tiles.indices) repeat(rnd.nextInt(4)) { tiles[i] = rotateCw(tiles[i]) }
            } while (level.powered().size == tiles.size)
            return level
        }
    }
}

@Composable
private fun ConnectGame(records: GameRecords, onBack: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val haptic = LocalHapticFeedback.current
    var solved by remember { mutableLongStateOf(records.get("connect_levels", 0)) }
    val gridSize = (4 + (solved / 3).toInt()).coerceAtMost(7)
    var level by remember(solved) { mutableStateOf(ConnectLevel.generate(gridSize)) }
    var tick by remember { mutableIntStateOf(0) }
    var moves by remember(level) { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") tick
    val powered = remember(level, tick) { level.powered() }
    val won = powered.size == level.tiles.size
    val litHouses = level.houses.count { it in powered }

    val wireOff = c.textSecondary.copy(alpha = 0.55f)
    val wireOn = Color(0xFFFFC94D)

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        GameTopBar(
            lang.tr("Подключи", "Під'єднай"),
            lang.tr("Уровень ${solved + 1}", "Рівень ${solved + 1}"),
            onBack
        )
        Text(
            if (won) lang.tr("Свет есть во всех домах!", "Світло є в усіх будинках!")
            else lang.tr("Дома со светом: $litHouses из ${level.houses.size} · ходов: $moves", "Будинки зі світлом: $litHouses з ${level.houses.size} · ходів: $moves"),
            color = if (won) c.ok else c.textSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .background(Color(0xFF0A1220), RoundedCornerShape(24.dp))
                .padding(8.dp)
                .pointerInput(level, won) {
                    detectTapGestures { p ->
                        if (won) return@detectTapGestures
                        val cell = size.width / level.size.toFloat()
                        val x = (p.x / cell).toInt(); val y = (p.y / cell).toInt()
                        if (x in 0 until level.size && y in 0 until level.size) {
                            val i = y * level.size + x
                            level.tiles[i] = rotateCw(level.tiles[i])
                            moves++; tick++
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (level.powered().size == level.tiles.size) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val n = level.size
                val cell = size.width / n
                for (i in level.tiles.indices) {
                    val cx = (i % n + 0.5f) * cell; val cy = (i / n + 0.5f) * cell
                    val center = Offset(cx, cy)
                    val on = i in powered
                    val col = if (on) wireOn else wireOff
                    val m = level.tiles[i]
                    drawRoundRect(Color.White.copy(alpha = 0.04f), Offset(cx - cell * 0.46f, cy - cell * 0.46f),
                        Size(cell * 0.92f, cell * 0.92f), CornerRadius(cell * 0.18f))
                    val sw = cell * 0.13f
                    val half = cell / 2
                    if (m and N != 0) drawLine(col, center, Offset(cx, cy - half), sw, StrokeCap.Round)
                    if (m and E != 0) drawLine(col, center, Offset(cx + half, cy), sw, StrokeCap.Round)
                    if (m and S != 0) drawLine(col, center, Offset(cx, cy + half), sw, StrokeCap.Round)
                    if (m and W != 0) drawLine(col, center, Offset(cx - half, cy), sw, StrokeCap.Round)
                    when {
                        i == level.source -> drawStation(center, cell)
                        i in level.houses -> drawHouse(center, cell, on, c.textSecondary)
                        else -> drawCircle(col, sw * 0.75f, center)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (won) {
            BigButton(lang.tr("Следующий уровень", "Наступний рівень")) {
                solved += 1
                records.set("connect_levels", solved)
            }
        } else {
            Text(
                lang.tr("Нажмите на клетку, чтобы повернуть провод", "Натисніть на клітинку, щоб повернути дріт"),
                color = c.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            LiveOutlinedButton(onClick = { level = ConnectLevel.generate(gridSize) }) {
                Text(lang.tr("Другая схема", "Інша схема"), color = c.accent, fontSize = 15.sp)
            }
        }
    }
}

private fun DrawScope.drawStation(center: Offset, cell: Float) {
    val r = cell * 0.3f
    drawCircle(Color(0xFFFFC94D), r, center)
    val bolt = Path().apply {
        moveTo(center.x + r * 0.15f, center.y - r * 0.75f)
        lineTo(center.x - r * 0.4f, center.y + r * 0.1f)
        lineTo(center.x - r * 0.02f, center.y + r * 0.1f)
        lineTo(center.x - r * 0.15f, center.y + r * 0.75f)
        lineTo(center.x + r * 0.4f, center.y - r * 0.1f)
        lineTo(center.x + r * 0.02f, center.y - r * 0.1f)
        close()
    }
    drawPath(bolt, Color(0xFF1F2937))
}

private fun DrawScope.drawHouse(center: Offset, cell: Float, lit: Boolean, dim: Color) {
    val w = cell * 0.46f; val h = cell * 0.34f
    val body = if (lit) Color(0xFFFFE08A) else Color(0xFF1F2937)
    val edge = if (lit) Color(0xFFFFC94D) else dim
    if (lit) drawCircle(Brush.radialGradient(listOf(Color(0x66FFC94D), Color.Transparent), center, cell * 0.55f), cell * 0.55f, center)
    val left = center.x - w / 2; val top = center.y - h * 0.15f
    drawRect(body, Offset(left, top), Size(w, h))
    drawRect(edge, Offset(left, top), Size(w, h), style = Stroke(cell * 0.04f))
    val roof = Path().apply {
        moveTo(left - w * 0.12f, top); lineTo(center.x, top - h * 0.75f); lineTo(left + w * 1.12f, top); close()
    }
    drawPath(roof, edge)
    // Окно.
    drawRect(if (lit) Color(0xFFFFF7D6) else dim.copy(alpha = 0.4f), Offset(center.x - w * 0.14f, top + h * 0.25f), Size(w * 0.28f, h * 0.35f))
}

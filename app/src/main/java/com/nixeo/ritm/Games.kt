package com.nixeo.ritm

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.drawscope.rotate as drawRotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Рекорды и выбранная сложность мини-игр — только на телефоне. */
private class GameRecords(context: Context) {
    private val prefs = context.getSharedPreferences("ritm_games", Context.MODE_PRIVATE)
    fun get(key: String, default: Long) = prefs.getLong(key, default)
    fun set(key: String, v: Long) = prefs.edit().putLong(key, v).apply()
    fun difficulty(game: MiniGame): Difficulty =
        Difficulty.entries.getOrNull(prefs.getInt("diff_${game.name}", 1)) ?: Difficulty.NORMAL
    fun setDifficulty(game: MiniGame, d: Difficulty) = prefs.edit().putInt("diff_${game.name}", d.ordinal).apply()
}

enum class MiniGame { CONNECT, CATCH, REACTION }

enum class Difficulty { EASY, NORMAL, HARD }

private fun Difficulty.label(lang: AppLanguage) = when (this) {
    Difficulty.EASY -> lang.tr("Легко", "Легко", "Easy")
    Difficulty.NORMAL -> lang.tr("Нормально", "Нормально", "Medium")
    Difficulty.HARD -> lang.tr("Сложно", "Складно", "Hard")
}

private fun Difficulty.key() = name.lowercase()

fun MiniGame?.title(lang: AppLanguage): String = when (this) {
    MiniGame.CONNECT -> lang.tr("Подключи", "Під'єднай", "Connect")
    MiniGame.CATCH -> lang.tr("Поймай свет", "Злови світло", "Catch the light")
    MiniGame.REACTION -> lang.tr("Реакция", "Реакція", "Reaction")
    null -> lang.tr("Игры", "Ігри", "Games")
}

private val ConnectTint = Color(0xFFF59E0B)
private val CatchTint = Color(0xFF22C55E)
private val ReactionTint = Color(0xFFEF4444)
private val Night = Brush.verticalGradient(listOf(Color(0xFF0B1730), Color(0xFF060A16)))

/** Экран «Ігри»: список, а внутри — выбранная игра. Всё работает без интернета. */
@Composable
fun GamesScreen(game: MiniGame?, onOpen: (MiniGame?) -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val records = remember { GameRecords(context) }

    when (game) {
        MiniGame.CONNECT -> ConnectGame(records)
        MiniGame.CATCH -> CatchLightGame(records)
        MiniGame.REACTION -> ReactionGame(records)
        null -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                lang.tr("Чтобы скоротать время без света. Работают без интернета.", "Щоб скоротати час без світла. Працюють без інтернету.", "To pass the time without power. They work offline."),
                color = c.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 6.dp)
            )
            val dc = records.difficulty(MiniGame.CONNECT)
            GameRow(
                MiniGame.CONNECT, ConnectTint,
                lang.tr("Поверните провода, чтобы свет дошёл до всех домов", "Поверніть дроти, щоб світло дійшло до всіх будинків", "Turn the wires so the power reaches every house"),
                dc.label(lang) + " · " + lang.tr("уровней: ", "рівнів: ", "levels: ") + connectSolved(records, dc)
            ) { onOpen(MiniGame.CONNECT) }
            val dl = records.difficulty(MiniGame.CATCH)
            GameRow(
                MiniGame.CATCH, CatchTint,
                lang.tr("Жмите на лампочки, пока не погасли", "Тисніть на лампочки, поки не згасли", "Tap the bulbs before they go out"),
                dl.label(lang) + " · " + lang.tr("рекорд: ", "рекорд: ", "record: ") + records.get("catch_best_${dl.key()}", 0)
            ) { onOpen(MiniGame.CATCH) }
            val dr = records.difficulty(MiniGame.REACTION)
            GameRow(
                MiniGame.REACTION, ReactionTint,
                lang.tr("Жмите, как только загорится зелёный", "Тисніть, щойно засвітиться зелене", "Tap as soon as it turns green"),
                dr.label(lang) + " · " + records.get("reaction_best_${dr.key()}", 0).let {
                    if (it > 0) lang.tr("рекорд: $it мс", "рекорд: $it мс", "record: $it ms") else lang.tr("рекорда ещё нет", "рекорду ще немає", "no record yet")
                }
            ) { onOpen(MiniGame.REACTION) }
        }
    }
}

private fun connectSolved(records: GameRecords, d: Difficulty): Long =
    records.get("connect_levels_${d.key()}", if (d == Difficulty.NORMAL) records.get("connect_levels", 0) else 0)

/** Карточка игры в списке: живая картинка, название, описание и рекорд на выбранной сложности. */
@Composable
private fun GameRow(game: MiniGame, tint: Color, subtitle: String, record: String, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth()
            .livePress(shape, onClick, glow = tint, glowAlpha = 0.22f)
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.16f), ritmTint(0.04f))))
            .border(1.dp, tint.copy(alpha = 0.28f), shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(76.dp).background(Night, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(56.dp)) {
                when (game) {
                    MiniGame.CONNECT -> {
                        val s = size.width
                        val wire = Color(0xFFFFC94D)
                        drawLine(wire, Offset(s * 0.5f, s * 0.5f), Offset(s * 0.12f, s * 0.5f), s * 0.09f, StrokeCap.Round)
                        drawLine(wire, Offset(s * 0.5f, s * 0.5f), Offset(s * 0.5f, s * 0.1f), s * 0.09f, StrokeCap.Round)
                        drawLine(Color(0x66FFFFFF), Offset(s * 0.5f, s * 0.5f), Offset(s * 0.9f, s * 0.5f), s * 0.09f, StrokeCap.Round)
                        drawStation(Offset(s * 0.5f, s * 0.5f), s * 0.6f)
                        drawHouse(Offset(s * 0.16f, s * 0.2f), s * 0.42f, true, Color.Gray)
                    }
                    MiniGame.CATCH -> {
                        drawBulb(Offset(size.width * 0.5f, size.height * 0.45f), size.width * 0.24f, 0.75f, false)
                    }
                    MiniGame.REACTION -> {
                        val r = size.width * 0.36f
                        drawCircle(Brush.radialGradient(listOf(CatchTint.copy(alpha = 0.6f), Color.Transparent), center, r * 1.5f), r * 1.5f)
                        drawCircle(CatchTint, r)
                        drawCircle(Color.White.copy(alpha = 0.35f), r * 0.35f, center + Offset(-r * 0.3f, -r * 0.3f))
                    }
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(game.title(lang), color = c.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = c.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text(record, color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(18.dp).rotate(-90f))
    }
}

/** Переключатель сложности: три пилюли, выбранная залита цветом игры. */
@Composable
private fun DifficultyPicker(value: Difficulty, tint: Color, enabled: Boolean, onChange: (Difficulty) -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Row(
        Modifier.fillMaxWidth().background(ritmTint(0.07f), CircleShape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Difficulty.entries.forEach { d ->
            val selected = d == value
            Box(
                Modifier.weight(1f).height(38.dp)
                    .then(if (enabled && !selected) Modifier.livePress(CircleShape, { onChange(d) }, glow = tint, glowAlpha = 0.18f, rim = false) else Modifier)
                    .background(if (selected) tint else Color.Transparent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    d.label(lang),
                    color = when {
                        selected -> Color.White
                        enabled -> c.textPrimary
                        else -> c.textSecondary.copy(alpha = 0.5f)
                    },
                    fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

/** Пилюля со счётом: подпись сверху, значение крупно. */
@Composable
private fun StatPill(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    val c = LocalRitmColors.current
    Column(
        modifier.background(tint.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = c.textSecondary, fontSize = 12.sp)
        Text(value, color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun StatRow(vararg stats: Pair<String, String>, tint: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        stats.forEach { (l, v) -> StatPill(l, v, tint, Modifier.weight(1f)) }
    }
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit) {
    LiveButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ───────────────────────── Реакція ─────────────────────────

private enum class ReactState { IDLE, WAIT, DECOY, GO, ROUND_DONE, RESULT, EARLY }

private class ReactionRules(val rounds: Int, val minDelay: Long, val maxDelay: Long, val decoys: Boolean)

private fun Difficulty.reactionRules() = when (this) {
    Difficulty.EASY -> ReactionRules(1, 1500, 3000, false)
    Difficulty.NORMAL -> ReactionRules(3, 1500, 4500, false)
    Difficulty.HARD -> ReactionRules(5, 2000, 5000, true)
}

@Composable
private fun ReactionGame(records: GameRecords) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val haptic = LocalHapticFeedback.current
    var difficulty by remember { mutableStateOf(records.difficulty(MiniGame.REACTION)) }
    val rules = difficulty.reactionRules()
    var state by remember { mutableStateOf(ReactState.IDLE) }
    var waitKey by remember { mutableIntStateOf(0) }
    var goAt by remember { mutableLongStateOf(0L) }
    val results = remember { mutableStateListOf<Long>() }
    var best by remember(difficulty) { mutableLongStateOf(records.get("reaction_best_${difficulty.key()}", 0)) }
    var average by remember { mutableLongStateOf(0L) }

    LaunchedEffect(waitKey) {
        if (state != ReactState.WAIT) return@LaunchedEffect
        val total = Random.nextLong(rules.minDelay, rules.maxDelay)
        if (rules.decoys && Random.nextBoolean()) {
            // Ложная жёлтая вспышка: нажать на неё — «Зарано!».
            delay(total / 2)
            if (state != ReactState.WAIT) return@LaunchedEffect
            state = ReactState.DECOY
            delay(450)
            if (state != ReactState.DECOY) return@LaunchedEffect
            state = ReactState.WAIT
            delay(total / 2)
        } else delay(total)
        if (state != ReactState.WAIT) return@LaunchedEffect
        goAt = System.nanoTime()
        state = ReactState.GO
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val inProgress = state != ReactState.IDLE && state != ReactState.RESULT
    val lamp = when (state) {
        ReactState.WAIT -> c.danger
        ReactState.DECOY -> Color(0xFFFACC15)
        ReactState.GO -> c.ok
        ReactState.EARLY -> c.warning
        else -> c.accent
    }
    val roundNo = (results.size + 1).coerceAtMost(rules.rounds)
    val (big, small) = when (state) {
        ReactState.IDLE -> lang.tr("Нажмите, чтобы начать", "Натисніть, щоб почати", "Tap to start") to
            (if (rules.rounds == 1) lang.tr("Когда лампа станет зелёной — жмите", "Коли лампа стане зеленою — тисніть", "Tap when the lamp turns green")
            else lang.tr("${rules.rounds} раунда, считается среднее время", "${rules.rounds} раунди, рахується середній час", "${rules.rounds} rounds, the average time counts") +
                (if (rules.decoys) lang.tr(". Жёлтое — обман, не жмите!", ". Жовте — обман, не тисніть!", ". Yellow is a trick, don't tap!") else ""))
        ReactState.WAIT -> lang.tr("Света нет…", "Світла немає…", "The power is off…") to lang.tr("Раунд $roundNo из ${rules.rounds}", "Раунд $roundNo з ${rules.rounds}", "Round $roundNo of ${rules.rounds}")
        ReactState.DECOY -> lang.tr("Не то!", "Не те!", "Wrong one!") to lang.tr("Ждите зелёного", "Чекайте зеленого", "Wait for green")
        ReactState.GO -> lang.tr("Жмите!", "Тисніть!", "Tap!") to ""
        ReactState.ROUND_DONE -> lang.units("${results.last()} мс") to lang.tr("Нажмите — следующий раунд", "Натисніть — наступний раунд", "Tap for the next round")
        ReactState.RESULT -> lang.units("$average мс") to (
            (if (average == best) lang.tr("Новый рекорд! ", "Новий рекорд! ", "New record! ") else lang.tr("Рекорд: $best мс. ", "Рекорд: $best мс. ", "Record: $best ms. ")) +
                lang.tr("Нажмите, чтобы ещё раз", "Натисніть, щоб ще раз", "Tap to play again"))
        ReactState.EARLY -> lang.tr("Рано!", "Зарано!", "Too early!") to lang.tr("Нажмите и попробуйте этот раунд снова", "Натисніть і спробуйте цей раунд знову", "Tap to try this round again")
    }

    val pulse = rememberInfiniteTransition(label = "lamp").animateFloat(
        0.92f, 1.06f, infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse"
    )

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DifficultyPicker(difficulty, ReactionTint, enabled = !inProgress) {
            difficulty = it; records.setDifficulty(MiniGame.REACTION, it); results.clear(); state = ReactState.IDLE
        }
        StatRow(
            lang.tr("Раунд", "Раунд", "Round") to "${results.size}/${rules.rounds}",
            lang.tr("Последний", "Останній", "Last") to (results.lastOrNull()?.let { lang.units("$it мс") } ?: "—"),
            lang.tr("Рекорд", "Рекорд", "Record") to (if (best > 0) lang.units("$best мс") else "—"),
            tint = ReactionTint
        )
        Box(
            Modifier.fillMaxWidth().weight(1f)
                .background(Night, RoundedCornerShape(28.dp))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        when (state) {
                            ReactState.IDLE, ReactState.RESULT -> { results.clear(); state = ReactState.WAIT; waitKey++ }
                            ReactState.EARLY, ReactState.ROUND_DONE -> { state = ReactState.WAIT; waitKey++ }
                            ReactState.WAIT, ReactState.DECOY -> { state = ReactState.EARLY; waitKey++ }
                            ReactState.GO -> {
                                val ms = (System.nanoTime() - goAt) / 1_000_000
                                results += ms
                                if (results.size >= rules.rounds) {
                                    average = results.sum() / results.size
                                    if (best == 0L || average < best) { best = average; records.set("reaction_best_${difficulty.key()}", average) }
                                    state = ReactState.RESULT
                                } else state = ReactState.ROUND_DONE
                            }
                        }
                    })
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                val scale = if (state == ReactState.GO) pulse.value else 1f
                Canvas(Modifier.size(180.dp)) {
                    val r = size.minDimension * 0.32f * scale
                    drawCircle(Brush.radialGradient(listOf(lamp.copy(alpha = 0.55f), Color.Transparent), center, r * 2.2f), r * 2.2f)
                    drawCircle(lamp, r)
                    drawCircle(Color.White.copy(alpha = 0.32f), r * 0.32f, center + Offset(-r * 0.32f, -r * 0.32f))
                }
                Spacer(Modifier.height(8.dp))
                Text(big, color = Color.White, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                if (small.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(small, color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, textAlign = TextAlign.Center)
                }
                if (results.isNotEmpty() && rules.rounds > 1) {
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        results.forEach {
                            Text("$it", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.background(Color.White.copy(alpha = 0.12f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── Злови світло ─────────────────────────

private class Bulb(val x: Float, val y: Float, val born: Long, val life: Long, val broken: Boolean)
private class Pop(val x: Float, val y: Float, val at: Long, val good: Boolean)

private class CatchRules(val lives: Int, val lifeStart: Long, val lifeMin: Long, val spawnStart: Long, val spawnMin: Long, val brokenChance: Float)

private fun Difficulty.catchRules() = when (this) {
    Difficulty.EASY -> CatchRules(5, 2300, 1000, 1100, 500, 0f)
    Difficulty.NORMAL -> CatchRules(3, 1700, 650, 900, 330, 0f)
    Difficulty.HARD -> CatchRules(3, 1300, 500, 750, 280, 0.25f)
}

@Composable
private fun CatchLightGame(records: GameRecords) {
    val lang = LocalRitmStrings.current.lang
    val haptic = LocalHapticFeedback.current
    var difficulty by remember { mutableStateOf(records.difficulty(MiniGame.CATCH)) }
    val rules = difficulty.catchRules()
    val bulbs = remember { mutableStateListOf<Bulb>() }
    val pops = remember { mutableStateListOf<Pop>() }
    var running by remember { mutableStateOf(false) }
    var over by remember { mutableStateOf(false) }
    var score by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(rules.lives) }
    var now by remember { mutableLongStateOf(0L) }
    var best by remember(difficulty) { mutableLongStateOf(records.get("catch_best_${difficulty.key()}", 0)) }
    var game by remember { mutableIntStateOf(0) }
    val stars = remember { List(46) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }

    fun finish() {
        running = false; over = true; bulbs.clear()
        if (score > best) { best = score.toLong(); records.set("catch_best_${difficulty.key()}", best) }
    }

    LaunchedEffect(running, game) {
        if (!running) return@LaunchedEffect
        var nextSpawn = 0L
        val start = SystemClock.uptimeMillis()
        while (running) {
            withFrameMillis { }
            val t = SystemClock.uptimeMillis() - start
            now = t
            // Темп растёт: каждые 8 пойманных лампочки появляются чаще и гаснут быстрее.
            val level = (score / 8).coerceAtMost(10)
            if (t >= nextSpawn) {
                val life = (rules.lifeStart - level * (rules.lifeStart - rules.lifeMin) / 10)
                val broken = Random.nextFloat() < rules.brokenChance
                bulbs += Bulb(Random.nextFloat() * 0.76f + 0.12f, Random.nextFloat() * 0.76f + 0.12f, t, if (broken) life + 500 else life, broken)
                nextSpawn = t + (rules.spawnStart - level * (rules.spawnStart - rules.spawnMin) / 10)
            }
            val expired = bulbs.filter { t - it.born > it.life }
            if (expired.isNotEmpty()) {
                bulbs.removeAll(expired)
                // Перегоревшая лампочка, которую не тронули, — это правильно, жизнь не теряется.
                val missed = expired.count { !it.broken }
                if (missed > 0) {
                    lives -= missed
                    expired.filter { !it.broken }.forEach { pops += Pop(it.x, it.y, t, false) }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (lives <= 0) { lives = 0; finish() }
                }
            }
            pops.removeAll { t - it.at > 420 }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DifficultyPicker(difficulty, CatchTint, enabled = !running) {
            difficulty = it; records.setDifficulty(MiniGame.CATCH, it); over = false; score = 0; lives = it.catchRules().lives
        }
        StatRow(
            lang.tr("Поймано", "Спіймано", "Caught") to "$score",
            lang.tr("Жизни", "Життя", "Lives") to (if (lives > 0) "♥".repeat(lives) else "—"),
            lang.tr("Рекорд", "Рекорд", "Record") to "$best",
            tint = CatchTint
        )
        Box(
            Modifier.fillMaxWidth().weight(1f)
                .background(Night, RoundedCornerShape(28.dp))
                .pointerInput(running) {
                    detectTapGestures(onPress = { p ->
                        if (!running) return@detectTapGestures
                        val w = size.width.toFloat(); val h = size.height.toFloat()
                        val r = minOf(w, h) * 0.085f
                        val hit = bulbs.lastOrNull { hypot(it.x * w - p.x, it.y * h - p.y) < r * 1.6f } ?: return@detectTapGestures
                        bulbs.remove(hit)
                        pops += Pop(hit.x, hit.y, now, !hit.broken)
                        if (hit.broken) {
                            lives--
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (lives <= 0) { lives = 0; finish() }
                        } else {
                            score++
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    })
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                // Звёзды на ночном небе.
                stars.forEach { (x, y, a) ->
                    drawCircle(Color.White.copy(alpha = 0.15f + a * 0.35f), 1.2f + a * 1.6f, Offset(x * size.width, y * size.height))
                }
                val r = minOf(size.width, size.height) * 0.085f
                bulbs.forEach { b ->
                    val left = 1f - ((now - b.born).toFloat() / b.life).coerceIn(0f, 1f)
                    drawBulb(Offset(b.x * size.width, b.y * size.height), r, left, b.broken)
                }
                pops.forEach { p ->
                    val k = ((now - p.at) / 420f).coerceIn(0f, 1f)
                    val col = if (p.good) Color(0xFFFFE08A) else Color(0xFFEF4444)
                    val center = Offset(p.x * size.width, p.y * size.height)
                    drawCircle(col.copy(alpha = 1f - k), r * (1f + k * 1.4f), center, style = Stroke(width = r * 0.14f * (1f - k) + 1f))
                    if (p.good) repeat(8) { i ->
                        val a = i * Math.PI / 4
                        val d = r * (0.8f + k * 1.6f)
                        drawCircle(col.copy(alpha = 1f - k), r * 0.09f, center + Offset((cos(a) * d).toFloat(), (sin(a) * d).toFloat()))
                    }
                }
            }
            if (!running) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(28.dp)) {
                    Text(
                        if (over) lang.tr("Свет погас!", "Світло згасло!", "The light went out!") else lang.tr("Поймай свет", "Злови світло", "Catch the light"),
                        color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (over) (if (score.toLong() == best && score > 0) lang.tr("Новый рекорд: $score!", "Новий рекорд: $score!", "New record: $score!")
                        else lang.tr("Поймано: $score · рекорд: $best", "Спіймано: $score · рекорд: $best", "Caught: $score · record: $best"))
                        else lang.tr("Жмите на лампочки, пока они не погасли.", "Тисніть на лампочки, поки вони не згасли.", "Tap the bulbs before they go out.") +
                            (if (rules.brokenChance > 0) lang.tr(" Перегоревшие (серые) не трогайте!", " Перегорілих (сірих) не чіпайте!", " Don't touch the burnt-out (grey) ones!") else ""),
                        color = Color.White.copy(alpha = 0.8f), fontSize = 15.sp, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    BigButton(if (over) lang.tr("Ещё раз", "Ще раз", "Again") else lang.tr("Начать", "Почати", "Start")) {
                        score = 0; lives = rules.lives; over = false; bulbs.clear(); pops.clear(); game++; running = true
                    }
                }
            }
        }
    }
}

/** Лампочка: свечение и колба, тускнеет по мере того, как истекает время. Перегоревшая — серая, с трещиной. */
private fun DrawScope.drawBulb(center: Offset, r: Float, left: Float, broken: Boolean) {
    val glass = if (broken) Color(0xFF6B7280) else Color(0xFFFFD54F)
    if (!broken) drawCircle(Brush.radialGradient(listOf(glass.copy(alpha = 0.55f * left), Color.Transparent), center, r * 2.3f), r * 2.3f, center)
    drawCircle(glass.copy(alpha = 0.4f + 0.6f * left), r, center)
    drawCircle(Color.White.copy(alpha = (if (broken) 0.15f else 0.5f) * left), r * 0.33f, center + Offset(-r * 0.32f, -r * 0.32f))
    if (broken) {
        val crack = Path().apply {
            moveTo(center.x - r * 0.1f, center.y - r * 0.85f)
            lineTo(center.x + r * 0.18f, center.y - r * 0.25f)
            lineTo(center.x - r * 0.15f, center.y + r * 0.1f)
            lineTo(center.x + r * 0.12f, center.y + r * 0.6f)
        }
        drawPath(crack, Color(0xFF1F2937), style = Stroke(width = r * 0.1f, cap = StrokeCap.Round))
    }
    drawRoundRect(Color(0xFF9CA3AF), Offset(center.x - r * 0.45f, center.y + r * 0.85f), Size(r * 0.9f, r * 0.5f), CornerRadius(r * 0.15f))
    drawArc(Color.White.copy(alpha = 0.75f), -90f, 360f * left, false, center - Offset(r * 1.3f, r * 1.3f),
        Size(r * 2.6f, r * 2.6f), style = Stroke(width = r * 0.11f, cap = StrokeCap.Round))
}

// ───────────────────────── Під'єднай ─────────────────────────

private const val N = 1; private const val E = 2; private const val S = 4; private const val W = 8

internal fun rotateCw(m: Int) = ((m shl 1) or (m shr 3)) and 15

internal class ConnectLevel(val size: Int, val tiles: IntArray, val source: Int, private val solution: IntArray) {
    val houses: Set<Int> = tiles.indices.filter { it != source && Integer.bitCount(tiles[it]) == 1 }.toSet()

    /** Наименьшее число нажатий до решения (для звёзд). */
    val minMoves: Int = tiles.indices.sumOf { i ->
        var m = tiles[i]; var k = 0
        while (m != solution[i] && k < 4) { m = rotateCw(m); k++ }
        k
    }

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
        /**
         * Случайное разветвлённое дерево проводов из центра (алгоритм Прима: каждый раз тянем провод
         * из случайной уже подключённой клетки), затем каждую клетку поворачиваем наугад.
         * [maxExits] — сколько выходов может быть у одной клетки (4 — с крестиками, сложнее).
         */
        fun generate(size: Int, rnd: Random = Random.Default, maxExits: Int = 3): ConnectLevel {
            val tiles = IntArray(size * size)
            val source = (size / 2) * size + size / 2
            val visited = BooleanArray(size * size)
            visited[source] = true
            var count = 1
            data class Edge(val from: Int, val to: Int, val dir: Int, val back: Int)
            fun edgesFrom(i: Int): List<Edge> {
                val x = i % size; val y = i / size
                return buildList {
                    if (y > 0) add(Edge(i, i - size, N, S))
                    if (x < size - 1) add(Edge(i, i + 1, E, W))
                    if (y < size - 1) add(Edge(i, i + size, S, N))
                    if (x > 0) add(Edge(i, i - 1, W, E))
                }
            }
            while (count < size * size) {
                val frontier = tiles.indices.filter { visited[it] }.flatMap { edgesFrom(it) }.filter { !visited[it.to] }
                val allowed = frontier.filter { Integer.bitCount(tiles[it.from]) < maxExits }.ifEmpty { frontier }
                val e = allowed[rnd.nextInt(allowed.size)]
                tiles[e.from] = tiles[e.from] or e.dir
                tiles[e.to] = tiles[e.to] or e.back
                visited[e.to] = true
                count++
            }
            val solution = tiles.copyOf()
            do {
                for (i in tiles.indices) repeat(rnd.nextInt(4)) { tiles[i] = rotateCw(tiles[i]) }
            } while (ConnectLevel(size, tiles, source, solution).powered().size == tiles.size)
            return ConnectLevel(size, tiles, source, solution)
        }
    }
}

private fun Difficulty.connectSize() = when (this) { Difficulty.EASY -> 4; Difficulty.NORMAL -> 5; Difficulty.HARD -> 7 }
private fun Difficulty.connectExits() = if (this == Difficulty.HARD) 4 else 3

@Composable
private fun ConnectGame(records: GameRecords) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var difficulty by remember { mutableStateOf(records.difficulty(MiniGame.CONNECT)) }
    var solved by remember(difficulty) { mutableLongStateOf(connectSolved(records, difficulty)) }
    var regen by remember { mutableIntStateOf(0) }
    val level = remember(difficulty, solved, regen) { ConnectLevel.generate(difficulty.connectSize(), maxExits = difficulty.connectExits()) }
    var tick by remember { mutableIntStateOf(0) }
    var moves by remember(level) { mutableIntStateOf(0) }
    val spin = remember { Animatable(0f) }
    var spinIdx by remember { mutableIntStateOf(-1) }
    @Suppress("UNUSED_EXPRESSION") tick
    val powered = remember(level, tick) { level.powered() }
    val won = powered.size == level.tiles.size
    val litHouses = level.houses.count { it in powered }
    val starsEarned = when {
        moves <= level.minMoves -> 3
        moves <= level.minMoves * 3 / 2 + 1 -> 2
        else -> 1
    }

    val wireOff = Color(0xFF3B4A63)
    val wireOn = Color(0xFFFFC94D)

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DifficultyPicker(difficulty, ConnectTint, enabled = true) {
            difficulty = it; records.setDifficulty(MiniGame.CONNECT, it)
        }
        StatRow(
            lang.tr("Уровень", "Рівень", "Level") to "${solved + 1}",
            lang.tr("Дома", "Будинки", "Houses") to "$litHouses/${level.houses.size}",
            lang.tr("Ходы", "Ходи", "Moves") to "$moves",
            tint = ConnectTint
        )
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .background(Night, RoundedCornerShape(26.dp))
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
                            spinIdx = i
                            scope.launch { spin.snapTo(-90f); spin.animateTo(0f, tween(160, easing = FastOutSlowInEasing)) }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (level.powered().size == level.tiles.size) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val n = level.size
                val cell = size.width / n
                for (i in level.tiles.indices) {
                    val cx = (i % n + 0.5f) * cell; val cy = (i / n + 0.5f) * cell
                    val center = Offset(cx, cy)
                    val on = i in powered
                    val m = level.tiles[i]
                    drawRoundRect(
                        if (on) Color(0x1FFFC94D) else Color(0x0DFFFFFF),
                        Offset(cx - cell * 0.46f, cy - cell * 0.46f), Size(cell * 0.92f, cell * 0.92f), CornerRadius(cell * 0.2f)
                    )
                    val angle = if (i == spinIdx) spin.value else 0f
                    drawRotate(angle, center) {
                        val sw = cell * 0.13f
                        val half = cell / 2
                        fun wire(to: Offset) {
                            if (on) drawLine(wireOn.copy(alpha = 0.25f), center, to, sw * 2.2f, StrokeCap.Round)
                            drawLine(if (on) wireOn else wireOff, center, to, sw, StrokeCap.Round)
                        }
                        if (m and N != 0) wire(Offset(cx, cy - half))
                        if (m and E != 0) wire(Offset(cx + half, cy))
                        if (m and S != 0) wire(Offset(cx, cy + half))
                        if (m and W != 0) wire(Offset(cx - half, cy))
                        if (i != level.source && i !in level.houses) drawCircle(if (on) wireOn else wireOff, sw * 0.8f, center)
                    }
                    when {
                        i == level.source -> drawStation(center, cell)
                        i in level.houses -> drawHouse(center, cell, on, Color(0xFF64748B))
                    }
                }
            }
            if (won) {
                Column(
                    Modifier.background(Color(0xE60B1730), RoundedCornerShape(24.dp)).padding(horizontal = 28.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("★".repeat(starsEarned) + "☆".repeat(3 - starsEarned), color = Color(0xFFFFC94D), fontSize = 40.sp)
                    Text(lang.tr("Свет есть во всех домах!", "Світло є в усіх будинках!", "Every house has power!"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(lang.tr("Ходов: $moves · минимум: ${level.minMoves}", "Ходів: $moves · мінімум: ${level.minMoves}", "Moves: $moves · minimum: ${level.minMoves}"),
                        color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp)
                }
            }
        }
        if (won) {
            BigButton(lang.tr("Следующий уровень", "Наступний рівень", "Next level")) {
                solved += 1
                records.set("connect_levels_${difficulty.key()}", solved)
            }
        } else {
            Text(
                lang.tr("Нажмите на клетку, чтобы повернуть провод. Свет должен дойти до всех домов.", "Натисніть на клітинку, щоб повернути дріт. Світло має дійти до всіх будинків.", "Tap a cell to turn the wire. The power must reach every house."),
                color = c.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
            )
            LiveOutlinedButton(onClick = { regen++ }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(lang.tr("Другая схема", "Інша схема", "New layout"), color = c.accent, fontSize = 15.sp)
            }
        }
    }
}

private fun DrawScope.drawStation(center: Offset, cell: Float) {
    val r = cell * 0.3f
    drawCircle(Brush.radialGradient(listOf(Color(0x66FFC94D), Color.Transparent), center, r * 1.8f), r * 1.8f, center)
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
    val body = if (lit) Color(0xFFFFE08A) else Color(0xFF1E293B)
    val edge = if (lit) Color(0xFFFFC94D) else dim
    if (lit) drawCircle(Brush.radialGradient(listOf(Color(0x66FFC94D), Color.Transparent), center, cell * 0.6f), cell * 0.6f, center)
    val left = center.x - w / 2; val top = center.y - h * 0.15f
    drawRect(body, Offset(left, top), Size(w, h))
    drawRect(edge, Offset(left, top), Size(w, h), style = Stroke(cell * 0.04f))
    val roof = Path().apply {
        moveTo(left - w * 0.12f, top); lineTo(center.x, top - h * 0.75f); lineTo(left + w * 1.12f, top); close()
    }
    drawPath(roof, edge)
    drawRect(if (lit) Color(0xFFFFF7D6) else dim.copy(alpha = 0.4f), Offset(center.x - w * 0.14f, top + h * 0.25f), Size(w * 0.28f, h * 0.35f))
}

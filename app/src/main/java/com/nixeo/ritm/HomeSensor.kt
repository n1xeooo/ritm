package com.nixeo.ritm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** Что известно о свете дома по датчику. */
data class SensorState(
    /** true — свет есть, false — нет. */
    val powerOn: Boolean,
    /** С какого момента такое состояние (мс). */
    val sinceMs: Long,
    /** Когда датчик последний раз выходил на связь (мс). */
    val lastSeenMs: Long,
    /** Заряд батареи датчика, % (если известен). */
    val battery: Int?
) {
    /** Датчик молчит дольше 25 минут (он отмечается раз в 10) — возможно, сел или без интернета. */
    fun isStale(nowMs: Long = System.currentTimeMillis()) = nowMs - lastSeenMs > 25 * 60 * 1000L

    /** Батарея датчика почти села, а зарядки нет — скоро замолчит. */
    val batteryLow: Boolean get() = !powerOn && battery != null && battery <= 15
}

/**
 * Датчик света дома: старый телефон лежит дома на зарядке с «Ритмом» в режиме датчика.
 * Пропал свет — пропала зарядка; появился — снова заряжается. Датчик публикует это в свою
 * тему на ntfy.sh (бесплатный открытый сервис уведомлений, без регистрации), основной телефон
 * читает её. Тема — длинный случайный код: знает только тот, кому вы его дали.
 */
object HomeSensor {
    private const val SERVER = "https://ntfy.sh"
    private const val TAG_ON = "ritm-on"
    private const val TAG_OFF = "ritm-off"
    /**
     * Отметка «на связи» раз в 10 минут (с зарядом батареи): так основной телефон видит свежие данные.
     * ntfy.sh бесплатно пропускает 250 сообщений в сутки — 144 отметки и смены света в это укладываются.
     */
    const val HEARTBEAT_MS = 10 * 60 * 1000L

    private const val K_SENSOR = "sensor_mode"
    private const val K_SENSOR_TOPIC = "sensor_topic"
    private const val K_WATCH_TOPIC = "watch_topic"
    private const val K_WATCH_NOTIFY = "watch_notify"
    private const val K_WATCH_LAST = "watch_last_state"
    private const val K_PUB_ON = "sensor_last_pub_on"
    private const val K_PUB_AT = "sensor_last_pub_at"
    private const val K_WATCH_LIVE = "watch_live"
    /** Последнее сообщение, пришедшее по живой подписке (сырой JSON): история ntfy догоняет его с задержкой. */
    private const val K_WATCH_LATEST = "watch_latest_msg"

    /** Отправки датчика живут дольше экрана и службы: своя область корутин. */
    private val publishScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Проверку «сменилось ли» могут вызвать одновременно приложение и фоновая служба — по очереди. */
    private val notifyLock = kotlinx.coroutines.sync.Mutex()

    fun newTopic(): String {
        val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
        val rnd = java.security.SecureRandom()
        return "ritm-" + (1..20).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
    }

    /** Код — это тема: «ritm-» и 20 символов. Принимаем и полную ссылку ntfy.sh/…. */
    fun normalizeTopic(input: String): String? {
        val t = input.trim().substringAfterLast('/').lowercase()
        return t.takeIf { Regex("^ritm-[a-z0-9]{12,40}$").matches(it) }
    }

    fun webUrl(topic: String) = "$SERVER/$topic"

    // --- настройки ---
    fun isSensor(s: RitmStorage) = s.prefs.getBoolean(K_SENSOR, false)
    fun sensorTopic(s: RitmStorage): String = s.prefs.getString(K_SENSOR_TOPIC, null)
        ?: newTopic().also { s.prefs.edit().putString(K_SENSOR_TOPIC, it).apply() }
    fun setSensor(s: RitmStorage, on: Boolean) = s.prefs.edit().putBoolean(K_SENSOR, on).apply()
    fun watchTopic(s: RitmStorage): String? = s.prefs.getString(K_WATCH_TOPIC, null)
    fun setWatchTopic(s: RitmStorage, topic: String?) = s.prefs.edit().putString(K_WATCH_TOPIC, topic).remove(K_WATCH_LAST).remove(K_WATCH_LATEST).apply()
    fun watchNotify(s: RitmStorage) = s.prefs.getBoolean(K_WATCH_NOTIFY, true)
    fun setWatchNotify(s: RitmStorage, on: Boolean) = s.prefs.edit().putBoolean(K_WATCH_NOTIFY, on).apply()
    /** Следить за датчиком мгновенно и в фоне (служба с тихим уведомлением держит соединение с ntfy). */
    fun watchLive(s: RitmStorage) = s.prefs.getBoolean(K_WATCH_LIVE, true)
    fun setWatchLive(s: RitmStorage, on: Boolean) = s.prefs.edit().putBoolean(K_WATCH_LIVE, on).apply()

    // --- датчик ---
    /** Подключена ли сейчас зарядка (= есть ли свет). */
    fun isPlugged(context: Context): Boolean {
        val i = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }

    fun batteryPercent(context: Context): Int? =
        (context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }

    /** Поставить публикацию в очередь: уйдёт, как только будет связь (после отключения — по мобильному интернету). */
    fun enqueuePublish(context: Context, powerOn: Boolean, changed: Boolean) {
        val storage = RitmStorage(context)
        storage.prefs.edit().putBoolean(K_PUB_ON, powerOn).putLong(K_PUB_AT, System.currentTimeMillis()).apply()
        val request = OneTimeWorkRequestBuilder<SensorPublishWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
            .setInputData(workDataOf(
                "topic" to sensorTopic(storage), "on" to powerOn, "changed" to changed,
                "at" to System.currentTimeMillis(), "battery" to (batteryPercent(context) ?: -1),
                "lang" to storage.language.code
            ))
            .build()
        WorkManager.getInstance(context.applicationContext).enqueue(request)
    }

    /**
     * Отправить сразу — без очереди WorkManager (она может ждать минуты). Пропал свет — роутер
     * тоже выключился, телефону нужно несколько секунд перейти на мобильный интернет: повторяем
     * каждые 5 секунд до 3 минут, а если связи так и нет — оставляем отправку в очереди.
     */
    fun publishNow(context: Context, powerOn: Boolean, changed: Boolean) {
        val app = context.applicationContext
        val storage = RitmStorage(app)
        val at = System.currentTimeMillis()
        storage.prefs.edit().putBoolean(K_PUB_ON, powerOn).putLong(K_PUB_AT, at).apply()
        val topic = sensorTopic(storage)
        val battery = batteryPercent(app) ?: -1
        val lang = storage.language
        publishScope.launch {
            repeat(36) {
                if (publish(topic, powerOn, changed, at, battery, lang)) return@launch
                delay(5_000L)
            }
            enqueuePublish(app, powerOn, changed)
        }
    }

    /**
     * Живая подписка на код датчика: ntfy держит соединение открытым и присылает сообщение в ту же
     * секунду. [onEvent] — при каждом подключении (догнать пропущенное) и на каждое сообщение.
     * Обрывы связи — переподключение с паузой 2…30 секунд. Работает, пока корутину не отменят.
     */
    suspend fun stream(topic: String, onEvent: suspend (message: String?) -> Unit) = withContext(Dispatchers.IO) {
        var backoff = 2_000L
        while (isActive) {
            try {
                val conn = (URL("$SERVER/$topic/json").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 100_000 // ntfy присылает «keepalive» раз в ~45 секунд
                    setRequestProperty("Accept", "application/x-ndjson")
                }
                // Чтение блокирующее: при отмене корутины рвём соединение, чтобы не ждать таймаута.
                val cancelHook = coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { runCatching { conn.disconnect() } }
                try {
                    conn.inputStream.bufferedReader().use { reader ->
                        onEvent(null)
                        backoff = 2_000L
                        while (isActive) {
                            val line = reader.readLine() ?: break
                            if ("\"event\":\"message\"" in line) onEvent(line)
                        }
                    }
                } finally {
                    cancelHook?.dispose()
                    conn.disconnect()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // нет связи — подождём и переподключимся
            }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(30_000L)
        }
    }

    /** Публикация в ntfy: человекочитаемый текст (для приложения ntfy) и метка ritm-on/off для «Ритма». */
    suspend fun publish(topic: String, powerOn: Boolean, changed: Boolean, atMs: Long, battery: Int, lang: AppLanguage): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val time = java.time.Instant.ofEpochMilli(atMs).atZone(KYIV_ZONE).let { "%02d:%02d".format(it.hour, it.minute) }
                val title = if (powerOn) lang.tr("💡 Дома есть свет", "💡 Вдома є світло", "💡 The power is on at home") else lang.tr("🕯 Дома нет света", "🕯 Вдома немає світла", "🕯 There's no power at home")
                val body = (if (changed) lang.tr("С $time", "З $time", "Since $time") else lang.tr("Датчик на связи · $time", "Датчик на зв'язку · $time", "Sensor online · $time")) +
                    if (battery >= 0) lang.tr(" · заряд датчика $battery%", " · заряд датчика $battery%", " · sensor charge $battery%") else ""
                val conn = (URL("$SERVER/$topic").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000; readTimeout = 15_000; requestMethod = "POST"; doOutput = true
                    setRequestProperty("Title", java.util.Base64.getEncoder().encodeToString(title.toByteArray()).let { "=?UTF-8?B?$it?=" })
                    setRequestProperty("Tags", (if (powerOn) TAG_ON else TAG_OFF) + ",at-$atMs" + (if (battery >= 0) ",bat-$battery" else "") + if (changed) ",changed" else "")
                    // Плановые отметки «на связи» — без звука в приложении ntfy, смена состояния — громко.
                    setRequestProperty("Priority", if (changed) "high" else "min")
                }
                try {
                    conn.outputStream.use { it.write(body.toByteArray()) }
                    conn.responseCode in 200..299
                } finally {
                    conn.disconnect()
                }
            }.getOrDefault(false)
        }

    /**
     * Подстраховка из фоновой синхронизации (раз в ~15 мин): если служба датчика убита системой,
     * всё равно сообщаем о смене света и отмечаемся «на связи».
     */
    fun backupCheck(context: Context, storage: RitmStorage = RitmStorage(context)) {
        if (!isSensor(storage)) return
        val on = isPlugged(context)
        val p = storage.prefs
        val lastOn = if (p.contains(K_PUB_ON)) p.getBoolean(K_PUB_ON, true) else null
        val lastAt = p.getLong(K_PUB_AT, 0L)
        when {
            lastOn != on -> enqueuePublish(context, on, changed = true)
            System.currentTimeMillis() - lastAt > HEARTBEAT_MS -> enqueuePublish(context, on, changed = false)
        }
    }

    // --- наблюдатель ---
    /** Последнее состояние по теме за 12 часов; null — сообщений нет или нет связи. */
    suspend fun poll(topic: String, extra: String? = null): SensorState? = withContext(Dispatchers.IO) {
        runCatching {
            val text = httpRequest("$SERVER/$topic/json?poll=1&since=12h", accept = "application/x-ndjson") ?: return@runCatching null
            // История ntfy.sh пополняется с задержкой в пару секунд — добавляем сообщение, пришедшее вживую.
            parse(if (extra != null) text + "\n" + extra else text)
        }.getOrNull()
    }

    /** Разбор ответа ntfy (по JSON на строку): последнее состояние и с какого момента оно держится. */
    fun parse(ndjson: String): SensorState? {
        data class Msg(val on: Boolean, val at: Long, val battery: Int?)
        val msgs = ndjson.lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
            runCatching {
                val o = JSONObject(line)
                if (o.optString("event") != "message") return@runCatching null
                val tags = o.optJSONArray("tags")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
                val on = when {
                    TAG_ON in tags -> true
                    TAG_OFF in tags -> false
                    else -> return@runCatching null
                }
                val at = tags.firstOrNull { it.startsWith("at-") }?.removePrefix("at-")?.toLongOrNull() ?: (o.optLong("time") * 1000)
                val bat = tags.firstOrNull { it.startsWith("bat-") }?.removePrefix("bat-")?.toIntOrNull()
                Msg(on, at, bat)
            }.getOrNull()
        }.sortedBy { it.at }.toList()
        val last = msgs.lastOrNull() ?: return null
        // С какого момента: первое сообщение подряд с тем же состоянием.
        var since = last.at
        for (m in msgs.asReversed()) { if (m.on == last.on) since = m.at else break }
        return SensorState(last.on, since, last.at, last.battery)
    }

    /**
     * Проверка из фона и из приложения: если состояние дома сменилось с прошлой проверки —
     * уведомление «Вдома дали світло» (и в Telegram, если подключён).
     */
    suspend fun checkAndNotify(context: Context, storage: RitmStorage = RitmStorage(context), fresh: String? = null): SensorState? =
        notifyLock.withLock {
            // Запоминаем самое свежее живое сообщение — пока история его не догнала, оно главнее.
            if (fresh != null) {
                val saved = storage.prefs.getString(K_WATCH_LATEST, null)
                val freshAt = parse(fresh)?.lastSeenMs ?: 0L
                val savedAt = saved?.let { parse(it)?.lastSeenMs } ?: 0L
                if (freshAt >= savedAt) storage.prefs.edit().putString(K_WATCH_LATEST, fresh).apply()
            }
            checkAndNotifyLocked(context, storage)
        }

    private suspend fun checkAndNotifyLocked(context: Context, storage: RitmStorage): SensorState? {
        val topic = watchTopic(storage) ?: return null
        val state = poll(topic, storage.prefs.getString(K_WATCH_LATEST, null)) ?: return null
        val prev = storage.prefs.getString(K_WATCH_LAST, null)
        val now = if (state.powerOn) "on" else "off"
        storage.prefs.edit().putString(K_WATCH_LAST, now).apply()
        if (prev != null && prev != now && watchNotify(storage)) {
            val l = storage.language
            val time = java.time.Instant.ofEpochMilli(state.sinceMs).atZone(KYIV_ZONE).let { "%02d:%02d".format(it.hour, it.minute) }
            RitmNotifications.showChange(
                context, 4501,
                if (state.powerOn) l.tr("💡 Дома дали свет", "💡 Вдома дали світло", "💡 The power is back at home") else l.tr("🕯 Дома пропал свет", "🕯 Вдома зникло світло", "🕯 The power went out at home"),
                l.tr("По датчику, с $time", "За датчиком, з $time", "By the sensor, since $time"),
                stringsFor(l)
            )
        }
        return state
    }
}

/** Отправка одного сообщения датчика с повторами — до 10 попыток, пока не появится связь. */
class SensorPublishWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ok = HomeSensor.publish(
            topic = inputData.getString("topic") ?: return Result.success(),
            powerOn = inputData.getBoolean("on", true),
            changed = inputData.getBoolean("changed", false),
            atMs = inputData.getLong("at", System.currentTimeMillis()),
            battery = inputData.getInt("battery", -1),
            lang = AppLanguage.fromCode(inputData.getString("lang"))
        )
        return if (ok) Result.success() else if (runAttemptCount < 10) Result.retry() else Result.failure()
    }
}

/**
 * Режим датчика: постоянное уведомление (Android требует его для работы в фоне), слежение за
 * зарядкой и отметка «на связи» раз в 10 минут — чтобы основной телефон видел, что датчик жив.
 */
class PowerSensorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lastOn: Boolean? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val on = intent.action == Intent.ACTION_POWER_CONNECTED
            if (on != lastOn) {
                lastOn = on
                HomeSensor.publishNow(this@PowerSensorService, on, changed = true)
                updateNotification()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        })
        lastOn = HomeSensor.isPlugged(this)
        // При перезапуске службы — только реальная смена или плановая отметка, без ложной «смены».
        HomeSensor.backupCheck(this)
        updateNotification()
        scope.launch {
            while (isActive) {
                delay(HomeSensor.HEARTBEAT_MS)
                val on = HomeSensor.isPlugged(this@PowerSensorService)
                val changed = on != lastOn
                lastOn = on
                HomeSensor.publishNow(this@PowerSensorService, on, changed)
                // Каждые 10 минут — свежий заряд и в уведомлении датчика.
                updateNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private fun updateNotification() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val lang = RitmStorage(this).language
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, lang.tr("Датчик света", "Датчик світла", "Power sensor"), NotificationManager.IMPORTANCE_LOW).apply {
                description = lang.tr("Этот телефон следит за светом дома", "Цей телефон стежить за світлом удома", "This phone watches the power at home")
                setShowBadge(false)
            }
        )
        val open = PendingIntent.getActivity(
            this, NOTIFICATION_ID, Intent(this, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val state = when (lastOn) {
            true -> lang.tr("свет есть", "світло є", "power on")
            false -> lang.tr("света нет", "світла немає", "power off")
            null -> "…"
        } + (HomeSensor.batteryPercent(this)?.let { b -> if (lastOn == true) " · ⚡ $b%" else " · 🔋 $b%" } ?: "")
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_ritm)
            .setContentTitle(lang.tr("Датчик света работает", "Датчик світла працює", "Power sensor is running"))
            .setContentText(lang.tr("Сейчас: $state. Не отключайте телефон от зарядки.", "Зараз: $state. Не від'єднуйте телефон від зарядки.", "Now: $state. Keep the phone on the charger."))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "ritm_sensor"
        private const val NOTIFICATION_ID = 4601

        fun start(context: Context) {
            val i = Intent(context, PowerSensorService::class.java)
            runCatching { context.startForegroundService(i) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PowerSensorService::class.java))
        }
    }
}

/**
 * Живая связь в фоне, даже когда «Ритм» закрыт (Android требует для этого тихое уведомление):
 *  - датчик света дома — одно соединение с ntfy, о свете узнаём за секунды;
 *  - воздушные тревоги — раз в минуту;
 *  - график — раз в минуту (если включено автообновление).
 * Каждая часть включается своим переключателем; если обе выключены — служба останавливается.
 */
class SensorWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: kotlinx.coroutines.Job? = null
    private var jobTopic: String? = null
    private var alertsJob: kotlinx.coroutines.Job? = null
    private var scheduleJob: kotlinx.coroutines.Job? = null
    private var announceJob: kotlinx.coroutines.Job? = null
    private var updateJob: kotlinx.coroutines.Job? = null
    private var last: SensorState? = null
    private var alert: AlertState? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val storage = RitmStorage(this)
        val topic = sensorTopic(storage)
        val alertsOn = liveAlerts(storage)
        // Служба работает всегда: объявления автора и график должны приходить и при закрытом «Ритме».
        // Датчик: подключили другой — переподключаемся; выключили — отключаемся.
        if (topic != jobTopic || (topic != null && job == null)) {
            job?.cancel()
            job = null
            jobTopic = topic
            last = null
            if (topic != null) {
                job = scope.launch {
                    HomeSensor.stream(topic) { message ->
                        HomeSensor.checkAndNotify(this@SensorWatchService, storage, message)?.let {
                            last = it
                            refreshNotification()
                        }
                    }
                }
            }
        }
        // Тревоги: раз в минуту.
        if (alertsOn && alertsJob == null) {
            alertsJob = scope.launch {
                while (true) {
                    AlertsWatch.check(this@SensorWatchService, storage)?.let { fresh ->
                        if (fresh.active != alert?.active || fresh.text != alert?.text) {
                            alert = fresh
                            refreshNotification()
                        }
                    }
                    kotlinx.coroutines.delay(ALERTS_PERIOD_MS)
                }
            }
        } else if (!alertsOn) {
            alertsJob?.cancel()
            alertsJob = null
            alert = null
        }
        // График: пока служба на связи — обновление раз в минуту.
        if (storage.autoSyncEnabled && scheduleJob == null) {
            scheduleJob = scope.launch {
                while (true) {
                    kotlinx.coroutines.delay(SCHEDULE_PERIOD_MS)
                    runCatching { RitmSyncWorker.runOnce(this@SensorWatchService) }
                }
            }
        } else if (!storage.autoSyncEnabled) {
            scheduleJob?.cancel()
            scheduleJob = null
        }
        // Объявления автора — отдельно и часто: страница Telegram-канала без лимита запросов.
        if (announceJob == null) {
            announceJob = scope.launch {
                while (true) {
                    runCatching { Announcements.check(this@SensorWatchService, storage) }
                    SeasonIcon.applyIfHidden(this@SensorWatchService) // сезон сменился — меняем и без запуска приложения
                    kotlinx.coroutines.delay(Announcements.POLL_MS)
                }
            }
        }
        // Новая версия «Ритма»: уведомление сразу после выпуска.
        if (updateJob == null) {
            updateJob = scope.launch {
                while (true) {
                    runCatching { UpdateChecker.checkInBackground(this@SensorWatchService, storage) }
                    runCatching { Utilities.check(this@SensorWatchService) } // сам ждёт 15 минут между запросами
                    kotlinx.coroutines.delay(UpdateChecker.POLL_MS)
                }
            }
        }
        refreshNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun refreshNotification() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val lang = RitmStorage(this).language
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, lang.tr("Связь в фоне", "Зв'язок у фоні", "Background connection"), NotificationManager.IMPORTANCE_MIN).apply {
                description = lang.tr("Тревоги и свет дома — сразу, даже когда «Ритм» закрыт",
                    "Тривоги й світло вдома — одразу, навіть коли «Ритм» закритий", "Alerts and home power at once, even when Rytm is closed")
                setShowBadge(false)
            }
        )
        val open = PendingIntent.getActivity(
            this, NOTIFICATION_ID, Intent(this, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hide = PendingIntent.getActivity(
            this, NOTIFICATION_ID + 1, hideIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val parts = mutableListOf<String>()
        alertsJob?.let {
            val a = alert
            parts += when {
                a == null -> lang.tr("Тревоги: проверяю…", "Тривоги: перевіряю…", "Alerts: checking…")
                a.active -> lang.tr("Тревога", "Тривога", "Alert") + (a.since?.let { s -> lang.tr(" с $s", " з $s", " since $s") } ?: "")
                !a.configured -> lang.tr("О тревоге нет данных", "Про тривогу немає даних", "No data about alerts")
                else -> lang.tr("Тревоги нет", "Тривоги немає", "No alert")
            }
        }
        if (jobTopic != null) {
            val s = last
            parts += when {
                s == null -> lang.tr("датчик: подключаюсь…", "датчик: підключаюся…", "sensor: connecting…")
                s.powerOn -> lang.tr("дома есть свет", "удома є світло", "power is on at home")
                else -> lang.tr("дома нет света", "удома немає світла", "no power at home")
            } + (s?.battery?.let { b -> if (s.powerOn) " ⚡$b%" else " 🔋$b%" } ?: "")
        }
        if (parts.isEmpty()) parts += lang.tr("графики и объявления — сразу", "графіки й оголошення — одразу", "schedules and announcements at once")
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_ritm)
            .setContentTitle(lang.tr("«Ритм» на связи", "«Ритм» на зв'язку", "Rytm is connected"))
            .setContentText(parts.joinToString(" · ").replaceFirstChar { it.uppercase() })
            .setContentIntent(open)
            // Само приложение убрать его не может (так устроен Android) — ведём к нужному переключателю.
            .addAction(Notification.Action.Builder(null, lang.tr("Скрыть это уведомление", "Сховати це сповіщення", "Hide this notification"), hide).build())
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "ritm_sensor_watch"
        private const val NOTIFICATION_ID = 4602
        private const val ALERTS_PERIOD_MS = 60_000L
        private const val SCHEDULE_PERIOD_MS = 60_000L

        /** Страница Android с одним переключателем — для уведомления «Ритм на связи». Служба работает и без него. */
        fun hideIntent(context: Context): Intent = Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** true — уведомление «Ритм на связи» видно в шторке. */
        fun isShown(context: Context): Boolean =
            (context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager).getNotificationChannel(CHANNEL)
                ?.let { it.importance != NotificationManager.IMPORTANCE_NONE } ?: false

        private fun sensorTopic(storage: RitmStorage): String? =
            HomeSensor.watchTopic(storage)?.takeIf { HomeSensor.watchLive(storage) }

        /** Тревоги наживо в фоне: уведомления о тревогах включены и не выключено «Миттєво у фоні». */
        private fun liveAlerts(storage: RitmStorage): Boolean = storage.notifyAlerts && storage.backgroundAlerts

        /** Запустить или остановить — по настройкам датчика и тревог. */
        fun sync(context: Context) {
            val storage = RitmStorage(context)
            val i = Intent(context, SensorWatchService::class.java)
            // Всегда: без службы в фоне не приходят объявления, а график обновляется лишь раз в ~15 минут.
            runCatching { context.startForegroundService(i) }
        }
    }
}

package com.nixeo.ritm

import android.content.Context
import com.nixeo.ritm.lapka.LapkaApi
import com.nixeo.ritm.lapka.LapkaApiKeyStore
import com.nixeo.ritm.lapka.LapkaLoadResult
import com.nixeo.ritm.lapka.LapkaScheduleMapper
import com.nixeo.ritm.lapka.LapkaScheduleRepository
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Источник графика: Lapka API или сайт АТ «Полтаваобленерго», второй — запасной (плюс демо-режим для ознакомления). */
object ScheduleRepository {

    data class SyncResult(
        val versions: List<ScheduleVersion>,
        val message: String,
        val ok: Boolean
    )

    private val dateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private const val MAX_HISTORY = 250
    private const val RETENTION_DAYS = 14L

    fun resolveApiKey(context: Context): String {
        val buildKey = BuildConfig.LAPKA_API_KEY.trim()
        if (buildKey.isNotBlank()) return buildKey
        return runCatching { LapkaApiKeyStore(context).getApiKey()?.trim().orEmpty() }
            .getOrDefault("")
    }

    fun hasBuiltInApiKey(): Boolean = BuildConfig.LAPKA_API_KEY.isNotBlank()

    /**
     * Синхронизация целиком в фоновом потоке: разбор и сохранение истории графиков (JSON до 250
     * версий), сравнение версий и уведомления не должны тормозить интерфейс.
     */
    suspend fun sync(
        context: Context,
        storage: RitmStorage,
        queueOverride: String? = null,
        /** Ручное обновление: спросить «Лапку» сразу, мимо минутного кэша. */
        force: Boolean = false
    ): SyncResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        syncOnIo(context, storage, queueOverride, force)
    }

    private suspend fun syncOnIo(
        context: Context,
        storage: RitmStorage,
        queueOverride: String?,
        force: Boolean = false
    ): SyncResult {
        val current = storage.loadVersions()
        val queue = queueOverride?.takeIf { it in ALL_QUEUES } ?: storage.selectedQueue
        val strings = stringsFor(storage.language)

        if (storage.demoMode) {
            val today = LocalDate.now(KYIV_ZONE)
            val demoQueues = (listOf(queue) + storage.loadFavorites().map { it.queue }).distinct()
            val demoVersions = buildDemoVersions(demoQueues, today)
            val merged = mergeVersions(demoVersions, current.filter { it.isDemo }, today)
            storage.saveVersions(merged)
            storage.lastSyncAtMs = System.currentTimeMillis()
            RitmWidgetProvider.refreshAll(context)
            return SyncResult(
                versions = merged,
                message = strings.tr("Демо-график обновлён", "Демо-графік оновлено", "Demo schedule updated",
                    "Demo-Plan aktualisiert", "デモスケジュールを更新しました", "تم تحديث الجدول التجريبي", "לו״ז ההדגמה עודכן"),
                ok = true
            )
        }

        // Версии со временем «из будущего» (сдвиг часового пояса у старых данных «Лапки») приводим к «сейчас»:
        // иначе такая версия навсегда перебивала бы свежий график.
        val nowMs = System.currentTimeMillis()
        val realCurrent = current.filterNot { it.isDemo }.map { v ->
            if (v.updatedAtEpochMillis > nowMs + 60_000L) v.copy(
                updatedAtEpochMillis = nowMs,
                updatedAt = Instant.ofEpochMilli(nowMs).atZone(KYIV_ZONE).format(timeFmt)
            ) else v
        }
        if (realCurrent != current) storage.saveVersions(realCurrent)
        // Без ключа «Лапки» работаем только с сайтом облэнерго.
        val key = resolveApiKey(context)
        val repo = key.takeIf { it.isNotBlank() }?.let { LapkaScheduleRepository(context, LapkaApi(apiKeyProvider = { it })) }
        val load = try {
            loadSchedule(repo, storage, queue, isMain = queue == storage.selectedQueue, force = force)
        } catch (e: Exception) {
            return SyncResult(realCurrent, friendlySyncError(e, strings.lang), false)
        }

        val fetched = LapkaScheduleMapper.toScheduleVersions(load, realCurrent)
        val today = LocalDate.now(KYIV_ZONE)
        val merged = mergeVersions(fetched, realCurrent, today)
        storage.saveVersions(merged)
        storage.lastSyncAtMs = System.currentTimeMillis()
        RitmWidgetProvider.refreshAll(context)

        // Уведомляем только по основной очереди и местам, для которых пользователь это включил.
        val notifyThisQueue = queue in storage.notifyQueues()
        if (notifyThisQueue && storage.notifyChangesEnabled && !isQuietNow(storage)) {
            notifyChanged(context, queue, realCurrent, merged, today, strings)
        }
        // Аварийные отключения — отдельный громкий канал, тихие часы не мешают: это важнее сна.
        if (notifyThisQueue && storage.notifyEmergency) {
            notifyEmergency(context, queue, realCurrent, merged, today, storage, strings)
        }

        // Откуда график: «· обленерго» или запасной источник с причиной — видно в настройках после «Оновити зараз».
        val sourceNote = " · " + (lastSource ?: "обленерго")
        return when {
            load.refreshError != null -> SyncResult(
                merged,
                strings.tr("Нет связи, показан сохранённый график", "Немає зв'язку, показано збережений графік",
                    "No connection, showing the saved schedule", "Keine Verbindung, gespeicherter Plan wird angezeigt",
                    "接続なし。保存済みのスケジュールを表示中", "لا اتصال، يُعرض الجدول المحفوظ", "אין חיבור, מוצג הלו״ז השמור") + sourceNote,
                false
            )
            load.notModified -> SyncResult(
                merged,
                strings.tr("График актуален", "Графік актуальний", "Schedule is up to date", "Plan ist aktuell",
                    "スケジュールは最新です", "الجدول محدّث", "הלו״ז עדכני") + sourceNote,
                true
            )
            else -> SyncResult(
                merged,
                strings.tr("График обновлён", "Графік оновлено", "Schedule updated", "Plan aktualisiert",
                    "スケジュールを更新しました", "تم تحديث الجدول", "הלו״ז עודכן") + sourceNote,
                true
            )
        }
    }

    /**
     * Откуда брать график. Главный источник выбирает пользователь ([RitmStorage.scheduleSource], по умолчанию
     * «Лапка»), второй — запасной. С сайта облэнерго (без ключей и лимитов):
     *  - сегодня и завтра — таблица на дату (завтрашнюю облэнерго выкладывает обычно вечером);
     *  - аварийные отключения — из канала Укренерго (сам облэнерго их на странице графика не отмечает),
     *    проверка не чаще раза в [GRID_CHECK_MS].
     */
    private suspend fun loadSchedule(
        repo: LapkaScheduleRepository?, storage: RitmStorage, queue: String, isMain: Boolean, force: Boolean
    ): LapkaLoadResult {
        val now = java.time.ZonedDateTime.now(KYIV_ZONE)
        val today = now.toLocalDate()
        val nowMs = System.currentTimeMillis()

        // «Лапка» — главный источник: она — не чаще раза в минуту (лимит ключей),
        // «потянуть вниз» — сразу; не ответила — сайт облэнерго.
        var staleLapka: LapkaLoadResult? = null
        if (storage.scheduleSource == RitmStorage.SOURCE_LAPKA && repo != null) {
            val cached = repo.getCached(queue)
            if (!force && cached != null && cached.schedule.today.dateIso == today.toString() &&
                nowMs - cached.lastCheckedAtMs < LAPKA_MIN_MS
            ) {
                lastSource = "«Лапка»"
                return cached
            }
            // При сбое или исчерпанном лимите refresh отдаёт старый график с refreshError — это не ответ:
            // свежий возьмём с сайта облэнерго, а старый покажем, только если не ответит и он.
            val fresh = runCatching { repo.refresh(queue) }.getOrNull()
            if (fresh != null && fresh.refreshError == null) {
                lastSource = "«Лапка»"
                return fresh
            }
            staleLapka = fresh
        }

        val poeToday = PoeSchedule.day(today, force)
        if (poeToday != null) {
            val poeTomorrow = PoeSchedule.day(today.plusDays(1), force)
            if (isMain) refreshGridIfDue(storage, nowMs)
            val emergency = GridStatus.emergencyNow(GridStatus.cached(storage), nowMs)
            PoeSchedule.toSchedule(queue, poeToday, poeTomorrow, now)?.let { schedule ->
                lastSource = if (storage.scheduleSource == RitmStorage.SOURCE_LAPKA) "обленерго — «Лапка» не відповіла" else null
                return LapkaLoadResult(
                    if (emergency) schedule.copy(isEmergency = true) else schedule,
                    fromCache = false, lastSuccessfulAtMs = nowMs, lastCheckedAtMs = nowMs
                )
            }
        }
        // Сайт облэнерго не ответил — запасной источник «Лапка», затем последний сохранённый график.
        val cached = repo?.getCached(queue)
        val lapka = if (repo != null && storage.scheduleSource != RitmStorage.SOURCE_LAPKA) runCatching { repo.refresh(queue) }.getOrNull() else null
        val why = PoeSchedule.lastError ?: "немає графіка"
        lastSource = if (lapka != null) "«Лапка» — сайт обленерго: $why" else "збережений — сайт обленерго: $why"
        return lapka ?: staleLapka ?: cached ?: throw IllegalStateException("Сайт обленерго не відповів, а збереженого графіка немає")
    }

    /** Сообщения Укренерго для флага «аварийные» — не чаще раза в [GRID_CHECK_MS] (их Telegram-страница без лимита). */
    private suspend fun refreshGridIfDue(storage: RitmStorage, nowMs: Long) {
        if (nowMs - storage.prefs.getLong(K_GRID_CHECKED, 0L) < GRID_CHECK_MS) return
        storage.prefs.edit().putLong(K_GRID_CHECKED, nowMs).apply()
        GridStatus.fetch()?.let { GridStatus.save(storage, it) }
    }

    private const val GRID_CHECK_MS = 10 * 60_000L
    private const val LAPKA_MIN_MS = 55_000L

    /** Откуда взят последний график, если не с облэнерго (для диагностики); null — с сайта облэнерго. */
    @Volatile private var lastSource: String? = null
    private const val K_GRID_CHECKED = "grid_checked_at"

    /**
     * Основная очередь и все места. Итог — по основной очереди (её график главный), а версии —
     * свежие после всех обновлений; сбой одного места не «перекрывает» успешный основной.
     */
    suspend fun syncFavorites(context: Context, storage: RitmStorage): SyncResult {
        val queues = (listOf(storage.selectedQueue) + storage.loadFavorites().map { it.queue }).distinct()
        return syncQueues(context, storage, queues)
    }

    /** Обновить несколько очередей подряд; итог — по первой (основной). */
    suspend fun syncQueues(context: Context, storage: RitmStorage, queues: List<String>): SyncResult {
        val main = sync(context, storage, queues.first())
        for (q in queues.drop(1)) runCatching { sync(context, storage, q) }
        return main.copy(versions = storage.loadVersions())
    }

    internal fun mergeVersions(
        fetched: List<ScheduleVersion>,
        existing: List<ScheduleVersion>,
        today: LocalDate
    ): List<ScheduleVersion> {
        val cutoff = today.minusDays(RETENTION_DAYS)
        return (fetched + existing)
            .filter { isWithinRetention(it, cutoff) }
            .sortedByDescending { it.updatedAtEpochMillis }
            .distinctBy { "${it.dateLabel}|${it.queues}" }
            .take(MAX_HISTORY)
    }

    private fun buildDemoVersions(queues: List<String>, today: LocalDate): List<ScheduleVersion> {
        val nowMs = System.currentTimeMillis()
        val nowLabel = Instant.ofEpochMilli(nowMs).atZone(KYIV_ZONE).format(timeFmt)
        val out = mutableListOf<ScheduleVersion>()

        for (queue in queues) {
            val shift = (ALL_QUEUES.indexOf(queue).coerceAtLeast(0) * 3) % 12
            // Небольшая 5-дневная ретроспектива + сегодня + завтра для статистики и сравнения очередей.
            for (offset in -4L..1L) {
                val d = today.plusDays(offset)
                val label = d.format(dateFmt)
                val dayKey = when (offset) {
                    0L -> "today"
                    1L -> "tomorrow"
                    else -> "hist_$offset"
                }
                val slots = List(SLOTS_PER_DAY) { slot ->
                    val phase = (slot + shift + (offset.toInt() * 2 + 24)) % 12
                    when {
                        phase in 0..3 -> SlotState.OUT
                        else -> SlotState.ON
                    }
                }
                out += ScheduleVersion(
                    id = "demo_${queue}_${label}",
                    dayKey = dayKey,
                    dateLabel = label,
                    updatedAt = nowLabel,
                    source = "Демо",
                    queues = mapOf(queue to slots),
                    availableQueues = setOf(queue),
                    updatedAtEpochMillis = nowMs + offset,
                    isEmergency = false,
                    regionName = "Полтавська область",
                    operatorName = "Полтаваобленерго (Демо)",
                    isDemo = true
                )
            }
        }
        return out
    }

    private fun isQuietNow(storage: RitmStorage): Boolean {
        if (!storage.quietHoursEnabled) return false
        val hour = nowKyiv().hour
        val start = storage.quietStartHour
        val end = storage.quietEndHour
        return if (start < end) hour in start until end else (hour >= start || hour < end)
    }

    /**
     * Уведомляем, если изменилось расписание выбранной очереди на сегодня или завтра,
     * а также когда график на завтра появился впервые.
     */
    private fun notifyChanged(
        context: Context,
        queue: String,
        before: List<ScheduleVersion>,
        after: List<ScheduleVersion>,
        today: LocalDate,
        strings: RitmStrings
    ) {
        val placeLabel = RitmStorage(context).labelForQueue(queue)
        // Очередь уже отслеживалась (есть сохранённый график на сегодня): иначе это первый
        // запуск или смена очереди, и «новый» график на завтра — не новость для пользователя.
        val wasTracking = latestFor(before, queue, today.format(dateFmt)) != null
        for (date in listOf(today, today.plusDays(1))) {
            val label = date.format(dateFmt)
            val isTomorrow = date != today
            val now = latestFor(after, queue, label) ?: continue
            val nowSlots = now.queues[queue] ?: continue
            val prevSlots = latestFor(before, queue, label)?.queues?.get(queue)
            val notice = when {
                prevSlots == null && isTomorrow && wasTracking ->
                    buildTomorrowPublishedNotice(nowSlots, queue, placeLabel, strings)
                prevSlots == null || prevSlots == nowSlots -> null
                else -> buildScheduleChangeNotice(
                    before = prevSlots,
                    after = nowSlots,
                    queue = queue,
                    placeLabel = placeLabel,
                    isTomorrow = isTomorrow,
                    fromSlot = currentSlotIndex(),
                    strings = strings
                )
            } ?: continue
            RitmNotifications.showChange(
                context = context,
                id = "change_${queue}_$label".hashCode(),
                title = notice.title,
                text = notice.text,
                strings = strings
            )
        }
    }

    /** Сегодня объявили аварийные отключения (раньше их не было) — отдельное громкое уведомление. */
    private fun notifyEmergency(
        context: Context,
        queue: String,
        before: List<ScheduleVersion>,
        after: List<ScheduleVersion>,
        today: LocalDate,
        storage: RitmStorage,
        strings: RitmStrings
    ) {
        val label = today.format(dateFmt)
        val now = latestFor(after, queue, label) ?: return
        if (!now.isEmergency) return
        if (latestFor(before, queue, label)?.isEmergency == true) return
        val notice = buildEmergencyNotice(queue, storage.labelForQueue(queue), now.operatorName, strings)
        RitmNotifications.showEmergency(context, "emergency_${queue}_$label".hashCode(), notice.title, notice.text, strings)
    }

    private fun latestFor(list: List<ScheduleVersion>, queue: String, dateLabel: String): ScheduleVersion? =
        list.filter { it.dateLabel == dateLabel && queue in it.availableQueues }
            .maxByOrNull { it.updatedAtEpochMillis }

    private fun isWithinRetention(v: ScheduleVersion, cutoff: LocalDate): Boolean =
        runCatching { !LocalDate.parse(v.dateLabel, dateFmt).isBefore(cutoff) }.getOrDefault(false)
}

/**
 * Понятное сообщение вместо текста исключения («Unable to resolve host…» и т. п.).
 * Сохранённый график при этом остаётся на экране.
 */
internal fun friendlySyncError(e: Throwable?, lang: AppLanguage): String {
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
    return when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException ->
            t("Нет интернета. Показываю сохранённый график.", "Немає інтернету. Показую збережений графік.", "No internet. Showing the saved schedule.", "Kein Internet. Gespeicherter Plan wird angezeigt.", "インターネットに接続されていません。保存済みのスケジュールを表示しています。", "لا يوجد إنترنت. يُعرض الجدول المحفوظ.", "אין אינטרנט. מוצג הלו״ז השמור.")
        is java.net.SocketTimeoutException ->
            t("Сервер графиков не отвечает. Попробуем позже.", "Сервер графіків не відповідає. Спробуємо пізніше.", "The schedule server isn't responding. We'll try again later.", "Der Planserver antwortet nicht. Wir versuchen es später erneut.", "スケジュールサーバーが応答しません。後で再試行します。", "خادم الجداول لا يستجيب. سنحاول لاحقًا.", "שרת הלוחות לא מגיב. ננסה שוב מאוחר יותר.")
        is com.nixeo.ritm.lapka.LapkaApiException -> when (e.httpCode) {
            429 -> t("Слишком много запросов. Попробуйте через минуту.", "Забагато запитів. Спробуйте за хвилину.", "Too many requests. Try again in a minute.", "Zu viele Anfragen. Versuche es in einer Minute erneut.", "リクエストが多すぎます。1分後にお試しください。", "طلبات كثيرة جدًا. حاول بعد دقيقة.", "יותר מדי בקשות. נסו שוב בעוד דקה.")
            in 500..599 -> t("Сервер графиков временно недоступен.", "Сервер графіків тимчасово недоступний.", "The schedule server is temporarily unavailable.", "Der Planserver ist vorübergehend nicht erreichbar.", "スケジュールサーバーは一時的に利用できません。", "خادم الجداول غير متاح مؤقتًا.", "שרת הלוחות אינו זמין זמנית.")
            401, 403 -> t("Сервис графиков не принял API-ключ. Проверьте ключ в настройках.", "Сервіс графіків не прийняв API-ключ. Перевірте ключ у налаштуваннях.", "The schedule service rejected the API key. Check the key in settings.", "Der Plandienst hat den API-Schlüssel abgelehnt. Prüfe den Schlüssel in den Einstellungen.", "スケジュールサービスがAPIキーを拒否しました。設定でキーを確認してください。", "رفضت خدمة الجداول مفتاح API. تحقق من المفتاح في الإعدادات.", "שירות הלוחות דחה את מפתח ה‑API. בדקו את המפתח בהגדרות.")
            else -> t("Не удалось обновить график. Попробуйте позже.", "Не вдалося оновити графік. Спробуйте пізніше.", "Couldn't update the schedule. Try again later.", "Plan konnte nicht aktualisiert werden. Später erneut versuchen.", "スケジュールを更新できませんでした。後でもう一度お試しください。", "تعذّر تحديث الجدول. حاول لاحقًا.", "לא הצלחנו לעדכן את הלו״ז. נסו שוב מאוחר יותר.")
        }
        else -> t("Не удалось обновить график. Попробуйте позже.", "Не вдалося оновити графік. Спробуйте пізніше.", "Couldn't update the schedule. Try again later.", "Plan konnte nicht aktualisiert werden. Später erneut versuchen.", "スケジュールを更新できませんでした。後でもう一度お試しください。", "تعذّر تحديث الجدول. حاول لاحقًا.", "לא הצלחנו לעדכן את הלו״ז. נסו שוב מאוחר יותר.")
    }
}

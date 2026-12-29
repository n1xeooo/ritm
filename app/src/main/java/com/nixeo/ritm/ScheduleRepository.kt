package com.nixeo.ritm

import android.content.Context
import com.nixeo.ritm.lapka.LapkaApi
import com.nixeo.ritm.lapka.LapkaLoadResult
import com.nixeo.ritm.lapka.LapkaScheduleMapper
import com.nixeo.ritm.lapka.LapkaScheduleRepository
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Источник графика: сайт «Ритма», запасные — «Лапка» и облэнерго (плюс демо-режим для ознакомления). */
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

    /**
     * Синхронизация целиком в фоновом потоке: разбор и сохранение истории графиков (JSON до 250
     * версий), сравнение версий и уведомления не должны тормозить интерфейс.
     */
    suspend fun sync(
        context: Context,
        storage: RitmStorage,
        queueOverride: String? = null,
        /** Ручное обновление: спросить сайт сразу, мимо минутного кэша. */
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
        val repo = LapkaScheduleRepository(context, LapkaApi(BuildConfig.LAPKA_API_KEY))
        val load = try {
            loadSchedule(repo, storage, queue, isMain = queue == storage.selectedQueue, force = force)
        } catch (e: Exception) {
            return SyncResult(realCurrent, friendlySyncError(e, strings.lang, saved = realCurrent.isNotEmpty()), false)
        }

        val today = LocalDate.now(KYIV_ZONE)
        val known = latestFor(realCurrent, queue, today)?.queues?.get(queue)
        val fetched = LapkaScheduleMapper.toScheduleVersions(
            load.copy(schedule = load.schedule.copy(today = keepPastOutages(load.schedule.today, known, today, currentSlotIndex(nowKyiv())))), realCurrent
        )
        val merged = mergeVersions(fetched, realCurrent, today)
        if (merged != realCurrent) storage.saveVersions(merged) // раз в минуту одно и то же на диск не пишем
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

        val sourceNote = lastSource?.let { " · $it" }.orEmpty()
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
     * Откуда брать график — одинаково для всех, без выбора в настройках:
     *  1. общая копия на сайте «Ритма» — «Лапка» или облэнерго, что выбрал автор на сервере (не чаще раза в минуту, «потянуть вниз» — сразу);
     *  2. сайт не ответил или копии там нет — таблица облэнерго; аварийные отключения там не отмечены, их берём из канала
     *     Укренерго (не чаще раза в [GRID_CHECK_MS]);
     *  3. не ответило и облэнерго — API «Лапки» напрямую (у ключей есть лимиты, поэтому последним);
     *  4. последний сохранённый график.
     */
    private suspend fun loadSchedule(
        repo: LapkaScheduleRepository, storage: RitmStorage, queue: String, isMain: Boolean, force: Boolean
    ): LapkaLoadResult {
        val now = java.time.ZonedDateTime.now(KYIV_ZONE)
        val today = now.toLocalDate()
        val nowMs = System.currentTimeMillis()

        val cached = repo.getCached(queue)
        if (!force && cached != null && cached.schedule.today.dateIso == today.toString() &&
            nowMs - cached.lastCheckedAtMs < SITE_MIN_MS
        ) return cached

        // При сбое refresh отдаёт старый график с refreshError — это не ответ: ищем свежий дальше.
        val site = runCatching { repo.refresh(queue, force = force) }.onFailure { warn("сайт", it) }
        val shared = site.getOrNull()
        val siteAnswer = (site.exceptionOrNull() as? com.nixeo.ritm.lapka.SiteUsesOblenergoException)?.answer
        val siteChosePoe = siteAnswer != null
        if (shared != null && shared.refreshError == null) {
            lastSource = "сайт «Ритму», дані «Лапки»"
            return shared
        }

        // Таблица облэнерго: общая копия с сайта, а если её там нет — прямо от облэнерго.
        val fromSite = siteAnswer?.let { PoeSchedule.fromSite(it, today, now.toInstant()) }?.takeIf { queue in it.first.queues }
        val poeToday = fromSite?.first ?: PoeSchedule.day(today, force)
        if (poeToday != null) {
            val poeTomorrow = if (fromSite != null) fromSite.second else PoeSchedule.day(today.plusDays(1), force)
            if (isMain) refreshGridIfDue(storage, nowMs)
            val emergency = GridStatus.emergencyNow(GridStatus.cached(storage), nowMs)
            PoeSchedule.toSchedule(queue, poeToday, poeTomorrow, now)?.let { schedule ->
                lastSource = when {
                    fromSite != null -> if (PoeSchedule.siteCopyIsLapka(siteAnswer)) "сайт «Ритму», дані «Лапки»" else "сайт «Ритму», дані обленерго"
                    siteChosePoe -> "обленерго"
                    else -> "обленерго — сайт «Ритму» не відповів"
                }
                return LapkaLoadResult(
                    if (emergency) schedule.copy(isEmergency = true) else schedule,
                    fromCache = false, lastSuccessfulAtMs = nowMs, lastCheckedAtMs = nowMs
                )
            }
        }

        val direct = runCatching { repo.refresh(queue, direct = true) }.onFailure { warn("«Лапка»", it) }.getOrNull()
        if (direct != null && direct.refreshError == null) {
            lastSource = if (siteChosePoe) "«Лапка» — обленерго не відповіло" else "«Лапка» — сайт «Ритму» й обленерго не відповіли"
            return direct
        }
        lastSource = null
        // Настоящую причину («нет интернета») показываем вместо общего «не удалось».
        return direct ?: shared ?: cached ?: throw site.exceptionOrNull()?.takeIf { !siteChosePoe } ?: IllegalStateException("Жодне джерело не відповіло, а збереженого графіка немає")
    }

    private fun warn(source: String, e: Throwable) {
        // «На сайте выбрано облэнерго» — обычный ответ, а не сбой.
        if (e !is com.nixeo.ritm.lapka.SiteUsesOblenergoException) android.util.Log.w("Ritm", "График не получен: $source: $e")
    }

    /** Сообщения Укренерго для флага «аварийные» — не чаще раза в [GRID_CHECK_MS] (их Telegram-страница без лимита). */
    private suspend fun refreshGridIfDue(storage: RitmStorage, nowMs: Long) {
        if (nowMs - storage.prefs.getLong(K_GRID_CHECKED, 0L) < GRID_CHECK_MS) return
        storage.prefs.edit().putLong(K_GRID_CHECKED, nowMs).apply()
        GridStatus.fetch()?.let { GridStatus.save(storage, it) }
    }

    private const val GRID_CHECK_MS = 10 * 60_000L
    private const val SITE_MIN_MS = 55_000L

    /** Откуда взят последний график — видно в настройках после «Оновити зараз». */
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
internal fun friendlySyncError(e: Throwable?, lang: AppLanguage, saved: Boolean = true): String {
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
    return when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException ->
            // После чистой установки сохранённого графика ещё нет — не обещаем его.
            if (!saved) lang.tr("Нет интернета. График появится, как только будет связь.", "Немає інтернету. Графік з'явиться, щойно буде зв'язок.")
            else t("Нет интернета. Показываю сохранённый график.", "Немає інтернету. Показую збережений графік.", "No internet. Showing the saved schedule.", "Kein Internet. Gespeicherter Plan wird angezeigt.", "インターネットに接続されていません。保存済みのスケジュールを表示しています。", "لا يوجد إنترنت. يُعرض الجدول المحفوظ.", "אין אינטרנט. מוצג הלו״ז השמור.")
        is java.net.SocketTimeoutException ->
            t("Сервер графиков не отвечает. Попробуем позже.", "Сервер графіків не відповідає. Спробуємо пізніше.", "The schedule server isn't responding. We'll try again later.", "Der Planserver antwortet nicht. Wir versuchen es später erneut.", "スケジュールサーバーが応答しません。後で再試行します。", "خادم الجداول لا يستجيب. سنحاول لاحقًا.", "שרת הלוחות לא מגיב. ננסה שוב מאוחר יותר.")
        else -> t("Не удалось обновить график. Попробуйте позже.", "Не вдалося оновити графік. Спробуйте пізніше.", "Couldn't update the schedule. Try again later.", "Plan konnte nicht aktualisiert werden. Später erneut versuchen.", "スケジュールを更新できませんでした。後でもう一度お試しください。", "تعذّر تحديث الجدول. حاول لاحقًا.", "לא הצלחנו לעדכן את הלו״ז. נסו שוב מאוחר יותר.")
    }
}

/**
 * Отключения отменили посреди дня — источник отдаёт «свет все сутки» и стирает то, что уже было. Прошедшие
 * отключения берём из сохранённого графика, иначе вечером день выглядел бы так, будто света не выключали.
 */
internal fun keepPastOutages(
    day: com.nixeo.ritm.lapka.LapkaDaySchedule, known: List<SlotState>?, today: LocalDate, nowSlot: Int
): com.nixeo.ritm.lapka.LapkaDaySchedule {
    val on = com.nixeo.ritm.lapka.LapkaPowerState.ON
    if (known == null || day.dateIso != today.toString() || day.halfHourSlots.any { it != on }) return day
    return day.copy(halfHourSlots = day.halfHourSlots.mapIndexed { i, s ->
        if (i < nowSlot && known.getOrNull(i) == SlotState.OUT) com.nixeo.ritm.lapka.LapkaPowerState.OFF else s
    })
}

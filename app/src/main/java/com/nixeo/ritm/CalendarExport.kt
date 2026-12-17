package com.nixeo.ritm

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.LocalDate

/**
 * Отключения в календаре телефона. «Ритм» заводит свой локальный календарь «Ритм · відключення»
 * (виден в Google Календаре и других, его можно скрыть или перекрасить) и пишет туда отключения
 * основной очереди на сегодня и завтра с напоминанием. Личные события не трогаются: при каждом
 * обновлении стираются и пишутся заново только события этого календаря.
 */
object CalendarExport {
    private const val ACCOUNT = "Ритм"
    private const val CAL_NAME = "ritm_outages"

    val permissions = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    fun hasPermission(context: Context): Boolean = permissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** Обновить календарь, если функция включена и разрешение есть. Возвращает число событий или null. */
    fun syncIfEnabled(context: Context, storage: RitmStorage = RitmStorage(context)): Int? {
        if (!storage.calendarExport || !hasPermission(context)) return null
        return runCatching { sync(context, storage) }.getOrNull()
    }

    fun sync(context: Context, storage: RitmStorage): Int {
        val cr = context.contentResolver
        val calId = ensureCalendar(context, storage.language)
        val today = LocalDate.now(KYIV_ZONE)
        val from = today.atStartOfDay(KYIV_ZONE).toInstant().toEpochMilli()
        val to = today.plusDays(2).atStartOfDay(KYIV_ZONE).toInstant().toEpochMilli()
        // Стираем только свои события за сегодня и завтра — и пишем заново по свежему графику.
        cr.delete(
            CalendarContract.Events.CONTENT_URI,
            "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} < ?",
            arrayOf(calId.toString(), from.toString(), to.toString())
        )
        val strings = stringsFor(storage.language)
        val l = strings.lang
        val queue = storage.selectedQueue
        val place = storage.labelForQueue(queue)?.takeIf { it.isNotBlank() } ?: "${strings.queueTitle} $queue"
        val versions = storage.loadVersions()
        val lead = storage.leadMinutes.coerceIn(0, 120)
        var count = 0
        for (offset in 0..1) {
            val date = today.plusDays(offset.toLong())
            val slots = latestFor(versions, queue, date)?.queues?.get(queue) ?: continue
            runsOf(normalizeSlots(slots)).filter { it.state == SlotState.OUT }.forEach { run ->
                val start = date.atStartOfDay(KYIV_ZONE).plusMinutes(run.startSlot * 30L).toInstant().toEpochMilli()
                val end = date.atStartOfDay(KYIV_ZONE).plusMinutes(run.endSlot * 30L).toInstant().toEpochMilli()
                val values = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, calId)
                    put(CalendarContract.Events.TITLE, l.tr("Без света · $place", "Без світла · $place"))
                    put(CalendarContract.Events.DESCRIPTION, l.tr(
                        "По графику: ${timeRange(run.startText, run.endText)}. Обновляется приложением «Ритм».",
                        "За графіком: ${timeRange(run.startText, run.endText)}. Оновлюється застосунком «Ритм»."
                    ))
                    put(CalendarContract.Events.DTSTART, start)
                    put(CalendarContract.Events.DTEND, end)
                    put(CalendarContract.Events.EVENT_TIMEZONE, KYIV_ZONE.id)
                    put(CalendarContract.Events.HAS_ALARM, if (lead > 0) 1 else 0)
                    put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
                }
                val uri = cr.insert(CalendarContract.Events.CONTENT_URI, values) ?: return@forEach
                count++
                if (lead > 0) {
                    val eventId = uri.lastPathSegment?.toLongOrNull() ?: return@forEach
                    cr.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                        put(CalendarContract.Reminders.EVENT_ID, eventId)
                        put(CalendarContract.Reminders.MINUTES, lead)
                        put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                    })
                }
            }
        }
        return count
    }

    /** Убрать календарь «Ритма» целиком — при выключении функции. */
    fun remove(context: Context) {
        if (!hasPermission(context)) return
        runCatching {
            findCalendar(context)?.let { id ->
                context.contentResolver.delete(asSyncAdapter(CalendarContract.Calendars.CONTENT_URI), "${CalendarContract.Calendars._ID} = ?", arrayOf(id.toString()))
            }
        }
    }

    private fun findCalendar(context: Context): Long? = context.contentResolver.query(
        CalendarContract.Calendars.CONTENT_URI,
        arrayOf(CalendarContract.Calendars._ID),
        "${CalendarContract.Calendars.ACCOUNT_NAME} = ? AND ${CalendarContract.Calendars.ACCOUNT_TYPE} = ? AND ${CalendarContract.Calendars.NAME} = ?",
        arrayOf(ACCOUNT, CalendarContract.ACCOUNT_TYPE_LOCAL, CAL_NAME),
        null
    )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    private fun ensureCalendar(context: Context, lang: AppLanguage): Long {
        findCalendar(context)?.let { return it }
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, CAL_NAME)
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, lang.tr("Ритм · отключения", "Ритм · відключення"))
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFFEF4444.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, ACCOUNT)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
            put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, KYIV_ZONE.id)
        }
        val uri = context.contentResolver.insert(asSyncAdapter(CalendarContract.Calendars.CONTENT_URI), values)
            ?: error("Не удалось создать календарь")
        return uri.lastPathSegment!!.toLong()
    }

    private fun asSyncAdapter(uri: Uri): Uri = uri.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, ACCOUNT)
        .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
        .build()
}

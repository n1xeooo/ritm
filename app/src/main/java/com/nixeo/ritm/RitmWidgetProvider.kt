package com.nixeo.ritm

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap

/**
 * Виджет в стиле главной карточки: статус и место, живой таймер до переключения,
 * подпись «Включение в 22:00» и полоса дня с приглушённым прошлым.
 *
 * Таймер — Chronometer в режиме обратного отсчёта: тикает сам, без обновлений виджета.
 * В момент переключения виджет перерисовывается по будильнику (ACTION_WIDGET_TICK).
 */
class RitmWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val storage = RitmStorage(context)
        if (storage.autoSyncEnabled) {
            RitmSyncWorker.configure(context, enabled = true)
        }
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_WIDGET_REFRESH -> {
                RitmSyncWorker.syncNow(context)
                refreshAll(context)
            }
            ACTION_WIDGET_TICK -> refreshAll(context)
        }
    }

    companion object {
        const val ACTION_WIDGET_REFRESH = "com.nixeo.ritm.ACTION_WIDGET_REFRESH"
        const val ACTION_WIDGET_TICK = "com.nixeo.ritm.ACTION_WIDGET_TICK"

        /** Обновляет всё, что показывает статус вне приложения: виджеты, плитку и статус в шторке. */
        fun refreshAll(context: Context) {
            val app = context.applicationContext
            RitmTileService.requestUpdate(app)
            val statusMs = runCatching { StatusNotification.update(app) }.getOrNull()
            runCatching { SmallWidgets.update(app) }
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager?.getAppWidgetIds(ComponentName(app, RitmWidgetProvider::class.java)) ?: IntArray(0)
            if (ids.isEmpty()) {
                // Большого виджета нет, но статус в шторке и маленькие виджеты тоже должны
                // смениться в момент переключения.
                val ms = statusMs ?: if (SmallWidgets.hasAny(app)) {
                    runCatching { PowerSnapshot.load(RitmStorage(app), stringsFor(RitmStorage(app).language)).msToChange }.getOrDefault(0L)
                } else 0L
                scheduleTick(app, ms)
                return
            }
            updateWidgets(app, manager!!, ids)
        }

        private fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val storage = RitmStorage(context)
            val strings = stringsFor(storage.language)
            val light = storage.isLightTheme(context)
            val colors = buildRitmColors(storage.isAmoled, storage.accentIndex, light)
            val snap = PowerSnapshot.load(storage, strings)
            val now = nowKyiv()

            val place = snap.placeLabel ?: "${strings.queueTitle} ${snap.queue}"
            val stateColor = when (snap.state) {
                SlotState.ON -> colors.ok
                SlotState.OUT -> colors.danger
                SlotState.MAYBE -> colors.warning
                null -> colors.textSecondary
            }
            val statusText = snap.state?.let { "● " + strings.stateLabel(it) } ?: strings.scheduleMissingToday
            val lang = strings.lang
            val subtitle = (snap.targetText?.let { t ->
                if (snap.isEmergency) "$t · ${strings.emergencyBannerTitle}" else t
            } ?: strings.refreshAction) + snap.staleSince.let { s ->
                // Давно не обновлялись — честно предупреждаем, что расчёт может быть неактуален.
                if (s == null) "" else lang.tr("\n⚠ данные от $s", "\n⚠ дані від $s", "\n⚠ data from $s", "\n⚠ Daten von $s", "\n⚠ $s 時点のデータ", "\n⚠ بيانات من $s", "\n⚠ נתונים מ‑$s")
            }

            val timeline = renderTimeline(
                slots = snap.todaySlots ?: List(SLOTS_PER_DAY) { SlotState.MAYBE },
                nowFraction = now.toSecondOfDay() / 86_400f,
                colors = colors,
                inkColor = if (light) Color(0xFF0B1B2E) else Color.White
            )

            val openPi = PendingIntent.getActivity(
                context,
                1001,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val refreshPi = PendingIntent.getBroadcast(
                context,
                1002,
                Intent(context, RitmWidgetProvider::class.java).setAction(ACTION_WIDGET_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            for (appWidgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_ritm).apply {
                    setInt(R.id.widget_root, "setBackgroundResource", if (light) R.drawable.widget_bg_light else R.drawable.widget_bg)
                    setInt(R.id.widget_refresh, "setBackgroundResource", if (light) R.drawable.widget_pill_bg_light else R.drawable.widget_pill_bg)
                    setInt(R.id.widget_refresh, "setColorFilter", colors.textPrimary.toArgb())

                    setTextViewText(R.id.widget_status, statusText)
                    setTextColor(R.id.widget_status, stateColor.toArgb())
                    setTextViewText(R.id.widget_queue, place)
                    setTextColor(R.id.widget_queue, colors.textSecondary.toArgb())

                    if (snap.hasSchedule && snap.msToChange > 0) {
                        setViewVisibility(R.id.widget_countdown, View.VISIBLE)
                        setChronometer(R.id.widget_countdown, SystemClock.elapsedRealtime() + snap.msToChange, null, true)
                        setChronometerCountDown(R.id.widget_countdown, true)
                        setTextColor(R.id.widget_countdown, colors.textPrimary.toArgb())
                    } else {
                        setViewVisibility(R.id.widget_countdown, View.GONE)
                    }
                    setTextViewText(R.id.widget_subtitle, subtitle)
                    setTextColor(R.id.widget_subtitle, colors.textSecondary.toArgb())

                    setImageViewBitmap(R.id.widget_timeline, timeline)
                    setOnClickPendingIntent(R.id.widget_root, openPi)
                    setOnClickPendingIntent(R.id.widget_refresh, refreshPi)
                }
                manager.updateAppWidget(appWidgetId, views)
            }

            scheduleTick(context, snap.msToChange)
        }

        /**
         * Будильник на момент переключения: виджет сменит статус вовремя, а таймер не уйдёт в минус.
         * Не точный — Android может сдвинуть на пару минут, этого достаточно.
         */
        private fun scheduleTick(context: Context, msToChange: Long) {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                context,
                1003,
                Intent(context, RitmWidgetProvider::class.java).setAction(ACTION_WIDGET_TICK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pi)
            if (msToChange <= 0) return
            am.setAndAllowWhileIdle(AlarmManager.RTC, System.currentTimeMillis() + msToChange + 2_000L, pi)
        }

        /** Полоса дня как на главной: отрезки-«таблетки», прошлое приглушено, «сейчас» — черта. */
        private fun renderTimeline(
            slots: List<SlotState>,
            nowFraction: Float,
            colors: RitmThemeColors,
            inkColor: Color
        ): Bitmap {
            val width = 720
            val height = 30
            val barTop = 7f
            val barH = 16f
            val bmp = createBitmap(width, height)
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val gap = 5f
            val nowX = width * nowFraction.coerceIn(0f, 1f)

            for (run in runsOf(slots)) {
                val color = when (run.state) {
                    SlotState.ON -> colors.ok
                    SlotState.OUT -> colors.danger
                    SlotState.MAYBE -> colors.warning
                }
                val left = width * run.startSlot / SLOTS_PER_DAY.toFloat() + if (run.startSlot > 0) gap / 2 else 0f
                val right = width * run.endSlot / SLOTS_PER_DAY.toFloat() - if (run.endSlot < SLOTS_PER_DAY) gap / 2 else 0f
                if (right <= left) continue
                val rect = RectF(left, barTop, right, barTop + barH)
                paint.color = colors.muted(color).toArgb()
                canvas.drawRoundRect(rect, barH / 2, barH / 2, paint)
                if (right > nowX) {
                    canvas.save()
                    canvas.clipRect(nowX.coerceAtLeast(left), 0f, right, height.toFloat())
                    paint.color = color.toArgb()
                    canvas.drawRoundRect(rect, barH / 2, barH / 2, paint)
                    canvas.restore()
                }
            }
            paint.color = inkColor.toArgb()
            canvas.drawRoundRect(RectF(nowX - 2.5f, 0f, nowX + 2.5f, height.toFloat()), 2.5f, 2.5f, paint)
            return bmp
        }
    }
}

package com.nixeo.ritm

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb

/** Виджет 1×1: «● Є», отсчёт и «до 18:00». */
class RitmMiniWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        SmallWidgets.update(context)
    }
}

/** Узкий виджет 4×1: статус, место, следующее переключение и отсчёт. */
class RitmStripWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        SmallWidgets.update(context)
    }
}

/**
 * Маленькие виджеты. Считаются из того же [PowerSnapshot], что и большой виджет, плитка и статус
 * в шторке; обновляются вместе с ними в [RitmWidgetProvider.refreshAll]. Отсчёт ведёт сама система.
 */
object SmallWidgets {
    /** Можно ли попросить лаунчер поставить виджет из приложения (Android 8+, не все лаунчеры). */
    fun canPin(context: Context): Boolean = runCatching {
        AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
    }.getOrDefault(false)

    /** «Додати віджет»: лаунчер покажет своё окно с предпросмотром и кнопкой «Добавить». */
    fun pin(context: Context, cls: Class<*>): Boolean = runCatching {
        AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, cls), null, null)
    }.getOrDefault(false)

    /** Есть ли на экране хоть один маленький виджет (иначе незачем считать). */
    fun hasAny(context: Context): Boolean {
        val m = AppWidgetManager.getInstance(context) ?: return false
        return ids(context, m, RitmMiniWidget::class.java).isNotEmpty() || ids(context, m, RitmStripWidget::class.java).isNotEmpty()
    }

    private fun ids(context: Context, m: AppWidgetManager, cls: Class<*>) =
        m.getAppWidgetIds(ComponentName(context, cls)) ?: IntArray(0)

    fun update(context: Context) {
        val app = context.applicationContext
        val m = AppWidgetManager.getInstance(app) ?: return
        val miniIds = ids(app, m, RitmMiniWidget::class.java)
        val stripIds = ids(app, m, RitmStripWidget::class.java)
        if (miniIds.isEmpty() && stripIds.isEmpty()) return

        val storage = RitmStorage(app)
        val strings = stringsFor(storage.language)
        val l = strings.lang
        val light = storage.isLightTheme(app)
        val colors = buildRitmColors(storage.isAmoled, storage.accentIndex, light)
        val snap = PowerSnapshot.load(storage, strings)
        val stateColor = when (snap.state) {
            SlotState.ON -> colors.ok
            SlotState.OUT -> colors.danger
            SlotState.MAYBE -> colors.warning
            null -> colors.textSecondary
        }.toArgb()
        val bg = if (light) R.drawable.widget_bg_light else R.drawable.widget_bg
        val open = PendingIntent.getActivity(
            app, 1101,
            Intent(app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val counting = snap.hasSchedule && snap.msToChange > 0
        val base = SystemClock.elapsedRealtime() + snap.msToChange
        val until = snap.nextChangeTime?.let { l.tr("до $it", "до $it") } ?: l.tr("нет графика", "немає графіка")
        val shortState = when (snap.state) {
            SlotState.ON -> l.tr("● Есть", "● Є")
            SlotState.OUT -> l.tr("● Нет", "● Нема")
            SlotState.MAYBE -> "● ?"
            null -> "—"
        }
        val place = snap.placeLabel ?: "${strings.queueTitle} ${snap.queue}"

        for (id in miniIds) {
            val v = RemoteViews(app.packageName, R.layout.widget_mini).apply {
                setInt(R.id.mini_root, "setBackgroundResource", bg)
                setTextViewText(R.id.mini_status, shortState)
                setTextColor(R.id.mini_status, stateColor)
                setViewVisibility(R.id.mini_countdown, if (counting) View.VISIBLE else View.GONE)
                if (counting) {
                    setChronometer(R.id.mini_countdown, base, null, true)
                    setChronometerCountDown(R.id.mini_countdown, true)
                    setTextColor(R.id.mini_countdown, colors.textPrimary.toArgb())
                }
                setTextViewText(R.id.mini_until, until)
                setTextColor(R.id.mini_until, colors.textSecondary.toArgb())
                setOnClickPendingIntent(R.id.mini_root, open)
                setContentDescription(R.id.mini_root, (snap.state?.let { strings.stateLabel(it) } ?: "") + ", $until")
            }
            m.updateAppWidget(id, v)
        }
        for (id in stripIds) {
            val v = RemoteViews(app.packageName, R.layout.widget_strip).apply {
                setInt(R.id.strip_root, "setBackgroundResource", bg)
                setTextViewText(R.id.strip_status, snap.state?.let { "● " + strings.stateLabel(it) } ?: strings.scheduleMissingToday)
                setTextColor(R.id.strip_status, stateColor)
                setTextViewText(R.id.strip_subtitle, listOfNotNull(snap.targetText, place).joinToString(" · "))
                setTextColor(R.id.strip_subtitle, colors.textSecondary.toArgb())
                setViewVisibility(R.id.strip_countdown, if (counting) View.VISIBLE else View.GONE)
                if (counting) {
                    setChronometer(R.id.strip_countdown, base, null, true)
                    setChronometerCountDown(R.id.strip_countdown, true)
                    setTextColor(R.id.strip_countdown, colors.textPrimary.toArgb())
                }
                setOnClickPendingIntent(R.id.strip_root, open)
            }
            m.updateAppWidget(id, v)
        }
    }
}

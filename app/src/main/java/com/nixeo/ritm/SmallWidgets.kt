package com.nixeo.ritm

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews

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

/** «Дім · 5.2»; если номер очереди уже есть в названии места («Моя 3.1»), второй раз его не пишем. */
internal fun widgetPlace(label: String?, queue: String, queueTitle: String): String = when {
    label.isNullOrBlank() -> "$queueTitle $queue"
    queue in label -> label
    else -> "$label · $queue"
}

/**
 * Маленькие виджеты. Считаются из того же [PowerSnapshot], что и большой виджет, плитка и статус
 * в шторке; обновляются вместе с ними в [RitmWidgetProvider.refreshAll]. Отсчёт ведёт сама система.
 */
object SmallWidgets {
    /** Серый средней яркости читается и на светлом, и на тёмном фоне (смена темы — без перерисовки). */
    private const val NEUTRAL_GREY = 0xFF8A94A6.toInt()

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
        // Цвета — через WidgetTheme: при теме «как в системе» лаунчер сам сменит их вместе с темой телефона.
        val theme = WidgetTheme(app, storage)
        val snap = PowerSnapshot.load(storage, strings)
        fun stateColorOf(c: RitmThemeColors) = when (snap.state) {
            SlotState.ON -> c.ok
            SlotState.OUT -> c.danger
            SlotState.MAYBE -> c.warning
            null -> c.textSecondary
        }
        val open = PendingIntent.getActivity(
            app, 1101,
            Intent(app, AppActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val counting = snap.hasSchedule && snap.msToChange > 0
        val base = SystemClock.elapsedRealtime() + snap.msToChange
        val until = snap.nextChangeTime?.let { l.tr("до $it", "до $it", "until $it") } ?: l.tr("нет графика", "немає графіка", "no schedule")
        val shortState = when (snap.state) {
            SlotState.ON -> l.tr("● Есть", "● Є", "● On")
            SlotState.OUT -> l.tr("● Нет", "● Нема", "● Off")
            SlotState.MAYBE -> "● ?"
            null -> "—"
        }
        val place = snap.placeLabel ?: "${strings.queueTitle} ${snap.queue}"

        for (id in miniIds) {
            val v = RemoteViews(app.packageName, R.layout.widget_mini).apply {
                theme.cardBackground(this, R.id.mini_root)
                setTextViewText(R.id.mini_status, shortState)
                theme.textColor(this, R.id.mini_status) { stateColorOf(it) }
                setViewVisibility(R.id.mini_countdown, if (counting) View.VISIBLE else View.GONE)
                if (counting) {
                    setChronometer(R.id.mini_countdown, base, null, true)
                    setChronometerCountDown(R.id.mini_countdown, true)
                    theme.textColor(this, R.id.mini_countdown) { it.textPrimary }
                }
                setTextViewText(R.id.mini_until, until)
                theme.textColor(this, R.id.mini_until) { it.textSecondary }
                setOnClickPendingIntent(R.id.mini_root, open)
                setContentDescription(R.id.mini_root, (snap.state?.let { strings.stateLabel(it) } ?: "") + ", $until")
            }
            m.updateAppWidget(id, v)
        }
        for (id in stripIds) {
            val v = RemoteViews(app.packageName, R.layout.widget_strip).apply {
                theme.cardBackground(this, R.id.strip_root)
                // Место — рядом со статусом: в нижней строке оно не помещалось рядом со временем.
                setTextViewText(R.id.strip_status, SpannableStringBuilder(snap.state?.let { "● " + strings.stateLabel(it) } ?: strings.scheduleMissingToday).apply {
                    append(" · $place", ForegroundColorSpan(NEUTRAL_GREY), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                })
                theme.textColor(this, R.id.strip_status) { stateColorOf(it) }
                setTextViewText(R.id.strip_subtitle, snap.targetText.orEmpty())
                setViewVisibility(R.id.strip_subtitle, if (snap.targetText == null) View.GONE else View.VISIBLE)
                theme.textColor(this, R.id.strip_subtitle) { it.textSecondary }
                setViewVisibility(R.id.strip_countdown, if (counting) View.VISIBLE else View.GONE)
                if (counting) {
                    setChronometer(R.id.strip_countdown, base, null, true)
                    setChronometerCountDown(R.id.strip_countdown, true)
                    theme.textColor(this, R.id.strip_countdown) { it.textPrimary }
                }
                setOnClickPendingIntent(R.id.strip_root, open)
            }
            m.updateAppWidget(id, v)
        }
    }
}

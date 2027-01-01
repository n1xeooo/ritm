package com.nixeo.ritm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Статус в шторке: постоянное тихое уведомление «Свет есть · Отключение в 18:00» с живым
 * обратным отсчётом (его ведёт сама система, приложению не нужно просыпаться каждую минуту).
 * Обновляется вместе с виджетом — при синхронизации и в момент переключения.
 */
object StatusNotification {
    private const val CHANNEL = "ritm_status"
    private const val ID = 4401

    /**
     * Показывает или убирает статус. Возвращает, через сколько мс его нужно обновить
     * (момент переключения), или null — статус выключен или графика нет.
     */
    fun update(context: Context): Long? {
        val app = context.applicationContext
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val storage = RitmStorage(app)
        if (!storage.statusNotification || !nm.areNotificationsEnabled()) {
            nm.cancel(ID)
            return null
        }
        val strings = stringsFor(storage.language)
        val snap = PowerSnapshot.load(storage, strings)
        val state = snap.state
        if (state == null) {
            nm.cancel(ID)
            return null
        }
        val l = strings.lang
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, l.tr("Статус света в шторке", "Статус світла в шторці", "Power status in the notification shade"), NotificationManager.IMPORTANCE_LOW).apply {
                description = l.tr(
                    "Постоянное тихое уведомление: есть ли свет и сколько до переключения",
                    "Постійне тихе сповіщення: чи є світло і скільки до перемикання", "A permanent silent notification: is the power on and how long until it switches"
                )
                setShowBadge(false)
            }
        )

        val place = snap.placeLabel ?: "${strings.mid(strings.queueTitle)} ${snap.queue}"
        val title = strings.stateLabel(state) + " · " + place
        val text = buildString {
            append(snap.targetText ?: strings.scheduleMissingToday)
            if (snap.isEmergency) append(" · ").append(strings.mid(strings.emergencyBannerTitle))
            snap.staleSince?.let { append(l.tr(" · данные от $it", " · дані від $it", " · data from $it")) }
        }
        val open = PendingIntent.getActivity(
            app, ID,
            Intent(app, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_ritm)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (snap.msToChange > 0) {
            // Системный таймер «осталось 1:23:45» прямо в уведомлении.
            builder.setShowWhen(true)
                .setWhen(System.currentTimeMillis() + snap.msToChange)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }
        nm.notify(ID, builder.build())
        return snap.msToChange.takeIf { it > 0 }
    }
}

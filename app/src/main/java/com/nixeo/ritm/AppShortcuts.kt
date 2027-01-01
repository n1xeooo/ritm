package com.nixeo.ritm

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * Меню по долгому нажатию на иконку «Ритма». Ярлыки динамические: подписи на языке приложения
 * (а не системы), а первый показывает текущий статус — «Світло є · вимкнення о 18:00».
 * Обновляются, когда приложение на экране (система ограничивает частые обновления из фона).
 */
object AppShortcuts {
    const val STATUS = "schedule"
    const val TOMORROW = "tomorrow"
    const val SHELTER = "shelter"
    const val TRANSPORT = "transport"
    const val REFRESH = "refresh"
    /** Не ярлык, а переход из уведомления «Подешевело». */
    const val BASKET = "basket"
    /** То же — из уведомления об отключении воды, тепла или газа. */
    const val UTILITIES = "utilities"

    fun update(context: Context) {
        val app = context.applicationContext
        runCatching {
            val storage = RitmStorage(app)
            val strings = stringsFor(storage.language)
            val l = strings.lang
            val snap = PowerSnapshot.load(storage, strings)
            // «Світла немає · до 04:00» — статус видно, даже не открывая приложение (до 25 символов).
            val statusLong = snap.state?.let { st ->
                strings.stateLabel(st) + (snap.nextChangeTime?.let { " · " + l.tr("до", "до", "until") + " $it" } ?: "")
            } ?: l.tr("График света", "Графік світла", "Power schedule")

            val items = listOf(
                Triple(STATUS, l.tr("График", "Графік", "Schedule") to statusLong, R.drawable.shortcut_bulb),
                Triple(TOMORROW, l.tr("Завтра", "Завтра", "Tomorrow") to l.tr("График на завтра", "Графік на завтра", "Tomorrow's schedule"), R.drawable.shortcut_tomorrow),
                Triple(SHELTER, l.tr("Укрытие", "Укриття", "Shelters") to l.tr("Ближайшее укрытие", "Найближче укриття", "Nearest shelter"), R.drawable.shortcut_shelter),
                Triple(TRANSPORT, l.tr("Транспорт", "Транспорт", "Transport") to l.tr("Транспорт онлайн", "Транспорт онлайн", "Live transport"), R.drawable.shortcut_bus),
                Triple(REFRESH, l.tr("Обновить", "Оновити", "Update") to l.tr("Обновить график", "Оновити графік", "Refresh schedule"), R.drawable.shortcut_refresh)
            )
            val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(app).coerceAtLeast(1)
            val shortcuts = items.take(max).mapIndexed { rank, (id, labels, icon) ->
                ShortcutInfoCompat.Builder(app, id)
                    .setShortLabel(labels.first)
                    .setLongLabel(labels.second)
                    .setIcon(IconCompat.createWithResource(app, icon))
                    .setRank(rank)
                    .setIntent(
                        Intent(app, AppActivity::class.java)
                            .setAction("com.nixeo.ritm.SHORTCUT")
                            .putExtra(EXTRA_SHORTCUT, id)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                    .build()
            }
            ShortcutManagerCompat.setDynamicShortcuts(app, shortcuts)
        }
    }
}

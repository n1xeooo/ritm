package com.nixeo.ritm

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import java.time.LocalDate

/**
 * Иконка по времени года. Android не умеет менять её по дате, поэтому в манифесте четыре псевдонима
 * запуска (activity-alias) со своими иконками, и включён всегда ровно один.
 *
 * Имя зимнего — «.MainActivity»: так раньше назывался сам экран. Ярлыки на главном экране ссылаются
 * на это имя, и при обновлении со старых версий они остаются на месте. Не переименовывать.
 */
object SeasonIcon {
    /** Порядок — как в [seasonIndex]: зима, весна, лето, осень. */
    internal val aliases = listOf("MainActivity", "IconSpring", "IconSummer", "IconAutumn")

    /** Экран виден: смена иконки в этот момент на части телефонов закрывает приложение. */
    @Volatile var screenVisible = false

    @Volatile private var applied = -1

    fun applyIfHidden(context: Context, month: Int = LocalDate.now(KYIV_ZONE).monthValue) {
        val season = seasonIndex(month)
        if (screenVisible || season == applied) return
        runCatching {
            val app = context.applicationContext
            // Сначала включаем нужную: ни на миг не остаёмся без иконки в списке приложений.
            val changed = set(app, season, true) or aliases.indices.filter { it != season }.map { set(app, it, false) }.any { it }
            applied = season
            // Меню ярлыка привязано к выключенному псевдониму — публикуем его для нового.
            if (changed) AppShortcuts.update(app)
        }.onFailure { android.util.Log.w("Ritm", "Иконка сезона не сменилась", it) }
    }

    /** true — состояние псевдонима пришлось менять. */
    private fun set(app: Context, index: Int, enabled: Boolean): Boolean {
        val pm = app.packageManager
        val name = ComponentName(app.packageName, "com.nixeo.ritm.${aliases[index]}")
        val now = when (pm.getComponentEnabledSetting(name)) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> index == 0 // в манифесте включён только зимний
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }
        if (now == enabled) return false
        pm.setComponentEnabledSetting(
            name,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
        return true
    }
}

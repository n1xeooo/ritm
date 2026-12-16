package com.nixeo.ritm

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Оптимизация батареи. На Xiaomi, Samsung, Huawei и других оболочках она останавливает
 * фоновую работу: не приходят синхронизация, сводка и тревоги в фоне, напоминания опаздывают.
 * Просим один раз разрешить «Ритму» работать без ограничений.
 */
object BatteryOptimization {
    fun isRestricted(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return !pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** Системный диалог «Разрешить работу в фоне?»; если недоступен — список приложений в настройках. */
    @SuppressLint("BatteryLife")
    fun openSettings(context: Context) {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(direct) }
            .recoverCatching { context.startActivity(list) }
    }

    /** Подсказку на главной не показываем неделю после того, как её закрыли. */
    fun shouldShowHomeHint(context: Context, storage: RitmStorage): Boolean =
        isRestricted(context) &&
            System.currentTimeMillis() - storage.batteryHintDismissedAt > 7 * 24 * 3600 * 1000L
}

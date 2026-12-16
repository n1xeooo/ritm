package com.nixeo.ritm

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Плитка в шторке быстрых настроек: «Света нет · Включение в 22:00».
 * Видно, просто опустив шторку. Нажатие открывает приложение.
 * Свет есть — плитка «включена», света нет — «выключена», графика нет — недоступна.
 */
class RitmTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        render()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 2001, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun render() {
        val tile = qsTile ?: return
        val storage = RitmStorage(this)
        val strings = stringsFor(storage.language)
        val snap = PowerSnapshot.load(storage, strings)

        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_ritm)
        if (!snap.hasSchedule) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.label = strings.appName
            if (Build.VERSION.SDK_INT >= 29) tile.subtitle = strings.scheduleMissingToday
        } else {
            tile.state = when (snap.state) {
                SlotState.ON -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            tile.label = strings.stateLabel(snap.state!!)
            val sub = snap.targetText ?: ""
            if (Build.VERSION.SDK_INT >= 29) {
                tile.subtitle = sub
            } else {
                tile.label = "${tile.label} · $sub"
            }
            tile.contentDescription = "${strings.stateLabel(snap.state)}. $sub"
        }
        tile.updateTile()
    }

    companion object {
        /** Попросить систему перерисовать плитку (после обновления графика или в момент переключения). */
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, RitmTileService::class.java))
            }
        }
    }
}

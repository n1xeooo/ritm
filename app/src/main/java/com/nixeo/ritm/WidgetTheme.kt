package com.nixeo.ritm

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Цвета виджетов. При теме «как в системе» на Android 12+ виджету сразу отдаются оба набора —
 * светлый и тёмный, и лаунчер сам переключает их при смене темы телефона, без перерисовки.
 * В остальных случаях (тема выбрана вручную, Android 9–11) — один набор, как в приложении.
 */
class WidgetTheme(context: Context, storage: RitmStorage) {
    /** Лаунчер переключает тему сам. */
    val auto: Boolean = storage.themeMode == ThemeMode.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val lightColors = buildRitmColors(storage.isAmoled, storage.accentIndex, true)
    val darkColors = buildRitmColors(storage.isAmoled, storage.accentIndex, false)
    /** Тема прямо сейчас — для того, что нельзя задать парой (тексты с цветными вставками). */
    val isLight: Boolean = storage.isLightTheme(context)
    val current: RitmThemeColors = if (isLight) lightColors else darkColors

    fun color(views: RemoteViews, id: Int, method: String, pick: (RitmThemeColors) -> Color) {
        if (auto && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorInt(id, method, pick(lightColors).toArgb(), pick(darkColors).toArgb())
        } else {
            views.setInt(id, method, pick(current).toArgb())
        }
    }

    fun textColor(views: RemoteViews, id: Int, pick: (RitmThemeColors) -> Color) = color(views, id, "setTextColor", pick)

    /** Фон карточки виджета. */
    fun cardBackground(views: RemoteViews, id: Int) = background(views, id, R.drawable.widget_bg_light, R.drawable.widget_bg, R.drawable.widget_bg_auto)

    /** Фон «таблеток» (кнопка обновления, блок «Далі»). */
    fun pillBackground(views: RemoteViews, id: Int) =
        background(views, id, R.drawable.widget_pill_bg_light, R.drawable.widget_pill_bg, R.drawable.widget_pill_bg_auto)

    private fun background(views: RemoteViews, id: Int, light: Int, dark: Int, autoRes: Int) {
        views.setInt(id, "setBackgroundResource", if (auto) autoRes else if (isLight) light else dark)
    }

    /** Подкраска фона (Android 12+): для «таблетки» статуса. */
    fun backgroundTint(views: RemoteViews, id: Int, pick: (RitmThemeColors, Boolean) -> Color) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (auto) {
            views.setColorStateList(id, "setBackgroundTintList",
                ColorStateList.valueOf(pick(lightColors, true).toArgb()), ColorStateList.valueOf(pick(darkColors, false).toArgb()))
        } else {
            views.setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(pick(current, isLight).toArgb()))
        }
    }

    /** Картинка, нарисованная под тему (шкала дня): при «как в системе» — две, лаунчер выберет. */
    fun image(views: RemoteViews, id: Int, render: (RitmThemeColors, Boolean) -> Bitmap) {
        if (auto && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setIcon(id, "setImageIcon",
                Icon.createWithBitmap(render(lightColors, true)), Icon.createWithBitmap(render(darkColors, false)))
        } else {
            views.setImageViewBitmap(id, render(current, isLight))
        }
    }
}

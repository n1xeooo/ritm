package com.nixeo.ritm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Сайт и Telegram-бот «Ритма» — кнопки в шапке главной. */
object SiteLink {
    const val SITE = "https://ritm-poltava.pages.dev/#/"
    const val BOT = "https://t.me/ritm_pl_bot"

    /** Бот откроется в Telegram, а если его нет — в браузере: Android выбирает сам. */
    fun open(context: Context, url: String, lang: AppLanguage) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, lang.tr("Нечем открыть ссылку: ", "Немає чим відкрити посилання: ", "No app to open the link: ") + url, Toast.LENGTH_LONG).show()
        }
    }
}

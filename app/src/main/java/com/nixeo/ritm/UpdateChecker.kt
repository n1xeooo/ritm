package com.nixeo.ritm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Описание новой версии из update.json. */
data class AppUpdate(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val notes: String
)

/**
 * Проверка обновлений без Google Play: приложение скачивает маленький update.json
 * (адрес — ritm.update.url в local.properties) и сравнивает versionCode со своим.
 *
 * Формат update.json:
 * {
 *   "versionCode": 3,
 *   "versionName": "1.2",
 *   "apkUrl": "https://…/ritm-1.2.apk",
 *   "notes": "Что нового — одна-две строки"
 * }
 */
object UpdateChecker {
    /** Не чаще раза в 6 часов при запуске; по кнопке в настройках — всегда. */
    private const val CHECK_INTERVAL_MS = 6 * 3600 * 1000L

    val isConfigured: Boolean get() = BuildConfig.UPDATE_URL.isNotBlank()

    /** Разбор update.json; null — файл битый или в нём нет нужных полей. */
    fun parse(json: String): AppUpdate? = runCatching {
        val o = JSONObject(json)
        val code = o.getInt("versionCode")
        val url = o.getString("apkUrl").trim()
        if (code <= 0 || !(url.startsWith("https://") || url.startsWith("http://"))) return null
        AppUpdate(
            versionCode = code,
            versionName = o.optString("versionName", code.toString()).ifBlank { code.toString() },
            apkUrl = url,
            notes = o.optString("notes", "").trim()
        )
    }.getOrNull()

    /** Обновление, которое стоит показать: новее установленной версии и не отложено пользователем. */
    fun relevant(update: AppUpdate?, installedCode: Int, dismissedCode: Int): AppUpdate? =
        update?.takeIf { it.versionCode > installedCode && it.versionCode > dismissedCode }

    fun isDue(lastCheckMs: Long, nowMs: Long): Boolean = nowMs - lastCheckMs >= CHECK_INTERVAL_MS

    /** Скачивает и разбирает update.json; null — нет связи, адрес не задан или файл не разобрался. */
    suspend fun fetch(): AppUpdate? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null
        runCatching { httpRequest(BuildConfig.UPDATE_URL, accept = "application/json, text/plain, */*") }
            .getOrNull()
            ?.let(::parse)
    }
}

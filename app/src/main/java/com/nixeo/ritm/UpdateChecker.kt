package com.nixeo.ritm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Новая версия из последнего релиза на GitHub. */
data class AppUpdate(
    /** Версия без «v»: «1.2» или «1.2.1». */
    val versionName: String,
    /** Прямая ссылка на APK из файлов релиза. */
    val apkUrl: String,
    /** Размер APK в байтах (0 — неизвестен). */
    val apkSize: Long,
    /** Описание релиза — «что нового». */
    val notes: String,
    /** Страница релиза на GitHub — запасной путь, если скачать в приложении не вышло. */
    val pageUrl: String
)

/**
 * Обновления без Google Play: приложение спрашивает у GitHub последний релиз репозитория
 * (`releases/latest`, черновики и пре-релизы туда не попадают) и сравнивает его тег `v1.2`
 * со своей versionName. APK берётся из файлов релиза. Выпуск — скриптом tools/release.ps1.
 */
object UpdateChecker {
    /** Фоновая проверка — раз в 6 часов: уведомление о версии не должно приходить ночью каждые 15 минут. */
    const val BACKGROUND_INTERVAL_MS = 6 * 3600 * 1000L

    /**
     * При каждом запуске приложения проверяем всегда; при возврате в уже открытое — не чаще раза
     * в 15 минут (лимит GitHub без входа — 60 запросов в час с одного адреса).
     */
    const val FOREGROUND_INTERVAL_MS = 15 * 60 * 1000L

    private val repo: String get() = BuildConfig.UPDATE_REPO

    val isConfigured: Boolean get() = repo.isNotBlank()

    /** Страница всех релизов — для ссылки «История версий». */
    val releasesPage: String get() = "https://github.com/$repo/releases"

    /**
     * Разбор ответа GitHub `GET /repos/{repo}/releases/latest`.
     * null — это не релиз, в нём нет APK или тег не похож на версию.
     */
    fun parseRelease(json: String): AppUpdate? = runCatching {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val version = o.getString("tag_name").trim().removePrefix("v").removePrefix("V")
        if (parseVersion(version) == null) return null
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
            ?: return null
        val url = apk.getString("browser_download_url")
        if (!url.startsWith("https://")) return null
        AppUpdate(
            versionName = version,
            apkUrl = url,
            apkSize = apk.optLong("size", 0L),
            notes = cleanNotes(o.optString("body", "")),
            pageUrl = o.optString("html_url", releasesPage)
        )
    }.getOrNull()

    /**
     * «1.2.3» → [1, 2, 3, 0]; null — не версия. Недостающие части считаются нулями.
     * Буква в конце — исправленный выпуск: «1.2.3a» = «1.2.3.1». Тег такого релиза — v1.2.3.1,
     * чтобы его поняли и старые версии приложения.
     */
    /** Версия для людей: «1.3.2.1» → «1.3.2a», остальные — как есть. */
    fun display(v: String): String {
        val p = v.trim().split('.')
        val n = p.getOrNull(3)?.toIntOrNull()
        return if (p.size == 4 && n != null && n in 1..9) p.take(3).joinToString(".") + ('a' + n - 1) else v
    }

    /** Установленная версия для показа. */
    val installedDisplay: String get() = display(BuildConfig.VERSION_NAME)

    fun parseVersion(v: String): List<Int>? {
        val m = Regex("""(\d+\.\d+\.\d+)([a-i])""").matchEntire(v.trim())
        val parts = if (m != null) m.groupValues[1].split('.') + (m.groupValues[2][0] - 'a' + 1).toString()
        else v.trim().split('.')
        if (parts.isEmpty() || parts.size > 4) return null
        val nums = parts.map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
        return nums + List(4 - nums.size) { 0 }
    }

    /** true, если [candidate] новее [installed] («1.10» новее «1.9»). */
    fun isNewer(candidate: String, installed: String): Boolean {
        val a = parseVersion(candidate) ?: return false
        val b = parseVersion(installed) ?: return true
        for (i in a.indices) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }

    /** Обновление, которое стоит показать: новее установленной и не отложенное («Позже») пользователем. */
    fun relevant(update: AppUpdate?, installed: String, dismissed: String?): AppUpdate? =
        update?.takeIf { isNewer(it.versionName, installed) && (dismissed == null || isNewer(it.versionName, dismissed)) }

    fun isDue(lastCheckMs: Long, nowMs: Long, intervalMs: Long = BACKGROUND_INTERVAL_MS): Boolean =
        nowMs - lastCheckMs >= intervalMs

    /** Markdown описания релиза → простой текст: без заголовков, жирного и ссылок в скобках. */
    fun cleanNotes(body: String): String = body
        .replace("\r", "")
        .lines()
        .filterNot { it.trim().startsWith("#") } // заголовки не тратят строки в карточке
        .map { line ->
            line.trim()
                .replace(Regex("^#+\\s*"), "")
                .replace(Regex("^[-*]\\s+"), "• ")
                .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
                .replace(Regex("\\[(.+?)]\\((.+?)\\)"), "$1")
        }
        .filter { it.isNotBlank() }
        .joinToString("\n")
        .take(3000)

    /**
     * Фоновая проверка (из RitmSyncWorker): не чаще раза в 6 часов, уведомление — один раз на версию
     * и не для той, что пользователь отложил кнопкой «Позже».
     */
    suspend fun checkInBackground(context: android.content.Context, storage: RitmStorage) {
        if (!isConfigured || storage.demoMode) return
        val now = System.currentTimeMillis()
        if (!isDue(storage.lastUpdateCheckMs, now)) return
        val result = fetch()
        if (result is Result.Failed) return
        storage.lastUpdateCheckMs = now
        val update = relevant((result as? Result.Found)?.update, BuildConfig.VERSION_NAME, storage.dismissedUpdateVersion)
            ?: return
        if (storage.notifiedUpdateVersion == update.versionName) return
        storage.notifiedUpdateVersion = update.versionName
        RitmNotifications.showUpdate(context, update, stringsFor(storage.language))
    }

    /** Итог проверки: найден релиз с APK, релизов (с APK) нет, или проверить не удалось. */
    sealed interface Result {
        data class Found(val update: AppUpdate) : Result
        data object NoRelease : Result
        data object Failed : Result
    }

    /** Последний релиз с GitHub. */
    suspend fun fetch(): Result = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext Result.NoRelease
        val conn = (java.net.URL("https://api.github.com/repos/$repo/releases/latest").openConnection()
            as java.net.HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "RitmApp/${BuildConfig.VERSION_NAME} (Android)")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            when (conn.responseCode) {
                in 200..299 -> {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    parseRelease(body)?.let { Result.Found(it) } ?: Result.NoRelease
                }
                404 -> Result.NoRelease // релизов ещё нет
                else -> Result.Failed // 403/429 — лимит запросов, 5xx — сбой GitHub
            }
        } catch (_: Exception) {
            Result.Failed
        } finally {
            conn.disconnect()
        }
    }
}

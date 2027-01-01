package com.nixeo.ritm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Скачивание и установка новой версии прямо из приложения.
 * APK кладётся во внутреннюю папку files/updates (другим приложениям недоступна) и отдаётся
 * системному установщику через FileProvider. Android сам проверит, что APK подписан тем же ключом.
 */
object UpdateInstaller {
    private const val DIR = "updates"

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

    fun apkFile(context: Context, update: AppUpdate) = File(dir(context), "ritm-${update.versionName}.apk")

    /** Уже скачанный и проверенный APK этой версии (если есть) — второй раз не качаем. */
    fun readyFile(context: Context, update: AppUpdate): File? =
        apkFile(context, update).takeIf { it.exists() && verify(context, it, update) == null }

    /**
     * Скачивает APK, сообщая долю от 0 до 1 (или -1, если размер неизвестен).
     * Сначала во временный .part, затем переименовывает — недокачанный файл не примется за готовый.
     */
    suspend fun download(context: Context, update: AppUpdate, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val target = apkFile(context, update)
            val part = File(target.path + ".part")
            part.delete()
            // Мобильный интернет рвётся посреди 20+ МБ — тогда докачиваем с места обрыва (Range), до 4 попыток.
            var attempt = 0
            try {
                while (true) {
                    try {
                        downloadOnce(update, part, onProgress)
                        break
                    } catch (e: IOException) {
                        if (++attempt >= 4) throw e
                        kotlinx.coroutines.delay(2_000L * attempt)
                    }
                }
                target.delete()
                if (!part.renameTo(target)) throw IOException("Не удалось сохранить файл")
                verify(context, target, update)?.let { problem ->
                    target.delete()
                    throw IOException(problem)
                }
                target
            } finally {
                part.delete()
            }
        }

    /** Одна попытка: продолжает [part] с того места, где он оборвался (если сервер умеет Range). */
    private suspend fun downloadOnce(update: AppUpdate, part: File, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            val have = if (part.exists()) part.length() else 0L
            val conn = (URL(update.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "RitmApp/${BuildConfig.VERSION_NAME} (Android)")
                if (have > 0) setRequestProperty("Range", "bytes=$have-")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("HTTP $code")
                val resumed = code == 206 && have > 0
                val total = if (resumed) have + conn.contentLengthLong.coerceAtLeast(0)
                else conn.contentLengthLong.takeIf { it > 0 } ?: update.apkSize
                var done = if (resumed) have else 0L
                var lastReported = -1
                conn.inputStream.use { input ->
                    java.io.FileOutputStream(part, resumed).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            val pct = if (total > 0) (done * 100 / total).toInt() else -1
                            if (pct != lastReported) {
                                lastReported = pct
                                onProgress(if (total > 0) done.toFloat() / total else -1f)
                            }
                        }
                    }
                }
                if (total > 0 && done != total) throw IOException("Файл скачан не полностью")
            } finally {
                conn.disconnect()
            }
        }

    /** Проверка скачанного APK до запуска установщика; null — всё в порядке, иначе причина. */
    @Suppress("DEPRECATION")
    fun verify(context: Context, file: File, update: AppUpdate): String? {
        val lang = RitmStorage(context).language
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: return lang.tr("Файл повреждён — это не APK", "Файл пошкоджено — це не APK", "The file is damaged, it isn't an APK")
        if (info.packageName != context.packageName) return lang.tr("В релизе APK другого приложения", "У релізі APK іншого застосунку", "The release contains another app's APK")
        if (!UpdateChecker.isNewer(info.versionName ?: "", BuildConfig.VERSION_NAME)) {
            return lang.tr("В релизе ${update.versionName} лежит старая версия приложения", "У релізі ${update.versionName} лежить стара версія застосунку", "Release ${update.versionName} contains an old version of the app")
        }
        return null
    }

    /** Разрешено ли «Ритму» устанавливать приложения (Android 8+ спрашивает это отдельно). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Экран системных настроек «Установка неизвестных приложений» для «Ритма». */
    fun openInstallPermission(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Открывает системный установщик для скачанного APK. */
    fun install(context: Context, file: File): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** Удаляет APK старых и уже установленных версий, чтобы они не занимали место. */
    fun cleanup(context: Context) {
        dir(context).listFiles()?.forEach { f ->
            val version = f.name.removePrefix("ritm-").removeSuffix(".apk").removeSuffix(".apk.part")
            if (f.name.endsWith(".part") || !UpdateChecker.isNewer(version, BuildConfig.VERSION_NAME)) f.delete()
        }
    }
}

package com.nixeo.ritm

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Дублирование уведомлений в Telegram через собственного бота пользователя.
 * Сервера у «Ритма» нет, поэтому бот — свой: создаётся в @BotFather, токен вводится в настройках,
 * чат (личный или семейная группа) находится по последнему сообщению боту. Отправляет телефон.
 */
object TelegramRelay {
    /** Сохранённые настройки. */
    data class Config(val token: String, val chatId: String, val chatTitle: String)

    private const val K_TOKEN = "tg_token"
    private const val K_CHAT = "tg_chat"
    private const val K_TITLE = "tg_chat_title"
    private const val K_ON = "tg_enabled"

    fun config(storage: RitmStorage): Config? {
        val p = storage.prefs
        val token = p.getString(K_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val chat = p.getString(K_CHAT, null)?.takeIf { it.isNotBlank() } ?: return null
        return Config(token, chat, p.getString(K_TITLE, "").orEmpty())
    }

    fun isEnabled(storage: RitmStorage): Boolean = storage.prefs.getBoolean(K_ON, false) && config(storage) != null

    fun save(storage: RitmStorage, config: Config?, enabled: Boolean) {
        storage.prefs.edit().apply {
            if (config == null) {
                remove(K_TOKEN); remove(K_CHAT); remove(K_TITLE)
            } else {
                putString(K_TOKEN, config.token); putString(K_CHAT, config.chatId); putString(K_TITLE, config.chatTitle)
            }
            putBoolean(K_ON, enabled && config != null)
        }.apply()
    }

    /** Токен вида «123456789:AA…» — до сети отсекаем явные опечатки. */
    fun looksLikeToken(token: String): Boolean = Regex("^\\d{5,}:[A-Za-z0-9_-]{30,}$").matches(token.trim())

    /** Последний чат, где боту писали: личка или группа. null — сообщений нет или токен неверный. */
    suspend fun findChat(token: String): Result<Pair<String, String>?> = withContext(Dispatchers.IO) {
        runCatching {
            val json = call(token, "getUpdates", emptyMap())
            if (!json.optBoolean("ok")) error(json.optString("description", "Telegram відмовив"))
            val updates = json.getJSONArray("result")
            for (i in updates.length() - 1 downTo 0) {
                val u = updates.getJSONObject(i)
                val msg = u.optJSONObject("message") ?: u.optJSONObject("my_chat_member") ?: u.optJSONObject("channel_post") ?: continue
                val chat = msg.optJSONObject("chat") ?: continue
                val title = chat.optString("title").ifBlank {
                    listOf(chat.optString("first_name"), chat.optString("last_name")).filter { it.isNotBlank() }.joinToString(" ")
                }.ifBlank { chat.optString("username") }
                return@runCatching chat.get("id").toString() to title
            }
            null
        }
    }

    /** Отправить сразу (для «Надіслати тест»). */
    suspend fun sendNow(config: Config, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val json = call(config.token, "sendMessage", mapOf("chat_id" to config.chatId, "text" to text, "disable_web_page_preview" to "true"))
            if (!json.optBoolean("ok")) error(json.optString("description", "Telegram відмовив"))
        }
    }

    /** Поставить в очередь отправку уведомления — уйдёт, как только будет сеть (с повторами). */
    fun enqueue(context: Context, title: String, text: String) {
        val storage = RitmStorage(context)
        if (!isEnabled(storage)) return
        val request = OneTimeWorkRequestBuilder<TelegramWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf("text" to "🔌 $title\n$text"))
            .build()
        WorkManager.getInstance(context.applicationContext).enqueue(request)
    }

    private fun call(token: String, method: String, params: Map<String, String>): JSONObject {
        val conn = (URL("https://api.telegram.org/bot${token.trim()}/$method").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        try {
            val body = params.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
            conn.outputStream.use { it.write(body.toByteArray()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return runCatching { JSONObject(text) }.getOrElse { JSONObject().put("ok", false).put("description", "HTTP ${conn.responseCode}") }
        } finally {
            conn.disconnect()
        }
    }
}

/** Фоновая отправка одного сообщения в Telegram. */
class TelegramWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val storage = RitmStorage(applicationContext)
        val config = TelegramRelay.config(storage) ?: return Result.success()
        if (!TelegramRelay.isEnabled(storage)) return Result.success()
        val text = inputData.getString("text") ?: return Result.success()
        return if (TelegramRelay.sendNow(config, text).isSuccess) Result.success()
        else if (runAttemptCount < 3) Result.retry() else Result.failure()
    }
}

package com.nixeo.ritm.gps

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Сетевой вызов gps.poltava.ua/online.json — тот же запрос, что делает сам сайт
 * (jQuery, параметр time — метка времени в миллисекундах для обхода кэша).
 */
object GpsLiveApi {

    private const val BASE = "https://gps.poltava.ua"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    suspend fun fetchOnline(): String = withContext(Dispatchers.IO) {
        com.nixeo.ritm.SiteFirst.get("$BASE/online.json", readTimeoutMs = 8_000)?.let { return@withContext it }
        val url = URL("$BASE/online.json?time=${System.currentTimeMillis()}")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
            setRequestProperty("X-Requested-With", "XMLHttpRequest")
            setRequestProperty("Referer", "$BASE/")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("сервер ответил ${conn.responseCode}")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

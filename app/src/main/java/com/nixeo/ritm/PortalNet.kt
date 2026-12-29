package com.nixeo.ritm

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Открыть ссылку в браузере (или приложении магазина, если оно её перехватывает). */
internal fun openLink(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

/** Только http(s): чужая страница не должна подсунуть ссылку другого вида. */
internal fun safeUrl(u: String?): String? = u?.trim()?.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }

internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

/** Страница или JSON — сначала с сайта «Ритма», затем прямо от источника; исключение, если не ответили оба. */
internal suspend fun fetchText(url: String, accept: String = "*/*", headers: Map<String, String> = emptyMap()): String = withContext(Dispatchers.IO) {
    SiteFirst.get(url, headers) ?: httpRequest(url, accept = accept, readTimeoutMs = 25_000, headers = headers + ("Accept-Language" to "uk"))
        ?: throw java.io.IOException("Нет ответа: $url")
}

/** Маленькие картинки списков: память ограничена, загрузок одновременно немного. */
internal object NetImages {
    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val gate = Semaphore(4)
    private const val MAX_BYTES = 6 * 1024 * 1024

    fun cached(url: String, px: Int): Bitmap? = cache.get("$px|$url")

    suspend fun load(url: String, px: Int): Bitmap? = cached(url, px) ?: gate.withPermit {
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    setRequestProperty("User-Agent", "RitmApp/1.0 (Android)")
                }
                val bytes = try {
                    if (conn.responseCode !in 200..299 || conn.contentLength > MAX_BYTES) return@runCatching null
                    conn.inputStream.use { it.readBytes() }
                } finally {
                    conn.disconnect()
                }
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var sample = 1
                while (minOf(o.outWidth, o.outHeight) / (sample * 2) >= px) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?.also { cache.put("$px|$url", it) }
            }.getOrNull()
        }
    }
}

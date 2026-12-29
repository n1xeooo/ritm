package com.nixeo.ritm

import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Тревоги официального приложения «Повітряна тривога» (api.ukrainealarm.com).
 * Обычно ответ берём у сайта «Ритма»: он спрашивает API один раз на всех и отдаёт записи Полтавы
 * {"total": N, "list": [...], "at": время ответа}. Сайт не ответил — тот же ответ отдаёт [RESERVE], сервер, который
 * и опрашивает API. Прямой запрос [askDirectly] — последним и только со своим ключом: API пускает один запрос
 * в минуту на ключ, и серверный ключ телефоны отбирали бы у самого сервера.
 */
object UkraineAlarm {
    const val URL = "https://ritm-poltava.pages.dev/api/alarm"
    const val RESERVE = "https://ritm-bot.nixeoj.workers.dev/alarm"

    /** Номера мест в API, от самого «местного». Имя — как в [AlertTexts.place]. */
    private val places = linkedMapOf(
        "1060" to "Полтавська територіальна громада",
        "109" to "Полтавський район",
        "19" to "Полтавська область"
    )
    private val kinds = linkedMapOf(
        "AIR" to "air_raid", "ARTILLERY" to "artillery", "URBAN_FIGHTS" to "urban_fights",
        "CHEMICAL" to "chemical", "NUCLEAR" to "nuclear"
    )
    private val hhmm = DateTimeFormatter.ofPattern("HH:mm")

    private class Hit(val region: String, val type: String, val red: Boolean, val since: Instant?)

    /** null — ответ не похож на отчёт: «тревоги нет» из сбоя делать нельзя. */
    internal fun parse(body: String, lang: AppLanguage, now: Instant = Instant.now()): AlertState? = runCatching {
        val root = JSONObject(body)
        // Где-то в стране тревога есть всегда: пустой отчёт — скорее сбой.
        if (root.optInt("total") <= 0) return null
        // Сервер мог отдать давний ответ: по нему нельзя говорить ни о тревоге, ни об отбое.
        val at = root.text("at")?.let { instant(it) }
        if (at != null && at.isBefore(now.minusMillis(MAX_AGE_MS))) return null
        val list = root.getJSONArray("list")
        val hits = mutableListOf<Hit>()
        for (i in 0 until list.length()) {
            val region = list.getJSONObject(i)
            val alerts = region.optJSONArray("activeAlerts") ?: continue
            for (k in 0 until alerts.length()) {
                val a = alerts.getJSONObject(k)
                // У громады бывают записи её района и области — место берём из самой тревоги.
                val id = placeId(a.text("regionId") ?: region.text("regionId"), region.text("regionName"))
                val type = a.optString("type")
                if (id == null || type == "INFO") continue
                val levels = a.optJSONArray("activeAlertLevels")
                val all = (0 until (levels?.length() ?: 0)).map { levels!!.getJSONObject(it) }
                hits += Hit(
                    region = id, type = type,
                    // Без уровня — красный: лучше перестраховаться.
                    red = all.isEmpty() || all.any { !it.optString("alertLevel").equals("Yellow", ignoreCase = true) },
                    since = all.mapNotNull { instant(it.optString("createdAt")) }.minOrNull() ?: instant(a.optString("lastUpdate"))
                )
            }
        }
        if (hits.isEmpty()) return AlertState(configured = true, active = false, text = "")

        val kindOrder = kinds.keys.toList()
        val placeOrder = places.keys.toList()
        val hit = hits.minWith(compareBy({ placeOrder.indexOf(it.region) }, { kindOrder.indexOf(it.type).let { n -> if (n < 0) 99 else n } }))
        val kindCode = kinds[hit.type] ?: "air_raid"
        val place = places.getValue(hit.region)
        val since = hit.since?.atZone(KYIV_ZONE)?.format(hhmm)
        AlertState(
            configured = true,
            active = true,
            text = AlertTexts.line(kindCode, place, since, lang),
            kind = AlertTexts.kind(kindCode, lang),
            place = place,
            since = since,
            // Опаснее из всех действующих, даже если красный объявлен шире — по району или области.
            level = if (hits.any { it.red }) AlertLevel.RED else AlertLevel.YELLOW,
            kindCode = kindCode
        )
    }.getOrNull()

    /** Место Полтавы по номеру, а без номера — по имени; null — не Полтава. */
    private fun placeId(id: String?, name: String?): String? {
        if (id != null) return id.takeIf { it in places }
        val n = name?.trim() ?: return null
        return when {
            n == "Полтава" || n.contains("м. Полтава") -> "1060"
            !n.startsWith("Полтавськ") -> null
            n.contains("область") -> "19"
            n.contains("район") || n == "Полтавський" -> "109"
            else -> "1060"
        }
    }

    /** Строка или null: optString превратил бы JSON null в слово «null». */
    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifBlank { null }

    private fun instant(s: String): Instant? = runCatching { Instant.parse(s) }.getOrNull()

    private const val MAX_AGE_MS = 5 * 60_000L

    private const val API = "https://api.ukrainealarm.com/api/v3/alerts"

    /** null — в сборке нет отдельного ключа, вышел лимит или API не ответил. */
    internal fun askDirectly(lang: AppLanguage): AlertState? {
        val key = BuildConfig.ALARM_API_KEY.trim().ifEmpty { return null }
        return runCatching { httpRequest(API, headers = mapOf("Authorization" to key)) }.getOrNull()?.let { parseApi(it, lang) }
    }

    /** Ответ самого API — список тревог по всей стране; дальше разбор общий с ответом сайта. */
    internal fun parseApi(body: String, lang: AppLanguage): AlertState? = runCatching {
        val all = org.json.JSONArray(body)
        parse(JSONObject().put("total", all.length()).put("list", all).toString(), lang)
    }.getOrNull()
}

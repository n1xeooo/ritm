package com.nixeo.ritm

import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Тревоги официального приложения «Повітряна тривога» (api.ukrainealarm.com).
 * API пускает один запрос в минуту на ключ, поэтому телефоны не ходят туда сами: ключ и общий кэш —
 * на сервере сайта «Ритма», а он отдаёт записи Полтавы: {"total": N, "list": [...]}.
 */
object UkraineAlarm {
    const val URL = "https://ritm-poltava.pages.dev/api/alarm"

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
    internal fun parse(body: String, lang: AppLanguage): AlertState? = runCatching {
        val root = JSONObject(body)
        // Где-то в стране тревога есть всегда: пустой отчёт — скорее сбой.
        if (root.optInt("total") <= 0) return null
        val list = root.getJSONArray("list")
        val hits = mutableListOf<Hit>()
        for (i in 0 until list.length()) {
            val region = list.getJSONObject(i)
            val alerts = region.optJSONArray("activeAlerts") ?: continue
            for (k in 0 until alerts.length()) {
                val a = alerts.getJSONObject(k)
                // У громады бывают записи её района и области — место берём из самой тревоги.
                val id = a.optString("regionId").ifEmpty { region.optString("regionId") }
                val type = a.optString("type")
                if (id !in places || type == "INFO") continue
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

    private fun instant(s: String): Instant? = runCatching { Instant.parse(s) }.getOrNull()

    /** Сколько ждать основной источник, прежде чем спросить запасной. */
    internal const val PATIENCE_MS = 3 * 60_000L

    /**
     * Источники узнают об отбое не одновременно: скачок между ними дал бы ложный отбой и повторную тревогу.
     * Поэтому при коротком сбое держим прежнее состояние. [lastOkMs] = null — основной ещё не отвечал.
     */
    internal fun useFallback(lastOkMs: Long?, nowMs: Long): Boolean = lastOkMs == null || nowMs - lastOkMs >= PATIENCE_MS
}

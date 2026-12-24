package com.nixeo.ritm


/** Где переставляются плитки: карточки главной, карточки «Міста» и квадраты «Полтава зараз». */
enum class OrderArea(val prefKey: String, val defaults: List<String>) {
    HOME("order_home", listOf("welcome", "hero", "city_now", "prices", "phones")),
    CITY("order_city", listOf("alert", "services")),
    NOW("order_now", listOf("weather", "air", "alert", "transport"));

    fun label(id: String, lang: AppLanguage): String = when (this) {
        HOME -> when (id) {
            "hero" -> lang.tr("Свет сейчас и таймер", "Світло зараз і таймер")
            "city_now" -> lang.tr("Полтава сейчас", "Полтава зараз")
            "welcome" -> lang.tr("Приветствие и фото", "Вітання й фото")
            "prices" -> lang.tr("Где дешевле", "Де дешевше")
            else -> lang.tr("Важные телефоны", "Важливі телефони")
        }
        CITY -> when (id) {
            "alert" -> lang.tr("Тревога и укрытия", "Тривога й укриття")
            "services" -> lang.tr("Все разделы", "Усі розділи")
            else -> id
        }
        NOW -> when (id) {
            "weather" -> lang.tr("Погода", "Погода")
            "air" -> lang.tr("Воздух", "Повітря")
            "alert" -> lang.tr("Тревога", "Тривога")
            else -> lang.tr("Транспорт", "Транспорт")
        }
    }
}

object CardOrder {
    /** Сохранённый порядок, дополненный новыми плитками: каждая встаёт после той, за которой стоит обычно. */
    fun normalize(area: OrderArea, saved: List<String>): List<String> {
        val known = saved.filter { it in area.defaults }.distinct()
        return area.defaults.foldIndexed(known) { i, list, id ->
            if (id in list) list
            else list.toMutableList().apply { add(if (i == 0) 0 else indexOf(area.defaults[i - 1]) + 1, id) }
        }
    }

    fun load(storage: RitmStorage, area: OrderArea): List<String> =
        normalize(area, storage.prefs.getString(area.prefKey, null).orEmpty().split(',').filter { it.isNotBlank() })

    fun save(storage: RitmStorage, area: OrderArea, order: List<String>) {
        storage.prefs.edit().putString(area.prefKey, order.joinToString(",")).apply()
    }

    fun loadHidden(storage: RitmStorage, area: OrderArea): Set<String> =
        cleanHidden(area, storage.prefs.getString(area.prefKey + "_hidden", null).orEmpty().split(','))

    /** Только известные плитки и только те, что можно прятать: иначе экран мог бы остаться пустым. */
    internal fun cleanHidden(area: OrderArea, saved: List<String>): Set<String> =
        saved.fold(emptySet()) { done, id -> if (id in area.defaults && canHide(area, id, done)) done + id else done }

    fun saveHidden(storage: RitmStorage, area: OrderArea, hidden: Set<String>) {
        storage.prefs.edit().putString(area.prefKey + "_hidden", hidden.joinToString(",")).apply()
    }

    /** Карточку света и список разделов (в нём вход в настройки) не прячем, последнюю видимую — тоже. */
    fun canHide(area: OrderArea, id: String, hidden: Set<String>): Boolean =
        !(area == OrderArea.HOME && id == "hero") && !(area == OrderArea.CITY && id == "services") && (area.defaults - hidden - id).isNotEmpty()

    /** Сдвинуть плитку на [delta] позиций (−1 — выше, +1 — ниже). */
    fun move(order: List<String>, id: String, delta: Int): List<String> {
        val from = order.indexOf(id)
        val to = from + delta
        if (from < 0 || to !in order.indices) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
}

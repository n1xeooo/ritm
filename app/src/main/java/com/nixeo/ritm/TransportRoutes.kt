package com.nixeo.ritm

import com.nixeo.ritm.gps.GpsOnlineParser

/**
 * Действующие маршруты Полтавы — ровно те, что перечислены на gps.poltava.ua (кнопки маршрутов на главной).
 * В online.json встречаются и несуществующие записи (Т1, Т5п, Т8, Т15п, А37, служебные _za/_nn/unk/new,
 * пустые null) — они в приложении не показываются.
 */
data class PoltavaRoute(
    val type: String,      // "trol" или "bus" — как на сайте
    val number: String,
    val nameUk: String,
    val nameRu: String
) {
    /** Идентификатор маршрута на сайте: pt_trol3, pt_bus31. */
    val id: String get() = "pt_$type$number"
    val isTrolleybus: Boolean get() = type == "trol"
    /** Названия остановок — имена собственные: для всех языков, кроме русского, показываем как на табличках, по-украински. */
    fun name(lang: AppLanguage): String = if (lang == AppLanguage.RU) nameRu else nameUk
    fun kind(lang: AppLanguage): String = if (isTrolleybus) {
        lang.tr("Троллейбус", "Тролейбус", "Trolleybus", "Oberleitungsbus", "トロリーバス", "ترولي باص", "טרוליבוס")
    } else {
        lang.tr("Автобус", "Автобус", "Bus", "Bus", "バス", "حافلة", "אוטובוס")
    }
}

/** Маршрут вместе с числом машин на линии сейчас. */
data class TransportLine(val route: PoltavaRoute, val online: Int)

object PoltavaRoutes {
    val all: List<PoltavaRoute> = listOf(
        PoltavaRoute("trol", "2", "Південний вокзал — с. Розсошенці", "Южный вокзал — с. Россошенцы"),
        PoltavaRoute("trol", "3", "Завод ГРЛ — Склозавод", "Завод ГРЛ — Стеклозавод"),
        PoltavaRoute("trol", "4", "Завод ГРЛ — Південний вокзал", "Завод ГРЛ — Южный вокзал"),
        PoltavaRoute("trol", "5", "Кільцевий: Половки, Браїлки", "Кольцевой: Половки, Браилки"),
        PoltavaRoute("trol", "6", "Завод ГРЛ — Південний вокзал", "Завод ГРЛ — Южный вокзал"),
        PoltavaRoute("trol", "7", "Інститут зв'язку — с. Розсошенці", "Институт связи — с. Россошенцы"),
        PoltavaRoute("trol", "12", "Інститут зв'язку — м-н Левада", "Институт связи — мкр. Левада"),
        PoltavaRoute("trol", "15", "Кільцевий: Алмазний, Половки", "Кольцевой: Алмазный, Половки"),
        PoltavaRoute("trol", "16", "Київський вокзал — вул. Героїв України", "Киевский вокзал — ул. Героев Украины"),
        PoltavaRoute("bus", "21", "Кільцевий: Половки, Браїлки", "Кольцевой: Половки, Браилки"),
        PoltavaRoute("bus", "22", "Кільцевий: Алмазний, Половки", "Кольцевой: Алмазный, Половки"),
        PoltavaRoute("bus", "31", "с. Івонченці — Критий ринок", "с. Ивонченцы — Крытый рынок"),
        PoltavaRoute("bus", "32", "с. Вакуленці — Центр", "с. Вакуленцы — Центр"),
        PoltavaRoute("bus", "33", "вул. Патріарха Мстислава — Обласна дослідна станція", "ул. Патриарха Мстислава — Областная опытная станция"),
        PoltavaRoute("bus", "35", "Критий ринок — МБЗ", "Крытый рынок — МБЗ"),
        PoltavaRoute("bus", "36", "Критий ринок — с. Лісок", "Крытый рынок — с. Лисок"),
        PoltavaRoute("bus", "38", "Критий ринок — с. Червоний Шлях", "Крытый рынок — с. Червоный Шлях"),
        PoltavaRoute("bus", "39", "Ринок — вул. Ромашкова", "Рынок — ул. Ромашковая"),
        PoltavaRoute("bus", "40", "Критий ринок — с. Рибці", "Крытый рынок — с. Рыбцы"),
        PoltavaRoute("bus", "42", "Політехніка — вул. Семена Антонця", "Политехника — ул. Семена Антонца"),
        PoltavaRoute("bus", "45", "Критий ринок — с. Дальні Яківці — с. Червоний Шлях", "Крытый рынок — с. Дальние Яковцы — с. Червоный Шлях"),
        PoltavaRoute("bus", "55", "Критий ринок — с. Яківці", "Крытый рынок — с. Яковцы"),
        PoltavaRoute("bus", "56", "Огнівка — Юрівка", "Огневка — Юровка"),
        PoltavaRoute("bus", "57", "Огнівка — Юрівка", "Огневка — Юровка"),
        PoltavaRoute("bus", "58", "Критий ринок — вул. Лугова", "Крытый рынок — ул. Луговая"),
        PoltavaRoute("bus", "65", "Критий ринок — с. Дублянщина", "Крытый рынок — с. Дублянщина")
    )

    fun byId(id: String?): PoltavaRoute? = all.firstOrNull { it.id == id }

    /** Только действующие маршруты, в порядке каталога; число машин берётся из online.json (нет записи — 0). */
    fun lines(summaries: List<GpsOnlineParser.RouteSummary>): List<TransportLine> {
        val online = summaries.associate { "${it.type}:${it.route}" to it.online }
        return all.map { TransportLine(it, online["${it.type}:${it.number}"] ?: 0) }
    }
}

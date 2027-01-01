package com.nixeo.ritm

import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

internal fun money(v: Double): String = "%.2f".format(Locale.US, v).replace('.', ',')

@Composable
fun PricesScreen(rates: String?) {
    val lang = LocalRitmStrings.current.lang
    var basket by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(lang.tr("По товару", "За товаром", "By product"), !basket, { basket = false }, Modifier.weight(1f))
            Chip(lang.tr("Мой набор", "Мій набір", "My basket"), basket, { basket = true }, Modifier.weight(1f))
        }
        if (basket) BasketView(rates) else ProductView(rates)
    }
}

@Composable
private fun ProductView(rates: String?) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    var category by rememberSaveable { mutableStateOf("moloko") }
    var query by rememberSaveable { mutableStateOf("") }
    var shop by remember { mutableStateOf<Shop?>(null) }
    var allTwins by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val guess = remember(query) { GoodsSearch.complete(query) }
    // Неизвестное слово ищем с трёх букв; из подсказок — с первой.
    val word = if (guess.known || guess.word.length > 2) guess.word else ""
    var group by remember { mutableStateOf<PriceGroup?>(null) }
    LaunchedEffect(category, word, attempt) {
        allTwins = false
        if (word.isNotEmpty()) { delay(450); group = Prices.search(word, guess.known) } else group = Prices.category(category)
    }
    val g = group
    val offers by remember(g, shop) { derivedStateOf { g?.let { Prices.offers(it, shop) }.orEmpty() } }
    val twins by remember(g) { derivedStateOf { g?.let { Prices.twins(it) }.orEmpty() } }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        if (rates != null) item(key = "rates") { RatesLine(rates) }
        item(key = "search") {
            ServiceSearch(query, { query = it }, lang.tr("Поиск среди всех товаров", "Пошук серед усіх товарів", "Search all products"), lang.tr("Шоколад, шампунь, Jacobs", "Шоколад, шампунь, Jacobs", "Шоколад, шампунь, Jacobs"))
        }
        item(key = "chips") {
            if (query.isNotBlank() && guess.known) ChipScroll {
                Chip(guess.word, true, { query = guess.word })
                guess.more.forEach { w -> Chip(w, false, { query = w }) }
            } else ChipScroll {
                Prices.categories.forEach { k -> Chip(lang.tr(k.ru, k.uk), word.isEmpty() && k.id == category, { category = k.id; query = "" }) }
            }
        }
        if (g == null) return@LazyColumn
        val kinds = if (word.isEmpty()) Prices.kinds[category] else null
        item(key = "top") {
            GlassCard(Modifier.fillMaxWidth(), raised = true) {
                if (kinds != null) {
                    SectionHeader(lang.tr("Дешевле всего, грн за кг", "Найдешевше, грн за кг", "Cheapest, UAH per kg"))
                    Spacer(Modifier.height(8.dp))
                    PriceTable(kinds.map { it to g })
                } else {
                    SectionHeader(lang.tr("Выгоднее всего", "Найвигідніше", "Best deal"))
                    BestRows(g)
                }
            }
        }
        if (g.failed.isNotEmpty() && !g.busy) item(key = "failed") {
            ServiceState(lang.tr("Не ответили: ", "Не відповіли: ", "Not responding: ") + g.failed.joinToString { it.title }, onRetry = { Prices.retry(g); attempt++ })
        }
        if (twins.isNotEmpty()) item(key = "twins") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(lang.tr("Одинаковый товар в разных магазинах", "Однаковий товар у різних магазинах", "Same product in different stores"))
                (if (allTwins) twins else twins.take(6)).forEach { TwinRow(it) }
                if (!allTwins && twins.size > 6) {
                    Spacer(Modifier.height(12.dp))
                    Chip(lang.tr("Показать все (${twins.size})", "Показати всі (${twins.size})", "Show all (${twins.size})"), false, { allTwins = true }, Modifier.fillMaxWidth())
                }
            }
        }
        // Список ниже бывает на сотни товаров — пояснение держим над ним.
        item(key = "note") { PricesNote() }
        item(key = "shops") {
            Text(lang.tr("Все предложения", "Усі пропозиції", "All offers") + if (offers.isEmpty()) "" else " · ${offers.size}", color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
            ChipScroll {
                Chip(lang.tr("Все магазины", "Усі магазини", "All stores"), shop == null, { shop = null })
                Shop.entries.forEach { s -> Chip(s.title, shop == s, { shop = s }) }
            }
        }
        if (offers.isEmpty()) item(key = "none") {
            ServiceState(if (g.busy) lang.tr("Собираю цены…", "Збираю ціни…", "Collecting prices…") else lang.tr("Ничего не нашлось. Попробуйте название короче или другой магазин.", "Нічого не знайдено. Спробуйте коротшу назву або інший магазин.", "Nothing found. Try a shorter name or another store."))
        } else items(offers, key = { it.shop.name + it.url }) { OfferRow(it) }
    }
}

@Composable
internal fun PricesNote() {
    val lang = LocalRitmStrings.current.lang
    ServiceNote(lang.tr(
        "Цены из онлайн-каталогов, обновляются раз в час: «Сільпо» — самая низкая цена среди четырёх магазинов Полтавы, METRO — Полтава, АТБ — магазины Полтавы. На полке цена может отличаться. Сравниваем самый дешёвый товар каждого вида, а не одинаковое качество.",
        "Ціни з онлайн-каталогів, оновлюються раз на годину: «Сільпо» — найнижча ціна серед чотирьох магазинів Полтави, METRO — Полтава, АТБ — магазини Полтави. На полиці ціна може відрізнятися. Порівнюємо найдешевший товар кожного виду, а не однакову якість.", "Prices from online catalogues, updated hourly: Silpo is the lowest price among four Poltava stores, METRO is Poltava, ATB is the Poltava stores. Shelf prices may differ. We compare the cheapest product of each kind, not equal quality."
    ))
}

/** Название с фасовкой: «Сільпо» пишет её отдельно от названия. */
internal fun fullTitle(p: Product): String = if (p.size.isEmpty() || p.kilo) p.title else "${p.title}, ${p.size}"

/** Мелкая подпись «46,44 грн за л»: по ней сравниваем разные упаковки. Для весового и штучного не нужна. */
internal fun perUnit(p: Product): String? = p.per?.takeIf { !p.kilo && p.unit != "шт" }?.let { "${money(it)} грн за ${p.unit}" }

/** По строке на магазин: цена упаковки, как на сайте. Выбираем самую выгодную за килограмм или литр. */
@Composable
private fun BestRows(g: PriceGroup) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val best = Shop.entries.associateWith { Prices.best(g, it) }
    val prices = best.values.mapNotNull { it?.per }
    val min = prices.minOrNull()?.takeIf { !g.busy && prices.size > 1 }
    Shop.entries.forEach { shop ->
        val p = best[shop]
        val per = p?.per
        Row(
            Modifier.fillMaxWidth().then(if (p != null) Modifier.livePress(RoundedCornerShape(14.dp), { openLink(context, p.url) }, rim = false) else Modifier).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NetImage(p?.image, Modifier.size(46.dp), RitmIcon.CART, 46.dp, ContentScale.Fit)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(shop.title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (min != null && per == min) StatusPillBadge(lang.tr("выгоднее всего", "найвигідніше", "best deal"), c.ok)
                }
                Text(
                    when {
                        p != null -> fullTitle(p)
                        g.waiting(shop) -> lang.tr("Собираю цены…", "Збираю ціни…", "Collecting prices…")
                        shop in g.failed -> lang.tr("Магазин сейчас не отвечает", "Магазин зараз не відповідає", "The store isn't responding right now")
                        g.shops[shop].orEmpty().any { it.available } -> lang.tr("Есть в списке ниже, но в другой фасовке", "Є у списку нижче, але в іншому фасуванні", "Listed below, but in a different pack size")
                        g.shops[shop].orEmpty().isNotEmpty() -> lang.tr("Сейчас нет в наличии", "Зараз немає в наявності", "Out of stock right now")
                        else -> lang.tr("Такого товара нет", "Такого товару немає", "No such product")
                    },
                    color = c.textSecondary, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            if (p != null) {
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(lang.units("${money(p.price)} грн"), color = if (per == min) c.ok else c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    (if (p.kilo) "за кг" else perUnit(p))?.let { Text(lang.units(it), color = c.textSecondary, fontSize = 11.sp) }
                }
            }
        }
    }
}

/** Таблица из уже посчитанных цен — для главной. */
@Composable
internal fun PriceCells(rows: List<PriceRow>, cells: List<List<Double?>>, waiting: Boolean) =
    PriceTable(emptyList(), cells = rows.mapIndexed { i, r -> r to (cells.getOrNull(i) ?: Shop.entries.map { null }) }, waiting = waiting)

/** Таблица «товар × магазин»; самая низкая цена — зелёная с галочкой. */
@Composable
private fun PriceTable(
    rows: List<Pair<PriceRow, PriceGroup?>>,
    cells: List<Pair<PriceRow, List<Double?>>>? = null, waiting: Boolean = false
) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    @Composable
    fun line(name: String, note: String, cells: List<String>, low: Int, bold: Boolean) = Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1.35f)) {
            Text(name, color = c.textPrimary, fontSize = 13.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, lineHeight = 16.sp)
            if (note.isNotEmpty()) Text(note, color = c.textSecondary, fontSize = 11.sp)
        }
        cells.forEachIndexed { i, t ->
            Text(
                if (i == low) "✓ $t" else t, color = if (i == low) c.ok else c.textPrimary, fontSize = 13.sp, maxLines = 1, softWrap = false,
                fontWeight = if (i == low || bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.End, modifier = Modifier.weight(1f)
            )
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(1.35f))
        Shop.entries.forEach { Text(it.title, color = c.textSecondary, fontSize = 13.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f)) }
    }
    rows.forEach { (row, g) ->
        val values = Shop.entries.map { s -> g?.let { Prices.best(it, s, row)?.per?.times(row.count) } }
        val low = if (g == null || g.busy || values.count { it != null } < 2) -1 else values.indexOf(values.filterNotNull().min())
        line(lang.tr(row.ru, row.uk), lang.units(row.text), values.mapIndexed { i, v -> v?.let { lang.units(money(it)) } ?: if (g == null || g.waiting(Shop.entries[i])) "…" else "—" }, low, false)
    }
    cells?.forEachIndexed { i, (row, values) ->
        if (i > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(ritmTint(0.08f)))
        val low = if (values.count { it != null } < 2) -1 else values.indexOf(values.filterNotNull().min())
        line(lang.tr(row.ru, row.uk), lang.units(row.text), values.map { v -> v?.let { lang.units(money(it)) } ?: if (waiting) "…" else "—" }, low, false)
    }
}

@Composable
private fun TwinRow(same: List<Product>) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Top) {
        NetImage(same.firstNotNullOfOrNull { it.image }, Modifier.size(46.dp), RitmIcon.CART, 46.dp, ContentScale.Fit)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(same[0].title, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            // Как в таблице «Де дешевше»: дешевле всего — зелёным с галочкой. Строка открывает товар в магазине.
            same.forEachIndexed { i, p ->
                val low = i == 0 && same[1].price > p.price
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 36.dp).livePress(RoundedCornerShape(8.dp), { openLink(context, p.url) }, rim = false),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(p.shop.title, color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(
                        (if (low) "✓ " else "") + lang.units("${money(p.price)} грн"), color = if (low) c.ok else c.textPrimary,
                        fontSize = 15.sp, fontWeight = if (low) FontWeight.Bold else FontWeight.Medium
                    )
                    Spacer(Modifier.width(6.dp))
                    RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(16.dp).rotate(-90f))
                }
            }
        }
    }
}

@Composable
private fun OfferRow(p: Product) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().livePress(RoundedCornerShape(14.dp), { openLink(context, p.url) }, rim = false)
            .background(if (c.light) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f) else ritmTint(0.06f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NetImage(p.image, Modifier.size(52.dp), RitmIcon.CART, 52.dp, ContentScale.Fit)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(fullTitle(p), color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                p.shop.title + (if (p.available) "" else lang.tr(" · нет в наличии", " · немає в наявності", " · out of stock")) + (perUnit(p)?.let { " · ${lang.units(it)}" } ?: ""),
                color = c.textSecondary, fontSize = 13.sp
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(lang.units("${money(p.price)} грн"), color = if (p.available) c.textPrimary else c.textSecondary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (p.kilo) Text(lang.units("за кг"), color = c.textSecondary, fontSize = 11.sp)
            if (p.old != null && p.old > p.price) Text(lang.units(money(p.old)), color = c.textSecondary, fontSize = 13.sp, textDecoration = TextDecoration.LineThrough)
        }
    }
}

/** «Мой набор»: сколько стоит выбранное в каждом магазине. */

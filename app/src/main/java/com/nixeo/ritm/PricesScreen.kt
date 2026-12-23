package com.nixeo.ritm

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

private fun money(v: Double): String = "%.2f".format(Locale.US, v).replace('.', ',')

@Composable
fun PricesScreen() {
    val lang = LocalRitmStrings.current.lang
    var basket by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(lang.tr("По товару", "За товаром"), !basket, { basket = false }, Modifier.weight(1f))
            Chip(lang.tr("Мой набор", "Мій набір"), basket, { basket = true }, Modifier.weight(1f))
        }
        if (basket) BasketView() else ProductView()
    }
}

@Composable
private fun ProductView() {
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
        item(key = "search") {
            ServiceSearch(query, { query = it }, lang.tr("Поиск среди всех товаров", "Пошук серед усіх товарів"), lang.tr("Шоколад, шампунь, Jacobs", "Шоколад, шампунь, Jacobs"))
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
                    SectionHeader(RitmIcon.CART, lang.tr("Дешевле всего, грн за кг", "Найдешевше, грн за кг"))
                    Spacer(Modifier.height(8.dp))
                    PriceTable(kinds.map { it to g })
                } else {
                    SectionHeader(RitmIcon.CART, lang.tr("Выгоднее всего", "Найвигідніше"))
                    BestRows(g)
                }
            }
        }
        if (g.failed.isNotEmpty() && !g.busy) item(key = "failed") {
            ServiceState(lang.tr("Не ответили: ", "Не відповіли: ") + g.failed.joinToString { it.title }, onRetry = { Prices.retry(g); attempt++ })
        }
        if (twins.isNotEmpty()) item(key = "twins") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.SEARCH, lang.tr("Одинаковый товар в разных магазинах", "Однаковий товар у різних магазинах"))
                (if (allTwins) twins else twins.take(6)).forEach { TwinRow(it) }
                if (!allTwins && twins.size > 6) {
                    Spacer(Modifier.height(12.dp))
                    Chip(lang.tr("Показать все (${twins.size})", "Показати всі (${twins.size})"), false, { allTwins = true }, Modifier.fillMaxWidth())
                }
            }
        }
        // Список ниже бывает на сотни товаров — пояснение держим над ним.
        item(key = "note") { PricesNote() }
        item(key = "shops") {
            Text(lang.tr("Все предложения", "Усі пропозиції") + if (offers.isEmpty()) "" else " · ${offers.size}", color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
            ChipScroll {
                Chip(lang.tr("Все магазины", "Усі магазини"), shop == null, { shop = null })
                Shop.entries.forEach { s -> Chip(s.title, shop == s, { shop = s }) }
            }
        }
        if (offers.isEmpty()) item(key = "none") {
            ServiceState(if (g.busy) lang.tr("Собираю цены…", "Збираю ціни…") else lang.tr("Ничего не нашлось. Попробуйте название короче или другой магазин.", "Нічого не знайдено. Спробуйте коротшу назву або інший магазин."))
        } else items(offers, key = { it.shop.name + it.url }) { OfferRow(it) }
    }
}

@Composable
private fun PricesNote() {
    val lang = LocalRitmStrings.current.lang
    ServiceNote(lang.tr(
        "Цены из онлайн-каталогов, обновляются раз в час: «Сільпо» — самая низкая цена среди четырёх магазинов Полтавы, METRO — Полтава, АТБ — общий каталог без выбора города. На полке цена может отличаться. Сравниваем самый дешёвый товар каждого вида, а не одинаковое качество.",
        "Ціни з онлайн-каталогів, оновлюються раз на годину: «Сільпо» — найнижча ціна серед чотирьох магазинів Полтави, METRO — Полтава, АТБ — загальний каталог без вибору міста. На полиці ціна може відрізнятися. Порівнюємо найдешевший товар кожного виду, а не однакову якість."
    ))
}

/** Название с фасовкой: «Сільпо» пишет её отдельно от названия. */
private fun fullTitle(p: Product): String = if (p.size.isEmpty() || p.kilo) p.title else "${p.title}, ${p.size}"

/** Мелкая подпись «46,44 грн за л»: по ней сравниваем разные упаковки. Для весового и штучного не нужна. */
private fun perUnit(p: Product): String? = p.per?.takeIf { !p.kilo && p.unit != "шт" }?.let { "${money(it)} грн за ${p.unit}" }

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
                    if (min != null && per == min) StatusPillBadge(lang.tr("выгоднее всего", "найвигідніше"), c.ok)
                }
                Text(
                    when {
                        p != null -> fullTitle(p)
                        g.waiting(shop) -> lang.tr("Собираю цены…", "Збираю ціни…")
                        shop in g.failed -> lang.tr("Магазин сейчас не отвечает", "Магазин зараз не відповідає")
                        g.shops[shop].orEmpty().any { it.available } -> lang.tr("Есть в списке ниже, но в другой фасовке", "Є у списку нижче, але в іншому фасуванні")
                        g.shops[shop].orEmpty().isNotEmpty() -> lang.tr("Сейчас нет в наличии", "Зараз немає в наявності")
                        else -> lang.tr("Такого товара нет", "Такого товару немає")
                    },
                    color = c.textSecondary, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            if (p != null) {
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text("${money(p.price)} грн", color = if (per == min) c.ok else c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    (if (p.kilo) "за кг" else perUnit(p))?.let { Text(it, color = c.textSecondary, fontSize = 11.sp) }
                }
            }
        }
    }
}

/** Таблица из уже посчитанных цен — для главной. */
@Composable
internal fun PriceCells(rows: List<PriceRow>, cells: List<List<Double?>>, waiting: Boolean) =
    PriceTable(emptyList(), cells = rows.mapIndexed { i, r -> r to (cells.getOrNull(i) ?: Shop.entries.map { null }) }, waiting = waiting)

/** Таблица «товар × магазин»; самая низкая цена — зелёная с галочкой. [total] — строка «Разом». */
@Composable
private fun PriceTable(
    rows: List<Pair<PriceRow, PriceGroup?>>, total: Pair<String, List<Double>>? = null,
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
        Shop.entries.forEach { Text(it.title, color = c.textSecondary, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f)) }
    }
    rows.forEach { (row, g) ->
        val values = Shop.entries.map { s -> g?.let { Prices.best(it, s, row)?.per?.times(row.count) } }
        val low = if (g == null || g.busy || values.count { it != null } < 2) -1 else values.indexOf(values.filterNotNull().min())
        line(lang.tr(row.ru, row.uk), row.text, values.mapIndexed { i, v -> v?.let(::money) ?: if (g == null || g.waiting(Shop.entries[i])) "…" else "—" }, low, false)
    }
    cells?.forEachIndexed { i, (row, values) ->
        if (i > 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(ritmTint(0.08f)))
        val low = if (values.count { it != null } < 2) -1 else values.indexOf(values.filterNotNull().min())
        line(lang.tr(row.ru, row.uk), row.text, values.map { v -> v?.let(::money) ?: if (waiting) "…" else "—" }, low, false)
    }
    if (total != null) line(lang.tr("Итого", "Разом"), total.first, total.second.map(::money), if (rows.any { it.second?.busy != false }) -1 else total.second.indexOf(total.second.min()), true)
}

@Composable
private fun TwinRow(same: List<Product>) {
    val c = LocalRitmColors.current
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Top) {
        NetImage(same.firstNotNullOfOrNull { it.image }, Modifier.size(46.dp), RitmIcon.CART, 46.dp, ContentScale.Fit)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(same[0].title, color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            ChipScroll {
                same.forEachIndexed { i, p -> Chip("${p.shop.title} ${money(p.price)}", i == 0 && same[1].price > p.price, { openLink(context, p.url) }) }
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
        Modifier.fillMaxWidth().livePress(RoundedCornerShape(16.dp), { openLink(context, p.url) }, rim = false)
            .background(if (c.light) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f) else ritmTint(0.06f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NetImage(p.image, Modifier.size(52.dp), RitmIcon.CART, 52.dp, ContentScale.Fit)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(fullTitle(p), color = c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                p.shop.title + (if (p.available) "" else lang.tr(" · нет в наличии", " · немає в наявності")) + (perUnit(p)?.let { " · $it" } ?: ""),
                color = c.textSecondary, fontSize = 12.sp
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("${money(p.price)} грн", color = if (p.available) c.textPrimary else c.textSecondary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            if (p.kilo) Text("за кг", color = c.textSecondary, fontSize = 11.sp)
            if (p.old != null && p.old > p.price) Text(money(p.old), color = c.textSecondary, fontSize = 12.sp, textDecoration = TextDecoration.LineThrough)
        }
    }
}

/** «Мой набор»: сколько стоит выбранное в каждом магазине. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BasketView() {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val storage = remember { RitmStorage(context) }
    var chosen by remember { mutableStateOf(storage.priceBasket) }
    var groups by remember { mutableStateOf<Map<String, PriceGroup>>(emptyMap()) }
    var attempt by remember { mutableIntStateOf(0) }
    val rows = Prices.basket.filter { it.uk in chosen }
    LaunchedEffect(chosen, attempt) { groups = rows.map { it.category }.distinct().associateWith { Prices.category(it) } }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item(key = "pick") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(RitmIcon.CART, lang.tr("Что покупаем", "Що купуємо"))
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Prices.basket.forEach { b ->
                        Chip(lang.tr(b.ru, b.uk), b.uk in chosen, {
                            chosen = if (b.uk in chosen) chosen - b.uk else chosen + b.uk
                            storage.priceBasket = chosen
                        })
                    }
                }
            }
        }
        if (rows.isEmpty()) item(key = "empty") { ServiceState(lang.tr("Выберите хотя бы один товар.", "Оберіть хоча б один товар.")) }
        else item(key = "table") {
            GlassCard(Modifier.fillMaxWidth(), raised = true) {
                val full = rows.mapNotNull { r ->
                    val g = groups[r.category] ?: return@mapNotNull null
                    Shop.entries.map { s -> Prices.best(g, s, r)?.per?.times(r.count) ?: return@mapNotNull null }
                }
                val sums = Shop.entries.indices.map { i -> full.sumOf { it[i] } }
                val left = rows.count { groups[it.category]?.busy != false }
                if (full.isNotEmpty()) {
                    val min = sums.min()
                    Text(
                        if (left > 0) lang.tr("Собираю цены…", "Збираю ціни…") else lang.tr("Дешевле всего: ", "Найдешевше: ") + Shop.entries[sums.indexOf(min)].title,
                        color = c.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (left > 0) lang.tr("Осталось товаров: $left", "Залишилося товарів: $left")
                        else lang.tr("Разница с самым дорогим — ${money(sums.max() - min)} грн", "Різниця з найдорожчим — ${money(sums.max() - min)} грн"),
                        color = c.textSecondary, fontSize = 13.sp
                    )
                    Spacer(Modifier.height(10.dp))
                }
                PriceTable(rows.map { it to groups[it.category] }, if (full.isEmpty()) null else lang.tr("товаров: ${full.size}", "товарів: ${full.size}") to sums)
                if (left == 0 && full.size < rows.size) {
                    Spacer(Modifier.height(8.dp))
                    ServiceNote(lang.tr("В сумму входят только товары, которые есть во всех трёх магазинах.", "У суму входять лише товари, які є в усіх трьох магазинах."))
                }
            }
        }
        val failed = groups.values.filter { it.failed.isNotEmpty() && !it.busy }
        if (failed.isNotEmpty()) item(key = "failed") {
            ServiceState(lang.tr("Часть цен не загрузилась.", "Частина цін не завантажилася."), onRetry = { failed.forEach(Prices::retry); attempt++ })
        }
        item(key = "note") { PricesNote() }
    }
}

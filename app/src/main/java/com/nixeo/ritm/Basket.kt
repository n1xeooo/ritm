package com.nixeo.ritm

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Строка списка покупок: привычный товар из [Prices.basket] или конкретный, найденный поиском. */
data class BasketItem(
    val id: String,
    /** Что искать; пусто — это привычный товар, его раздел известен. */
    val query: String = "",
    val name: String = "",
    /** «Тот же товар» в другом магазине узнаём по этому ключу. */
    val key: String? = null,
    /** Нужное количество в [unit]: литры, килограммы. */
    val amount: Double? = null,
    val unit: String = "",
    val qty: Int = 1,
    /** Выбранное вручную: магазин → ссылка товара. */
    val pick: Map<Shop, String> = emptyMap()
) {
    val row: PriceRow? get() = if (query.isEmpty()) Prices.basket.firstOrNull { it.uk == id } else null
    val want: Double? get() = row?.count ?: amount
}

/** Что берём в магазине. */
sealed interface Choice {
    data object Wait : Choice
    data object Failed : Choice
    data object None : Choice
    /** [other] — фасовка заметно отличается от нужной. */
    data class Take(val product: Product, val other: Boolean = false) : Choice
}

class BasketRow(val item: BasketItem, val got: List<Choice>) {
    fun taken(shop: Int): Product? = (got[shop] as? Choice.Take)?.product
    /** Выгоднее всего за литр или килограмм; -1 — сравнить нельзя. */
    val best: Int
        get() {
            if (got.any { it == Choice.Wait }) return -1
            val all = got.indices.mapNotNull(::taken)
            val per = got.indices.map { i -> taken(i)?.takeIf { it.available }?.per }
            if (all.map { it.unit }.distinct().size != 1 || per.count { it != null } < 2) return -1
            return per.indexOf(per.filterNotNull().min())
        }
}

class BasketTotal(
    /** Сумма и число найденных товаров по магазинам. */
    val sums: List<Double>, val found: List<Int>,
    /** Самый дешёвый магазин по товарам, которые есть везде; -1 — сравнивать нечего. */
    val winner: Int, val common: Int, val difference: Double,
    /** Если каждый товар брать там, где он дешевле. */
    val mixed: Double, val waiting: Int, val otherSizes: Boolean
)

object Basket {
    /** Каталог или поиск, где искать товар. Вызывать из главного потока. */
    fun load(item: BasketItem): PriceGroup = item.row?.let { Prices.category(it.category) } ?: GoodsSearch.complete(item.query).let { Prices.search(it.word, it.known) }

    fun choose(item: BasketItem, g: PriceGroup?, shop: Shop): Choice {
        if (g == null || shop !in g.shops) return Choice.Wait
        val all = g.shops[shop] ?: return Choice.Failed
        item.pick[shop]?.let { url -> all.firstOrNull { it.url == url } }?.let { return Choice.Take(it, !near(item, it)) }
        if (item.key != null) all.firstOrNull { it.key == item.key && it.available }?.let { return Choice.Take(it) }
        val fit = Prices.fit(g, shop, item.row)
        val p = fit.firstOrNull { near(item, it) } ?: fit.firstOrNull() ?: return Choice.None
        return Choice.Take(p, !near(item, p))
    }

    /** Фасовка близка к нужной: 900 г вместо литра — да, 200 г — нет. */
    fun near(item: BasketItem, p: Product): Boolean {
        val want = item.want ?: return true
        val has = p.amount
        return p.kilo || ((item.unit.isEmpty() || p.unit == item.unit) && has != null && has >= want * 0.78 && has <= want * 1.28)
    }

    /** Цена на кассе: весовое — за нужное количество, остальное — целыми упаковками. */
    fun cost(item: BasketItem, p: Product): Double = (if (p.kilo) p.price * (item.want ?: 1.0) else p.price) * item.qty

    /** На что заменить: сначала та же фасовка, затем выгоднее. */
    fun options(item: BasketItem, g: PriceGroup, shop: Shop): List<Product> {
        val list = if (item.row?.only != null) Prices.fit(g, shop, item.row) else g.shops[shop].orEmpty().filter { it.available && it.fits && it.lead != 1 }
        return list.sortedWith(compareByDescending<Product> { near(item, it) }.thenByDescending { it.lead }.thenBy { it.per ?: Double.MAX_VALUE })
    }

    fun total(rows: List<BasketRow>): BasketTotal {
        val shops = Shop.entries.indices
        fun price(r: BasketRow, i: Int) = r.taken(i)?.takeIf { it.available }?.let { cost(r.item, it) }
        val everywhere = rows.filter { r -> shops.all { price(r, it) != null } }
        val fair = shops.map { i -> everywhere.sumOf { price(it, i)!! } }
        val waiting = rows.count { r -> r.got.any { it == Choice.Wait } }
        return BasketTotal(
            sums = shops.map { i -> rows.sumOf { price(it, i) ?: 0.0 } },
            found = shops.map { i -> rows.count { price(it, i) != null } },
            winner = if (everywhere.isEmpty() || waiting > 0) -1 else fair.indexOf(fair.min()),
            common = everywhere.size, difference = fair.max() - fair.min(),
            mixed = rows.sumOf { r -> shops.mapNotNull { price(r, it) }.minOrNull() ?: 0.0 },
            waiting = waiting, otherSizes = rows.any { r -> r.got.any { it is Choice.Take && it.other } }
        )
    }

    // ---------- Хранение ----------

    fun encode(items: List<BasketItem>): String = JSONArray().apply {
        items.forEach { r ->
            put(JSONObject().put("id", r.id).put("q", r.query).put("name", r.name).put("unit", r.unit).put("qty", r.qty).apply {
                r.key?.let { put("key", it) }
                r.amount?.let { put("n", it) }
                put("pick", JSONObject().apply { r.pick.forEach { (s, url) -> put(s.name, url) } })
            })
        }
    }.toString()

    fun decode(text: String): List<BasketItem> = runCatching {
        JSONArray(text).objects().map { o ->
            val pick = o.optJSONObject("pick")
            BasketItem(
                o.getString("id"), o.optString("q"), o.optString("name"), o.optString("key").ifEmpty { null }, o.optDouble("n").takeUnless { it.isNaN() },
                o.optString("unit"), o.optInt("qty", 1).coerceIn(1, MAX_QTY), Shop.entries.mapNotNull { s -> pick?.optString(s.name)?.ifEmpty { null }?.let { s to it } }.toMap()
            )
        }.filter { it.query.isNotEmpty() || it.row != null }
    }.getOrDefault(emptyList())

    const val MAX_QTY = 20
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BasketView(vm: RitmViewModel) {
    val rates = vm.ratesText
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val storage = remember { RitmStorage(context) }
    var list by remember { mutableStateOf(storage.basketItems) }
    var groups by remember { mutableStateOf<Map<String, PriceGroup>>(emptyMap()) }
    var attempt by remember { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var shown by remember(query) { mutableIntStateOf(6) }
    // Где открыта замена: товар и магазин.
    var swap by remember { mutableStateOf<Pair<String, Shop>?>(null) }

    fun save(next: List<BasketItem>) { list = next; storage.basketItems = next; vm.basketSaved() }
    fun change(id: String, edit: (BasketItem) -> BasketItem) = save(list.map { if (it.id == id) edit(it) else it })

    LaunchedEffect(list.map { it.id }, attempt) {
        groups = list.associate { it.id to Basket.load(it) }
    }
    val guess = remember(query) { GoodsSearch.complete(query) }
    val word = if (guess.known || guess.word.length > 2) guess.word else ""
    var found by remember { mutableStateOf<PriceGroup?>(null) }
    LaunchedEffect(word, attempt) {
        if (word.isEmpty()) { found = null; return@LaunchedEffect }
        delay(450)
        found = Prices.search(word, guess.known)
    }
    val rows by remember(list, groups) { derivedStateOf { list.map { r -> BasketRow(r, Shop.entries.map { Basket.choose(r, groups[r.id], it) }) } } }
    val total by remember(list, groups) { derivedStateOf { Basket.total(rows) } }
    // Цены собраны целиком — запоминаем их для истории.
    var history by remember { mutableStateOf(PriceHistory.load(context)) }
    val settled = list.isNotEmpty() && list.all { groups[it.id]?.busy == false }
    LaunchedEffect(settled, list, groups) {
        if (settled) history = withContext(Dispatchers.IO) { PriceHistory.record(context, rows, replace = false) }
    }

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        if (rates != null) item(key = "rates") { RatesLine(rates) }
        item(key = "add") {
            GlassCard(Modifier.fillMaxWidth()) {
                SectionHeader(lang.tr("Добавить товар", "Додати товар", "Add product"))
                Spacer(Modifier.height(6.dp))
                ServiceSearch(query, { query = it }, lang.tr("Найти конкретный товар", "Знайти конкретний товар", "Find a specific product"), lang.tr("Йогурт Чудо, Jacobs, Fairy", "Йогурт Чудо, Jacobs, Fairy", "Йогурт Чудо, Jacobs, Fairy"))
                val g = found
                if (query.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    if (guess.known) ChipScroll {
                        Chip(guess.word, true, { query = guess.word })
                        guess.more.forEach { w -> Chip(w, false, { query = w }) }
                    }
                    val offers = remember(g) { derivedStateOf { g?.let { x -> Prices.offers(x, null).filter { it.available } }.orEmpty() } }.value
                    when {
                        word.isEmpty() -> ServiceNote(lang.tr("Введите хотя бы три буквы.", "Введіть щонайменше три літери.", "Enter at least three letters."))
                        offers.isEmpty() -> ServiceNote(
                            if (g == null || g.busy) lang.tr("Ищу в магазинах…", "Шукаю в магазинах…", "Searching the stores…") else lang.tr("Ничего не нашлось. Попробуйте название короче.", "Нічого не знайдено. Спробуйте коротшу назву.", "Nothing found. Try a shorter name."),
                            Modifier.padding(top = 8.dp)
                        )
                        else -> {
                            offers.take(shown).forEach { p ->
                                PickRow(p, withShop = true, chosen = false, icon = RitmIcon.PLUS) {
                                    val id = "q:" + p.url
                                    if (list.any { it.id == id }) change(id) { it.copy(qty = (it.qty + 1).coerceAtMost(Basket.MAX_QTY)) }
                                    else save(listOf(BasketItem(id, guess.word, fullTitle(p), p.key, if (p.kilo) 1.0 else p.amount, p.unit, 1, mapOf(p.shop to p.url))) + list)
                                    query = ""
                                    focus.clearFocus()
                                }
                            }
                            if (offers.size > shown) Chip(lang.tr("Показать ещё (${offers.size - shown})", "Показати ще (${offers.size - shown})", "Show more (${offers.size - shown})"), false, { shown += 12 }, Modifier.fillMaxWidth())
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(lang.tr("Или добавьте привычное:", "Або додайте звичне:", "Or add the usual:"), color = c.textSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Prices.basket.forEach { b ->
                        val on = list.any { it.id == b.uk }
                        Chip(lang.tr(b.ru, b.uk), on, { save(if (on) list.filter { it.id != b.uk } else list + BasketItem(b.uk)) })
                    }
                }
            }
        }
        if (list.isEmpty()) item(key = "empty") {
            ServiceState(lang.tr("Список пуст. Найдите товар или выберите из привычных.", "Список порожній. Знайдіть товар або оберіть зі звичних.", "The list is empty. Find a product or pick one of the usual."))
        } else {
            item(key = "total") { TotalCard(total, rows.size) }
            item(key = "watch") {
                GlassCard(Modifier.fillMaxWidth()) {
                    SettingSwitch(
                        RitmIcon.BELL, lang.tr("Сообщать, когда подешевеет", "Повідомляти, коли подешевшає", "Tell me when it gets cheaper"),
                        lang.tr("Проверяем раз в день. Здесь же появится график цены за месяц.", "Перевіряємо раз на день. Тут само з'явиться графік ціни за місяць.", "Checked once a day. A price chart for the month will appear here too."),
                        vm.notifyPrices, vm::updateNotifyPrices
                    )
                }
            }
        }

        items(rows, key = { it.item.id }) { r ->
            ItemCard(
                r, groups[r.item.id], history[r.item.id].orEmpty(), swap?.takeIf { it.first == r.item.id }?.second,
                onQty = { d -> change(r.item.id) { it.copy(qty = (it.qty + d).coerceIn(1, Basket.MAX_QTY)) } },
                onDrop = { save(list.filter { it.id != r.item.id }) },
                onSwap = { s -> swap = if (swap == r.item.id to s) null else r.item.id to s },
                onPick = { s, p -> change(r.item.id) { it.copy(pick = it.pick + (s to p.url)) }; swap = null }
            )
        }
        val failed = groups.values.distinct().filter { it.failed.isNotEmpty() && !it.busy }
        if (failed.isNotEmpty()) item(key = "failed") {
            ServiceState(lang.tr("Часть цен не загрузилась.", "Частина цін не завантажилася.", "Some prices didn't load."), onRetry = { failed.forEach(Prices::retry); attempt++ })
        }
        if (list.isNotEmpty()) item(key = "clear") {
            Chip(lang.tr("Очистить список", "Очистити список", "Clear list"), false, { save(emptyList()); swap = null }, Modifier.fillMaxWidth())
        }
        item(key = "note") { PricesNote() }
    }
}

/** Суммы по магазинам и где дешевле купить всё вместе. */
@Composable
private fun TotalCard(t: BasketTotal, count: Int) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    GlassCard(Modifier.fillMaxWidth(), raised = true) {
        Text(
            when {
                t.waiting > 0 -> lang.tr("Собираю цены…", "Збираю ціни…", "Collecting prices…")
                t.winner >= 0 -> lang.tr("Дешевле всего: ", "Найдешевше: ", "Cheapest: ") + Shop.entries[t.winner].title
                else -> lang.tr("Итого", "Разом", "Total")
            }, color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold
        )
        Text(
            when {
                t.waiting > 0 -> lang.tr("Осталось товаров: ${t.waiting}", "Залишилося товарів: ${t.waiting}", "Products left: ${t.waiting}")
                t.winner >= 0 -> (if (t.common < count) lang.tr("Сравнили ${t.common} из $count товаров, которые есть везде. ", "Порівняно ${t.common} із $count товарів, які є всюди. ", "Comparing ${t.common} of $count products that every store has. ") else "") +
                    lang.tr("Разница с самым дорогим — ", "Різниця з найдорожчим — ", "Difference from the most expensive: ") + lang.units(money(t.difference) + " грн")
                else -> lang.tr("Нет товаров, которые были бы во всех трёх магазинах", "Немає товарів, які були б в усіх трьох магазинах", "No product is available in all three stores")
            }, color = c.textSecondary, fontSize = 13.sp, lineHeight = 17.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Shop.entries.forEachIndexed { i, s ->
                val low = i == t.winner
                Column(Modifier.weight(1f).background(if (low) c.ok.copy(alpha = 0.16f) else ritmTint(0.06f), RoundedCornerShape(18.dp)).padding(horizontal = 10.dp, vertical = 9.dp)) {
                    Text(s.title, color = c.textSecondary, fontSize = 13.sp)
                    Text(lang.units(money(t.sums[i])), color = if (low) c.ok else c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(if (t.found[i] == count) lang.tr("все товары", "усі товари", "all products") else lang.tr("${t.found[i]} из $count", "${t.found[i]} із $count", "${t.found[i]} of $count"), color = c.textSecondary, fontSize = 11.sp)
                }
            }
        }
        if (t.waiting == 0 && count > 1) {
            Spacer(Modifier.height(10.dp))
            Text(lang.tr("Если каждый товар брать там, где он дешевле: ", "Якщо кожен товар брати там, де він коштує найменше: ", "If you buy each product where it costs the least: ") + lang.units(money(t.mixed) + " грн"), color = c.textPrimary, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (t.otherSizes) {
            Spacer(Modifier.height(4.dp))
            ServiceNote(lang.tr("Есть товары в другой фасовке: для них смотрите цену за кг или литр.", "Є товари з іншою фасовкою: для них дивіться ціну за кг або літр.", "Some products come in a different pack size: compare the price per kg or litre."))
        }
    }
}

/** Один товар списка: количество и что за него возьмут в каждом магазине. */
@Composable
private fun ItemCard(r: BasketRow, g: PriceGroup?, history: Map<Shop, PriceLine>, open: Shop?, onQty: (Int) -> Unit, onDrop: () -> Unit, onSwap: (Shop) -> Unit, onPick: (Shop, Product) -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val row = r.item.row
    val name = row?.let { lang.tr(it.ru, it.uk) } ?: r.item.name
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, color = c.textPrimary, fontSize = if (row != null) 18.sp else 15.sp, lineHeight = if (row != null) 22.sp else 19.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (row != null) Text(lang.units(row.text), color = c.textSecondary, fontSize = 13.sp)
            }
            Spacer(Modifier.width(8.dp))
            Row(Modifier.background(ritmTint(0.07f), RoundedCornerShape(50)), verticalAlignment = Alignment.CenterVertically) {
                Step(RitmIcon.MINUS, lang.tr("Меньше", "Менше", "Less"), r.item.qty > 1) { onQty(-1) }
                Text("${r.item.qty}", color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.width(24.dp))
                Step(RitmIcon.PLUS, lang.tr("Больше", "Більше", "More"), r.item.qty < Basket.MAX_QTY) { onQty(1) }
            }
            Box(Modifier.size(38.dp).livePress(CircleShape, onDrop, rim = false), contentAlignment = Alignment.Center) {
                RitmIconView(RitmIcon.CROSS, c.textSecondary, Modifier.size(14.dp), lang.tr("Убрать «$name»", "Прибрати «$name»", "Remove “$name”"))
            }
        }
        val points = remember(history) { PriceHistory.daily(history) }
        PriceMonth(points, remember(history) { PriceHistory.drop(history, PriceHistory.today()) }, row?.text)
        Shop.entries.forEachIndexed { i, s ->
            Spacer(Modifier.height(8.dp))
            ShopCell(r, i, s, r.best == i, open == s) { onSwap(s) }
        }
        // При закрытии список замен ещё сворачивается — помним, какой он был.
        var last by remember { mutableStateOf(open) }
        if (open != null) last = open
        Unfold(open != null) {
            val shop = last
            if (shop != null && g != null) {
                val options = remember(g, r.item, shop) { derivedStateOf { Basket.options(r.item, g, shop) } }.value
                var shown by remember(shop) { mutableIntStateOf(6) }
                val now = r.taken(shop.ordinal)
                Spacer(Modifier.height(12.dp))
                Text(shop.title + lang.tr(": на что заменить", ": на що замінити", ": replacements"), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                options.take(shown).forEach { p -> PickRow(p, withShop = false, chosen = p.url == now?.url, icon = null) { onPick(shop, p) } }
                if (options.size > shown) Chip(lang.tr("Показать ещё (${options.size - shown})", "Показати ще (${options.size - shown})", "Show more (${options.size - shown})"), false, { shown += 12 }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Step(icon: RitmIcon, spoken: String, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Box(
        Modifier.size(38.dp).graphicsLayer { alpha = if (enabled) 1f else 0.35f }.livePress(RoundedCornerShape(50), { if (enabled) onClick() }, rim = false),
        contentAlignment = Alignment.Center
    ) { RitmIconView(icon, c.textPrimary, Modifier.size(16.dp), spoken) }
}

@Composable
private fun ShopCell(r: BasketRow, index: Int, shop: Shop, low: Boolean, open: Boolean, onSwap: () -> Unit) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val context = LocalContext.current
    val shape = RoundedCornerShape(18.dp)
    val got = r.got[index]
    Column(Modifier.fillMaxWidth().background(ritmTint(0.03f), shape).border(if (low) 1.5.dp else 1.dp, if (low) c.ok else ritmTint(0.12f), shape).padding(10.dp)) {
        Row {
            Text(shop.title, color = c.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (low) Text(lang.tr("Выгоднее всего", "Найвигідніше", "Best deal"), color = c.ok, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        if (got !is Choice.Take) {
            Text(
                when (got) {
                    Choice.Failed -> lang.tr("Магазин не отвечает", "Магазин не відповідає", "The store isn't responding")
                    Choice.None -> lang.tr("Нет в каталоге", "Немає в каталозі", "Not in the catalogue")
                    else -> lang.tr("Ищу…", "Шукаю…", "Searching…")
                }, color = c.textSecondary, fontSize = 13.sp
            )
            return@Column
        }
        val p = got.product
        Row(Modifier.fillMaxWidth().livePress(RoundedCornerShape(18.dp), { openLink(context, p.url) }, rim = false, growDp = 2f), verticalAlignment = Alignment.CenterVertically) {
            NetImage(p.image, Modifier.size(44.dp), RitmIcon.CART, 44.dp, ContentScale.Fit)
            Spacer(Modifier.width(10.dp))
            Text(fullTitle(p), color = c.textPrimary, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(lang.units(money(Basket.cost(r.item, p)) + " грн"), color = if (low) c.ok else c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                val want = r.item.want ?: 1.0
                val portion = if (want < 1) "${(want * 1000).roundToInt()} г" else want.toString().removeSuffix(".0").replace('.', ',') + " кг"
                val about = if (!p.available) lang.tr("нет в наличии", "немає в наявності", "out of stock")
                    else listOfNotNull(if (p.kilo) lang.units("$portion · ${money(p.price)} за кг") else perUnit(p)?.let(lang::units), lang.tr("другая фасовка", "інша фасовка", "other pack size").takeIf { got.other }).joinToString(" · ")
                if (about.isNotEmpty()) Text(about, color = if (p.available) c.textSecondary else c.warning, fontSize = 11.sp, lineHeight = 14.sp)
            }
            Chip(if (open) lang.tr("Закрыть", "Закрити", "Close") else lang.tr("Заменить", "Замінити", "Replace"), open, onSwap)
        }
    }
}

/** Товар в списке выбора: в поиске — добавить, в замене — взять вместо нынешнего. */
@Composable
private fun PickRow(p: Product, withShop: Boolean, chosen: Boolean, icon: RitmIcon?, onClick: () -> Unit) {
    val c = LocalRitmColors.current
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).livePress(RoundedCornerShape(18.dp), onClick, rim = false, growDp = 2f)
            .then(if (chosen) Modifier.background(ritmTint(0.1f)) else Modifier).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NetImage(p.image, Modifier.size(44.dp), RitmIcon.CART, 44.dp, ContentScale.Fit)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(fullTitle(p), color = c.textPrimary, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val about = listOfNotNull(p.shop.title.takeIf { withShop }, if (p.kilo) LocalRitmStrings.current.lang.units("за кг") else perUnit(p)?.let(LocalRitmStrings.current.lang::units)).joinToString(" · ")
            if (about.isNotEmpty()) Text(about, color = c.textSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Text(LocalRitmStrings.current.lang.units(money(p.price)), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        if (icon != null) {
            Spacer(Modifier.width(8.dp))
            RitmIconView(icon, c.accent, Modifier.size(18.dp))
        }
    }
}

/** Курс НБУ одной строкой возле цен. */
@Composable
internal fun RatesLine(text: String) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    val (date, usd, eur) = lang.units(text).split('|')
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = lang.tr("Курс НБУ $date: доллар $usd, евро $eur", "Курс НБУ $date: долар $usd, євро $eur", "NBU rates $date: dollar $usd, euro $eur") },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Text(lang.tr("Курс НБУ", "Курс НБУ", "NBU rates"), color = c.textSecondary, fontSize = 13.sp)
        listOf("$" to usd, "€" to eur).forEach { (sign, v) ->
            Spacer(Modifier.width(16.dp))
            Text("$sign ", color = c.textSecondary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(v, color = c.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
    }
}

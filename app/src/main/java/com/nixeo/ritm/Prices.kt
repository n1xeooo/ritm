package com.nixeo.ritm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.parser.Parser
import java.util.Locale

/*
 * Цены на продукты: «Сільпо», АТБ и METRO рядом — за килограмм, литр или десяток.
 * Правила сравнения те же, что на портале «Ритма» (js/prices.js, js/search.js).
 */

enum class Shop(val title: String) { SILPO("Сільпо"), ATB("АТБ"), METRO("METRO") }

data class Product(
    val shop: Shop,
    val title: String,
    val price: Double,
    val url: String,
    val old: Double? = null,
    val size: String = "",
    /** Цена за килограмм (весовой товар). */
    val kilo: Boolean = false,
    val brand: String = "",
    val bundle: Int = 1,
    val image: String? = null,
    val unit: String = "",
    /** Сколько [unit] в упаковке; null — магазин не указал. */
    val amount: Double? = null,
    /** Насколько товар подходит к запросу: 1 — упомянут, 2 — он и есть, 3 — с него начинается название. */
    val lead: Int = 0,
    /** false — в каталоге есть, но сейчас раскуплен: показываем в конце списка, в сравнение не берём. */
    val available: Boolean = true,
    /** false — лежит в том же разделе магазина, но это другой товар (сгущёнка среди молока). */
    val fits: Boolean = true,
    val key: String? = null
) {
    val per: Double? get() = amount?.let { price / it }
}

/** yes/no — какие товары раздела берём; max — наибольшая фасовка для «дешевле всего»; dense — кг в литре. */
class PriceCategory(
    val id: String, val ru: String, val uk: String, val unit: String,
    silpo: String, atb: String, metro: String,
    yes: String? = null, no: String? = null, val max: Double = 5.0, val dense: Double = 1.0
) {
    val sections = mapOf(Shop.SILPO to silpo, Shop.ATB to atb, Shop.METRO to metro)
    private val yes = yes?.let { Regex(it) }
    private val no = no?.let { Regex(it) }
    fun accepts(title: String): Boolean = named(title) && no?.containsMatchIn(PoeAddressRepository.normalize(title)) != true
    fun named(title: String): Boolean = yes?.containsMatchIn(PoeAddressRepository.normalize(title)) != false
}

/** Строка таблицы «товар × магазин»: вид товара внутри раздела и сколько единиц считать. */
class PriceRow(val category: String, val ru: String, val uk: String, val count: Double, val text: String, only: String? = null) {
    val only: Regex? = only?.let { Regex(it) }
}

/** Что ответили магазины по разделу или запросу. */
class PriceGroup internal constructor(var unit: String, val max: Double) {
    /** Нет ключа — ещё ждём; null — магазин не ответил. */
    val shops = mutableStateMapOf<Shop, List<Product>?>()
    var busy by mutableStateOf(false)
        internal set
    /** Нашлись товары, которые так и называются, — «дешевле всего» ищем только среди них. */
    var strict = false
        internal set
    internal var at = 0L
    val failed: List<Shop> get() = Shop.entries.filter { it in shops && shops[it] == null }
    fun waiting(shop: Shop) = shop !in shops && busy
    val all: List<Product> get() = Shop.entries.flatMap { shops[it].orEmpty() }
}

object Prices {
    val categories = listOf(
        PriceCategory("moloko", "Молоко", "Молоко", "л", "moloko-253", "398-moloko", "milk-metro", "молоко", "продукт|молоковмисн|згущ|сух|напи|какао|кокос|мигдал|вивс|рослин|соев|коктейл|сир|рисов|смак|полуниц|банан|шокол"),
        PriceCategory("yaitsia", "Яйца", "Яйця", "10 шт", "kuriachi-iaitsia-4977", "381-yaytsya-kuryachi-perepelini", "chicken-eggs-metro", "яйц", "перепел|варен|очищ|чищен", max = 3.0),
        PriceCategory("khlib", "Хлеб", "Хліб", "кг", "khlib-5139", "331-khlib", "bakery-products-metro", "хлиб|батон", "хлибц|крихт|квас"),
        PriceCategory("krupy", "Гречка", "Гречка", "кг", "grechka-4872", "395-krupi", "buckwheat-metro", "греч", "пластивц|хлибц"),
        PriceCategory("rys", "Рис", "Рис", "кг", "rys-4873", "395-krupi", "rice-metro", "рис(?![а-я])", "борошн"),
        PriceCategory("makarony", "Макароны", "Макарони", "кг", "makarony-4884", "348-makaronni-virobi", "pasta-metro", null, "лазан|швидк|соус"),
        PriceCategory("oliia", "Подсолнечное масло", "Олія", "л", "soniashnykova-oliia-4905", "olia-ta-ocet", "sunflower-oil-metro", "соняш|соняч", "спрей", dense = 0.92),
        PriceCategory("tsukor", "Сахар", "Цукор", "кг", "tsukor-4902", "312-tsukor", "sugar-1-metro", "цукор", "пудр|ванил|замин|тростин|пресован|рафинад"),
        PriceCategory("boroshno", "Мука", "Борошно", "кг", "pshenychne-boroshno-4889", "341-boroshno", "flour-metro", "борошн", "рисов|вивс|кукур|греч|мигдал|житн|сумиш"),
        PriceCategory("smetana", "Сметана", "Сметана", "кг", "smetana-4376", "329-smetana", "sour-cream-metro", "сметан", "продукт|молоковмисн"),
        PriceCategory("kefir", "Кефир", "Кефір", "л", "kefir-riazhanka-airan-4984", "316-kislomolochni-napoi", "kefir-metro", "кефир"),
        PriceCategory("maslo", "Сливочное масло", "Масло", "кг", "maslo-4980", "414-maslo-i-margarin", "sweet-butter-metro", "масло", "продукт|маргарин|спред|арахис|шокол|ги(?![а-я])|топлен"),
        PriceCategory("syr", "Твёрдый сыр", "Твердий сир", "кг", "tverdi-i-napivtverdi-syry-5008", "433-siri-tverdi", "hard-cheese-metro", "сир", "соус|снек|продукт|моц+арел|бринз|фета|плавлен|камамбер|вершков|кисломол"),
        PriceCategory("kurka", "Курица", "Курятина", "кг", "kuriatyna-4426", "344-m-yaso-okholodzhene", "chicken-metro", "кур", "свин|ялович"),
        PriceCategory("ovochi", "Овощи", "Овочі", "кг", "ovochi-4808", "289-ovochi", "vegetables-metro", null, "микс|салат|сумиш"),
        PriceCategory("frukty", "Фрукты", "Фрукти", "кг", "frukty-4791", "288-frukti-yagodi", "fruits-metro"),
        PriceCategory("kava", "Кофе", "Кава", "кг", "kava-5110", "286-kava-kakao", "coffee-metro", "кава|кави", """какао|напи|вершк|3\s*в\s*1|капсул|стик|цикор"""),
        PriceCategory("voda", "Вода", "Вода", "л", "voda-5087", "367-voda", "mineral-water-metro", "вода", "сик|смак|солодк|лимон", max = 10.0)
    )
    private val byId = categories.associateBy { it.id }

    /** Разделы, где «дешевле всего» имеет смысл лишь внутри вида: филе с филе, картошка с картошкой. */
    val kinds: Map<String, List<PriceRow>> = mapOf(
        "kurka" to listOf(
            kind("kurka", "Филе", "Філе", "филе(?! стег)"), kind("kurka", "Бедро", "Стегно", "стегн"),
            kind("kurka", "Голень", "Гомілка", "гомилк"), kind("kurka", "Крыло", "Крило", "крил"), kind("kurka", "Тушка", "Тушка", "тушка")
        ),
        "ovochi" to listOf(
            kind("ovochi", "Картофель", "Картопля", "картопл"), kind("ovochi", "Морковь", "Морква", "морк"),
            kind("ovochi", "Лук", "Цибуля", "цибуля(?! (зелен|порей))"), kind("ovochi", "Капуста", "Капуста", """капуста( молода)?( билокач|$| \d)"""),
            kind("ovochi", "Свёкла", "Буряк", "буряк"), kind("ovochi", "Огурцы", "Огірки", "огир"), kind("ovochi", "Помидоры", "Помідори", "томат|помидор")
        ),
        "frukty" to listOf(
            kind("frukty", "Яблоки", "Яблука", "яблук"), kind("frukty", "Бананы", "Банани", "банан"), kind("frukty", "Апельсины", "Апельсини", "апельсин"),
            kind("frukty", "Мандарины", "Мандарини", "мандарин"), kind("frukty", "Лимоны", "Лимони", "лимон"), kind("frukty", "Груши", "Груші", "груш")
        )
    )
    private fun kind(cat: String, ru: String, uk: String, only: String) = PriceRow(cat, ru, uk, 1.0, "1 кг", only)
    private val processed = Regex("асорти|набир|маринад|маринов|копчен|солон|квашен|варен|фарш|сушен")

    val basket = listOf(
        PriceRow("moloko", "Молоко", "Молоко", 1.0, "1 л"), PriceRow("yaitsia", "Яйца", "Яйця", 1.0, "10 шт"),
        PriceRow("khlib", "Хлеб", "Хліб", 0.5, "500 г"), PriceRow("maslo", "Сливочное масло", "Масло", 0.2, "200 г"),
        PriceRow("smetana", "Сметана", "Сметана", 0.3, "300 г"), PriceRow("krupy", "Гречка", "Гречка", 1.0, "1 кг"),
        PriceRow("rys", "Рис", "Рис", 1.0, "1 кг"), PriceRow("makarony", "Макароны", "Макарони", 0.5, "500 г"),
        PriceRow("oliia", "Подсолнечное масло", "Олія", 1.0, "1 л"), PriceRow("tsukor", "Сахар", "Цукор", 1.0, "1 кг"),
        PriceRow("boroshno", "Мука", "Борошно", 1.0, "1 кг"), PriceRow("kurka", "Куриное филе", "Філе куряче", 1.0, "1 кг", "филе"),
        PriceRow("ovochi", "Картофель", "Картопля", 1.0, "1 кг", "картопл"), PriceRow("ovochi", "Морковь", "Морква", 1.0, "1 кг", "морк"),
        PriceRow("ovochi", "Лук", "Цибуля", 1.0, "1 кг", "цибул"), PriceRow("syr", "Твёрдый сыр", "Твердий сир", 0.2, "200 г")
    )
    val basketDefault = listOf("Молоко", "Яйця", "Хліб", "Масло", "Гречка", "Олія", "Цукор", "Картопля")

    // ---------- Загрузка ----------

    private const val HOUR = 3_600_000L
    /** Свой scope: ушли с экрана — раздел всё равно догрузится и останется в памяти. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val gate = Semaphore(2)
    private val groups = HashMap<String, PriceGroup>()

    /** Раздел каталога; при первом обращении (и раз в час) загружается. Вызывать из главного потока. */
    fun category(id: String): PriceGroup {
        val cat = byId.getValue(id)
        val g = groups.getOrPut(id) { PriceGroup(cat.unit, cat.max) }
        start(g) {
            gate.withPermit {
                coroutineScope {
                    Shop.entries.map { shop ->
                        async {
                            val got = runCatching {
                                val list = loadPages(shop, { b, p -> sectionUrl(shop, cat.sections.getValue(shop), p, b) })
                                withContext(Dispatchers.Default) {
                                    // У АТБ разделы общие (все крупы вместе) — чужое там не показываем; у остальных раздел показываем целиком.
                                    list.filter { shop != Shop.ATB || cat.named(it.title) }.map { priced(it, cat.unit, cat.dense).copy(fits = cat.accepts(it.title)) }
                                }
                            }
                            // Не ответил сейчас, но есть прежние цены — оставляем их.
                            if (got.isSuccess || g.shops[shop] == null) g.shops[shop] = got.getOrNull()
                        }
                    }.awaitAll()
                }
            }
        }
        return g
    }

    // В «Моём наборе» поисков может быть много — магазины спрашиваем понемногу.
    private val searchGate = Semaphore(3)

    /** Поиск среди всех товаров. [text] — как набрано (или подсказка), [known] — слово из нашего списка подсказок. */
    fun search(text: String, known: Boolean): PriceGroup {
        // В памяти — последние запросы, а не всё, что искали за день.
        if (groups.size > 60) groups.keys.filter { it.startsWith("?") }.take(20).forEach { groups.remove(it) }
        val words = text.replace(Regex("['`ʼ’]"), "’").replace(Regex("""[^\p{L}\p{N} .,%&+’-]"""), " ").replace(Regex("""\s+"""), " ").trim().take(60)
        val g = groups.getOrPut("?" + PoeAddressRepository.normalize(words)) { PriceGroup("кг", 5.0) }
        start(g) { searchGate.withPermit { runSearch(g, words, known) } }
        return g
    }

    fun retry(g: PriceGroup) { g.at = 0L }

    private fun start(g: PriceGroup, work: suspend () -> Unit) {
        val now = System.currentTimeMillis()
        if (g.busy || (g.at > 0 && now - g.at < if (g.failed.isEmpty()) HOUR else 60_000L)) return
        g.busy = true
        scope.launch {
            try { work() } finally { g.at = System.currentTimeMillis(); g.busy = false }
        }
    }

    private suspend fun runSearch(g: PriceGroup, words: String, known: Boolean) = coroutineScope {
        val stems = GoodsSearch.stems(words, open = !known)
        val raw = HashMap<Shop, List<Product>>()
        val order = Mutex()
        suspend fun settle() = order.withLock {
            val now = raw.toMap()
            val (found, unit, strict) = withContext(Dispatchers.Default) { sift(now, stems, known) }
            g.strict = strict
            g.unit = unit
            found.forEach { (shop, list) -> g.shops[shop] = list }
        }
        // Первую страницу показываем сразу, остальные дополняют список.
        suspend fun ask(shop: Shop) {
            runCatching { loadPages(shop, { b, p -> searchUrl(shop, words, p, b) }) { raw[shop] = it; settle() } }
                .onSuccess { raw[shop] = it; settle() }.onFailure { if (shop !in raw) g.shops[shop] = null }
        }
        val others = listOf(async { ask(Shop.SILPO) }, async { ask(Shop.METRO) })
        val atb = async {
            var ids = GoodsSearch.atbSections(words)
            if (ids.isEmpty()) {
                others.awaitAll()
                ids = GoodsSearch.atbSections(words, g.shops[Shop.SILPO].orEmpty() + g.shops[Shop.METRO].orEmpty())
            }
            val pages = ids.map { id -> async { runCatching { loadPages(Shop.ATB, { b, p -> sectionUrl(Shop.ATB, id, p, b) }) }.getOrNull() } }.awaitAll()
            if (ids.isNotEmpty() && pages.all { it == null }) g.shops[Shop.ATB] = null
            else { raw[Shop.ATB] = pages.filterNotNull().flatten().distinctBy { it.url }; settle() }
        }
        others.awaitAll()
        atb.await()
    }

    /** Что из ответов магазинов подходит запросу, в какой единице сравнивать и есть ли точные совпадения. */
    internal fun sift(raw: Map<Shop, List<Product>>, stems: List<GoodsSearch.Stem>, known: Boolean): Triple<Map<Shop, List<Product>>, String, Boolean> {
        val silpo = raw[Shop.SILPO].orEmpty()
        val brand = if (!known && silpo.count { GoodsSearch.rank(it, stems) > 0 } < 3) GoodsSearch.brandOf(silpo) else ""
        val found = raw.mapValues { (_, list) ->
            list.map { it.copy(lead = GoodsSearch.rank(it, stems).takeIf { r -> r > 0 } ?: if (GoodsSearch.isBrand(it, brand)) 2 else 0) }
                .filter { it.lead > 0 }.map { priced(it, unitOf(it), 1.0) }
        }
        // Слов запроса нет ни в одном названии — показываем, что магазины ответили сами, но «дешевле всего» по ним не считаем.
        if (found.values.all { it.isEmpty() }) {
            val near = raw.mapValues { (shop, list) -> if (shop == Shop.ATB) emptyList() else list.take(40).map { priced(it.copy(lead = 1, fits = false), unitOf(it), 1.0) } }
            return Triple(near, near.values.flatten().groupingBy { it.unit }.eachCount().maxByOrNull { it.value }?.key ?: "кг", false)
        }
        // Сравниваем в той единице, которую имеет большинство найденного.
        val all = found.values.flatten()
        val lead = all.filter { it.lead > 1 && it.available }
        val unit = lead.ifEmpty { all }.groupingBy { it.unit }.eachCount().maxByOrNull { it.value }?.key ?: "кг"
        return Triple(found, unit, lead.isNotEmpty())
    }

    /** Все страницы раздела или поиска: первая говорит, сколько их всего, остальные берём по несколько сразу. */
    internal suspend fun loadPages(shop: Shop, url: (branch: Int, page: Int) -> String, onFirst: suspend (List<Product>) -> Unit = {}): List<Product> = coroutineScope {
        val stores = if (shop == Shop.ATB) ATB_STORES else null
        suspend fun page(b: Int, n: Int) = fetchText(url(b, n), headers = stores?.let { mapOf("Cookie" to "nstore_id=${it[b]}") }.orEmpty()).let { withContext(Dispatchers.Default) { read(shop, it) to pages(shop, it) } }
        // Страница не ответила — ещё одна попытка, чтобы список не вышел с дырой.
        suspend fun twice(b: Int, n: Int) = runCatching { page(b, n) }.recoverCatching { page(b, n) }
        val branches = when (shop) {
            Shop.SILPO -> SILPO_BRANCHES.indices.toList()
            Shop.ATB -> ATB_STORES.indices.toList()
            Shop.METRO -> listOf(0)
        }
        val starts = branches.map { b -> async { twice(b, 1) } }.awaitAll()
        // Один магазин сети не ответил — показываем остальные; молчат все — это сбой.
        if (starts.all { it.isFailure }) throw starts.first().exceptionOrNull()!!
        val first = starts.mapNotNull { it.getOrNull()?.first }
        val more = branches.flatMap { b -> (2..minOf(starts[b].getOrNull()?.second ?: 1, MAX_PAGES)).map { n -> b to n } }
        if (more.isNotEmpty()) onFirst(mergeBranches(first))
        val few = Semaphore(if (branches.size > 1) 6 else 3)
        val rest = more.map { (b, n) -> async { few.withPermit { twice(b, n).getOrNull()?.first.orEmpty() } } }.awaitAll()
        withContext(Dispatchers.Default) { mergeBranches(first + rest) }
    }

    /** Тот же товар из нескольких магазинов сети: берём тот, что в наличии, а из них — дешевле. */
    internal fun mergeBranches(lists: List<List<Product>>): List<Product> {
        val best = LinkedHashMap<String, Product>()
        for (p in lists.flatten()) {
            val o = best[p.url]
            if (o == null || (if (p.available == o.available) p.price < o.price else p.available)) best[p.url] = p
        }
        return best.values.toList()
    }

    private const val MAX_PAGES = 12

    // Сільпо отдаёт каталог только отдельного магазина: вул. Європейська, 60А; вул. Мазепи, 45/4; просп. Миру, 30А;
    // пл. Павленківська, 3 (у остальных полтавских онлайн-каталог почти пустой). METRO — Полтава; АТБ — общий каталог, города там нет.
    internal val SILPO_BRANCHES = listOf(
        "1edb7330-4b55-6878-a70f-73524574f50b", "1edb7351-8383-658a-a450-d5cf071d641d",
        "1edb736b-f3e3-68ec-9f84-73524574f50b", "1ef5671c-11ba-692a-b390-0d58805ea694"
    )
    /** АТБ, Полтава: вул. Європейська, 28а и шосе Київське, 84Б. Цены в городе одинаковые, а ассортимент этих двух вместе полный. */
    private val ATB_STORES = listOf(442, 960)
    private fun silpoApi(branch: Int) = "https://sf-ecom-api.silpo.ua/v1/uk/branches/${SILPO_BRANCHES[branch]}/products?limit=100&deliveryType=SelfPickup"
    private const val METRO_API = "https://stores-api.zakaz.ua/stores/48215625"

    internal fun sectionUrl(shop: Shop, id: String, page: Int, branch: Int = 0): String = when (shop) {
        Shop.SILPO -> "${silpoApi(branch)}&offset=${(page - 1) * 100}&includeChildCategories=true&category=$id"
        Shop.ATB -> "https://www.atbmarket.com/catalog/$id" + if (page > 1) "?page=$page" else ""
        Shop.METRO -> "$METRO_API/categories/$id/products/?per_page=100&page=$page"
    }

    internal fun searchUrl(shop: Shop, words: String, page: Int, branch: Int = 0): String = when (shop) {
        Shop.SILPO -> "${silpoApi(branch)}&offset=${(page - 1) * 100}&search=${enc(words)}"
        Shop.METRO -> "$METRO_API/products/search/?q=${enc(words)}&per_page=100&page=$page"
        Shop.ATB -> error("АТБ не разрешает роботам поиск")
    }

    private val atbPage = Regex("""[?&;]page=(\d+)""")
    internal fun pages(shop: Shop, text: String): Int = when (shop) {
        Shop.SILPO -> (JSONObject(text).optInt("total") + 99) / 100
        Shop.METRO -> (JSONObject(text).optInt("count") + 99) / 100
        // Сайт «Ритма» отдаёт АТБ уже разобранным: «#pages\t12», дальше строка на товар.
        Shop.ATB -> if (text.startsWith(ATB_ROWS)) text.lineSequence().first().substringAfter('\t').trim().toIntOrNull() ?: 1
        else atbPage.findAll(text).maxOfOrNull { it.groupValues[1].toIntOrNull() ?: 1 } ?: 1
    }

    // ---------- Разбор ----------

    internal fun read(shop: Shop, text: String): List<Product> = when (shop) {
        Shop.SILPO -> JSONObject(text).getJSONArray("items").objects().mapNotNull { p ->
            Product(
                shop, cyrillicOnly(p.str("title")), p.optDouble("price", 0.0).takeIf { it > 0 } ?: return@mapNotNull null, "https://silpo.ua/product/" + p.str("slug"),
                old = p.optDouble("oldPrice", 0.0).takeIf { it > 0 }, size = p.str("displayRatio"), kilo = p.str("ratio") == "кг", brand = p.str("brandTitle"),
                available = p.optDouble("stock", 0.0) > 0,
                image = p.str("icon").takeIf { it.isNotEmpty() }?.let { "https://images.silpo.ua/products/300x300/webp/$it" }
            )
        }
        Shop.METRO -> JSONObject(text).getJSONArray("results").objects().mapNotNull { p ->
            Product(
                shop, cyrillicOnly(p.str("title")), p.optDouble("price", 0.0).takeIf { it > 0 }?.div(100) ?: return@mapNotNull null, safeUrl(p.str("web_url")) ?: return@mapNotNull null,
                old = p.optJSONObject("discount")?.takeIf { it.optBoolean("status") }?.optDouble("old_price", 0.0)?.takeIf { it > 0 }?.div(100),
                kilo = p.str("unit") == "kg", brand = p.optJSONObject("producer")?.str("trademark").orEmpty(), bundle = p.optInt("bundle", 1), available = p.optBoolean("in_stock"),
                image = safeUrl(p.optJSONObject("img")?.str("s200x200"))
            )
        }
        Shop.ATB -> if (text.startsWith(ATB_ROWS)) atbRows(text) else text.split("<article").drop(1).mapNotNull { a ->
            fun pick(rx: Regex) = Parser.unescapeEntities(rx.find(a)?.groupValues?.get(1).orEmpty(), false).replace(Regex("""\s+"""), " ").trim()
            val url = pick(atbUrl).takeIf { it.startsWith("/") } ?: return@mapNotNull null
            Product(
                shop, cyrillicOnly(pick(atbTitle)), pick(atbPrice).toDoubleOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null, "https://www.atbmarket.com$url",
                old = pick(atbOld).toDoubleOrNull(), kilo = pick(atbUnit) == "/кг", available = "catalog-item--not-available" !in a, brand = pick(atbBrand), image = pick(atbImage).takeIf { it.startsWith("https") }
            )
        }
    }

    private const val ATB_ROWS = "#pages"

    /** Строка сайта: ссылка, название, цена, прежняя цена, единица, бренд, фото, 1 — нет в наличии. */
    private fun atbRows(text: String): List<Product> = text.lineSequence().drop(1).mapNotNull { line ->
        val f = line.split('\t').map { Parser.unescapeEntities(it, false).trim() }
        if (f.size < 8 || !f[0].startsWith("/")) return@mapNotNull null
        Product(
            Shop.ATB, cyrillicOnly(f[1]), f[2].toDoubleOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null, "https://www.atbmarket.com${f[0]}",
            old = f[3].toDoubleOrNull(), kilo = f[4] == "/кг", available = f[7] != "1", brand = f[5], image = f[6].takeIf { it.startsWith("https") }
        )
    }.toList()

    private val word = Regex("""\p{L}+""")
    private const val LATIN = "aceiopxyABCEHIKMOPTXkmt"
    private const val CYRILLIC = "асеіорхуАВСЕНІКМОРТХкмт"
    /** Магазины пишут «Кaвa» и «Хлiб» вперемешку с латиницей: на вид то же, а поиск и отбор такое слово теряют. */
    internal fun cyrillicOnly(s: String): String = word.replace(s) { m ->
        if (m.value.none { it in '\u0400'..'\u04FF' }) m.value
        else m.value.map { c -> LATIN.indexOf(c).let { if (it < 0) c else CYRILLIC[it] } }.joinToString("")
    }

    private val atbUrl = Regex("""catalog-item__title[\s\S]*?href="([^"]+)"""")
    private val atbTitle = Regex("""catalog-item__title[\s\S]*?<a[^>]*>([^<]*)""")
    private val atbPrice = Regex("""value="([\d.]+)" class="product-price__top""")
    private val atbOld = Regex("""value="([\d.]+)" class="product-price__bottom""")
    private val atbUnit = Regex("""product-price__unit">([^<]*)""")
    private val atbBrand = Regex("""data-brand="([^"]*)""")
    private val atbImage = Regex("""<img src="([^"]+)" class="catalog-item__img""")

    private fun JSONObject.str(name: String): String = if (isNull(name)) "" else optString(name)

    // ---------- Фасовка и сравнение ----------

    private val pieces = Regex("""(\d+)\s*шт""")
    private val volume = Regex("""(?:(\d+)\s*(?:ф/п|шт\.?|пак[а-я]*\.?)?\s*[xх×*]\s*)?(\d+(?:[.,]\d+)?)\s*(кг|гр|г|мл|л)(?![а-яіїєґ])(?:\s*[xх×*]\s*(\d+))?""")

    /** Количество в кг, литрах или десятках; null — если магазин его не указал. */
    internal fun amountOf(text: String, unit: String, dense: Double = 1.0): Double? {
        val t = text.lowercase().replace(Regex("""\s+"""), " ")
        if (unit == "10 шт") return pieces.findAll(t).lastOrNull()?.let { it.groupValues[1].toDouble() / 10 }?.takeIf { it > 0 }
        // Множитель бывает с любой стороны: «30 ф/п x 2 г», «2г*25шт».
        val (n, v, u, after) = volume.find(t)?.destructured ?: return null
        val mass = u != "мл" && u != "л"
        val base = v.replace(',', '.').toDouble() / if (u == "г" || u == "гр" || u == "мл") 1000 else 1
        return ((n.toDoubleOrNull() ?: after.toDoubleOrNull() ?: 1.0) * base / if (unit == "л" && mass) dense else 1.0).takeIf { it > 0 }
    }

    // «2-5кг» на подгузниках — вес ребёнка, а не товара.
    private val childWeight = Regex("""\d\s*[-–]\s*\d+\s*кг|\d\+?\s*кг\s*\d+\s*шт""")
    private val anyVolume = Regex("""\d\s*(мл|л|кг|гр|г)(?![а-яіїєґ])""")
    private fun unitOf(p: Product): String {
        if (p.kilo) return "кг"
        if (childWeight.containsMatchIn(p.title.lowercase())) return "шт"
        return when (anyVolume.find("${p.size} ${p.title}".lowercase())?.groupValues?.get(1)) { null -> "шт"; "мл", "л" -> "л"; else -> "кг" }
    }

    private val multiplied = Regex("""\d\s*[xх×*]\s*\d+(?:[.,]\d+)?\s*(?:кг|г|мл|л)|\d\s*(?:кг|г|мл|л)\s*[xх×*]\s*\d""")
    internal fun priced(p: Product, unit: String, dense: Double): Product {
        val one = if (p.kilo || unit == "шт") 1.0
            else p.size.takeIf { it.isNotEmpty() }?.let { amountOf(it, unit, dense) } ?: amountOf(p.title, unit, dense)
        // METRO продаёт и упаковками: «0,75л 6шт» — цена за все шесть; в «6х0,75л» множитель уже учтён.
        val packed = one != null && p.bundle > 1 && !p.kilo && unit != "10 шт" && !multiplied.containsMatchIn(p.title.lowercase())
        val x = p.copy(unit = unit, amount = if (packed) one!! * p.bundle else one)
        return x.copy(key = keyOf(x))
    }

    private val filler = Regex("^(молоко|питне|яйц[еяь]|курячи|куряче|харчови|столови|фас|фасован[аеи]|карт|лоток|пл|пет|тетра|пак|упаковка|уп|охолоджен[аеи]|крупа|цукор|сметана|кефир|масло|вершкове|солодковершкове|сир|хлиб|олия|соняшникова|вода|минеральна|борошно|пшеничне|макарони|вироби|макаронни|кава|рис|гречана|гречка|ультрапастеризоване|пастеризоване|коровяче|в|з|та|и|у|а|п|е|т|тм|гатунок|гат|вищий|ассортименти|асортименти)$")
    private val fatRx = Regex("""(\d+(?:[.,]\d+)?)\s*%""")

    /** «Тот же товар»: марка, фасовка, жирность и остальные слова названия должны совпасть полностью. */
    private fun keyOf(p: Product): String? {
        val amount = p.amount
        if (p.brand.isEmpty() || amount == null || p.kilo) return null
        val brand = PoeAddressRepository.normalize(p.brand).replace(Regex("""[«»"®.\-&]"""), " ").split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val t = PoeAddressRepository.normalize(p.title)
            .replace(Regex("""вищ[ао]\w* категори[ия]|с[вo]?0|c0"""), " к0 ")
            .replace(Regex("""(?:^|\s)(?:[сc]1|1\s*кат\S*(?:\s*категори\S*)?)"""), " к1 ")
        val words = t.replace(Regex("""\d+(?:[.,]\d+)?\s*(%|кг|гр|г|мл|л|шт)(?![а-я])"""), " ").replace(Regex("[^а-яa-z0-9]+"), " ")
            .split(' ').filter { it.isNotEmpty() && !filler.matches(it) && it !in brand }
        val fat = fatRx.find(t)?.groupValues?.get(1)?.replace(',', '.').orEmpty()
        return listOf(brand.joinToString(" "), "%.2f".format(Locale.US, amount), fat, words.distinct().sorted().joinToString(" ")).joinToString("|")
    }

    /** Самое дешёвое за единицу среди обычных фасовок. */
    fun best(g: PriceGroup, shop: Shop, row: PriceRow? = null): Product? = fit(g, shop, row).firstOrNull()

    /** Товары, которые можно сравнивать: в наличии, обычной фасовки, именно того вида; выгодные — первыми. */
    fun fit(g: PriceGroup, shop: Shop, row: PriceRow? = null): List<Product> = g.shops[shop].orEmpty().filter { p ->
        val amount = p.amount ?: return@filter false
        if (!p.available || !p.fits || amount > g.max || p.unit != g.unit || (g.strict && p.lead < 2)) return@filter false
        val only = row?.only ?: return@filter true
        val t = PoeAddressRepository.normalize(p.title)
        only.containsMatchIn(t) && !(row.category in kinds && processed.containsMatchIn(t))
        // В поиске «шоколад» сначала то, что так и называется, а не бисквит «Шоколад».
    }.sortedWith(compareByDescending<Product> { it.lead }.thenBy { it.per })

    /** Одинаковый товар в разных магазинах; сначала с наибольшей разницей в цене. */
    fun twins(g: PriceGroup): List<List<Product>> = g.all.filter { it.key != null && it.available }.groupBy { it.key }.values
        .map { same -> same.distinctBy { it.shop }.sortedBy { it.price } }.filter { it.size > 1 }
        .sortedByDescending { it.last().price - it.first().price }

    /** Все предложения: сначала то, что искали, и то, что можно сравнить, в конце — чего нет в наличии; внутри — по цене за единицу. */
    fun offers(g: PriceGroup, shop: Shop?): List<Product> = g.all.filter { shop == null || it.shop == shop }.sortedWith(
        compareBy<Product> { (if (it.available) 0 else 8) + (if (it.lead == 1 || !it.fits) 4 else 0) + (if (it.unit == g.unit) 0 else 2) + (if (it.amount != null) 0 else 1) }.thenBy { it.per ?: it.price }
    )
}

/** Соответствие товара словам запроса и подсказки во время набора. */
internal object GoodsSearch {
    private val junk = Regex("[^a-zа-я0-9%]+")
    fun clean(s: String): String = PoeAddressRepository.normalize(s).replace(junk, " ").trim()

    class Stem(val text: String, val open: Boolean)

    private val tail = Regex("[аеиоуюяйь]{1,2}$")
    private val ending = Regex("^[аеиоуюяйь]{0,2}(м|х|в|к|ми)?$")
    private val latin = Regex("^[a-z0-9]")

    /** Основы слов: «яблука» находит и «яблуко». open — слово может быть недописано, тогда хватает начала. */
    fun stems(q: String, open: Boolean): List<Stem> = clean(q).split(' ').filter { it.length > 1 || it.any(Char::isDigit) }
        .map { w -> Stem((if (w.length > 3) w.replace(tail, "") else w).ifEmpty { w }, open) }

    private val sounds = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i", 'к' to "k", 'л' to "l",
        'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "sch", 'ы' to "i", 'ь' to "", 'ю' to "iu", 'я' to "ia"
    )
    private val twice = Regex("(.)\\1+")
    /** Как слово звучит — одинаково для «ліптон» и Lipton, «нескафе» и Nescafe. */
    fun sound(w: String): String = w.map { sounds[it] ?: it.toString() }.joinToString("")
        .replace("ph", "f").replace("ch", "+").replace("ck", "k").replace('c', 'k').replace('q', 'k').replace('w', 'v').replace('y', 'i').replace("+", "ch").replace(twice, "$1")

    private fun same(word: String, s: Stem): Boolean = plain(word, s) ||
        // Марка, набранная другой азбукой.
        (s.text.length > 3 && latin.containsMatchIn(word) != latin.containsMatchIn(s.text) && sound(word).startsWith(sound(s.text)))

    private fun plain(word: String, s: Stem): Boolean = word == s.text || (word.startsWith(s.text) &&
        (s.open || s.text.length > 4 || latin.containsMatchIn(s.text) || ending.matches(word.substring(s.text.length))))

    /** 0 — не то; 1 — упомянут; 2 — слова в начале названия или это марка; 3 — с них название начинается. */
    fun rank(p: Product, stems: List<Stem>): Int {
        if (stems.isEmpty()) return 0
        val words = clean("${p.title} ${p.brand}").split(' ')
        val at = stems.map { s -> words.indexOfFirst { same(it, s) } }
        if (-1 in at) return 0
        if (0 in at) return 3
        val brand = clean(p.brand).split(' ')
        return if (at.min() < 2 || stems.all { s -> brand.any { same(it, s) } }) 2 else 1
    }

    private fun lookup(words: List<String>): List<String> =
        words.flatMap { w -> GoodsTables.atb.filter { it.first.containsMatchIn(w) }.flatMap { it.second } }.distinct()

    /** Разделы АТБ по словам запроса; для марок ([others]) — по тому, чем этот товар является в других магазинах. */
    fun atbSections(q: String, others: List<Product>? = null): List<String> {
        val direct = lookup(clean(q).split(' '))
        if (direct.isNotEmpty() || others == null) return direct.take(5)
        return others.take(40).flatMap { lookup(clean(it.title).split(' ').take(2)) }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(2).map { it.key }
    }

    /** Марка, которой магазин ответил на запрос другой азбукой: «кока кола» — это Coca-Cola. */
    fun brandOf(found: List<Product>): String = found.take(20).map { clean(it.brand) }.filter { it.isNotEmpty() }
        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.takeIf { it.value >= 5 }?.key.orEmpty()

    fun isBrand(p: Product, brand: String): Boolean = brand.isNotEmpty() && " $brand " in " ${clean("${p.title} ${p.brand}")} "

    // ---------- Подсказки ----------

    private class Word(val name: String, val keys: List<String>)
    /** known = false — слова нет в списке, ищем как написано. */
    class Guess(val word: String, val more: List<String>, val known: Boolean)

    private val notWord = Regex("[^a-zа-я0-9]+")
    private fun flat(s: String) = PoeAddressRepository.normalize(s).replace(notWord, " ").trim()
    private val list: List<Word> by lazy {
        GoodsTables.words.split(';', '\n').filter { it.isNotBlank() }.map { line ->
            val name = line.substringBefore('|').trim()
            val more = flat(line.substringAfter('|', ""))
            Word(name, listOf(flat(name)) + if (more.isEmpty()) emptyList() else listOf(more) + more.split(' ').filter { it.length > 4 })
        }
    }

    /** Отличается ли слово от начала подсказки одной буквой: пропущенной, лишней или перепутанной. */
    private fun near(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty() || a[0] != b[0]) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        val rest = a.drop(i + 1)
        return b.startsWith(rest, i + 1) || b.startsWith(a.drop(i), i + 1) || b.startsWith(rest, i) ||
            (i + 1 < a.length && i + 1 < b.length && a[i] == b[i + 1] && a[i + 1] == b[i] && b.startsWith(a.drop(i + 2), i + 2))
    }

    fun complete(q: String): Guess {
        val s = flat(q)
        if (s.isEmpty()) return Guess("", emptyList(), false)
        val exact = list.filter { s in it.keys }
        val named = list.filter { it.keys[0].startsWith(s) }
        val starts = list.filter { w -> w.keys.any { it.startsWith(s) } }
        // Слово внутри названия («папір» → «Туалетний папір») — после тех, что с него начинаются.
        val inside = if (s.length > 2) list.filter { " $s" in it.keys[0] } else emptyList()
        var all = (exact + named + starts + inside).distinct()
        if (all.isEmpty() && s.length > 4 && ' ' !in s) all = list.filter { w -> w.keys.any { near(s, it) } }
        return if (all.isEmpty()) Guess(q.trim(), emptyList(), false) else Guess(all[0].name, all.drop(1).take(8).map { it.name }, true)
    }
}

package com.nixeo.ritm

/** Таблицы для поиска товаров — те же, что на портале «Ритма» (js/search.js и js/words.js). */
internal object GoodsTables {
    /**
     * АТБ не разрешает роботам свой поиск, поэтому ищем в разделах каталога, подходящих к словам.
     * Строка: «шаблон начала слова» → разделы. Слова — после [PoeAddressRepository.normalize].
     */
    val atb: List<Pair<Regex, List<String>>> = listOf(
        Regex("^(шокол|плитк|milka|roshen|рошен)") to listOf("303-shokolad"),
        Regex("^(цукерк|карамел|желейк|мармел)") to listOf("321-tsukerki"),
        Regex("^(печив|прянник|пряник|крекер)") to listOf("pecivo-praniki", "409-krekeri"),
        Regex("^(вафл)") to listOf("338-vafli"),
        Regex("^(торт|тистеч|десерт|бисквит)") to listOf("351-torti-i-tistechka", "biskviti-ta-deserti"),
        Regex("^(батончик|сникерс|snickers|mars|twix|bounty)") to listOf("327-batonchiki"),
        Regex("^(морозив|пломбир)") to listOf("334-morozivo"),
        Regex("^(круасан|зефир)") to listOf("kruasani-ta-zefir"),
        Regex("^(халв|козинак)") to listOf("300-skhidni-solodoshchi"),
        Regex("^(жуйк|жувальн|гумк|orbit)") to listOf("301-zhuval-ni-gumki"),
        Regex("^(драже|льодяник)") to listOf("490-drazhe"),
        Regex("^(мед|джем|варенн|повидл)") to listOf("dzem-pasta-med"),
        Regex("^(нутел|nutella)") to listOf("pasti-sokoladno-gorihovi"),
        Regex("^(чипс|lay|pringles)") to listOf("cipsi"),
        Regex("^(снек|насинн|попкорн|арахис)") to listOf("sneki"),
        Regex("^(сухар|сушк|бублик)") to listOf("suska-ta-suhari"),
        Regex("^(горих|горик|фундук|мигдал|кешю|фисташ|родзинк|изюм|курага|чорнослив|сухофрукт|финик)") to listOf("446-gorikhi-sukhofrukti"),
        Regex("^(кав[аиуо]|jacobs|lavazza|nescafe|какао)") to listOf("286-kava-kakao"),
        Regex("^(чай|чаю|чаи|lipton|greenfield)") to listOf("318-chay"),
        Regex("^(вод[аиу]\$|моршин|боржом|borjomi)") to listOf("367-voda"),
        Regex("^(сик|соки|соку|нектар)") to listOf("324-soki-nektari"),
        Regex("^(кол[аиу]\$|coca|кок|pepsi|пепси|фант|fanta|sprite|спрайт|лимонад|напи|schweppes)") to listOf("307-napoi"),
        Regex("^(енергет|энергет|red|monster|burn)") to listOf("364-yenergetichni"),
        Regex("^(квас)") to listOf("kvas"),
        Regex("^(пив|corona|heineken)") to listOf("310-pivo"),
        Regex("^(вин[оа]\$)") to listOf("320-vino"),
        Regex("^(шампанськ|игрист|просеко)") to listOf("igriste-vino"),
        Regex("^(горилк|водк)") to listOf("296-gorilka"),
        Regex("^(коньяк|виск|ром\$|джин|бренди)") to listOf("336-inshiy-alkogol"),
        Regex("^(вермут|martini)") to listOf("vermut"),
        Regex("^(сидр|слабоалк)") to listOf("slaboalkogolni-napoi"),
        Regex("^(молок)") to listOf("398-moloko"),
        Regex("^(згущ|сгущ)") to listOf("zgusene-moloko"),
        Regex("^(вершк|сливк)") to listOf("399-vershki"),
        Regex("^(кефир|ряжанк|айран|закваск)") to listOf("316-kislomolochni-napoi"),
        Regex("^(йогурт|activia|активи)") to listOf("349-yogurti"),
        Regex("^(сметан)") to listOf("329-smetana"),
        Regex("^(творог|кисломол)") to listOf("379-sir-kislomolochniy"),
        Regex("^(сирок|сирк)") to listOf("317-sirki-glazurovani"),
        Regex("^(сир\$|сиру|сири|гауд|пармезан|голландськ)") to listOf("433-siri-tverdi", "402-siri-m-yaki", "379-sir-kislomolochniy"),
        Regex("^(моцарел|фет|бринз|бри\$|камамбер)") to listOf("402-siri-m-yaki"),
        Regex("^(плавлен)") to listOf("439-siri-plavleni"),
        Regex("^(масл|маргарин|спред)") to listOf("414-maslo-i-margarin"),
        Regex("^(яйц|яиц)") to listOf("381-yaytsya-kuryachi-perepelini"),
        Regex("^(майонез)") to listOf("431-mayonez"),
        Regex("^(кетчуп|соус|гирчиц|горчиц|аджик)") to listOf("365-sousi-ketchupi"),
        Regex("^(хлиб|хлеб)") to listOf("331-khlib"),
        Regex("^(батон|багет)") to listOf("333-baton"),
        Regex("^(булк|булочк)") to listOf("326-bulochni-listkovi-virobi"),
        Regex("^(лаваш)") to listOf("397-lavash"),
        Regex("^(хлибц)") to listOf("347-khlibtsi"),
        Regex("^(круп|гречк|рис\$|рису|пшон|булгур|кускус|горох|квасол|сочевиц|чечевиц|перлов|манк)") to listOf("395-krupi"),
        Regex("^(макарон|спагет|вермишел|локшин|паст)") to listOf("348-makaronni-virobi"),
        Regex("^(борошн|мук)") to listOf("341-boroshno"),
        Regex("^(цук|сахар)") to listOf("312-tsukor"),
        Regex("^(оли[еиюя]|подсолн|оливк|оцет|уксус)") to listOf("olia-ta-ocet"),
        Regex("^(вивсян|каш)") to listOf("386-kashi"),
        Regex("^(пластивц|мюсл|гранол|снидан)") to listOf("378-sukhi-snidanki", "386-kashi"),
        Regex("^(пюре)") to listOf("340-pyure"),
        Regex("^(мивин|локшин|суп)") to listOf("iza-svidkogo-prigotuvanna"),
        Regex("^(сил|соли|соль|перец|перц|приправ|спец|лавр|кориц)") to listOf("305-pripravi-ta-marinadi"),
        Regex("^(дриждж|дрож|ванил|розпушув|крохмал|желатин)") to listOf("306-tovari-dlya-vipichki"),
        Regex("^(курк|куряч|куриц|филе|стегн|гомилк|крил|свинин|ялович|говядин|индич|фарш|мяс|ребр|ошийок)") to listOf("344-m-yaso-okholodzhene", "421-m-yasni-napivfabrikati"),
        Regex("^(ковбас|колбас|салям)") to listOf("kovbasa"),
        Regex("^(шинк|бекон|балик|сал[оа]\$)") to listOf("narizki-ta-delikatesi", "360-kovbasa-i-m-yasni-delikatesi"),
        Regex("^(сосис|сардел)") to listOf("377-sosiski-sardel-ki"),
        Regex("^(паштет|тушкован|тушенк|шпрот|сардин)") to listOf("masni-ta-ribni-konservi"),
        Regex("^(пельмен|вареник|млинц|блин|голубц)") to listOf("356-vareniki-pel-meni-mlintsi"),
        Regex("^(пиц|тист)") to listOf("430-tisto-vipichka-pitsa"),
        Regex("^(нагетс|котлет)") to listOf("457-napivfabrikati", "421-m-yasni-napivfabrikati"),
        Regex("^(риб|лосос|скумбр|хек|оселед|селед|тунец|тунц|форел|минта)") to listOf("riba", "440-preservi"),
        Regex("^(креветк|кальмар|миди)") to listOf("moreprodukti"),
        Regex("^(краб)") to listOf("406-krabovi-palichki"),
        Regex("^(икр)") to listOf("ikra-ta-ribna-pasta"),
        Regex("^(нори|суш|васаб|имбир)") to listOf("415-yapons-ka-kukhnya"),
        Regex("^(картопл|картошк|морк|цибул|лук|капуст|буряк|свекл|огир|огур|помидор|томат|баклажан|кабачк|часник|чеснок|редис|авокад|гарбуз)") to listOf("289-ovochi"),
        Regex("^(гриб|печериц|шампиньон)") to listOf("298-gribi"),
        Regex("^(зелен|крип|укроп|петруш|салат|рукол|шпинат)") to listOf("390-zelen"),
        Regex("^(яблук|яблок|банан|апельсин|мандарин|лимон|лайм|груш|виноград|кив|гранат|хурм|ананас|манго|грейпфрут|ягод|полуниц|малин|чорниц|кавун|помел)") to listOf("288-frukti-yagodi"),
        Regex("^(кукурудз|горошок|оливк|маслин|огирки|консерв)") to listOf("ovoceva-ta-fruktova-konservacia"),
        Regex("^(заморож)") to listOf("452-ovochi-ta-frukti-svizhozamorozheni"),
        Regex("^(шампун)") to listOf("345-shampuni"),
        Regex("^(бальзам|фарб)") to listOf("doglad-za-volossam"),
        Regex("^(мил|мыл)") to listOf("milo"),
        Regex("^(гел)") to listOf("geli-dla-dusu", "314-pral-ni-poroshki-ta-zasobi-dlya-prannya"),
        Regex("^(зубн|щитк|colgate|blend)") to listOf("gigiena-rotovoi-poroznini"),
        Regex("^(дезодорант|антиперсп)") to listOf("335-dezodoranti"),
        Regex("^(крем|лосьон)") to listOf("387-doglyad-za-tilom"),
        Regex("^(бритв|станок|голинн|gillette)") to listOf("302-zasobi-dlya-golinnya"),
        Regex("^(туалетн)") to listOf("291-tualetniy-papir"),
        Regex("^(серветк|салфетк|рушник|полотен)") to listOf("423-servetki-rushniki", "450-servetki-vologi"),
        Regex("^(прокладк|тампон)") to listOf("311-gigienichni-prokladki-tamponi"),
        Regex("^(ватн)") to listOf("473-vatni-palichki-diski"),
        Regex("^(порош|прал|прання|ariel|persil|tide|кондицион|ополискув)") to listOf("314-pral-ni-poroshki-ta-zasobi-dlya-prannya"),
        Regex("^(посуд|fairy|фейр)") to listOf("313-zasobi-dlya-mittya-posudu"),
        Regex("^(чищен|чистящ|domestos|доместос|освижув)") to listOf("zasobi-dla-cisenna", "309-osvizhuvachi-povitrya"),
        Regex("^(пакет|смитт)") to listOf("455-paketi-dlya-smittya"),
        Regex("^(пидгуз|памперс|pampers|huggies|пелюшк)") to listOf("374-pidguzki-pelyushki"),
        Regex("^(дитяч)") to listOf("339-dityache-kharchuvannya"),
        Regex("^(сумиш)") to listOf("366-molochni-sumishi"),
        Regex("^(батарей)") to listOf("383-batareyki"),
        Regex("^(лампоч|ламп)") to listOf("459-osvitlennya"),
        Regex("^(свичк|сирник|запальнич)") to listOf("363-sirniki-zapal-nichki"),
        Regex("^(корм|whiskas|вискас|pedigree|котив|собак)") to listOf("kormi-dla-tvarin", "437-korm"),
        Regex("^(наповнювач)") to listOf("449-napovnyuvach"),
    )

    /** Подсказки: что ищут чаще — выше; после «|» — другие названия того же (по-русски, разговорно). */
    val words = """
Апельсин;Авокадо;Ананас;Арахіс;Аджика;Айран
Банан;Батон;Борошно|мука;Буряк|свекла;Батончик;Бекон;Булочка;Бринза;Балик;Батарейки;Бальзам для волосся;Багет;Булгур;Баклажан;Борошно кукурудзяне
Вода;Вершки|сливки;Вино;Вареники;Вафлі;Вівсянка|овсянка;Виноград;Віскі;Вермішель;Варення|варенье;Ватні диски;Вермут
Гречка|гречневая крупа;Груша;Горох;Горілка|водка;Гриби;Гранат;Гірчиця|горчица;Гель для душу;Гель для прання;Горіхи|орехи;Грейпфрут;Гауда;Гранола;Гарбуз|тыква
Дріжджі|дрожжи;Джем;Дезодорант;Джин
Енергетик|энергетик;Ескімо
Желатин;Жуйка|жвачка;Желейні цукерки
Зубна паста;Зелень;Згущене молоко|згущенка сгущенка;Зефір;Зубна щітка;Засіб для посуду
Ікра;Індичка|индейка;Імбир
Йогурт;Йогурт Галичина;Йогурт Дольче;Йогурт Яготинський
Кава|кофе;Картопля|картошка;Ковбаса|колбаса;Кефір;Курка|курица;Капуста;Кетчуп;Крупа;Кукурудза;Корм для котів|корм для кошек;Корм для собак;Ківі;Какао;Крекер;Коньяк;Котлети;Круасан;Креветки;Крабові палички;Квас;Кондиціонер для білизни;Крем для рук;Кускус;Консерви;Кабачок
Лимон;Лаваш;Локшина;Лимонад;Лосось;Лайм;Лампа|лампочка;Лавровий лист
Молоко;Масло|масло сливочное;М’ясо;Морква|морковка;Макарони;Майонез;Морозиво|мороженое;Мандарин;Мило|мыло;Мінеральна вода;Мед;Моцарела;Манка;Мигдаль|миндаль;Маслини;Мюслі;Мівіна;Млинці|блины;Маргарин;Малина;Манго
Насіння|семечки;Нектар;Нагетси;Наповнювач|наполнитель;Норі
Олія|подсолнечное масло;Огірок;Оливкова олія;Оливки;Оселедець|селедка сельдь;Оцет|уксус;Освіжувач повітря
Печиво|печенье;Пиво;Помідор|томат;Пельмені;Приправа;Перець;Порошок пральний|стиральный порошок;Папір туалетний;Паштет;Підгузки;Піца;Пластівці;Паперові рушники;Прокладки;Пакети|мусорные пакеты;Пармезан;Попкорн;Пломбір;Пряники;Полуниця|клубника;Петрушка;Печериці;Пшоно|пшено;Плавлений сир
Рис;Риба;Ряжанка;Рошен;Ром;Редис;Родзинки|ізюм
Сир;Сметана;Сік;Сіль|соль;Сосиски;Свинина;Сирок глазурований;Соус;Салат;Сало;Спагеті;Серветки;Снеки;Сардельки;Сухарі;Салямі;Скумбрія;Сирники;Сода;Сочевиця;Сушки;Сідр
Туалетний папір|туалетная бумага;Томат;Торт;Томатна паста;Тунець;Сир кисломолочний|творог;Тісто;Яловичина тушкована|тушонка тушенка;Тістечко;Тампони
Фарш;Філе куряче|куриное филе;Фета;Фініки;Фундук;Форель;Фісташки
Хліб|хлеб;Хліб тостовий;Халва;Хек;Хлібці;Хурма
Цукор|сахар;Цибуля|лук;Цукерки|конфеты;Цукор ванільний
Чай;Чипси;Часник|чеснок;Чай зелений;Чай чорний;Чорниця;Чорнослив
Шоколад;Шампунь;Шинка|ветчина;Шампанське;Шпроти;Шоколад чорний
Щітка зубна
Яйця|яйца;Яблуко;Яловичина|говядина
Активіа|activia активія;Ariel|аріель;Aro;Borjomi|боржомі;Bounty|баунті;Coca-Cola|кока-кола кола;Colgate|колгейт;Domestos|доместос;Fairy|фейрі;Fanta|фанта;Head & Shoulders;Heineken;Huggies|хагіс;Jacobs|якобс;Kinder|кіндер;Lavazza|лавацца;Lays|лейс;Lipton|ліптон;Milka|мілка;Nescafe|нескафе;Nivea|нівея;Nutella|нутела;Oreo|орео;Pampers|памперс;Pepsi|пепсі;Persil|персил;Pringles|прінглс;Red Bull|ред бул;Snickers|снікерс;Sprite|спрайт;Twix|твікс;Whiskas|віскас;Zewa|зева
Моршинська;Миргородська;Чернігівське;Львівське;Яготинське;Галичина;Простонаше|простоквашино;Чумак;Торчин
    """.trim()
}

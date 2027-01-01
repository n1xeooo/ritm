package com.nixeo.ritm

/**
 * Английский для таблиц, где у записи есть только русское и украинское название (рубрики, товары, телефоны, «Що нового»):
 * ключ — украинский текст. Обычные надписи переводятся на месте: lang.tr("рус", "укр", "eng").
 * Полноту проверяет EnglishTest.
 */
object English {
    private val units = mapOf(
        "грн" to "UAH", "кг" to "kg", "г" to "g", "л" to "l", "мл" to "ml", "шт" to "pcs", "км" to "km", "м" to "m", "мс" to "ms", "за" to "per"
    )
    private val unitRx = Regex("(?<![\\p{L}])(грн|кг|г|л|мл|шт|км|м|мс|за)(?![\\p{L}])")
    private val commaRx = Regex("(?<=\\d),(?=\\d)")

    /** «36,90 грн за л» → «36.90 UAH per l». */
    fun units(text: String): String = unitRx.replace(commaRx.replace(text, ".")) { units.getValue(it.value) }

    operator fun get(uk: String): String? = words[uk]

    private val words: Map<String, String> = mapOf(
        // Афиша и новости
        "Концерти" to "Concerts", "Театр" to "Theatre", "Гумор" to "Comedy", "Дітям" to "Kids", "Покази" to "Screenings",
        "Фестивалі" to "Festivals", "Інше" to "Other",
        "Світло" to "Power", "Спорт" to "Sport", "Події" to "Incidents", "Гроші" to "Money", "Культура" to "Culture",
        "Здоров'я" to "Health", "Суспільство" to "Society",
        // Телефоны
        "Єдиний номер допомоги" to "Single emergency number", "цілодобово" to "24 hours", "Рятувальники" to "Fire and rescue",
        "пожежа, надзвичайна ситуація" to "fire, emergency", "Поліція" to "Police", "Швидка допомога" to "Ambulance",
        "Аварійна газова служба" to "Gas emergency service", "запах газу, витік" to "smell of gas, leak",
        "Полтаваобленерго" to "Poltavaoblenergo (power)", "кол-центр, безкоштовно, цілодобово" to "call centre, free, 24 hours", "кол-центр" to "call centre",
        "Полтававодоканал" to "Poltavavodokanal (water)", "повідомити про аварію" to "report a fault",
        "Полтаватеплоенерго" to "Poltavateploenergo (heating)", "аварійно-диспетчерська" to "emergency dispatch",
        "Полтавагаз" to "Poltavagaz (gas)", "консультації, безкоштовно" to "advice, free",
        "Міська гаряча лінія" to "City hotline", "звернення й довідка" to "requests and information",
        "Довідка міської ради" to "City council information", "ЦНАП" to "Administrative services centre (TsNAP)", "вул. Соборності, 45А" to "45A Sobornosti St",
        "Урядова гаряча лінія" to "Government hotline", "Lifeline Ukraine" to "Lifeline Ukraine",
        "психологічна підтримка, цілодобово" to "psychological support, 24 hours",
        // Заведения и часы работы
        "Лікарні" to "Hospitals", "Поліклініки й клініки" to "Clinics", "Аптеки" to "Pharmacies", "Пошта" to "Post offices", "Бібліотеки" to "Libraries",
        "Театри" to "Theatres", "Органи влади" to "Public offices",
        "Пн" to "Mon", "Вт" to "Tue", "Ср" to "Wed", "Чт" to "Thu", "Пт" to "Fri", "Сб" to "Sat", "Нд" to "Sun", "свята" to "holidays", "зачинено" to "closed",
        "Кафе й кав'ярні" to "Cafés and coffee", "Кафе" to "Café", "Ресторани" to "Restaurants", "Ресторан" to "Restaurant", "Швидка їжа" to "Fast food",
        "Бари й паби" to "Bars and pubs", "Бар" to "Bar", "Пекарні й солодке" to "Bakeries and sweets", "Пекарня, солодке" to "Bakery, sweets",
        "Розваги" to "Entertainment", "Музеї, театри, пам'ятки" to "Museums, theatres, sights", "Парки" to "Parks", "Парк" to "Park",
        "піца" to "pizza", "кава" to "coffee", "суші" to "sushi", "японська" to "Japanese", "українська" to "Ukrainian", "бургери" to "burgers",
        "італійська" to "Italian", "грузинська" to "Georgian", "кебаб" to "kebab", "шаурма" to "shawarma", "курка" to "chicken", "азійська" to "Asian",
        "китайська" to "Chinese", "місцева кухня" to "local cuisine", "різні кухні" to "international", "європейська" to "European", "морозиво" to "ice cream",
        "торти" to "cakes", "десерти" to "desserts", "випічка" to "pastries", "стейки" to "steaks", "гриль" to "grill", "риба й морепродукти" to "fish and seafood",
        "риба" to "fish", "чай" to "tea", "сендвічі" to "sandwiches", "американська" to "American", "турецька" to "Turkish", "сніданки" to "breakfasts",
        "локшина" to "noodles", "хот-доги" to "hot dogs", "пиво" to "beer", "вино" to "wine", "пончики" to "doughnuts", "млинці" to "pancakes",
        "вегетаріанська" to "vegetarian", "мексиканська" to "Mexican", "французька" to "French", "чеська" to "Czech", "німецька" to "German",
        "корейська" to "Korean", "кавказька" to "Caucasian", "паста" to "pasta", "салати" to "salads", "супи" to "soups",
        // Товары
        "Молоко" to "Milk", "Яйця" to "Eggs", "Хліб" to "Bread", "Гречка" to "Buckwheat", "Рис" to "Rice", "Макарони" to "Pasta", "Олія" to "Sunflower oil",
        "Цукор" to "Sugar", "Борошно" to "Flour", "Сметана" to "Sour cream", "Кефір" to "Kefir", "Масло" to "Butter", "Твердий сир" to "Hard cheese",
        "Курятина" to "Chicken", "Овочі" to "Vegetables", "Фрукти" to "Fruit", "Кава" to "Coffee", "Вода" to "Water",
        "Філе" to "Fillet", "Стегно" to "Thigh", "Гомілка" to "Drumstick", "Крило" to "Wing", "Тушка" to "Whole", "Картопля" to "Potatoes", "Морква" to "Carrots",
        "Цибуля" to "Onions", "Капуста" to "Cabbage", "Буряк" to "Beetroot", "Огірки" to "Cucumbers", "Помідори" to "Tomatoes", "Яблука" to "Apples",
        "Банани" to "Bananas", "Апельсини" to "Oranges", "Мандарини" to "Mandarins", "Лимони" to "Lemons", "Груші" to "Pears", "Філе куряче" to "Chicken fillet",
        // Маршруты транспорта
        "Південний вокзал — с. Розсошенці" to "Pivdennyi Station — Rozsoshentsi", "Завод ГРЛ — Склозавод" to "HRL Plant — Glass Plant",
        "Завод ГРЛ — Південний вокзал" to "HRL Plant — Pivdennyi Station", "Кільцевий: Половки, Браїлки" to "Circular: Polovky, Brailky",
        "Інститут зв'язку — с. Розсошенці" to "Institute of Communications — Rozsoshentsi", "Інститут зв'язку — м-н Левада" to "Institute of Communications — Levada",
        "Кільцевий: Алмазний, Половки" to "Circular: Almaznyi, Polovky", "Київський вокзал — вул. Героїв України" to "Kyivskyi Station — Heroiv Ukrainy St",
        "с. Івонченці — Критий ринок" to "Ivonchentsi — Covered Market", "с. Вакуленці — Центр" to "Vakulentsi — Centre",
        "вул. Патріарха Мстислава — Обласна дослідна станція" to "Patriarkha Mstyslava St — Regional Research Station",
        "Критий ринок — МБЗ" to "Covered Market — MBZ", "Критий ринок — с. Лісок" to "Covered Market — Lisok",
        "Критий ринок — с. Червоний Шлях" to "Covered Market — Chervonyi Shliakh", "Ринок — вул. Ромашкова" to "Market — Romashkova St",
        "Критий ринок — с. Рибці" to "Covered Market — Rybtsi", "Політехніка — вул. Семена Антонця" to "Polytechnic — Semena Antontsia St",
        "Критий ринок — с. Дальні Яківці — с. Червоний Шлях" to "Covered Market — Dalni Yakivtsi — Chervonyi Shliakh",
        "Критий ринок — с. Яківці" to "Covered Market — Yakivtsi", "Огнівка — Юрівка" to "Ohnivka — Yurivka",
        "Критий ринок — вул. Лугова" to "Covered Market — Luhova St", "Критий ринок — с. Дублянщина" to "Covered Market — Dublianshchyna",
        // Фото города
        "Дерева в інеї в центрі Полтави" to "Frosted trees in central Poltava", "Фонтан у Петровському парку" to "Fountain in Petrovskyi Park",
        "Хрестовоздвиженський монастир" to "Exaltation of the Cross Monastery", "Осінь у Полтавському дендропарку" to "Autumn in the Poltava arboretum",
        // Откуда пришёл график (настройки обновления)
        "сайт «Ритму»" to "Rytm site", "сайт «Ритму», запасні дані" to "Rytm site, backup data", "сайт «Ритму», дані обленерго" to "Rytm site, power company data",
        "обленерго" to "power company", "обленерго — сайт «Ритму» не відповів" to "power company, the Rytm site didn't answer",
        // Помощь
        "Яка в мене черга?" to "What is my group?",
        "На вкладці «Світло» натисніть на чергу вгорі → «Інша черга…» → пошук за адресою. Якщо в будинку кілька підключень, точну чергу підкаже пошук за особовим рахунком на сайті Полтаваобленерго." to
            "On the “Power” tab tap the group at the top → “Another group…” → search by address. If your building has several connections, search by account number on the Poltavaoblenergo site to get the exact group.",
        "Чому світла немає, хоча за графіком воно є?" to "Why is the power off when the schedule says it's on?",
        "Можлива аварія або аварійні відключення — тоді графіки не діють. Перегляньте картку «Укренерго» на вкладці «Світло» й зателефонуйте до Полтаваобленерго: 0 800 205 035." to
            "It may be a breakdown or emergency outages, when schedules don't apply. See the “Ukrenergo” card on the “Power” tab and call Poltavaoblenergo: 0 800 205 035.",
        "Коли з'являється графік на завтра?" to "When does tomorrow's schedule appear?",
        "Обленерго зазвичай публікує його ввечері. «Ритм» перевіряє сам і може надіслати зведення: «Налаштування → Сповіщення»." to
            "The power company usually publishes it in the evening. Rytm checks by itself and can send a summary: “Settings → Notifications”.",
        "Чому сповіщення запізнюються або не надходять?" to "Why are notifications late or missing?",
        "Найчастіше Android обмежує застосунок у фоні. Дозвольте «Ритму» працювати без обмежень батареї. Сповіщення «Ритм на зв'язку» можна сховати — на швидкість це не впливає." to
            "Usually Android limits the app in the background. Allow Rytm to run without battery restrictions. You can hide the “Rytm is connected” notification, it doesn't affect speed.",
        "Що таке датчик світла?" to "What is the power sensor?",
        "Старий телефон лежить удома на зарядці й повідомляє, чи є світло насправді. Підключається в «Налаштування → Сповіщення»." to
            "An old phone stays at home on a charger and reports whether there really is power. Set it up in “Settings → Notifications”.",
        "Як сховати зайві плитки?" to "How do I hide extra tiles?",
        "Натисніть олівець угорі: хрестик ховає плитку, синя кнопка перетягує її. «Скинути» повертає все як було." to
            "Tap the pencil at the top: the cross hides a tile, the blue button drags it. “Reset” puts everything back.",
        "Чи є версія для iPhone?" to "Is there an iPhone version?",
        "Ні, застосунок лише для Android 9 і новіших." to "No, the app is only for Android 9 and newer.",
        "Що «Ритм» знає про мене?" to "What does Rytm know about me?",
        "Облікових записів і аналітики немає. Черга, місця й налаштування зберігаються лише в телефоні. Адреса для пошуку черги надсилається обленерго, слова пошуку товарів — магазинам." to
            "There are no accounts or analytics. Your group, places and settings are stored only on the phone. The address for the group search goes to the power company, product search words go to the stores.",
        // «Що нового»
        "Графік і тривоги — із сайту «Ритму», однаково для всіх" to "Schedules and alerts come from the Rytm site, the same for everyone",
        "Іконка й логотип змінюються за порою року" to "The icon and logo change with the seasons",
        "День без відключень показується правильно" to "A day without outages is shown correctly",
        "Виправлено хибні «Аварійні відключення» та інші помилки" to "Fixed false “Emergency outages” and other bugs",
        "Тривоги — з офіційного джерела «Повітряна тривога»" to "Alerts come from the official “Povitriana Tryvoha” source",
        "На головній — кнопки сайту «Ритму» й Telegram-бота" to "Rytm website and Telegram bot buttons on Home",
        "Віджети виправлено: таймер вміщується в один рядок, місце й час не обрізаються" to "Widgets fixed: the timer fits on one line, place and time aren't cut off",
        "Менше повторів: статистика світла — лише на «Світлі», ігри — лише у «Ще», погода — на головній і вгорі «Ще»" to
            "Less repetition: power statistics only on “Power”, games only in “More”, weather on Home and at the top of “More”",
        "Головна чистіша: черга, місця й повний графік — на вкладці «Світло»" to "A cleaner Home: group, places and the full schedule are on the “Power” tab",
        "Новий екран знайомства із застосунком" to "A new welcome tour",
        "Новий вигляд: п'ять вкладок, фото Полтави на головній, шрифт Fixel, сніг і дощ на тлі" to
            "A new look: five tabs, a photo of Poltava on Home, the Fixel font, snow and rain in the background",
        "Де тепер що: графік — у вкладці «Світло», тривоги, укриття, ігри й налаштування — у «Ще», транспорт — на головній" to
            "Where things are now: the schedule is on the “Power” tab; alerts, shelters, games and settings are in “More”; transport is on Home",
        "Світло: циферблат на 24 години, статистика за 7–30 днів, повідомлення Укренерго поруч із графіком" to
            "Power: a 24-hour dial, statistics for 7–30 days, Ukrenergo messages next to the schedule",
        "Ціни в «Сільпо», АТБ і METRO: пошук серед усіх товарів і порівняння за кілограм чи літр" to
            "Prices at Silpo, ATB and METRO: search all products and compare per kilogram or litre",
        "«Мій набір»: список покупок із конкретними товарами, заміною, кількістю й сумою в кожному магазині" to
            "“My basket”: a shopping list with specific products, replacements, quantities and a total for each store",
        "Детальний прогноз погоди: погодинно й на 10 днів" to "A detailed weather forecast: by hour and for 10 days",
        "«Куди піти»: кафе, ресторани, розваги й парки — що відчинено зараз і що ближче" to
            "“Where to go”: cafés, restaurants, entertainment and parks, what's open now and what's closer",
        "Афіша: кіно, концерти, театр, дітям" to "Events: cinema, concerts, theatre, for kids",
        "Стрічка новин чотирьох видань із рубриками й пошуком" to "A news feed from four outlets with topics and search",
        "Довідник: телефони служб, лікарні, аптеки, пошта" to "Directory: service numbers, hospitals, pharmacies, post offices",
        "Плитки можна перетягувати за кнопку в куті й ховати хрестиком — натисніть олівець угорі" to
            "Tiles can be dragged by the corner button and hidden with the cross: tap the pencil at the top",
        "Сповіщення «Ритм на зв'язку» можна сховати однією кнопкою" to "The “Rytm is connected” notification can be hidden with one button",
        "Про нову версію повідомляємо одразу після виходу" to "You're told about a new version as soon as it's released",
        "Розділ «Допомога» й багато виправлень" to "A “Help” section and many fixes",
        "Графік оновлюється надійніше" to "The schedule updates more reliably",
        "Виправлено помилки" to "Bug fixes",
        "Поліпшено оновлення графіка" to "Improved schedule updates",
        "Точніший графік відключень" to "A more accurate outage schedule",
        "Плавне відкриття й закриття вікон" to "Windows open and close smoothly",
        "Ігри стали цікавішими: рівні складності й новий вигляд" to "More interesting games: difficulty levels and a new look",
        "Ігри без інтернету, щоб скоротати час без світла: «Під'єднай», «Злови світло» і «Реакція» — кнопка з геймпадом угорі головної" to
            "Offline games to pass the time without power: “Connect”, “Catch the light” and “Reaction”, via the gamepad button at the top of Home",
        "Застосунок став у 6 разів легшим: оновлення важить близько 3,5 МБ замість 24" to "The app is 6 times lighter: an update is about 3.5 MB instead of 24",
        "Покращено загальну стабільність" to "Improved overall stability",
        "Зміна мови — миттєво, без блимання екрана" to "Language changes instantly, without a screen flash",
        "Транспорт на мапі: стрілка показує, куди їде машина, номер — на бирці, без сигналу 2 хвилини — червоні" to
            "Transport on the map: an arrow shows where a vehicle is heading, its number is on a tag, and it turns red after 2 minutes without a signal",
        "Нове знайомство: гід по всіх можливостях із підказками, де що шукати" to "A new tour: a guide to every feature with hints on where to find it",
        "Усі кнопки «як в Apple»: круглі, відгукуються на палець, світяться й пружинять" to "All buttons are Apple-like: round, responsive to touch, glowing and springy",
        "Тривога — як в офіційному застосунку: «🔴 Повітряна тривога!», «🟢 Відбій тривоги» і зміна рівня небезпеки" to
            "Alerts like in the official app: “🔴 Air raid alert!”, “🟢 All clear” and danger level changes",
        "Як сповіщати про тривогу: три вібрації, одна або беззвучно" to "How to notify about alerts: three vibrations, one or silent",
        "Графік — просто із сайту Полтаваобленерго: оновлюється кожні 5 хвилин, а на екрані — кожні 2" to
            "The schedule comes straight from the Poltavaoblenergo site: updated every 5 minutes, and every 2 on screen",
        "Під час аварійних відключень шкала графіка лишається на місці — згори лише попередження, що він може не діяти" to
            "During emergency outages the schedule stays in place, with just a warning above that it may not apply",
        "Тривоги наживо: про початок, зміну рівня й відбій — протягом 30 секунд, навіть коли «Ритм» закритий" to
            "Live alerts: start, level change and all clear within 30 seconds, even when Rytm is closed",
        "Якщо «Ритм» закриється з помилкою, під час наступного запуску можна в один дотик надіслати звіт" to
            "If Rytm crashes, you can send a report with one tap at the next launch",
        "Живі кнопки: відгукуються на палець — ростуть, світяться й пружинять" to "Live buttons: they respond to touch, grow, glow and spring",
        "Датчик світла вдома: старий телефон на зарядці повідомляє, чи є світло насправді" to
            "Home power sensor: an old phone on a charger tells you whether there really is power",
        "Світло в усіх ваших місцях одразу, а черги й місця — у списку вгорі екрана" to
            "Power at all your places at once, with groups and places in a list at the top of the screen",
        "Стан енергосистеми: повідомлення Укренерго на вкладці «Полтава»" to "Power system status: Ukrenergo messages on the “Poltava” tab",
        "Три вкладки: повний графік — кнопкою на головній, місто — «Полтава», налаштування — короткими пунктами" to
            "Three tabs: the full schedule via a button on Home, the city on “Poltava”, settings in short items",
        "Датчик світла: про зникнення й появу світла — за секунди, навіть коли застосунок закритий" to
            "Power sensor: know within seconds when power goes or returns, even when the app is closed",
        "Надійніше й ощадливіше: датчик сам запускається після перезавантаження, нагадування не губляться через збій одного місця, у фоні застосунок не витрачає батарею" to
            "More reliable and lighter: the sensor restarts after a reboot, reminders survive a failure at one place, and the app doesn't drain the battery in the background",
        "Сповіщення в Telegram — собі чи родині" to "Telegram notifications for you or your family",
        "Маленькі віджети 1×1 і 4×1, оновлений 4×2 з «Далі», кнопка «Віджет на робочий стіл»" to
            "Small 1×1 and 4×1 widgets, an updated 4×2 with “Next”, a “Home screen widget” button",
        "Порядок плиток: кнопка вгорі праворуч — і перетягуйте картки пальцем. Налаштування тепер вкладкою внизу" to
            "Tile order: tap the button at the top right and drag the cards. Settings is now a tab at the bottom",
        "Ярлики на іконці з живим статусом, «Повідомити про помилку», застосунок став легшим і швидшим" to
            "Icon shortcuts with live status, “Report a bug”, a lighter and faster app",
        "Таймер на головній більше не обрізається на вузьких екранах і з великим шрифтом" to "The timer on Home is no longer cut off on narrow screens or with large fonts",
        "Виправлено виліт під час запуску версії, встановленої з GitHub" to "Fixed a crash when launching the version installed from GitHub",
        "Статус світла в шторці: постійне сповіщення зі зворотним відліком до перемикання" to "Power status in the shade: a permanent notification with a countdown to the switch",
        "Ранкове зведення: скільки вимкнень сьогодні і коли найближче" to "Morning summary: how many outages today and when the next one is",
        "Швидкі дії на іконці: довге натискання — укриття, графік, оновити" to "Quick actions on the icon: long-press for shelter, schedule, refresh",
        "Оновлення застосунку перевіряються під час кожного запуску" to "App updates are checked at every launch",
        "«Поділитися застосунком» у налаштуваннях — посилання для друзів і рідних" to "“Share the app” in settings: a link for friends and family",
        "Оновлення прямо із застосунку: завантажити й встановити однією кнопкою" to "Updates right from the app: download and install with one button",
        "Порівняння двох графіків: коли світло є і у вас, і там" to "Compare two schedules: when power is on both at yours and there",
        "Зрозуміла історія змін графіка за день" to "A clear history of the day's schedule changes"
    )
}

package com.nixeo.ritm

/**
 * Совет «что сделать сейчас» для главной карточки.
 *
 * Гайды по подготовке к плановым отключениям (Ready.gov, Red Cross, советы энергокомпаний)
 * сходятся в одном: время отключения полезнее всего, когда рядом стоит конкретное действие
 * с привязкой ко времени — зарядить устройства до начала, не открывать холодильник,
 * отключить мощные приборы перед возвратом света. Здесь эти правила применяются к графику.
 *
 * Ситуация выбирает тему, время суток — набор советов под утро, день или ночь,
 * а variant в [heroTip] — один из них, чтобы при каждом обновлении экрана подсказка менялась.
 */
data class HeroTip(val title: String, val text: String)

/** Тема совета: определяется только графиком. */
enum class TipTopic { CHARGE_NOW, BEFORE_OUTAGE, LONG_LIGHT, SHORT_WINDOW, LONG_OUTAGE, SHORT_OUTAGE, UNCERTAIN }

/** Время суток для подбора советов (по киевскому времени). */
enum class DayPeriod {
    MORNING, DAY, NIGHT;

    companion object {
        fun fromHour(hour: Int): DayPeriod = when (hour) {
            in 6..10 -> MORNING
            in 11..21 -> DAY
            else -> NIGHT
        }
    }
}

fun tipTopic(
    currentState: SlotState,
    nextState: SlotState?,
    minutesToChange: Int,
    currentIntervalMinutes: Int,
    next: UpcomingRun?
): TipTopic {
    val nextKnownMinutes = next?.takeIf { !it.openEnded }?.durationMinutes
    return when (currentState) {
        SlotState.ON -> when {
            nextState == SlotState.OUT && minutesToChange <= 60 -> TipTopic.CHARGE_NOW
            nextState == SlotState.OUT && minutesToChange <= 180 -> TipTopic.BEFORE_OUTAGE
            else -> TipTopic.LONG_LIGHT
        }
        SlotState.OUT -> when {
            nextKnownMinutes != null && nextKnownMinutes <= 120 -> TipTopic.SHORT_WINDOW
            currentIntervalMinutes >= 240 -> TipTopic.LONG_OUTAGE
            else -> TipTopic.SHORT_OUTAGE
        }
        SlotState.MAYBE -> TipTopic.UNCERTAIN
    }
}

fun heroTip(
    currentState: SlotState,
    nextState: SlotState?,
    minutesToChange: Int,
    changeTime: String,
    currentIntervalMinutes: Int,
    next: UpcomingRun?,
    lang: AppLanguage,
    variant: Int = 0,
    hour: Int = nowKyiv().hour
): HeroTip {
    val topic = tipTopic(currentState, nextState, minutesToChange, currentIntervalMinutes, next)
    val options = tipsFor(topic, changeTime, next, lang, hour)
    return options[Math.floorMod(variant, options.size)]
}

/**
 * Все советы по теме с учётом времени суток. Короткие: блок стоит рядом с таймером, 2–3 строки.
 * Порядок языков в tip(): ru, uk, en, de, ja, ar, he — сначала заголовок, затем текст.
 */
fun tipsFor(
    topic: TipTopic,
    changeTime: String,
    next: UpcomingRun?,
    lang: AppLanguage,
    hour: Int = nowKyiv().hour
): List<HeroTip> {
    fun tip(
        ruT: String, ru: String, ukT: String, uk: String, enT: String, en: String,
        deT: String, de: String, jaT: String, ja: String, arT: String, ar: String, heT: String, he: String
    ) = HeroTip(lang.tr(ruT, ukT, enT, deT, jaT, arT, heT), lang.tr(ru, uk, en, de, ja, ar, he))

    val window = next?.durationMinutes?.let { formatDurationFor(lang, it) }.orEmpty()
    val t = changeTime
    val period = DayPeriod.fromHour(hour)

    return when (topic) {
        TipTopic.CHARGE_NOW -> when (period) {
            DayPeriod.MORNING -> listOf(
                tip("Кофе и завтрак", "Вскипятите воду и позавтракайте — до отключения меньше часа.",
                    "Кава і сніданок", "Закип'ятіть воду й поснідайте — до вимкнення менше години.",
                    "Coffee and breakfast", "Boil water and have breakfast — less than an hour to the outage.",
                    "Kaffee und Frühstück", "Wasser kochen und frühstücken — weniger als eine Stunde bis zur Abschaltung.",
                    "コーヒーと朝食", "お湯を沸かして朝食を。停電まで1時間を切っています。",
                    "قهوة وفطور", "اغلِ الماء وتناول الفطور — أقل من ساعة على الانقطاع.",
                    "קפה וארוחת בוקר", "הרתיחו מים ואכלו ארוחת בוקר — פחות משעה להפסקה."),
                tip("Заряд перед выходом", "Докиньте проценты телефону и наушникам, пока собираетесь.",
                    "Заряд перед виходом", "Докиньте відсотки телефону й навушникам, поки збираєтесь.",
                    "Charge before leaving", "Top up your phone and earbuds while you get ready.",
                    "Laden vor dem Gehen", "Handy und Kopfhörer aufladen, während du dich fertig machst.",
                    "出かける前に充電", "支度の間にスマホとイヤホンを充電しましょう。",
                    "اشحن قبل الخروج", "اشحن الهاتف والسماعات أثناء استعدادك.",
                    "טעינה לפני יציאה", "טענו את הטלפון והאוזניות בזמן ההתארגנות."),
                tip("Термос с собой", "Залейте кипяток в термос — пригодится дома или в дороге.",
                    "Термос із собою", "Залийте окріп у термос — знадобиться вдома або в дорозі.",
                    "Fill a thermos", "Pour hot water into a thermos — handy at home or on the go.",
                    "Thermoskanne füllen", "Heißes Wasser in die Thermoskanne — praktisch zu Hause und unterwegs.",
                    "水筒にお湯を", "お湯を水筒に入れておくと、家でも外出先でも役立ちます。",
                    "املأ الترمس", "ضع ماءً ساخنًا في الترمس — مفيد في البيت أو الطريق.",
                    "מלאו תרמוס", "מלאו תרמוס במים חמים — שימושי בבית ובדרך.")
            )
            DayPeriod.DAY -> listOf(
                tip("Только быстрый цикл", "Поставьте стирку на 30 минут, иначе бельё закиснет в барабане.",
                    "Лише швидкий цикл", "Поставте прання на 30 хвилин, інакше білизна закисне в барабані.",
                    "Quick cycle only", "Run a 30-minute wash, or the laundry will sit wet in the drum.",
                    "Nur Kurzprogramm", "Nur 30-Minuten-Wäsche, sonst bleibt die Wäsche nass in der Trommel.",
                    "スピード洗濯のみ", "30分コースで。止まると洗濯物が濡れたまま残ります。",
                    "دورة سريعة فقط", "شغّل غسلة 30 دقيقة، وإلا بقيت الملابس مبللة في الحوض.",
                    "רק תוכנית קצרה", "הפעילו כביסה של 30 דקות, אחרת הכביסה תישאר רטובה בתוף."),
                tip("Кипяток в термос", "Залейте термос сейчас — будет и чай, и горячая вода под рукой.",
                    "Окріп у термос", "Залийте термос зараз — матимете і чай, і гарячу воду під рукою.",
                    "Hot water to go", "Fill a thermos now — tea and hot water will be at hand.",
                    "Heißes Wasser bereit", "Jetzt die Thermoskanne füllen — Tee und heißes Wasser griffbereit.",
                    "お湯を水筒へ", "今のうちに水筒へ。お茶もお湯もすぐ使えます。",
                    "ماء ساخن جاهز", "املأ الترمس الآن — سيكون الشاي والماء الساخن في متناولك.",
                    "מים חמים מוכנים", "מלאו תרמוס עכשיו — תה ומים חמים יהיו בהישג יד."),
                tip("Скрин графика", "Сделайте скриншот и скачайте карту — мобильная связь может просесть.",
                    "Скрин графіка", "Зробіть скриншот і завантажте карту — мобільний зв'язок може просісти.",
                    "Screenshot the schedule", "Take a screenshot and download offline maps — mobile signal may drop.",
                    "Plan als Screenshot", "Screenshot machen und Karte laden — das Mobilnetz kann schwächeln.",
                    "スケジュールを保存", "スクショとオフライン地図を。電波が弱くなるかもしれません。",
                    "لقطة للجدول", "التقط صورة للشاشة ونزّل الخريطة — قد تضعف شبكة الجوال.",
                    "צלמו את הלו״ז", "צלמו מסך והורידו מפה — הקליטה הסלולרית עלולה לרדת.")
            )
            DayPeriod.NIGHT -> listOf(
                tip("Тихо на зарядку", "Проверьте, что телефон и павербанк воткнуты в розетку до сна.",
                    "Тихо на зарядку", "Перевірте, чи телефон і павербанк увімкнені в розетку до сну.",
                    "Charge before bed", "Make sure your phone and power bank are plugged in before sleep.",
                    "Vor dem Schlafen laden", "Prüfe, ob Handy und Powerbank vor dem Schlafen am Strom hängen.",
                    "寝る前に充電", "寝る前にスマホとモバイルバッテリーを充電器に。",
                    "اشحن قبل النوم", "تأكد أن الهاتف وبنك الطاقة موصولان قبل النوم.",
                    "טעינה לפני השינה", "ודאו שהטלפון והסוללה הניידת מחוברים לפני השינה."),
                tip("Телефон-будильник", "Поставьте будильник на смартфон — умная колонка без света не разбудит.",
                    "Телефон-будильник", "Поставте будильник на смартфон — розумна колонка без світла не розбудить.",
                    "Phone alarm", "Set the alarm on your phone — a smart speaker won't wake you without power.",
                    "Handywecker", "Wecker im Handy stellen — ein smarter Lautsprecher weckt ohne Strom nicht.",
                    "スマホでアラーム", "アラームはスマホで。停電中はスマートスピーカーが鳴りません。",
                    "منبّه الهاتف", "اضبط المنبّه على الهاتف — السماعة الذكية لن توقظك بلا كهرباء.",
                    "שעון מעורר בטלפון", "כוונו שעון מעורר בטלפון — רמקול חכם לא יעיר בלי חשמל."),
                tip("Фонарик у кровати", "Положите фонарик или гирлянду на тумбочку, чтобы не искать в темноте.",
                    "Ліхтарик біля ліжка", "Покладіть ліхтарик чи гірлянду на тумбочку, щоб не шукати в темряві.",
                    "Flashlight by the bed", "Keep a flashlight on the nightstand so you don't search in the dark.",
                    "Taschenlampe ans Bett", "Taschenlampe auf den Nachttisch, damit du nicht im Dunkeln suchst.",
                    "枕元に懐中電灯", "暗闇で探さないよう、懐中電灯を枕元に置きましょう。",
                    "مصباح بجانب السرير", "ضع مصباحًا يدويًا بجانب السرير كي لا تبحث في الظلام.",
                    "פנס ליד המיטה", "שימו פנס על השידה כדי לא לחפש בחושך.")
            )
        }

        TipTopic.BEFORE_OUTAGE -> when (period) {
            DayPeriod.MORNING -> listOf(
                tip("Душ и фен до $t", "Успейте помыться и высушить голову до $t.",
                    "Душ і фен до $t", "Встигніть помитися й висушити голову до $t.",
                    "Shower by $t", "Shower and blow-dry your hair before $t.",
                    "Duschen bis $t", "Bis $t duschen und Haare föhnen.",
                    "$t までにシャワー", "$t までにシャワーとドライヤーを済ませましょう。",
                    "استحمّ قبل $t", "استحمّ وجفّف شعرك قبل الساعة $t.",
                    "מקלחת עד $t", "הספיקו להתקלח ולייבש שיער עד $t."),
                tip("Заряд на весь день", "Зарядите телефон и павербанк до $t перед выходом.",
                    "Заряд на весь день", "Зарядіть телефон і павербанк до $t перед виходом.",
                    "Charge for the day", "Charge your phone and power bank before $t.",
                    "Akku für den Tag", "Handy und Powerbank bis $t aufladen.",
                    "一日分の充電", "$t までにスマホとモバイルバッテリーを充電。",
                    "شحن ليومك", "اشحن الهاتف وبنك الطاقة قبل الساعة $t.",
                    "טעינה ליום כולו", "טענו טלפון וסוללה ניידת עד $t."),
                tip("Горячий термос", "Сделайте чай или кофе в термос до $t, пока работает чайник.",
                    "Гарячий термос", "Зробіть чай або каву в термос до $t, поки працює чайник.",
                    "Hot thermos", "Make tea or coffee for a thermos before $t while the kettle works.",
                    "Heiße Thermoskanne", "Tee oder Kaffee bis $t in die Thermoskanne, solange der Kocher geht.",
                    "温かい水筒", "$t までに、電気ケトルでお茶かコーヒーを水筒へ。",
                    "ترمس ساخن", "حضّر شايًا أو قهوة في الترمس قبل $t ما دامت الغلاية تعمل.",
                    "תרמוס חם", "הכינו תה או קפה לתרמוס עד $t, כל עוד הקומקום עובד.")
            )
            DayPeriod.DAY -> listOf(
                tip("Еда и горячая вода", "Успейте приготовить еду и нагреть воду до $t.",
                    "Їжа і гаряча вода", "Встигніть приготувати їжу й нагріти воду до $t.",
                    "Food and hot water", "Cook and heat water before $t.",
                    "Essen und warmes Wasser", "Bis $t kochen und Wasser erhitzen.",
                    "食事とお湯", "$t までに料理とお湯の準備を。",
                    "طعام وماء ساخن", "اطبخ وسخّن الماء قبل الساعة $t.",
                    "אוכל ומים חמים", "הספיקו לבשל ולחמם מים עד $t."),
                tip("Очередь зарядок", "Сначала зарядите медленные павербанки, быстрые оставьте до $t.",
                    "Черга зарядок", "Спершу зарядіть повільні павербанки, швидкі залиште до $t.",
                    "Charging order", "Charge slow power banks first, leave fast ones until $t.",
                    "Lade-Reihenfolge", "Erst langsame Powerbanks laden, schnelle bis $t aufheben.",
                    "充電の順番", "遅いバッテリーから先に。速いものは $t 直前に。",
                    "ترتيب الشحن", "اشحن البطاريات البطيئة أولًا، واترك السريعة حتى $t.",
                    "סדר טעינה", "טענו קודם סוללות איטיות, את המהירות השאירו עד $t."),
                tip("Автономный вечер", "Скачайте фильмы и музыку до $t, пока Wi‑Fi работает.",
                    "Автономний вечір", "Завантажте фільми й музику до $t, поки Wi‑Fi працює.",
                    "Offline evening", "Download films and music before $t while Wi‑Fi works.",
                    "Offline-Abend", "Filme und Musik bis $t laden, solange das WLAN läuft.",
                    "オフラインの夜", "Wi‑Fiが使えるうちに、$t までに映画や音楽をダウンロード。",
                    "مساء دون إنترنت", "نزّل الأفلام والموسيقى قبل $t ما دامت شبكة Wi‑Fi تعمل.",
                    "ערב בלי אינטרנט", "הורידו סרטים ומוזיקה עד $t, כל עוד ה‑Wi‑Fi עובד.")
            )
            DayPeriod.NIGHT -> listOf(
                tip("Ночная зарядка", "Поставьте на зарядку всё, что нужно с утра — до $t успеет.",
                    "Нічна зарядка", "Поставте на зарядку все, що знадобиться зранку — до $t встигне.",
                    "Overnight charging", "Charge everything you need in the morning — it'll make it by $t.",
                    "Nachts laden", "Alles laden, was du morgens brauchst — bis $t reicht es.",
                    "夜の充電", "朝に使うものを充電。$t までに間に合います。",
                    "شحن ليلي", "اشحن كل ما تحتاجه صباحًا — سيكتمل قبل $t.",
                    "טעינת לילה", "טענו כל מה שתצטרכו בבוקר — זה יספיק עד $t."),
                tip("Тепло перед сном", "Проветрите комнату заранее и закройте окна до $t.",
                    "Тепло перед сном", "Провітріть кімнату заздалегідь і зачиніть вікна до $t.",
                    "Warm for the night", "Air the room early and close the windows before $t.",
                    "Warm für die Nacht", "Früh lüften und die Fenster bis $t schließen.",
                    "寝る前の保温", "早めに換気して、$t までに窓を閉めましょう。",
                    "دفء قبل النوم", "هوِّ الغرفة مبكرًا وأغلق النوافذ قبل $t.",
                    "חום לפני השינה", "אווררו את החדר מוקדם וסגרו חלונות עד $t."),
                tip("Ночник под рукой", "Оставьте рядом с кроватью заряженный фонарик или ночник.",
                    "Нічник під рукою", "Залиште біля ліжка заряджений ліхтарик або нічник.",
                    "Night light nearby", "Keep a charged flashlight or night light by the bed.",
                    "Nachtlicht griffbereit", "Geladene Taschenlampe oder Nachtlicht ans Bett legen.",
                    "常夜灯を手元に", "充電した懐中電灯か常夜灯をベッドの近くに。",
                    "ضوء ليلي قريب", "ضع مصباحًا مشحونًا أو ضوءًا ليليًا قرب السرير.",
                    "מנורת לילה בהישג יד", "השאירו ליד המיטה פנס טעון או מנורת לילה.")
            )
        }

        TipTopic.LONG_LIGHT -> when (period) {
            DayPeriod.MORNING -> listOf(
                tip("Утренний максимум", "Света хватит надолго: спокойный завтрак, душ и зарядка перед делами.",
                    "Ранковий максимум", "Світла вистачить надовго: спокійний сніданок, душ і зарядка перед справами.",
                    "Make the most of the morning", "Power will last: calm breakfast, a shower and charging before the day.",
                    "Morgen voll nutzen", "Der Strom reicht lange: in Ruhe frühstücken, duschen, laden.",
                    "朝を有効に", "電気は当分大丈夫。朝食、シャワー、充電をゆっくりと。",
                    "صباح مريح", "الكهرباء ستدوم: فطور هادئ واستحمام وشحن قبل يومك.",
                    "בוקר רגוע", "החשמל יחזיק: ארוחת בוקר, מקלחת וטעינה לפני היום."),
                tip("Запас на день", "Зарядите павербанки и ноутбук на 100%, пока есть время.",
                    "Запас на день", "Зарядіть павербанки й ноутбук на 100%, поки є час.",
                    "Stock up for the day", "Charge power banks and your laptop to 100% while you can.",
                    "Vorrat für den Tag", "Powerbanks und Laptop jetzt auf 100 % laden.",
                    "一日分の備え", "今のうちにバッテリーとノートPCを100%に。",
                    "مخزون لليوم", "اشحن بنوك الطاقة والحاسوب إلى 100% ما دام الوقت متاحًا.",
                    "מלאי ליום", "טענו סוללות ניידות ומחשב ל‑100% כל עוד אפשר."),
                tip("Термос и вода", "Наберите питьевую воду и залейте термос на весь день.",
                    "Термос і вода", "Наберіть питну воду й залийте термос на весь день.",
                    "Thermos and water", "Fill up drinking water and a thermos for the whole day.",
                    "Thermoskanne und Wasser", "Trinkwasser abfüllen und die Thermoskanne für den Tag füllen.",
                    "水筒と飲み水", "飲み水をくんで、水筒も一日分満たしておきましょう。",
                    "ترمس وماء", "املأ ماء الشرب والترمس لليوم كله.",
                    "תרמוס ומים", "מלאו מי שתייה ותרמוס לכל היום.")
            )
            DayPeriod.DAY -> listOf(
                tip("Время для техники", "Идеальное окно для стирки, духовки и пылесоса на полную.",
                    "Час важкої техніки", "Ідеальне вікно для прання, духовки й пилососа на повну.",
                    "Time for appliances", "Perfect window for laundry, the oven and vacuuming.",
                    "Zeit für Geräte", "Ideales Fenster für Waschmaschine, Ofen und Staubsauger.",
                    "家電を使うなら今", "洗濯、オーブン、掃除機にぴったりの時間です。",
                    "وقت الأجهزة", "فرصة مثالية للغسالة والفرن والمكنسة.",
                    "זמן למכשירים", "חלון מושלם לכביסה, לתנור ולשואב האבק."),
                tip("Запас воды и тепла", "Наберите техническую воду и прогрейте комнату, пока сеть держит.",
                    "Запас води й тепла", "Наберіть технічну воду й прогрійте кімнату, поки мережа тримає.",
                    "Water and warmth", "Store some water and warm up the room while the grid holds.",
                    "Wasser und Wärme", "Brauchwasser abfüllen und den Raum aufheizen, solange das Netz hält.",
                    "水と暖かさの備え", "電気があるうちに生活用水をため、部屋を暖めておきましょう。",
                    "ماء ودفء", "خزّن بعض الماء وأدفئ الغرفة ما دامت الشبكة تعمل.",
                    "מים וחום", "אגרו מים וחממו את החדר כל עוד יש חשמל."),
                tip("Холод впрок", "Поставьте холодильник на режим посильнее — дольше продержит без света.",
                    "Холод про запас", "Поставте холодильник на сильніший режим — довше триматиме без світла.",
                    "Bank the cold", "Turn the fridge colder — it'll hold longer without power.",
                    "Kälte speichern", "Kühlschrank kälter stellen — er hält ohne Strom länger.",
                    "冷気をためる", "冷蔵庫を強めに。停電中も長く冷たさを保てます。",
                    "خزّن البرودة", "اضبط الثلاجة على برودة أعلى — ستصمد أطول دون كهرباء.",
                    "לאגור קור", "כוונו את המקרר לקר יותר — הוא יחזיק יותר בלי חשמל.")
            )
            DayPeriod.NIGHT -> listOf(
                tip("Зарядка пока спите", "Света хватит до утра: поставьте на зарядку все гаджеты и банки.",
                    "Зарядка поки спите", "Світла вистачить до ранку: поставте на зарядку всі гаджети й банки.",
                    "Charge while you sleep", "Power lasts till morning: charge all gadgets and power banks.",
                    "Laden im Schlaf", "Strom bis morgen: alle Geräte und Powerbanks laden.",
                    "寝ている間に充電", "朝まで電気があります。すべての機器を充電しましょう。",
                    "اشحن أثناء النوم", "الكهرباء حتى الصباح: اشحن كل الأجهزة والبطاريات.",
                    "טעינה בזמן השינה", "יש חשמל עד הבוקר: טענו את כל המכשירים והסוללות."),
                tip("Бойлер на максимум", "Нагрейте воду в бойлере за ночь, чтобы утром был запас кипятка.",
                    "Бойлер на максимум", "Нагрійте воду в бойлері за ніч, щоб зранку мати запас окропу.",
                    "Boiler on full", "Heat the boiler overnight so you have hot water in the morning.",
                    "Boiler auf voll", "Boiler über Nacht heizen, damit morgens warmes Wasser da ist.",
                    "給湯器を満タンに", "夜のうちにお湯を沸かして、朝に備えましょう。",
                    "السخان بأقصى طاقة", "سخّن الماء ليلًا ليتوفر ماء ساخن صباحًا.",
                    "דוד במלואו", "חממו את הדוד בלילה כדי שיהיו מים חמים בבוקר."),
                tip("Тихий прогрев", "Включите обогреватель или тёплый пол, чтобы спать в тепле без лишнего шума.",
                    "Тихий прогрів", "Увімкніть обігрівач чи теплу підлогу, щоб спати в теплі без зайвого шуму.",
                    "Quiet warmth", "Turn on a heater or floor heating to sleep warm.",
                    "Leise Wärme", "Heizung oder Fußbodenheizung an, um warm zu schlafen.",
                    "静かに暖房", "ヒーターや床暖房をつけて暖かく眠りましょう。",
                    "دفء هادئ", "شغّل المدفأة أو التدفئة الأرضية لتنام دافئًا.",
                    "חום שקט", "הפעילו תנור או חימום רצפתי כדי לישון בחום.")
            )
        }

        TipTopic.SHORT_WINDOW -> when (period) {
            DayPeriod.MORNING -> listOf(
                tip("Экспресс-утро", "Всего $window — успейте вскипятить чайник и подзарядить телефон.",
                    "Експрес-ранок", "Лише $window — встигніть закип'ятити чайник і підзарядити телефон.",
                    "Express morning", "Only $window — boil the kettle and top up your phone.",
                    "Express-Morgen", "Nur $window — Wasser kochen und Handy nachladen.",
                    "急ぎの朝", "わずか $window。お湯を沸かしてスマホを充電。",
                    "صباح سريع", "فقط $window — اغلِ الماء واشحن الهاتف.",
                    "בוקר מהיר", "רק $window — הרתיחו מים וטענו את הטלפון."),
                tip("Сразу в розетку", "Свет на $window: подключите телефон на быструю зарядку прямо сейчас.",
                    "Одразу в розетку", "Світло на $window: підключіть телефон на швидку зарядку просто зараз.",
                    "Plug in right away", "Power for $window: put your phone on fast charge now.",
                    "Sofort einstecken", "Strom für $window: Handy jetzt schnell laden.",
                    "すぐに充電", "通電は $window。今すぐスマホを急速充電に。",
                    "اشحن فورًا", "كهرباء لمدة $window: ضع الهاتف على الشحن السريع الآن.",
                    "מיד לשקע", "חשמל ל‑$window: חברו את הטלפון לטעינה מהירה עכשיו.")
            )
            DayPeriod.DAY -> listOf(
                tip("Зарядка без пауз", "Всего $window — воткните всё сразу через тройник на быструю зарядку.",
                    "Зарядка без пауз", "Лише $window — увімкніть усе одразу через трійник на швидку зарядку.",
                    "Charge everything", "Only $window — plug everything in at once on fast charge.",
                    "Alles laden", "Nur $window — alles gleichzeitig per Mehrfachstecker laden.",
                    "一気に充電", "わずか $window。タップで全部まとめて急速充電。",
                    "اشحن كل شيء", "فقط $window — صِل كل الأجهزة معًا على الشحن السريع.",
                    "לטעון הכול", "רק $window — חברו הכול יחד לטעינה מהירה."),
                tip("Без длинной стирки", "За $window стиралка не успеет — максимум микроволновка и чайник.",
                    "Без довгого прання", "За $window пралка не встигне — максимум мікрохвильовка й чайник.",
                    "No long wash", "$window isn't enough for laundry — microwave and kettle at most.",
                    "Keine lange Wäsche", "$window reicht nicht für Wäsche — höchstens Mikrowelle und Wasserkocher.",
                    "長い洗濯は無理", "$window では洗濯は無理。電子レンジとケトル程度に。",
                    "لا غسيل طويل", "$window لا تكفي للغسيل — الميكروويف والغلاية فقط.",
                    "בלי כביסה ארוכה", "‏$window לא מספיק לכביסה — לכל היותר מיקרוגל וקומקום.")
            )
            DayPeriod.NIGHT -> listOf(
                tip("Тихая дозарядка", "Свет на $window: проверьте, что телефон и павербанк подключены к сети.",
                    "Тиха дозарядка", "Світло на $window: перевірте, чи телефон і павербанк підключені до мережі.",
                    "Quiet top-up", "Power for $window: check your phone and power bank are plugged in.",
                    "Leises Nachladen", "Strom für $window: prüfe, ob Handy und Powerbank am Netz sind.",
                    "静かに充電", "通電は $window。スマホとバッテリーが充電中か確認を。",
                    "شحن هادئ", "كهرباء لمدة $window: تأكد أن الهاتف والبطارية موصولان.",
                    "טעינה שקטה", "חשמל ל‑$window: ודאו שהטלפון והסוללה מחוברים."),
                tip("Без лишних дел", "Всего $window — не вставайте ради бытовых дел, просто дайте гаджетам зарядиться.",
                    "Без зайвих справ", "Лише $window — не вставайте заради побутових справ, просто дайте гаджетам зарядитися.",
                    "Keep it simple", "Only $window — don't get up for chores, just let devices charge.",
                    "Nichts weiter tun", "Nur $window — nicht für Hausarbeit aufstehen, nur laden lassen.",
                    "無理をしない", "わずか $window。起きて家事をせず、充電だけでOK。",
                    "لا داعي للنهوض", "فقط $window — لا تنهض للأعمال، دع الأجهزة تُشحن فحسب.",
                    "בלי מאמץ", "רק $window — אל תקומו לסידורים, תנו למכשירים להיטען.")
            )
        }

        TipTopic.LONG_OUTAGE -> when (period) {
            DayPeriod.MORNING -> listOf(
                tip("Без лифта с утра", "Выходите на 5–10 минут раньше — придётся спускаться по лестнице.",
                    "Без ліфта зранку", "Виходьте на 5–10 хвилин раніше — доведеться спускатися сходами.",
                    "No elevator today", "Leave 5–10 minutes early — you'll take the stairs.",
                    "Kein Aufzug", "5–10 Minuten früher losgehen — es geht über die Treppe.",
                    "朝はエレベーターなし", "階段を使うので5〜10分早めに出発を。",
                    "لا مصعد صباحًا", "اخرج قبل 5–10 دقائق — ستنزل على الدرج.",
                    "בלי מעלית בבוקר", "צאו 5–10 דקות מוקדם — תרדו במדרגות."),
                tip("Заряд с утра", "Включите энергосбережение сразу, чтобы телефона хватило до вечера.",
                    "Заряд зранку", "Увімкніть енергозбереження одразу, щоб телефону вистачило до вечора.",
                    "Save battery early", "Turn on battery saver now so your phone lasts till evening.",
                    "Akku früh sparen", "Energiesparmodus gleich einschalten, damit das Handy bis abends hält.",
                    "朝から節電", "省電力モードをすぐオンに。夜まで持たせましょう。",
                    "وفّر البطارية مبكرًا", "فعّل توفير الطاقة الآن ليصمد الهاتف حتى المساء.",
                    "לחסוך סוללה מהבוקר", "הפעילו חיסכון בסוללה עכשיו כדי שתחזיק עד הערב.")
            )
            DayPeriod.DAY -> listOf(
                tip("Холод на замок", "Не открывайте дверцу лишний раз — так холод продержится около 4 часов.",
                    "Холод на замок", "Не відчиняйте дверцята зайвий раз — так холод триматиметься близько 4 годин.",
                    "Keep the fridge shut", "Don't open the door needlessly — it stays cold about 4 hours.",
                    "Kühlschrank zu", "Tür nicht unnötig öffnen — dann bleibt es etwa 4 Stunden kalt.",
                    "冷蔵庫を開けない", "むやみに開けなければ約4時間は冷たさを保てます。",
                    "أبقِ الثلاجة مغلقة", "لا تفتح الباب دون داعٍ — تبقى باردة نحو 4 ساعات.",
                    "מקרר סגור", "אל תפתחו סתם — כך הקור יחזיק כ‑4 שעות."),
                tip("Спасите связь", "Переключите сеть на 3G/LTE или авиарежим, если вышки еле ловят.",
                    "Врятуйте зв'язок", "Перемкніть мережу на 3G/LTE або авіарежим, якщо вежі ледве ловлять.",
                    "Save your signal", "Switch to 3G/LTE or airplane mode if towers barely connect.",
                    "Netz schonen", "Auf 3G/LTE oder Flugmodus wechseln, wenn das Netz kaum da ist.",
                    "電波を節約", "電波が弱いときは3G/LTEか機内モードに切り替えを。",
                    "أنقذ الاتصال", "انتقل إلى 3G/LTE أو وضع الطيران إذا ضعفت الشبكة.",
                    "להציל קליטה", "עברו ל‑3G/LTE או למצב טיסה אם הקליטה חלשה."),
                tip("Ноутбук как банка", "От спящего ноутбука можно подзарядить телефон по кабелю без розетки.",
                    "Ноутбук як банка", "Від сплячого ноутбука можна підзарядити телефон кабелем без розетки.",
                    "Laptop as power bank", "A sleeping laptop can charge your phone over USB.",
                    "Laptop als Powerbank", "Ein Laptop im Ruhemodus kann das Handy per USB laden.",
                    "ノートPCで充電", "スリープ中のノートPCからUSBでスマホを充電できます。",
                    "الحاسوب كبطارية", "يمكن للحاسوب في وضع السكون شحن الهاتف عبر USB.",
                    "מחשב כסוללה", "מחשב נייד במצב שינה יכול לטעון טלפון ב‑USB.")
            )
            DayPeriod.NIGHT -> listOf(
                tip("Тёплое одеяло", "Закройте двери в пустые комнаты и зашторьте окна, чтобы сохранить тепло до утра.",
                    "Тепла ковдра", "Зачиніть двері в порожні кімнати й зашторте вікна, щоб зберегти тепло до ранку.",
                    "Keep the warmth", "Close doors to empty rooms and draw the curtains to keep warm till morning.",
                    "Wärme halten", "Türen zu leeren Räumen schließen und Vorhänge zuziehen.",
                    "暖かさを保つ", "使わない部屋のドアを閉め、カーテンを引いて朝まで保温。",
                    "حافظ على الدفء", "أغلق أبواب الغرف الفارغة واسدل الستائر حتى الصباح.",
                    "לשמור על חום", "סגרו דלתות לחדרים ריקים והורידו וילונות עד הבוקר."),
                tip("Авиарежим на ночь", "Включите авиарежим — так телефон за ночь почти не разрядится.",
                    "Авіарежим на ніч", "Увімкніть авіарежим — так телефон за ніч майже не розрядиться.",
                    "Airplane mode at night", "Turn on airplane mode — your phone will barely drain overnight.",
                    "Flugmodus nachts", "Flugmodus an — so verliert das Handy nachts kaum Akku.",
                    "夜は機内モード", "機内モードにすれば、夜の間ほとんど電池が減りません。",
                    "وضع الطيران ليلًا", "فعّل وضع الطيران — لن تنفد البطارية تقريبًا ليلًا.",
                    "מצב טיסה בלילה", "הפעילו מצב טיסה — הסוללה כמעט לא תתרוקן בלילה."),
                tip("Холодильник спит", "Ночью дверцу никто не открывает — продукты спокойно дотянут до утра.",
                    "Холодильник спить", "Уночі дверцята ніхто не відчиняє — продукти спокійно дотягнуть до ранку.",
                    "The fridge sleeps too", "Nobody opens it at night — food will be fine till morning.",
                    "Kühlschrank schläft", "Nachts öffnet ihn keiner — die Lebensmittel halten bis morgen.",
                    "冷蔵庫もおやすみ", "夜は誰も開けないので、食品は朝まで大丈夫です。",
                    "الثلاجة نائمة", "لا أحد يفتحها ليلًا — سيصمد الطعام حتى الصباح.",
                    "גם המקרר ישן", "בלילה אף אחד לא פותח — האוכל יחזיק עד הבוקר.")
            )
        }

        TipTopic.SHORT_OUTAGE -> when (period) {
            DayPeriod.MORNING -> listOf(
                tip("Кофе без розетки", "Если у вас электроплита — выручит заранее залитый термос.",
                    "Кава без розетки", "Якщо у вас електроплита — виручить заздалегідь залитий термос.",
                    "Coffee without power", "With an electric stove, a pre-filled thermos saves the day.",
                    "Kaffee ohne Strom", "Mit Elektroherd rettet eine vorher gefüllte Thermoskanne.",
                    "電気なしでコーヒー", "電気コンロなら、事前に用意した水筒が助けになります。",
                    "قهوة بلا كهرباء", "مع موقد كهربائي، الترمس المعبأ مسبقًا هو الحل.",
                    "קפה בלי חשמל", "עם כיריים חשמליות — תרמוס מוכן מראש מציל."),
                tip("Пешком по лестнице", "Не рискуйте с лифтом перед выходом, лучше пройтись пешком.",
                    "Пішки сходами", "Не ризикуйте з ліфтом перед виходом, краще пройтися пішки.",
                    "Take the stairs", "Don't risk the elevator — walk down instead.",
                    "Treppe nehmen", "Kein Risiko mit dem Aufzug — lieber zu Fuß.",
                    "階段を使う", "エレベーターは避けて、階段で行きましょう。",
                    "استخدم الدرج", "لا تخاطر بالمصعد — انزل مشيًا.",
                    "במדרגות", "אל תסתכנו במעלית — לכו ברגל.")
            )
            DayPeriod.DAY -> listOf(
                tip("Защита от скачка", "Выдерните из розетки бойлер и стиралку — при подаче света возможен скачок.",
                    "Захист від стрибка", "Витягніть із розетки бойлер і пралку — при подачі світла можливий стрибок.",
                    "Surge protection", "Unplug the boiler and washer — power may surge when it returns.",
                    "Schutz vor Spannungsspitzen", "Boiler und Waschmaschine ausstecken — beim Wiedereinschalten droht eine Spitze.",
                    "サージ対策", "給湯器と洗濯機のプラグを抜いて。復旧時に電圧が跳ねることも。",
                    "حماية من الارتفاع", "افصل السخان والغسالة — قد يرتفع الجهد عند عودة الكهرباء.",
                    "הגנה מקפיצה", "נתקו דוד ומכונת כביסה — ייתכן נחשול כשהחשמל חוזר."),
                tip("Плавный старт", "Когда свет вернётся, дайте сети 5 минут перед включением приборов.",
                    "Плавний старт", "Коли світло повернеться, дайте мережі 5 хвилин перед увімкненням приладів.",
                    "Gentle restart", "When power returns, wait 5 minutes before switching appliances on.",
                    "Sanfter Neustart", "Nach der Rückkehr 5 Minuten warten, bevor du Geräte einschaltest.",
                    "ゆっくり再開", "復旧したら、家電をつけるまで5分待ちましょう。",
                    "بداية هادئة", "عند عودة الكهرباء انتظر 5 دقائق قبل تشغيل الأجهزة.",
                    "התחלה רכה", "כשהחשמל חוזר, חכו 5 דקות לפני הפעלת מכשירים.")
            )
            DayPeriod.NIGHT -> listOf(
                tip("Техника на ночь", "Выключите из розетки бойлер и обогреватель, чтобы скачок не разбудил.",
                    "Техніка на ніч", "Вимкніть із розетки бойлер і обігрівач, щоб стрибок не розбудив.",
                    "Appliances at night", "Unplug the boiler and heater so a surge doesn't wake you.",
                    "Geräte über Nacht", "Boiler und Heizgerät ausstecken, damit dich keine Spitze weckt.",
                    "夜の家電", "給湯器とヒーターのプラグを抜いておきましょう。",
                    "الأجهزة ليلًا", "افصل السخان والمدفأة كي لا يوقظك ارتفاع الجهد.",
                    "מכשירים בלילה", "נתקו דוד ותנור כדי שנחשול לא יעיר אתכם."),
                tip("Спите спокойно", "Отключение короткое — не тратьте время на ожидание, утро вечера мудренее.",
                    "Спіть спокійно", "Вимкнення коротке — не витрачайте час на очікування, ранок вечора мудріший.",
                    "Sleep well", "It's a short outage — no need to wait up.",
                    "Schlaf gut", "Die Abschaltung ist kurz — kein Grund, wach zu bleiben.",
                    "ぐっすりと", "短い停電です。起きて待つ必要はありません。",
                    "نم مرتاحًا", "الانقطاع قصير — لا داعي للسهر.",
                    "לילה טוב", "הפסקה קצרה — אין צורך להישאר ער.")
            )
        }

        TipTopic.UNCERTAIN -> if (period == DayPeriod.NIGHT) {
            listOf(
                tip("Уточнение к утру", "Ночью очереди часто правят — проверьте график сразу после пробуждения.",
                    "Уточнення на ранок", "Уночі черги часто правлять — перевірте графік одразу після пробудження.",
                    "Check in the morning", "Groups are often adjusted overnight — check the schedule when you wake up.",
                    "Morgens prüfen", "Gruppen werden nachts oft angepasst — prüfe den Plan nach dem Aufwachen.",
                    "朝に確認", "夜間にグループが変わることも。起きたら確認を。",
                    "تحقق صباحًا", "غالبًا ما تُعدّل المجموعات ليلًا — راجع الجدول عند الاستيقاظ.",
                    "לבדוק בבוקר", "קבוצות משתנות לעיתים בלילה — בדקו את הלו״ז כשתתעוררו."),
                tip("Заряд с запасом", "Пока график плавает, держите телефон на зарядке рядом с кроватью.",
                    "Заряд із запасом", "Поки графік плаває, тримайте телефон на зарядці біля ліжка.",
                    "Keep a reserve", "While the schedule shifts, keep your phone charging by the bed.",
                    "Reserve halten", "Solange der Plan schwankt, Handy am Bett laden.",
                    "余裕をもって充電", "予定が不安定な間は、ベッド脇でスマホを充電。",
                    "احتفظ باحتياطي", "ما دام الجدول متقلبًا، أبقِ الهاتف على الشحن قرب السرير.",
                    "שמרו רזרבה", "כל עוד הלו״ז משתנה, השאירו את הטלפון בטעינה ליד המיטה.")
            )
        } else {
            listOf(
                tip("Плавающий график", "Очереди могут сдвинуться — держите заряд выше 50%, а термос полным.",
                    "Плаваючий графік", "Черги можуть зсунутися — тримайте заряд вище 50%, а термос повним.",
                    "Shifting schedule", "Groups may move — keep your battery above 50% and the thermos full.",
                    "Schwankender Plan", "Gruppen können sich verschieben — Akku über 50 %, Thermoskanne voll.",
                    "変わりやすい予定", "変更の可能性あり。電池は50%以上、水筒は満タンに。",
                    "جدول متقلب", "قد تتغير المجموعات — أبقِ البطارية فوق 50% والترمس ممتلئًا.",
                    "לו״ז משתנה", "קבוצות עשויות לזוז — שמרו סוללה מעל 50% ותרמוס מלא."),
                tip("План Б наготове", "Пока график нестабилен, не запускайте долгую стирку и духовку.",
                    "План Б напоготові", "Поки графік нестабільний, не запускайте довге прання та духовку.",
                    "Plan B ready", "While the schedule is unstable, skip long washes and the oven.",
                    "Plan B bereit", "Solange der Plan wackelt, keine lange Wäsche und kein Ofen.",
                    "プランBを用意", "予定が不安定な間は、長い洗濯やオーブンは控えて。",
                    "خطة بديلة", "ما دام الجدول غير مستقر، تجنّب الغسيل الطويل والفرن.",
                    "תוכנית ב׳", "כל עוד הלו״ז לא יציב, וותרו על כביסה ארוכה ותנור."),
                tip("Свежие данные", "Энергетики обновляют очереди на ходу — потяните экран вниз для проверки.",
                    "Свіжі дані", "Енергетики оновлюють черги на ходу — потягніть екран униз для перевірки.",
                    "Fresh data", "The utility updates groups on the fly — pull down to check.",
                    "Aktuelle Daten", "Der Netzbetreiber ändert Gruppen laufend — zum Prüfen nach unten ziehen.",
                    "最新情報", "電力会社は随時更新します。下に引いて確認を。",
                    "بيانات حديثة", "تحدّث الشركة المجموعات باستمرار — اسحب للأسفل للتحقق.",
                    "נתונים עדכניים", "חברת החשמל מעדכנת קבוצות תוך כדי — משכו למטה לבדיקה.")
            )
        }
    }
}

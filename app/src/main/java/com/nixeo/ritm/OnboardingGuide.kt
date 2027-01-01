package com.nixeo.ritm

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Пункт страницы гида: что умеет приложение, одной строкой заголовка и короткой подсказкой. */
data class GuideItem(val icon: RitmIcon, val title: String, val text: String)

/** Страница гида по функциям: тема, цвет, где искать в приложении и 3–4 пункта. */
data class GuidePage(
    val icon: RitmIcon,
    val color: Color,
    val title: String,
    val lead: String,
    /** Стоит после «Где:»: по-украински с маленькой буквы, если это не название. */
    val where: String,
    val items: List<GuideItem>
)

/** Гид по всем функциям «Ритма» — страницы между приветствием и настройкой. */
fun guidePages(lang: AppLanguage, accent: Color): List<GuidePage> {
    fun tr(ru: String, uk: String, en: String) = lang.tr(ru, uk, en)
    return listOf(
        GuidePage(
            RitmIcon.BULB, accent,
            tr("Свет по вашей очереди", "Світло за вашою чергою", "Power for your group"),
            tr("Есть ли свет сейчас и сколько осталось — первым делом.", "Чи є світло зараз і скільки лишилося — насамперед.", "Is the power on and how much time is left, first of all."),
            tr("Главная и вкладка «Свет»", "«Головна» і вкладка «Світло»", "“Home” and the “Power” tab"),
            listOf(
                GuideItem(RitmIcon.CLOCK, tr("Отсчёт и циферблат", "Відлік і циферблат", "Countdown and dial"),
                    tr("Таймер до переключения и весь день на круге: со светом и без.", "Таймер до перемикання і весь день на колі: зі світлом і без.", "Timer to the next switch and the whole day on a dial: with and without power.")),
                GuideItem(RitmIcon.CALENDAR, tr("Сегодня и завтра", "Сьогодні й завтра", "Today and tomorrow"),
                    tr("Все интервалы, история изменений графика и сообщения Укрэнерго.", "Усі інтервали, історія змін графіка й повідомлення Укренерго.", "All intervals, schedule change history and Ukrenergo messages.")),
                GuideItem(RitmIcon.PIN, tr("Ваши места", "Ваші місця", "Your places"),
                    tr("Дом, работа, родители — и общие часы со светом с другой очередью.", "Дім, робота, батьки — і спільні години зі світлом з іншою чергою.", "Home, work, parents, plus shared hours of power with another group.")),
                GuideItem(RitmIcon.CHART, tr("Статистика", "Статистика", "Statistics"),
                    tr("Сколько часов без света было за 7, 14 и 30 дней.", "Скільки годин без світла було за 7, 14 і 30 днів.", "How many hours without power in 7, 14 and 30 days."))
            )
        ),
        GuidePage(
            RitmIcon.BELL, Color(0xFF7C5CE0),
            tr("Уведомления, которые не проспишь", "Сповіщення, які не проґавиш", "Notifications you won't miss"),
            tr("Всё, что важно о свете, — заранее.", "Усе важливе про світло — заздалегідь.", "Everything important about power, in advance."),
            tr("Ещё → Настройки → Уведомления", "«Ще» → «Налаштування» → «Сповіщення»", "“More” → “Settings” → “Notifications”"),
            listOf(
                GuideItem(RitmIcon.CLOCK, tr("Напоминание до переключения", "Нагадування до перемикання", "Reminder before a switch"),
                    tr("За 5–60 минут до выключения и включения — успеете зарядить телефон и приготовить еду.", "За 5–60 хвилин до вимкнення й увімкнення — встигнете зарядити телефон і приготувати їжу.", "5–60 minutes before power goes off or on: time to charge your phone and cook.")),
                GuideItem(RitmIcon.REFRESH, tr("Изменения и аварии", "Зміни й аварії", "Changes and emergencies"),
                    tr("Когда график меняется или выходит на завтра, и громко — при аварийных отключениях.", "Коли графік змінюється чи виходить на завтра, і гучно — під час аварійних відключень.", "When the schedule changes or tomorrow's is published, and loudly during emergency outages.")),
                GuideItem(RitmIcon.HOUSE, tr("Датчик света дома", "Датчик світла вдома", "Home power sensor"),
                    tr("Старый телефон на зарядке сообщит, есть ли свет на самом деле.", "Старий телефон на зарядці повідомить, чи є світло насправді.", "An old phone on a charger tells you whether there really is power.")),
                GuideItem(RitmIcon.SHARE, tr("Дубль в Telegram", "Дубль у Telegram", "Copy to Telegram"),
                    tr("Себе или в семейную группу — через своего бота.", "Собі або в сімейну групу — через свого бота.", "To you or a family group, via your own bot."))
            )
        ),
        GuidePage(
            RitmIcon.WARNING, Color(0xFFE0702A),
            tr("Тревоги и укрытия", "Тривоги й укриття", "Alerts and shelters"),
            tr("Даже когда «Ритм» закрыт.", "Навіть коли «Ритм» закритий.", "Even when Rytm is closed."),
            tr("Ещё → Тревога и укрытия", "«Ще» → «Тривога й укриття»", "“More” → “Alert and shelters”"),
            listOf(
                GuideItem(RitmIcon.WARNING, tr("Начало, уровень, отбой", "Початок, рівень, відбій", "Start, level, all clear"),
                    tr("Проверка каждую минуту — для Полтавы и района.", "Перевірка щохвилини — для Полтави й району.", "Checked every minute for Poltava and the district.")),
                GuideItem(RitmIcon.BELL, tr("Как сообщать", "Як сповіщати", "How to notify"),
                    tr("Три вибрации, одна или беззвучно — выберите в настройках.", "Три вібрації, одна або беззвучно — оберіть у налаштуваннях.", "Three vibrations, one or silent: choose in settings.")),
                GuideItem(RitmIcon.PIN, tr("Ближайшее укрытие", "Найближче укриття", "Nearest shelter"),
                    tr("Карта укрытий и пунктов несокрушимости с дорогой пешком.", "Мапа укриттів і пунктів незламності з дорогою пішки.", "Map of shelters and Invincibility Points with walking directions."))
            )
        ),
        GuidePage(
            RitmIcon.CART, Color(0xFF16A34A),
            tr("Где дешевле", "Де дешевше", "Where it's cheaper"),
            tr("«Сільпо», АТБ и METRO рядом.", "«Сільпо», АТБ і METRO поруч.", "Silpo, ATB and METRO side by side."),
            tr("Вкладка «Цены»", "вкладка «Ціни»", "“Prices” tab"),
            listOf(
                GuideItem(RitmIcon.SEARCH, tr("Поиск среди всех товаров", "Пошук серед усіх товарів", "Search all products"),
                    tr("С подсказками, ценой упаковки и за килограмм или литр.", "З підказками, ціною упаковки та за кілограм чи літр.", "With suggestions, pack price and price per kilogram or litre.")),
                GuideItem(RitmIcon.CART, tr("«Мой набор»", "«Мій набір»", "“My basket”"),
                    tr("Список покупок: количество, замена и сумма в каждом магазине.", "Список покупок: кількість, заміна й сума в кожному магазині.", "Shopping list: quantity, replacement and total in each store.")),
                GuideItem(RitmIcon.CHART, tr("Курс НБУ", "Курс НБУ", "NBU rates"),
                    tr("Доллар и евро — тут же, рядом с ценами.", "Долар і євро — тут же, біля цін.", "Dollar and euro, right next to the prices."))
            )
        ),
        GuidePage(
            RitmIcon.PIN, Color(0xFF0EA5A4),
            tr("Вся Полтава", "Уся Полтава", "All of Poltava"),
            tr("Город в одном приложении.", "Місто в одному застосунку.", "The city in one app."),
            tr("Главная, «Новости» и «Ещё»", "«Головна», «Новини» і «Ще»", "“Home”, “News” and “More”"),
            listOf(
                GuideItem(RitmIcon.BUS, tr("Погода и транспорт", "Погода й транспорт", "Weather and transport"),
                    tr("Прогноз на 10 дней и качество воздуха, троллейбусы и автобусы на карте.", "Прогноз на 10 днів і якість повітря, тролейбуси й автобуси на мапі.", "10-day forecast and air quality, trolleybuses and buses on the map.")),
                GuideItem(RitmIcon.NEWS, tr("Новости", "Новини", "News"),
                    tr("Четыре издания в одной ленте, с рубриками и поиском.", "Чотири видання в одній стрічці, з рубриками й пошуком.", "Four outlets in one feed, with topics and search.")),
                GuideItem(RitmIcon.CUP, tr("Куда пойти", "Куди піти", "Where to go"),
                    tr("Кино, концерты и театр, кафе и рестораны — что открыто сейчас.", "Кіно, концерти й театр, кафе та ресторани — що відчинено зараз.", "Cinema, concerts and theatre, cafés and restaurants: what's open now.")),
                GuideItem(RitmIcon.PHONE, tr("Справочник и игры", "Довідник та ігри", "Directory and games"),
                    tr("Телефоны служб, аптеки, почта — и мини-игры, которые работают без интернета.", "Телефони служб, аптеки, пошта — і мініігри, що працюють без інтернету.", "Service numbers, pharmacies, post offices, plus mini-games that work offline."))
            )
        ),
        GuidePage(
            RitmIcon.STAR, Color(0xFFDB2777),
            tr("Под себя", "Під себе", "Make it yours"),
            tr("Настройте «Ритм» так, как удобно вам.", "Налаштуйте «Ритм» так, як зручно вам.", "Set up Rytm the way you like."),
            tr("Верх главной и «Ещё» → «Настройки»", "верх головної та «Ще» → «Налаштування»", "Top of Home and “More” → “Settings”"),
            listOf(
                GuideItem(RitmIcon.PENCIL, tr("Порядок плиток", "Порядок плиток", "Tile order"),
                    tr("Карандаш вверху: тяните карточки за кнопку в углу, лишние прячьте крестиком.", "Олівець угорі: тягніть картки за кнопку в куті, зайві ховайте хрестиком.", "The pencil at the top: drag cards by the corner button, hide extra ones with the cross.")),
                GuideItem(RitmIcon.MOON, tr("Оформление", "Оформлення", "Appearance"),
                    tr("Светлая и тёмная темы, снег и дождь на фоне. Иконка меняется со временем года.", "Світла й темна теми, сніг і дощ на тлі. Іконка змінюється разом із порою року.", "Light and dark themes, snow and rain in the background. The icon changes with the seasons.")),
                GuideItem(RitmIcon.GRID, tr("Виджеты и ярлыки", "Віджети й ярлики", "Widgets and shortcuts"),
                    tr("Виджеты 1×1, 4×1 и 4×2 на рабочий стол, быстрые действия — долгим нажатием на иконку.", "Віджети 1×1, 4×1 і 4×2 на робочий стіл, швидкі дії — довгим натисканням на іконку.", "1×1, 4×1 and 4×2 widgets for the home screen; long-press the icon for quick actions.")),
                GuideItem(RitmIcon.GLOBE, tr("Сайт и Telegram-бот", "Сайт і Telegram-бот", "Website and Telegram bot"),
                    tr("Кнопки вверху главной: «Ритм» в браузере и в Telegram.", "Кнопки вгорі головної: «Ритм» у браузері та в Telegram.", "Buttons at the top of Home: Rytm in your browser and in Telegram."))
            )
        )
    )
}

/** Одна страница гида: большой значок, заголовок, где искать и пункты. */
@Composable
fun GuidePageView(page: GuidePage, index: Int, total: Int) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(Modifier.fillMaxWidth(), raised = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(page.color.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) { RitmIconView(page.icon, page.color, Modifier.size(30.dp)) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        lang.tr("Возможность $index из $total", "Можливість $index з $total", "Feature $index of $total"),
                        color = c.textSecondary, fontSize = 12.sp
                    )
                    Text(page.title, color = c.textPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(page.lead, color = c.textSecondary, fontSize = 14.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(10.dp))
            // «Где найти» — чтобы после знакомства сразу знать, куда нажимать.
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(page.color.copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RitmIconView(RitmIcon.PIN, page.color, Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    lang.tr("Где: ", "Де: ", "Where: ") + page.where,
                    color = page.color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            page.items.forEachIndexed { i, item ->
                if (i > 0) Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(page.color.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) { RitmIconView(item.icon, page.color, Modifier.size(18.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(item.text, color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
        }
    }
}

/** Первый экран: что такое «Ритм» и что будет дальше. */
@Composable
fun GuideWelcome(pages: List<GuidePage>) {
    val c = LocalRitmColors.current
    val lang = LocalRitmStrings.current.lang
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Полтава в нынешнюю пору года, как на главной.
        val season = Season.entries[seasonIndex(java.time.LocalDate.now(KYIV_ZONE).monthValue)]
        val shadow = TextStyle(fontFamily = FixelFamily, shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 10f))
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))) {
            Image(painterResource(season.photo), lang.tr(season.ru, season.uk), Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color(0x80071422), 0.4f to Color(0x59071422), 1f to Color(0xD9071422))))
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 30.dp, bottom = 14.dp)) {
                Text(buildAnnotatedString {
                    append(lang.tr("Привет! Это ", "Вітаємо! Це ", "Welcome! This is "))
                    withStyle(SpanStyle(color = Color(0xFF7DD3FC))) { append(lang.tr("«Ритм»", "«Ритм»", "Rytm")) }
                }, color = Color.White, fontSize = 30.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold, style = shadow)
                Spacer(Modifier.height(6.dp))
                Text(
                    lang.tr("Свет, цены, погода, новости и всё о Полтаве — в одном приложении.", "Світло, ціни, погода, новини й усе про Полтаву — в одному застосунку.", "Power, prices, weather, news and everything about Poltava in one app."),
                    color = Color.White.copy(alpha = 0.95f), fontSize = 16.sp, lineHeight = 21.sp, style = shadow
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    lang.tr("Покажу главное меньше чем за минуту, потом выберем очередь и уведомления.", "Покажу головне менш ніж за хвилину, потім оберемо чергу й сповіщення.", "A quick tour takes less than a minute, then we'll choose your group and notifications."),
                    color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, lineHeight = 18.sp, style = shadow
                )
                Spacer(Modifier.height(12.dp))
                Text(lang.tr("Фото", "Фото", "Photo") + ": ${season.author}, ${season.license}", color = Color.White.copy(alpha = 0.7f), fontSize = 9.sp, style = shadow)
            }
        }
        // Оглавление гида: всё, что будет дальше, одним взглядом.
        GlassCard(Modifier.fillMaxWidth()) {
            pages.forEachIndexed { i, page ->
                if (i > 0) Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(page.color.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) { RitmIconView(page.icon, page.color, Modifier.size(18.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(page.title, color = c.textPrimary, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                        Text(page.lead, color = c.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}

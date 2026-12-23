package com.nixeo.ritm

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    val where: String,
    val items: List<GuideItem>
)

/** Гид по всем функциям «Ритма» — страницы между приветствием и настройкой. */
fun guidePages(lang: AppLanguage, accent: Color): List<GuidePage> {
    fun tr(ru: String, uk: String) = lang.tr(ru, uk)
    return listOf(
        GuidePage(
            RitmIcon.BULB, accent,
            tr("Свет по вашей очереди", "Світло за вашою чергою"),
            tr("Главное — сразу на первом экране.", "Головне — одразу на першому екрані."),
            tr("Главная", "Головна"),
            listOf(
                GuideItem(RitmIcon.CLOCK, tr("Отсчёт до переключения", "Відлік до перемикання"),
                    tr("Есть ли свет сейчас и сколько осталось до выключения или включения.", "Чи є світло зараз і скільки лишилося до вимкнення чи увімкнення.")),
                GuideItem(RitmIcon.CHART, tr("Шкала всего дня", "Шкала всього дня"),
                    tr("Красное — без света, зелёное — со светом. Нажмите на шкалу, чтобы увидеть время.", "Червоне — без світла, зелене — зі світлом. Торкніться шкали, щоб побачити час.")),
                GuideItem(RitmIcon.CALENDAR, tr("«График, места и сравнение»", "«Графік, місця й порівняння»"),
                    tr("Кнопка под шкалой: все интервалы, завтра, свет во всех ваших местах, общие часы с другой очередью и история изменений.", "Кнопка під шкалою: усі інтервали, завтра, світло в усіх ваших місцях, спільні години з іншою чергою та історія змін.")),
                GuideItem(RitmIcon.REFRESH, tr("Актуальный график", "Актуальний графік"),
                    tr("Из «Лапки Света», запасной источник — сайт Полтаваоблэнерго. Обновляется раз в минуту.", "З «Лапки Світла», запасне джерело — сайт Полтаваобленерго. Оновлюється щохвилини."))
            )
        ),
        GuidePage(
            RitmIcon.BELL, Color(0xFF7C5CE0),
            tr("Уведомления, которые не проспишь", "Сповіщення, які не проґавиш"),
            tr("Всё, что важно о свете, — заранее.", "Усе важливе про світло — заздалегідь."),
            tr("Настройки → Уведомления", "Налаштування → Сповіщення"),
            listOf(
                GuideItem(RitmIcon.CLOCK, tr("Напоминание до переключения", "Нагадування до перемикання"),
                    tr("За 5–60 минут до выключения и включения — успеете зарядиться и приготовить.", "За 5–60 хвилин до вимкнення й увімкнення — встигнете зарядитися й приготувати.")),
                GuideItem(RitmIcon.REFRESH, tr("Изменения и аварии", "Зміни й аварії"),
                    tr("Когда график меняется или выходит на завтра, и громко — при аварийных отключениях.", "Коли графік змінюється чи виходить на завтра, і гучно — під час аварійних відключень.")),
                GuideItem(RitmIcon.CALENDAR, tr("Сводки утром и вечером", "Зведення вранці й увечері"),
                    tr("Сколько отключений сегодня и завтра. Ночью — тишина, если включить «Тихие часы».", "Скільки відключень сьогодні й завтра. Уночі — тиша, якщо ввімкнути «Тихі години».")),
                GuideItem(RitmIcon.SHARE, tr("Дубль в Telegram", "Дубль у Telegram"),
                    tr("Себе или в семейную группу — через своего бота.", "Собі або в сімейну групу — через свого бота."))
            )
        ),
        GuidePage(
            RitmIcon.WARNING, Color(0xFFE0702A),
            tr("Тревоги и укрытия", "Тривоги й укриття"),
            tr("Даже когда «Ритм» закрыт.", "Навіть коли «Ритм» закритий."),
            tr("Полтава → Тревога и укрытия", "Полтава → Тривога й укриття"),
            listOf(
                GuideItem(RitmIcon.WARNING, tr("Начало, уровень, отбой", "Початок, рівень, відбій"),
                    tr("Уведомление в течение 30 секунд — для Полтавы и района.", "Сповіщення протягом 30 секунд — для Полтави й району.")),
                GuideItem(RitmIcon.BELL, tr("Как сообщать", "Як сповіщати"),
                    tr("Три вибрации, одна или беззвучно — выберите в настройках.", "Три вібрації, одна або беззвучно — оберіть у налаштуваннях.")),
                GuideItem(RitmIcon.PIN, tr("Ближайшее укрытие", "Найближче укриття"),
                    tr("Карта укрытий и пунктов несокрушимости с дорогой пешком.", "Мапа укриттів і пунктів незламності з дорогою пішки."))
            )
        ),
        GuidePage(
            RitmIcon.HOUSE, Color(0xFF16A34A),
            tr("Датчик света дома", "Датчик світла вдома"),
            tr("Знать, есть ли свет на самом деле, а не по графику.", "Знати, чи є світло насправді, а не за графіком."),
            tr("Настройки → Уведомления → Датчик", "Налаштування → Сповіщення → Датчик"),
            listOf(
                GuideItem(RitmIcon.HOUSE, tr("Старый телефон — датчик", "Старий телефон — датчик"),
                    tr("Оставьте его дома на зарядке: пропал свет — зарядка остановилась.", "Залиште його вдома на зарядці: зникло світло — зарядка зупинилася.")),
                GuideItem(RitmIcon.BELL, tr("За секунды на ваш телефон", "За секунди на ваш телефон"),
                    tr("«Дома нет света» и «Свет дали» — где бы вы ни были.", "«Удома немає світла» і «Світло дали» — де б ви не були.")),
                GuideItem(RitmIcon.CHART, tr("Заряд и связь", "Заряд і зв'язок"),
                    tr("Видно батарею датчика и когда он последний раз выходил на связь.", "Видно батарею датчика і коли він востаннє виходив на зв'язок."))
            )
        ),
        GuidePage(
            RitmIcon.PIN, Color(0xFF0EA5A4),
            tr("Вся Полтава", "Уся Полтава"),
            tr("Город — на второй вкладке.", "Місто — на другій вкладці."),
            tr("Вкладка «Полтава»", "Вкладка «Полтава»"),
            listOf(
                GuideItem(RitmIcon.BUS, tr("Транспорт онлайн", "Транспорт наживо"),
                    tr("Троллейбусы и автобусы на карте со стрелкой направления.", "Тролейбуси й автобуси на мапі зі стрілкою напрямку.")),
                GuideItem(RitmIcon.DROP, tr("Погода и воздух", "Погода й повітря"),
                    tr("Температура, ощущается как, качество воздуха.", "Температура, відчувається як, якість повітря.")),
                GuideItem(RitmIcon.EYE, tr("Новости и энергосистема", "Новини й енергосистема"),
                    tr("Новости Полтавы и свежие сообщения Укрэнерго о регионе.", "Новини Полтави та свіжі повідомлення Укренерго про регіон.")),
                GuideItem(RitmIcon.FILM, tr("Кино и курсы", "Кіно й курси"),
                    tr("Сеансы в «Экваторе» и курс доллара и евро НБУ.", "Сеанси в «Екваторі» та курс долара й євро НБУ."))
            )
        ),
        GuidePage(
            RitmIcon.STAR, Color(0xFFDB2777),
            tr("Под себя", "Під себе"),
            tr("Настройте «Ритм» так, как удобно вам.", "Налаштуйте «Ритм» так, як зручно вам."),
            tr("Список очереди вверху и ✏️ справа", "Список черги вгорі та ✏️ праворуч"),
            listOf(
                GuideItem(RitmIcon.STAR, tr("Места", "Місця"),
                    tr("Дом, Работа, Родители — переключайтесь в одно касание в списке вверху.", "Дім, Робота, Батьки — перемикайтеся в один дотик у списку вгорі.")),
                GuideItem(RitmIcon.PENCIL, tr("Порядок плиток", "Порядок плиток"),
                    tr("Карандаш вверху справа — и перетаскивайте карточки пальцем.", "Олівець угорі праворуч — і перетягуйте картки пальцем.")),
                GuideItem(RitmIcon.GRID, tr("Виджеты и ярлыки", "Віджети й ярлики"),
                    tr("Виджеты 1×1, 4×1 и 4×2 на рабочий стол, быстрые действия при долгом нажатии на иконку.", "Віджети 1×1, 4×1 і 4×2 на робочий стіл, швидкі дії при довгому натисканні на іконку.")),
                GuideItem(RitmIcon.SHARE, tr("Нашли ошибку?", "Знайшли помилку?"),
                    tr("Настройки → «Сообщить об ошибке» — на почту или в Telegram.", "Налаштування → «Повідомити про помилку» — на пошту або в Telegram."))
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
                        lang.tr("Возможность $index из $total", "Можливість $index з $total"),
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
                    lang.tr("Где: ", "Де: ") + page.where,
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
        GlassCard(Modifier.fillMaxWidth(), raised = true) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(6.dp))
                OrbitArcLogo(accent = c.accent, modifier = Modifier.size(84.dp))
                Spacer(Modifier.height(14.dp))
                Text(
                    lang.tr("Свет и Полтава — в одном приложении", "Світло й Полтава — в одному застосунку"),
                    color = c.textPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    lang.tr(
                        "Покажу, что умеет «Ритм», — это меньше минуты. Потом выберем очередь и уведомления.",
                        "Покажу, що вміє «Ритм», — це менше хвилини. Потім оберемо чергу та сповіщення."
                    ),
                    color = c.textSecondary, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
            }
        }
        // Оглавление гида: всё, что будет дальше, одним взглядом.
        GlassCard(Modifier.fillMaxWidth()) {
            pages.forEachIndexed { i, page ->
                if (i > 0) Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(page.color.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) { RitmIconView(page.icon, page.color, Modifier.size(18.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Text(page.title, color = c.textPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

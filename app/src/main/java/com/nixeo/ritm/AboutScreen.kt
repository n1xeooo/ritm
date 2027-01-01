package com.nixeo.ritm

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Источник данных для экрана «О приложении»: что берём, откуда и по какой ссылке это проверить. */
private data class DataSource(val what: String, val who: String, val url: String, val note: String? = null)

private fun dataSources(lang: AppLanguage): List<DataSource> {
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
    return listOf(
        DataSource(
            lang.tr("Графики отключений света", "Графіки відключень світла", "Power outage schedules"),
            lang.tr("АТ «Полтаваоблэнерго» · poe.pl.ua", "АТ «Полтаваобленерго» · poe.pl.ua", "JSC Poltavaoblenergo · poe.pl.ua"),
            "https://www.poe.pl.ua/disconnection/power-outages/",
            lang.tr("Официальный график, через сайт «Ритма». Сайт не ответит — приложение спросит облэнерго само. Аварийные отключения — по сообщениям Укрэнерго.", "Офіційний графік, через сайт «Ритму». Сайт не відповість — застосунок спитає обленерго сам. Аварійні відключення — за повідомленнями Укренерго.", "The official schedule, via the Rytm site. If the site doesn't answer, the app asks the power company itself. Emergency outages come from Ukrenergo messages.")
        ),
        DataSource(
            t("Очередь по адресу", "Черга за адресою", "Group by address", "Gruppe nach Adresse", "住所からグループ", "المجموعة حسب العنوان", "קבוצה לפי כתובת"),
            t("АТ «Полтаваоблэнерго» · poe.pl.ua", "АТ «Полтаваобленерго» · poe.pl.ua", "JSC Poltavaoblenergo · poe.pl.ua", "AG Poltawaoblenergo · poe.pl.ua", "ポルタヴァオブルエネルゴ社 · poe.pl.ua", "شركة بولتافاأوبلإنيرغو · poe.pl.ua", "חברת פולטבהאובלאנרגו · poe.pl.ua"),
            PoeAddressRepository.SITE_URL
        ),
        DataSource(
            t("Воздушные тревоги", "Повітряні тривоги", "Air raid alerts", "Luftalarm", "空襲警報", "إنذارات الغارات الجوية", "אזעקות"),
            "«Повітряна тривога» · ukrainealarm.com",
            "https://map.ukrainealarm.com",
            lang.tr("Данные официального приложения через сайт «Ритма». Проверка раз в минуту, даже когда приложение закрыто. Сайт не ответит — приложение спросит запасной сервер.", "Дані офіційного застосунку через сайт «Ритму». Перевірка щохвилини, навіть коли застосунок закритий. Сайт не відповість — застосунок спитає запасний сервер.", "Data from the official app via the Rytm site. Checked every minute, even when the app is closed. If the site doesn't answer, the app asks a backup server.")
        ),
        DataSource(
            t("Укрытия и пункты несокрушимости", "Укриття та пункти незламності", "Shelters and Invincibility Points", "Schutzräume und Unbezwingbarkeitspunkte", "避難所と不屈の拠点", "الملاجئ ونقاط الصمود", "מקלטים ונקודות חוסן"),
            t("Реестр ГСЧС через портал «Полтава Цифрова»", "Реєстр ДСНС через портал «Полтава Цифрова»", "State Emergency Service registry via the «Poltava Tsyfrova» portal", "Register des Katastrophenschutzes über das Portal «Poltawa Zyfrowa»", "国家非常事態庁の登録（ポータル「ポルタヴァ・ツィフローヴァ」）", "سجل خدمة الطوارئ عبر بوابة «بولتافا الرقمية»", "מרשם שירות החירום דרך הפורטל «פולטבה דיגיטלית»"),
            SheltersRepository.SOURCE_URL
        ),
        DataSource(
            t("Общественный транспорт онлайн", "Громадський транспорт онлайн", "Public transport live", "Nahverkehr live", "公共交通のリアルタイム情報", "المواصلات العامة مباشرةً", "תחבורה ציבורית בזמן אמת"),
            "gps.poltava.ua",
            "https://gps.poltava.ua"
        ),
        DataSource(
            t("Новости Полтавы", "Новини Полтави", "Poltava news", "Nachrichten aus Poltawa", "ポルタヴァのニュース", "أخبار بولتافا", "חדשות פולטבה"),
            t("Суспільне · Коло · Полтавська хвиля · 0532.ua · UKR.NET", "Суспільне · Коло · Полтавська хвиля · 0532.ua · UKR.NET", "Suspilne Poltava · UKR.NET", "Suspilne Poltawa · UKR.NET", "Suspilne Poltava · UKR.NET", "Suspilne Poltava · UKR.NET", "Suspilne Poltava · UKR.NET"),
            "https://suspilne.media/poltava/"
        ),
        DataSource(
            lang.tr("Цены в магазинах", "Ціни в магазинах", "Store prices"),
            "«Сільпо» · АТБ · METRO (zakaz.ua)",
            "https://silpo.ua",
            lang.tr("Онлайн-каталоги магазинов, раз в час. Слова поиска отправляются «Сільпо» и METRO.", "Онлайн-каталоги магазинів, раз на годину. Слова пошуку надсилаються «Сільпо» та METRO.", "Online store catalogues, once an hour. Search words are sent to Silpo and METRO.")
        ),
        DataSource(
            lang.tr("Афиша", "Афіша", "Events"),
            "Concert.ua · Karabas · Internet-bilet",
            "https://poltava.internet-bilet.ua/"
        ),
        DataSource(
            lang.tr("Заведения города", "Заклади міста", "City places"),
            "© OpenStreetMap (ODbL)",
            "https://www.openstreetmap.org/copyright",
            lang.tr("Аптеки, больницы, почта и другие, список от 23.12.2026.", "Аптеки, лікарні, пошта та інші, список від 23.12.2026.", "Pharmacies, hospitals, post offices and more, list from 23.12.2026.")
        ),
        DataSource(
            t("Афиша кино", "Афіша кіно", "Cinema listings", "Kinoprogramm", "映画の上映情報", "مواعيد السينما", "לוח הקרנות"),
            t("Multiplex Экватор · multiplex.ua", "Multiplex Екватор · multiplex.ua", "Multiplex Ekvator · multiplex.ua", "Multiplex Ekwator · multiplex.ua", "Multiplex エクヴァトル · multiplex.ua", "Multiplex إكفاتور · multiplex.ua", "Multiplex אקווטור · multiplex.ua"),
            "https://multiplex.ua/cinema/poltava/ekvator"
        ),
        DataSource(
            t("Погода и качество воздуха", "Погода та якість повітря", "Weather and air quality", "Wetter und Luftqualität", "天気と大気の質", "الطقس وجودة الهواء", "מזג אוויר ואיכות אוויר"),
            "Open-Meteo · open-meteo.com",
            "https://open-meteo.com",
            t("Открытые данные, лицензия CC BY 4.0.", "Відкриті дані, ліцензія CC BY 4.0.", "Open data, CC BY 4.0 license.", "Offene Daten, Lizenz CC BY 4.0.", "オープンデータ、CC BY 4.0 ライセンス。", "بيانات مفتوحة، ترخيص CC BY 4.0.", "נתונים פתוחים, רישיון CC BY 4.0.")
        ),
        DataSource(
            lang.tr("Больницы, аптеки, кафе и досуг", "Лікарні, аптеки, кафе й дозвілля", "Hospitals, pharmacies, cafés and leisure"),
            "OpenStreetMap · openstreetmap.org",
            "https://www.openstreetmap.org/copyright",
            lang.tr("© участники OpenStreetMap, лицензия ODbL.", "© учасники OpenStreetMap, ліцензія ODbL.", "© OpenStreetMap contributors, ODbL license.")
        ),
        DataSource(
            lang.tr("Шрифт", "Шрифт", "Font"),
            "Fixel · MacPaw",
            "https://github.com/MacPaw/Fixel",
            lang.tr("Лицензия SIL Open Font License 1.1.", "Ліцензія SIL Open Font License 1.1.", "SIL Open Font License 1.1.")
        ),
        DataSource(
            lang.tr("Библиотека карт", "Бібліотека мап", "Map library"),
            "Leaflet · © Volodymyr Agafonkin, CloudMade",
            "https://github.com/Leaflet/Leaflet/blob/v1.9.4/LICENSE",
            lang.tr("Лицензия BSD 2-Clause.", "Ліцензія BSD 2-Clause.", "BSD 2-Clause license.")
        ),
        DataSource(
            lang.tr("Фото Полтавы", "Фото Полтави", "Poltava photos"),
            "Wikimedia Commons · Alina Kvasha, Batsv, Alexostrov, Lahgo",
            "https://commons.wikimedia.org/?curid=92618134",
            lang.tr("Лицензия CC BY-SA, снимки уменьшены и обрезаны.", "Ліцензія CC BY-SA, знімки зменшено й обрізано.", "CC BY-SA license, photos resized and cropped.")
        ),
        DataSource(
            t("Курсы валют", "Курси валют", "Exchange rates", "Wechselkurse", "為替レート", "أسعار الصرف", "שערי מטבע"),
            t("Национальный банк Украины · bank.gov.ua", "Національний банк України · bank.gov.ua", "National Bank of Ukraine · bank.gov.ua", "Nationalbank der Ukraine · bank.gov.ua", "ウクライナ国立銀行 · bank.gov.ua", "البنك الوطني الأوكراني · bank.gov.ua", "הבנק הלאומי של אוקראינה · bank.gov.ua"),
            "https://bank.gov.ua"
        ),
        DataSource(
            t("Карты", "Мапи", "Maps", "Karten", "地図", "الخرائط", "מפות"),
            t("© участники OpenStreetMap, лицензия ODbL", "© учасники OpenStreetMap, ліцензія ODbL", "© OpenStreetMap contributors, ODbL license", "© OpenStreetMap-Mitwirkende, Lizenz ODbL", "© OpenStreetMap 貢献者、ODbL ライセンス", "© مساهمو OpenStreetMap، ترخيص ODbL", "© תורמי OpenStreetMap, רישיון ODbL"),
            "https://www.openstreetmap.org/copyright",
            t("Отображение карт — библиотека Leaflet (BSD-2).", "Відображення мап — бібліотека Leaflet (BSD-2).", "Maps are drawn with the Leaflet library (BSD-2).", "Kartendarstellung mit der Bibliothek Leaflet (BSD-2).", "地図表示は Leaflet ライブラリ（BSD-2）。", "تُعرض الخرائط بمكتبة Leaflet ‏(BSD-2).", "המפות מוצגות עם ספריית Leaflet ‏(BSD-2).")
        )
    )
}

/** Окно «О приложении и источниках»: версия, предупреждение, откуда данные (с переходом на сайт). */
@Composable
fun AboutOverlay(onClose: () -> Unit) {
    val overlayAnim = rememberOverlayAnim()
    @Suppress("NAME_SHADOWING") val onClose = overlayAnim.closing(onClose)
    val c = LocalRitmColors.current
    val strings = LocalRitmStrings.current
    val lang = strings.lang
    fun t(ru: String, ua: String, en: String, de: String, ja: String, ar: String, he: String) = lang.tr(ru, ua, en, de, ja, ar, he)
    val context = LocalContext.current
    BackHandler(onBack = onClose)

    val outer = remember { MutableInteractionSource() }
    val inner = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(28.dp)

    Box(
        Modifier
            .fillMaxSize()
            .scrimIn(overlayAnim)
            .clickable(interactionSource = outer, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.9f)
                .expandIn(overlayAnim)
                .clip(shape)
                .background(c.bgBrush)
                .border(1.dp, ritmTint(0.18f), shape)
                .clickable(interactionSource = inner, indication = null, onClick = {})
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OrbitArcLogo(accent = c.accent, modifier = Modifier.size(36.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(strings.appName, color = c.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        t("Версия ", "Версія ", "Version ", "Version ", "バージョン ", "الإصدار ", "גרסה ") + UpdateChecker.installedDisplay,
                        color = c.textSecondary,
                        fontSize = 14.sp
                    )
                }
                CircleCloseButton(onClick = onClose)
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text(
                        t("Свет, тревоги, укрытия, транспорт и новости Полтавы в одном приложении.", "Світло, тривоги, укриття, транспорт і новини Полтави в одному застосунку.", "Power, alerts, shelters, transport and Poltava news in one app.", "Strom, Alarme, Schutzräume, Verkehr und Nachrichten aus Poltawa in einer App.", "電気、警報、避難所、交通、ポルタヴァのニュースをひとつのアプリで。", "الكهرباء والإنذارات والملاجئ والمواصلات وأخبار بولتافا في تطبيق واحد.", "חשמל, אזעקות, מקלטים, תחבורה וחדשות פולטבה באפליקציה אחת."),
                        color = c.textPrimary,
                        fontSize = 16.sp,
                        lineHeight = 22.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        t("«Ритм» — неофициальное приложение. Данные берутся с сайтов ниже и могут запаздывать или содержать ошибки. В опасной ситуации ориентируйтесь на сирены, официальное приложение «Повітряна тривога» и службы 101, 102, 103, 112.", "«Ритм» — неофіційний застосунок. Дані беруться із сайтів нижче й можуть запізнюватися або містити помилки. У небезпечній ситуації орієнтуйтеся на сирени, офіційний застосунок «Повітряна тривога» та служби 101, 102, 103, 112.", "Rytm is an unofficial app. Data comes from the sites below and may be delayed or contain errors. In danger, rely on sirens, the official “Povitriana Tryvoha” app and services 101, 102, 103, 112.", "Rytm ist eine inoffizielle App. Die Daten stammen von den unten genannten Seiten und können verspätet oder fehlerhaft sein. Verlass dich im Ernstfall auf Sirenen, die offizielle App «Powitrjana Tryvoha» und die Notrufe 101, 102, 103, 112.", "リトムは非公式アプリです。データは下記のサイトから取得しており、遅れや誤りがある場合があります。危険な状況では、サイレン、公式アプリ「Povitriana Tryvoha」、緊急番号 101・102・103・112 に従ってください。", "ريتم تطبيق غير رسمي. تأتي البيانات من المواقع أدناه وقد تتأخر أو تحتوي أخطاء. في الخطر اعتمد على صفارات الإنذار والتطبيق الرسمي «Povitriana Tryvoha» وأرقام الطوارئ 101 و102 و103 و112.", "ריתם היא אפליקציה לא רשמית. הנתונים מגיעים מהאתרים למטה ועלולים לאחר או להכיל שגיאות. בסכנה הסתמכו על הצפירות, על האפליקציה הרשמית «Povitriana Tryvoha» ועל מוקדי החירום 101, 102, 103, 112."),
                        color = c.textSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .livePress(RoundedCornerShape(16.dp), {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DONATE_URL))) }
                        }, rim = false)
                        .background(ritmTint(0.05f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RitmIconView(RitmIcon.STAR, c.accent, Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(lang.tr("Поддержать автора", "Підтримати автора", "Support the author"), color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(lang.tr("Банка monobank", "Банка monobank", "monobank jar"), color = c.accent, fontSize = 14.sp)
                    }
                    RitmIconView(RitmIcon.CHEVRON_DOWN, c.textSecondary, Modifier.size(18.dp).rotate(-90f))
                }

                Text(
                    t("Источники данных", "Джерела даних", "Data sources", "Datenquellen", "データの出典", "مصادر البيانات", "מקורות הנתונים"),
                    color = c.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 6.dp, top = 4.dp)
                )

                dataSources(lang).forEach { source ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .livePress(RoundedCornerShape(16.dp), {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(source.url))) }
                            }, rim = false)
                            .background(ritmTint(0.05f))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(source.what, color = c.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(source.who, color = c.accent, fontSize = 14.sp)
                            source.note?.let { Text(it, color = c.textSecondary, fontSize = 13.sp, lineHeight = 18.sp) }
                        }
                        Spacer(Modifier.width(8.dp))
                        RitmIconView(
                            RitmIcon.CHEVRON_DOWN,
                            c.textSecondary,
                            Modifier.size(18.dp).rotate(-90f),
                            contentDescription = t("Открыть сайт", "Відкрити сайт", "Open website", "Website öffnen", "サイトを開く", "فتح الموقع", "פתיחת האתר")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** Поддержка автора. */
const val DONATE_URL = "https://send.monobank.ua/jar/4Xp7uqWtA1"

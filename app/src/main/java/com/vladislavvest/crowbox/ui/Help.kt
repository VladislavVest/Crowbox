package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislavvest.crowbox.CrowApp
import kotlinx.coroutines.launch

private class HelpPage(val emoji: String, val title: String, val text: String)

private val pages = listOf(
    HelpPage(
        "crow", "Привет! Я ворон Crowbox",
        "Я нахожу твои новые скриншоты, читаю на них текст и раскладываю по папкам: фильмы, книги, музыка, покупки, реквизиты и другие.\n\n" +
            "Всё происходит прямо на телефоне. Скрины никуда не отправляются.",
    ),
    HelpPage(
        "🔍", "Как добавить скрины",
        "Нажми «Проверить новые скрины», и я разберу всё новое. Если включено в меню, я проверяю сам при каждом открытии.\n\n" +
            "Хочешь разобрать старые скрины? Кнопки «неделю, месяц, год, всё время» на главном.\n\n" +
            "Картинку, текст или ссылку можно прислать и из любого приложения через «Поделиться» → Crowbox.",
    ),
    HelpPage(
        "🧠", "Сначала быстро, потом точнее",
        "Сначала я раскладываю скрины по простым правилам: это мгновенно.\n\n" +
            "Если скачан ИИ (Меню → ИИ), он потом в фоне проверяет каждую карточку и сам перекладывает, если я ошибся. " +
            "На главном видно, что он переложил, и это можно отменить.",
    ),
    HelpPage(
        "🎓", "Научи ворона",
        "Карточка не в той папке? Открой её и нажми «Сменить» или на название папки под заголовком.\n\n" +
            "Я запоминаю твои исправления, и ИИ дальше раскладывает похожие скрины так же. Чем больше поправишь, тем умнее я становлюсь.",
    ),
    HelpPage(
        "✅", "Что ещё умею",
        "• «Посмотрел», «Прочитал»: карточка уходит во вкладку «Готово»\n" +
            "• Зажми карточку пальцем, чтобы выбрать несколько: перенести, удалить или поделиться списком\n" +
            "• ⏰ Напомнить про карточку в нужный день\n" +
            "• 🔍 Найти фильм или книгу в интернете\n" +
            "• Свои папки: плитка «＋ Своя категория» на главном\n" +
            "• Нажми на ворона на главном, чтобы дать ему задание",
    ),
    HelpPage(
        "🎲", "Для души и для дела",
        "• В карточке есть кнопки «Сразу в дело»: позвонить по номеру со скрина, открыть адрес на карте, добавить дату в календарь, открыть ссылку\n" +
            "• 🎲 «Что посмотреть сегодня?»: ворон сам выберет фильм, книгу или музыку из твоих планов\n" +
            "• 📊 Итоги месяца: сколько наскринил и сколько сделал\n" +
            "• 🪺 Гнездо ворона: за карточки и сделанные дела ворон собирает блестяшки и сокровища\n" +
            "• 🧹 Уборка: ворон найдёт повторы и старое и спросит, можно ли убрать\n" +
            "• Нажми на ворона: он каркнет и сделает круг. Какого ворона показывать (чёрный, серый, белый, новогодний) и снег выбираются в меню\n" +
            "• Зажми папку пальцем: переименовать, поменять порядок или убрать\n" +
            "• 🔒 Секретная папка: открой папку и нажми замочек вверху. С главного экрана она будет открываться только по паролю, каждый раз",
    ),
)

/** Справка «Как это работает»: несколько экранов, листаются пальцем. */
@Composable
fun HelpScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    ForestBackground(dim = 0.75f) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            TopBar("Как это работает", onBack = { CrowApp.instance.prefs.helpShown = true; onDone() })
            HorizontalPager(pager, Modifier.weight(1f)) { i ->
                val p = pages[i]
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (p.emoji == "crow") CrowPicture(androidx.compose.ui.Modifier.size(120.dp)) else Text(p.emoji, fontSize = 72.sp)
                    Spacer(Modifier.height(16.dp))
                    Text(p.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        Text(p.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) {
                repeat(pages.size) { i ->
                    Box(
                        Modifier.padding(4.dp).size(if (i == pager.currentPage) 10.dp else 7.dp).clip(CircleShape)
                            .background(if (i == pager.currentPage) Pal.Orange else Pal.Muted)
                    )
                }
            }
            val last = pager.currentPage == pages.size - 1
            GlowButton(if (last) "Понятно!" else "Дальше", Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                if (last) {
                    CrowApp.instance.prefs.helpShown = true
                    onDone()
                } else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
    }
}

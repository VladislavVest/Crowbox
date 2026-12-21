package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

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

private val pages get() = listOf(
    HelpPage(
        "crow", tr("Привет! Я ворон Crowbox", "Hi! I'm Crowbox the crow"),
        tr("Я нахожу твои новые скриншоты, читаю на них текст и раскладываю по папкам: фильмы, книги, музыка, покупки, реквизиты и другие.\n\n", "I find your new screenshots, read the text on them and sort them into folders: movies, books, music, shopping, bank details and more.\n\n") +
            tr("Всё происходит прямо на телефоне. Скрины никуда не отправляются.", "Everything happens right on your phone. Screenshots are never sent anywhere."),
    ),
    HelpPage(
        "🔍", tr("Как добавить скрины", "How to add screenshots"),
        tr("Нажми «Проверить новые скрины», и я разберу всё новое. Я сам проверяю при каждом открытии, а раз в день, пока телефон заряжается, и в фоне. Настроить: Меню ☰ → Скриншоты.\n\n", "Tap «Check new screenshots» and I'll sort everything new. I check by myself every time you open the app, and once a day in the background while the phone charges. Settings: Menu ☰ → Screenshots.\n\n") +
            tr("Хочешь разобрать старые скрины? Кнопки «неделю, месяц, год, всё время» на главном.\n\n", "Want to sort old screenshots? Use the «week, month, year, all time» buttons on the home screen.\n\n") +
            tr("Картинку, текст или ссылку можно прислать и из любого приложения через «Поделиться» → Crowbox.", "You can also send a picture, text or link from any app via «Share» → Crowbox."),
    ),
    HelpPage(
        "🧠", tr("Сначала быстро, потом точнее", "Fast first, then more precise"),
        tr("Сначала я раскладываю скрины по простым правилам: это мгновенно.\n\n", "First I sort screenshots by simple rules: it's instant.\n\n") +
            tr("Если скачан ИИ (Меню ☰ → ИИ), он потом в фоне проверяет каждую карточку и сам перекладывает, если я ошибся. ", "If the AI is downloaded (Menu ☰ → AI), it then checks every card in the background and moves it if I got it wrong. ") +
            tr("Когда он закончит, у ворона на главном появится облачко «Проверил 12, переложил 3». Нажми на него: видно, что куда переехало, и любое можно вернуть, а ворон это запомнит.", "When it's done, a bubble appears by the crow on the home screen: «Checked 12, moved 3». Tap it to see what moved where and undo any of it, the crow will remember."),
    ),
    HelpPage(
        "🎓", tr("Научи ворона", "Teach the crow"),
        tr("Карточка не в той папке? Открой её и нажми «Сменить» или на название папки под заголовком.\n\n", "Card in the wrong folder? Open it and tap «Change» or the folder name under the title.\n\n") +
            tr("Я запоминаю твои исправления, и ИИ дальше раскладывает похожие скрины так же. Чем больше поправишь, тем умнее я становлюсь.", "I remember your fixes, and the AI then sorts similar screenshots the same way. The more you fix, the smarter I get."),
    ),
    HelpPage(
        "✅", tr("Что ещё умею", "What else I can do"),
        tr("• «Посмотрел», «Прочитал»: карточка уходит во вкладку «Готово»\n", "• «Watched», «Read»: the card goes to the «Done» tab\n") +
            tr("• Зажми карточку пальцем, чтобы выбрать несколько: перенести, удалить или поделиться списком\n", "• Long-press a card to select several: move, delete or share as a list\n") +
            tr("• ⏰ Напомнить про карточку в нужный день\n", "• ⏰ Remind you about a card on the right day\n") +
            tr("• 🔍 Найти фильм или книгу в интернете\n", "• 🔍 Find a movie or book online\n") +
            tr("• Свои папки: плитка «＋ Своя категория» на главном\n", "• Your own folders: the «＋ New folder» tile on the home screen\n") +
            tr("• Нажми на ворона на главном, чтобы дать ему задание", "• Tap the crow on the home screen to give it a task"),
    ),
    HelpPage(
        "🎲", tr("Для души и для дела", "For fun and for business"),
        tr("• В карточке есть кнопки «Сразу в дело»: позвонить по номеру со скрина, открыть адрес на карте, добавить дату в календарь, открыть ссылку\n", "• Cards have «Act on it» buttons: call a number from the screenshot, open an address on the map, add a date to the calendar, open a link\n") +
            tr("• 🎲 «Что посмотреть сегодня?»: ворон сам выберет фильм, книгу или музыку из твоих планов\n", "• 🎲 «What to watch tonight?»: the crow picks a movie, book or music from your to-do list\n") +
            tr("• 📊 Итоги месяца: сколько наскринил и сколько сделал\n", "• 📊 Month in review: how much you saved and how much you did\n") +
            tr("• 🪺 Гнездо ворона: за карточки и сделанные дела ворон собирает блестяшки и сокровища\n", "• 🪺 Crow's nest: for cards and finished things the crow collects shinies and treasures\n") +
            tr("• 🧹 Уборка: ворон найдёт повторы и старое и спросит, можно ли убрать\n", "• 🧹 Clean up: the crow finds duplicates and old stuff and asks if it can remove them\n") +
            tr("• Нажми на ворона: он каркнет и сделает круг. Какого ворона показывать (чёрный, серый, белый, новогодний) и снег выбираются в Меню ☰ → Вид и звук\n", "• Tap the crow: it caws and flies a circle. Which crow to show (black, grey, white, New Year) and snow are in Menu ☰ → Look and sound\n") +
            tr("• Зажми папку пальцем: переименовать, поменять порядок или убрать\n", "• Long-press a folder: rename, reorder or remove\n") +
            tr("• 🔒 Секретная папка: открой папку и нажми замочек вверху. С главного экрана она будет открываться только по паролю, каждый раз", "• 🔒 Secret folder: open a folder and tap the lock at the top. From the home screen it will open only with the PIN, every time"),
    ),
)

/** Справка «Как это работает»: несколько экранов, листаются пальцем. */
@Composable
fun HelpScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    ForestBackground(dim = 0.75f) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            TopBar(tr("Как это работает", "How it works"), onBack = { CrowApp.instance.prefs.helpShown = true; onDone() })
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
            GlowButton(if (last) tr("Понятно!", "Got it!") else tr("Дальше", "Next"), Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                if (last) {
                    CrowApp.instance.prefs.helpShown = true
                    onDone()
                } else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
    }
}

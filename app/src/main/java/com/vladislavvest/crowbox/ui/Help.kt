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

private val DOCS get() = com.vladislavvest.crowbox.scan.DocFolders.supported

private val pages get() = listOf(
    HelpPage(
        "crow", tr("Привет! Я ворон Crowbox", "Hi! I'm Crowbox the crow"),
        tr("❓ Что я делаю?\nНахожу новые скриншоты, читаю на них текст и раскладываю по папкам. Всё прямо на телефоне, скрины никуда не отправляются.\n\n❓ Как читать справку?\nЛистай пальцем влево. Тут ответы на частые вопросы: что нажать и зачем.",
            "❓ What do I do?\nI find new screenshots, read the text and sort them into folders. Everything stays on your phone.\n\n❓ How to read this help?\nSwipe left. Here are answers to common questions: what to tap and why."),
    ),
    HelpPage(
        "📸", tr("Скриншоты", "Screenshots"),
        tr("❓ Как разобрать новые скрины?\nПросто открой Crowbox, я проверю сам. Или нажми «Проверить новые скрины» на главном.\n\n❓ Как разобрать старые?\nНа главном нажми «📅 За период» и выбери: неделя, месяц, год или всё время.\n\n❓ Как добавить картинку или ссылку?\nНа главном «＋ Картинка». Или в любом приложении «Поделиться» → Crowbox.\n\n❓ А документы?\nПришли файл через «Поделиться» → Crowbox. ${if (DOCS) "Или на главном нажми «📄 Найти PDF, Word и Excel», и я буду сам находить новые в «Загрузках». " else ""}Читаю PDF, Word и Excel (.xlsx).\n\n❓ Я не вижу свои скрины\nМеню ☰ → Скриншоты → «Показать папки на телефоне» и отметь папку со скринами.",
            "❓ How to sort new screenshots?\nJust open Crowbox, I check by myself. Or tap «Check new screenshots» on the home screen.\n\n❓ How to sort old ones?\nOn the home screen tap «📅 By period» and pick a week, a month, a year or all time.\n\n❓ How to add a picture or a link?\nOn the home screen tap «＋ Picture». Or in any app: «Share» → Crowbox.\n\n❓ And documents?\nSend a file with «Share» → Crowbox. ${if (DOCS) "Or tap «📄 Find PDF, Word and Excel» on the home screen and I will find new ones in Downloads. " else ""}I read PDF, Word and Excel (.xlsx).\n\n❓ I don't see my screenshots\nMenu ☰ → Screenshots → «Show folders on the phone» and tick the screenshot folder."),
    ),
    HelpPage(
        "✏️", tr("Карточки", "Cards"),
        tr("❓ Как исправить название или описание?\nОткрой карточку → нажми ✏️ вверху → поправь → «Сохранить». Ворон запомнит, как ты называешь такие скрины.\n\n❓ Как переложить в другую папку?\nОткрой карточку → нажми строчку «📁 Папка» → выбери другую. Ворон научится и похожие скрины положит так же.\n\n❓ Как переложить или удалить несколько сразу?\nВ папке зажми карточку пальцем, отметь нужные → «🗂 Перенести», «📤 Поделиться» или «🗑 Удалить».\n\n❓ Как отметить, что уже посмотрел?\nВ карточке нажми «Посмотрел», «Прочитал» и т.п. Карточка уйдёт во вкладку «Готово».",
            "❓ How to fix a title or description?\nOpen the card → tap ✏️ at the top → edit → «Save». The crow remembers how you name such screenshots.\n\n❓ How to move a card to another folder?\nOpen the card → tap the «📁 Folder» line → pick another one. The crow learns and sorts similar screenshots the same way.\n\n❓ How to move or delete several at once?\nIn a folder long-press a card, tick the ones you need → «🗂 Move», «📤 Share» or «🗑 Delete».\n\n❓ How to mark something as done?\nIn the card tap «Watched», «Read» and so on. The card moves to the «Done» tab."),
    ),
    HelpPage(
        "🧠", tr("ИИ", "AI"),
        tr("❓ Как включить ИИ?\nМеню ☰ → ИИ → выбери модель (⭐ подходит твоему телефону) → «Скачать». Он бесплатный и работает без интернета, дальше всё сам.\n\n❓ Как понять, что ИИ работает?\nПод вороном на главном видно «Ворон думает 2/5». Проверить: Меню ☰ → ИИ → «🩺 Проверить ИИ».\n\n❓ Что ИИ поменял?\nПосле проверки у ворона появится облачко «Проверил 12, переложил 3, переименовал 2». Нажми на него: видно, что изменилось, и у каждой строки «↩ вернуть».\n\n❓ Как переписать название с ИИ?\nОткрой карточку → «✨ Поправить ИИ». Не понравилось → «↩ Вернуть надписи как было».",
            "❓ How to turn on the AI?\nMenu ☰ → AI → pick a model (⭐ fits your phone) → «Download». It's free and works offline, then it does everything by itself.\n\n❓ How to tell the AI is working?\nUnder the crow on the home screen you see «Thinking 2/5». To test: Menu ☰ → AI → «🩺 Test the AI».\n\n❓ What did the AI change?\nAfter a check a bubble appears by the crow: «Checked 12, moved 3, renamed 2». Tap it to see the changes, each line has «↩ undo».\n\n❓ How to rewrite a title with AI?\nOpen the card → «✨ Fix with AI». Don't like it → «↩ Restore previous texts»."),
    ),
    HelpPage(
        "🪶", tr("Задания ворону", "Crow tasks"),
        tr("❓ Как дать задание?\nНа главном нажми «Задания ворону» или на самого ворона. Там «🔄 Перепроверь все папки», «🔁 Найди повторы», «✨ Поправить надписи в папке…», «🧹 Уборка».\n\n❓ А для души?\nТам же: «🎲 Что посмотреть сегодня?», «📊 Итоги месяца» и «🪺 Гнездо ворона» с сокровищами.\n\n❓ Кнопки «Сразу в дело»\nВ карточке: позвонить по номеру, открыть адрес на карте, добавить дату в календарь, «🔳 Открыть QR-код». Перед QR ворон покажет, куда он ведёт.",
            "❓ How to give a task?\nOn the home screen tap «Crow tasks» or the crow itself. There: «🔄 Recheck all folders», «🔁 Find duplicates», «✨ Fix texts in a folder…», «🧹 Clean up».\n\n❓ And for fun?\nSame place: «🎲 What to watch tonight?», «📊 Month in review» and «🪺 Crow's nest» with treasures.\n\n❓ «Act on it» buttons\nIn a card: call a number, open an address on the map, add a date to the calendar, «🔳 Open QR code». Before a QR the crow shows where it leads."),
    ),
    HelpPage(
        "🗂", tr("Папки и настройки", "Folders and settings"),
        tr("❓ Как сделать свою папку?\nНа главном плитка «＋ Своя папка».\n\n❓ Как переставить, переименовать или убрать папку?\nЗажми плитку и тащи на новое место. Зажми и отпусти: переименовать или убрать. Все папки списком: кнопка «✏️ Изменить» над плитками. Когда убираешь папку, ворон спросит, куда переложить карточки.\n\n❓ Как спрятать папку под пароль?\nОткрой папку → нажми замок 🔓 вверху → придумай пароль. Теперь она открывается только по паролю.\n\n❓ Как напомнить про карточку?\nОткрой карточку → строчка «🔔 Напомню» → выбери день. Сроки промокодов, билетов и пробных подписок ворон ставит сам.\n\n❓ Где поменять ворона, звук, язык?\nМеню ☰: «🎨 Вид и звук» (ворон, снег, обои, звуки), «🌐 Язык и текст», «🔔 Напоминания». Луна в шапке показывает настоящую фазу, нажми на неё.",
            "❓ How to make my own folder?\nOn the home screen tap the «＋ New folder» tile.\n\n❓ How to move, rename or remove a folder?\nHold a tile and drag it to a new place. Hold and release: rename or remove. All folders in a list: «✏️ Edit» above the tiles. When you remove a folder, the crow asks where to put its cards.\n\n❓ How to lock a folder with a password?\nOpen the folder → tap the lock 🔓 at the top → set a password. Now it opens only with the password.\n\n❓ How to get a reminder about a card?\nOpen the card → «🔔 Reminder» line → pick a day. Deadlines for promo codes, tickets and free trials the crow sets by itself.\n\n❓ Where to change the crow, sound, language?\nMenu ☰: «🎨 Look and sound» (crow, snow, wallpaper, sounds), «🌐 Language and text», «🔔 Reminders». The moon in the header shows the real phase, tap it."),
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
                ScrollColumn(
                    Modifier.padding(24.dp),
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

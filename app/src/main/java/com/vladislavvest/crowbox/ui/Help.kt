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
import androidx.compose.foundation.layout.width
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

/** В сборке для RuStore ворон соцсети не сторожит, и рассказывать о них там не надо. */
private const val WATCH = com.vladislavvest.crowbox.BuildConfig.CROW_WATCH

private val DOCS get() = com.vladislavvest.crowbox.scan.DocFolders.supported

private val pages get() = listOfNotNull(
    HelpPage(
        "crow", tr("Привет! Я ворон Crowbox", "Hi! I'm Crowbox the crow"),
        tr("❓ Что я делаю?\nНахожу новые скриншоты, читаю на них текст и раскладываю по папкам. Всё прямо на телефоне, скрины никуда не отправляются.\n\n❓ Что где?\nНа главном: папки, поиск и кнопка «Задания ворону». Все настройки в Меню ☰ справа вверху.\n\n❓ Как читать дальше?\nЛистай пальцем влево: скрины, карточки, папки, задания, ИИ и вид.",
            "❓ What do I do?\nI find new screenshots, read the text and sort them into folders. Everything stays on your phone.\n\n❓ What is where?\nOn the home screen: folders, search and the «Crow tasks» button. All settings are in Menu ☰ at the top right.\n\n❓ How to read on?\nSwipe left: screenshots, cards, folders, tasks, AI and look."),
    ),
    HelpPage(
        "📸", tr("Скрины и документы", "Screenshots and documents"),
        tr("❓ Как разобрать новые скрины?\nПросто открой Crowbox, я проверю сам. Или нажми «Проверить новые скрины» на главном.\n\n❓ Как разобрать старые?\nНа главном «📅 За период»: неделя, месяц, год или всё время.\n\n❓ Как добавить картинку или ссылку?\nНа главном «＋ Картинка». Или в любом приложении «Поделиться» → Crowbox.\n\n❓ А документы?\n${if (DOCS) "На главном нажми «📄 Найти PDF, Word и Excel»: я загляну в «Загрузки» и «Документы» и дальше буду находить новые сам. Файлы лежат в другом месте? Меню ☰ → «📸 Скриншоты» → «Добавить папку». Или пришли" else "Пришли"} файл через «Поделиться» → Crowbox. Читаю PDF, Word и Excel (.xlsx).\n\n❓ Я не вижу свои скрины\nМеню ☰ → Скриншоты → «Показать папки на телефоне» и отметь папку со скринами.",
            "❓ How to sort new screenshots?\nJust open Crowbox, I check by myself. Or tap «Check new screenshots» on the home screen.\n\n❓ How to sort old ones?\nOn the home screen «📅 By period»: a week, a month, a year or all time.\n\n❓ How to add a picture or a link?\nOn the home screen «＋ Picture». Or in any app: «Share» → Crowbox.\n\n❓ And documents?\n${if (DOCS) "On the home screen tap «📄 Find PDF, Word and Excel»: I will look into Downloads and Documents and find new ones by myself. Files are somewhere else? Menu ☰ → «📸 Screenshots» → «Add a folder». Or send" else "Send"} a file with «Share» → Crowbox. I read PDF, Word and Excel (.xlsx).\n\n❓ I don't see my screenshots\nMenu ☰ → Screenshots → «Show folders on the phone» and tick the screenshot folder."),
    ),
    HelpPage(
        "✏️", tr("Карточки", "Cards"),
        tr("❓ Как исправить название или описание?\nОткрой карточку → нажми ✏️ вверху → поправь → «Сохранить». Я запомню, как ты называешь такие скрины.\n\n❓ Как переложить в другую папку?\nОткрой карточку → строчка «📁 Папка» → выбери другую. Похожие скрины потом положу так же.\n\n❓ Как не забыть, зачем сохранено?\nОткрой карточку → «📝 Зачем сохранено» → напиши пару слов, например «Саня советовал». По ним работает поиск, и в напоминании они тоже будут.\n\n❓ Как переложить или удалить несколько сразу?\nВ папке зажми карточку, отметь нужные → «🗂 Перенести», «📤 Поделиться» или «🗑 Удалить».\n\n❓ Как отметить, что дело сделано?\nВ карточке нажми «Посмотрено», «Прочитано» и т.п. Она уйдёт во вкладку «Готово».\n\n❓ Удалил скрин из галереи, что с карточкой?\nВ первый раз спрошу, потом буду убирать сам и говорить об этом. Рядом кнопка «↩ Вернуть». Документы, карточки с напоминанием и переложенные твоей рукой не трогаю.",
            "❓ How to fix a title or description?\nOpen the card → tap ✏️ at the top → edit → «Save». I remember how you name such screenshots.\n\n❓ How to move a card to another folder?\nOpen the card → the «📁 Folder» line → pick another one. Similar screenshots will go there too.\n\n❓ How to remember why I saved it?\nOpen the card → «📝 Why I saved it» → write a couple of words, like «Sam recommended it». Search finds them, and the reminder shows them too.\n\n❓ How to move or delete several at once?\nIn a folder long-press a card, tick the ones you need → «🗂 Move», «📤 Share» or «🗑 Delete».\n\n❓ How to mark something as done?\nIn the card tap «Watched», «Read» and so on. It moves to the «Done» tab.\n\n❓ I deleted a screenshot from the gallery, what about its card?\nThe first time I ask, later I remove it by myself and tell you. There is an «↩ Undo» button. I don't touch documents, cards with a reminder and cards you moved by hand."),
    ),
    HelpPage(
        "🎓", tr("Как научить ворона", "How to teach the crow"),
        tr("❓ Скрин лёг не в ту папку\nПереложи его: открой карточку → строчка «📁 Папка» → выбери нужную. Я найду на скрине слова, которые его выдают, и внизу появится строка, что я запомнил. Нажми на неё, скажу, что меня сбило. Дальше похожие скрины кладу туда сам, даже без ИИ.\n\n❓ Ты понял не то\nНажми «Не то» в этой строке и отметь нужные слова пальцем.\n\n❓ А похожие карточки?\nНайду их, и в той же строке будет кнопка «Ещё похожие, посмотреть». Без спроса не трону.\n\n❓ Как отучить?\nПереложи карточку ещё раз. Я верю последнему твоему решению.\n\n❓ Сколько раз показывать?\nОбычно хватает одного. Если скрины сильно разные, покажи два или три.",
            "❓ A screenshot went to the wrong folder\nMove it: open the card → the «📁 Folder» line → pick the right one. I'll find the words that give it away, and a line at the bottom says what I learned. Tap it and I'll tell what misled me. After that I put similar screenshots there myself, even without AI.\n\n❓ You got it wrong\nTap «Not it» in that line and tick the right words.\n\n❓ What about similar cards?\nI'll find them and add a button to the same line. I won't touch them without asking.\n\n❓ How to make you forget?\nMove the card again. I trust your latest decision.\n\n❓ How many times do I show you?\nOnce is usually enough. If the screenshots differ a lot, show me two or three."),
    ),
    HelpPage(
        "🗂", tr("Папки", "Folders"),
        tr("❓ Как сделать свою папку?\nНа главном плитка «＋ Своя папка».\n\n❓ Как переставить?\nЗажми плитку и тащи на новое место.\n\n❓ Как переименовать или убрать?\nЗажми плитку и отпусти. Все папки списком: «✏️ Изменить» над плитками. Когда убираешь папку, я спрошу, куда переложить карточки.\n\n❓ Как спрятать папку под пароль?\nОткрой папку → замок 🔓 вверху → придумай пароль.\n\n❓ Как напомнить про карточку?\nОткрой карточку → строчка «🔔 Напомню» → выбери день. Сроки промокодов, билетов и пробных подписок ставлю сам.",
            "❓ How to make my own folder?\nOn the home screen tap the «＋ New folder» tile.\n\n❓ How to move a folder?\nHold a tile and drag it to a new place.\n\n❓ How to rename or remove one?\nHold a tile and release. All folders in a list: «✏️ Edit» above the tiles. When you remove a folder, I ask where to put its cards.\n\n❓ How to lock a folder with a password?\nOpen the folder → the lock 🔓 at the top → set a password.\n\n❓ How to get a reminder about a card?\nOpen the card → «🔔 Reminder» line → pick a day. Deadlines for promo codes, tickets and free trials I set by myself."),
    ),
    HelpPage(
        "🪶", tr("Задания ворону", "Crow tasks"),
        tr("❓ Как дать задание?\nНа главном нажми «Задания ворону» или на меня самого и выбери дело: я сразу полечу выполнять. Там «🔄 Перепроверь все папки», «🔁 Найди повторы», «✨ Поправить надписи в папке…», «🧹 Уборка».\n\n❓ Повторы удалишь без спроса?\nНет. Сначала покажу список, уберёшь лишнее одной кнопкой. Разные суммы, коды и даты повтором не считаю.\n\n❓ Карточек накопилось слишком много\n«Задания ворону» → «👍 Оставить или выкинуть?». Покажу по одной: вправо оставить, влево выкинуть, вверх напомнить потом. Промах не страшен, есть «↩ Вернуть». Скрины в галерее не трогаю.\n\n❓ А для души?\nТам же: «🎲 Что посмотреть сегодня?», «📊 Итоги месяца» и «🪺 Гнездо ворона» с сокровищами.\n\n❓ Кнопки «Сразу в дело»\nВ карточке: позвонить по номеру, открыть адрес на карте, добавить дату в календарь, «🔳 Открыть QR-код». Перед QR я покажу, куда он ведёт.",
            "❓ How to give a task?\nOn the home screen tap «Crow tasks» or me and pick a task: I fly off to do it. There: «🔄 Recheck all folders», «🔁 Find duplicates», «✨ Fix texts in a folder…», «🧹 Clean up».\n\n❓ Will you delete duplicates without asking?\nNo. First I show the list, then you remove them with one button. Different amounts, codes and dates are not duplicates.\n\n❓ Too many cards?\n«Crow tasks» → «👍 Keep or toss?». I show them one by one: right to keep, left to toss, up to remind later. A slip? Tap «↩ Undo». Screenshots in the gallery stay.\n\n❓ And for fun?\nSame place: «🎲 What to watch tonight?», «📊 Month in review» and «🪺 Crow's nest» with treasures.\n\n❓ «Act on it» buttons\nIn a card: call a number, open an address on the map, add a date to the calendar, «🔳 Open QR code». Before a QR I show where it leads."),
    ),
    if (!WATCH) null else HelpPage(
        "⏰", tr("Соцсети под присмотром", "Social apps on watch"),
        tr("❓ Что это?\nЗасидишься в ТикТоке, Ютубе или Инсте, и я прилечу прямо туда и каркну.\n\n❓ Как включить?\nНа главном «Задания ворону» → «⏱ Посторожи меня в соцсетях». Дай два разрешения по списку и включи «Ворон на посту».\n\n❓ Как часто каркать?\nТам же выбери, через сколько минут и в каких приложениях. Проверить сразу можно кнопкой «Пробный вылет».\n\n❓ Ты видишь, что я смотрю?\nНет. Только то, какое приложение открыто и сколько минут. Это остаётся на телефоне.",
            "❓ What is it?\nIf you scroll TikTok, YouTube or Instagram for too long, I fly right there and caw.\n\n❓ How to turn it on?\nOn the home screen «Crow tasks» → «⏱ Keep an eye on my social media». Give the two permissions from the list and turn on «Crow on duty».\n\n❓ How often will you caw?\nPick the minutes and the apps there. To try it right away tap «Test flight».\n\n❓ Do you see what I watch?\nNo. Only which app is open and for how many minutes. It stays on the phone."),
    ),
    HelpPage(
        "🧠", tr("Зачем нужен ИИ", "Why the AI"),
        tr("❓ Ты же сам разбираешь. Зачем ИИ?\nСначала всегда разбираю я: быстро, по словам на скрине. ИИ потом перепроверяет за мной папку, название и описание, на главном видно, сколько уже сделано. Он лучше понимает смысл и помогает, когда по словам непонятно, что это.\n\n❓ Обязательно скачивать?\nНет. Без ИИ всё работает, просто я чаще ошибаюсь папкой.\n\n❓ Когда его включать?\nСкачать один раз: Меню ☰ → ИИ → модель со ⭐ → «Скачать». На мобильном интернете сначала спрошу. Дальше он сам начинает после новых скринов. Самую большую модель на слабом телефоне запускают кнопкой «Уточнить с ИИ» на главном.\n\n❓ Он бесплатный?\nДа. И работает без интернета, скрины никуда не уходят.\n\n❓ А документы?\nИх тоже разбираю я. ИИ может поправить только папку, название и суммы не трогает.\n\n❓ ИИ ошибся\nПосле проверки на главном видно, что он поменял, и у каждой строки «↩ вернуть». Переложенное твоей рукой он не двигает.\n\n❓ Как переписать название с ИИ?\nОткрой карточку → «✨ Поправить ИИ». Не понравилось → «↩ Вернуть надписи как было».",
            "❓ You sort by yourself. Why the AI?\nI always sort first: fast, by the words on the screenshot. Then the AI double-checks me. It checks the folder, the title and the summary, and the home screen shows how far it got. It understands meaning better and helps when the words don't make it clear.\n\n❓ Do I have to download it?\nNo. Everything works without it, I just pick the wrong folder more often.\n\n❓ When do I turn it on?\nDownload it once: Menu ☰ → AI → the model with ⭐ → «Download». On mobile data I ask first. After that it starts by itself after new screenshots. The biggest model on a weak phone is started with the «Refine with AI» button on the home screen.\n\n❓ Is it free?\nYes. And it works offline, screenshots never leave the phone.\n\n❓ And documents?\nI sort them too. The AI may only change the folder, it leaves the title and the amounts alone.\n\n❓ The AI got it wrong\nAfter a check the home screen shows what it changed, each line has «↩ undo». It doesn't move what you moved by hand.\n\n❓ How to rewrite a title with AI?\nOpen the card → «✨ Fix with AI». Don't like it → «↩ Restore previous texts»."),
    ),
    HelpPage(
        "🎨", tr("Вид, звук и сам ворон", "Look, sound and the crow"),
        tr("❓ Как сменить оформление?\nМеню ☰ → «🎨 Вид и звук» → «Включить новый стиль»: в нём четыре темы. Той же кнопкой вернёшь старый. Там же другой ворон, снег, свои обои и звуки.\n\n❓ Ворон слишком много болтает\nТам же выключи «💬 Ворон болтает».\n\n❓ Где язык и размер букв?\nМеню ☰ → «🌐 Язык и текст».\n\n❓ Что ещё можно потрогать?\nЛуну: она показывает настоящую фазу. А вот сыр в названии лучше не трогай. Он мой.",
            "❓ How to change the look?\nMenu ☰ → «🎨 Look and sound» → «Use the new style»: it has four themes. The same button brings the old one back. Another crow, snow, your own wallpaper and sounds are there too.\n\n❓ The crow talks too much\nTurn off «💬 Chatty crow» in the same place.\n\n❓ Where are the language and text size?\nMenu ☰ → «🌐 Language and text».\n\n❓ What else can I touch?\nThe moon: it shows the real phase. But better leave the cheese in the title alone. It's mine."),
    ),
)

/** Что нового в этой версии. Меняешь список — меняй и номер, тогда его покажут один раз. */
private const val NEWS = "0.2.6"

private class News(val icon: String, val what: String, val where: String)

private val news get() = listOf(
    News("👍", tr("Разбираем карточки смахиванием, я комментирую", "Swipe through your cards, I comment"), tr("«Задания ворону» → «Оставить или выкинуть?»", "«Crow tasks» → «Keep or toss?»")),
    News("📝", tr("Заметка «Зачем сохранено»", "A note: why I saved it"), tr("открой карточку, строчка под напоминанием", "open a card, the line under the reminder")),
) + if (CrowApp.instance.prefs.newsSeen.startsWith("0.2.5")) emptyList() else newsBefore

/** Прошлые обновления: для тех, кто перескочил через них. */
private val newsBefore get() = listOfNotNull(
    News("🎨", tr("Вернул старый стиль. Новый тоже остался", "The old style is back. The new one is still here"), tr("Меню ☰ → «Вид и звук» → «Включить новый стиль»", "Menu ☰ → «Look and sound» → «Use the new style»")),
    if (!DOCS) null else News("📁", tr("Ищу документы и в твоих папках", "I look for documents in your own folders too"), tr("Меню ☰ → «Скриншоты» → «Добавить папку»", "Menu ☰ → «Screenshots» → «Add a folder»")),
    News("📄", tr("Нахожу и читаю PDF, Word и Excel", "I find and read PDF, Word and Excel"), if (DOCS) tr("главный экран → «Найти PDF, Word и Excel»", "home screen → «Find PDF, Word and Excel»") else tr("в другом приложении «Поделиться» → Crowbox", "in another app «Share» → Crowbox")),
    if (!WATCH) null else News("⏰", tr("Каркаю, если засидишься в ТикТоке, Ютубе или Инсте", "I caw if you scroll TikTok, YouTube or Instagram too long"), tr("«Задания ворону» → «⏱ Посторожи меня в соцсетях»", "«Crow tasks» → «⏱ Keep an eye on my social media»")),
    News("🎓", tr("Учусь, когда ты перекладываешь карточку: внизу строка, что я запомнил", "I learn when you move a card: a line at the bottom says what I'll remember"), tr("карточка → строчка «📁 Папка»", "card → the «📁 Folder» line")),
    News("🔁", tr("Повторы сначала показываю, а убираю после твоего «да»", "I show duplicates first and remove them only when you say so"), tr("«Задания ворону» → «🔁 Найди повторы»", "«Crow tasks» → «🔁 Find duplicates»")),
    News("🧠", tr("Видно, что ИИ проверяет и что он поменял", "You can see what the AI is checking and what it changed"), tr("главный экран, пока ИИ работает", "home screen, while the AI is working")),
    News("🗂", tr("Папки можно таскать пальцем", "Drag folders with your finger"), tr("главный экран: зажми плитку и веди", "home screen: hold a tile and move it")),
    News("🧹", tr("Убираю карточки, если скрин удалён", "I remove cards of deleted screenshots"), tr("само при проверке, вернуть можно там же", "by itself during a check, with an undo")),
    News("🔔", tr("Напомню, когда кончается пробная подписка", "I remind you when a free trial ends"), tr("само, если на скрине есть срок", "by itself if the screenshot has a date")),
)

/** Новость ещё не показывали тем, кто уже пользуется приложением. Новичкам хватает знакомства. */
fun newsWaiting(): Boolean = CrowApp.instance.prefs.let { it.helpShown && it.newsSeen != NEWS }

fun markNewsSeen() { CrowApp.instance.prefs.newsSeen = NEWS }

/** После обновления: коротко, что появилось и где это лежит. */
@Composable
fun NewsDialog(onHelp: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CrowPicture(Modifier.size(48.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Что нового и где", "What's new and where"), style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            ScrollColumn(outer = Modifier, fill = false, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                news.forEach { n ->
                    Row {
                        Ico(n.icon, 24.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n.what, style = MaterialTheme.typography.bodyMedium)
                            Text(n.where, style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                        }
                    }
                }
            }
        },
        confirmButton = { GlowButton(tr("Понятно!", "Got it!"), Modifier.fillMaxWidth(), onClick = onDismiss) },
        dismissButton = { GhostButton(tr("Как всё работает", "How it all works"), Modifier.fillMaxWidth().padding(bottom = 4.dp), onClick = onHelp) },
    )
}

/** Справка «Как всё работает»: несколько экранов, листаются пальцем. */
@Composable
fun HelpScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    ForestBackground(dim = 0.75f) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            TopBar(tr("Как всё работает", "How it all works"), onBack = { CrowApp.instance.prefs.helpShown = true; markNewsSeen(); onDone() })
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

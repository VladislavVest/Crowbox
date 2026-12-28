package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.Lessons
import com.vladislavvest.crowbox.ai.Teacher
import com.vladislavvest.crowbox.data.Category
import com.vladislavvest.crowbox.scan.ruForm
import com.vladislavvest.crowbox.tr

/**
 * После ручного переноса: строка внизу, что ворон запомнил. Сама прячется, ничего нажимать не надо.
 * Подробности и похожие карточки в окошке, если на неё нажать.
 */
@Composable
fun LessonBar(modifier: Modifier = Modifier) {
    val teacher = CrowApp.instance.teacher
    val learned by teacher.learned.collectAsState()
    val l = learned ?: return
    // null — видна строка, иначе открыто окошко: true сразу с выбором слов
    var window by remember(l) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(l, window) {
        if (window != null) return@LaunchedEffect
        kotlinx.coroutines.delay(if (l.similar.isEmpty()) 7000L else 12000L)
        if (teacher.learned.value === l) teacher.close()
    }
    window?.let { return LessonWindow(l, onClose = teacher::close, onMove = teacher::moveSimilar, onCorrect = teacher::correct, words = it) }
    LessonLine(l, modifier, onOpen = { window = false }, onWrong = { window = true })
}

@Composable
internal fun LessonLine(l: Teacher.Learned, modifier: Modifier = Modifier, onOpen: () -> Unit, onWrong: () -> Unit) {
    Column(
        // внизу карточки главная кнопка, строка встаёт над ней
        modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 84.dp).fillMaxWidth()
            .clip(Corner).background(Pal.Teal).clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(lessonShort(l), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (l.words.isNotEmpty()) Chip(if (l.clues.isEmpty()) tr("Подсказать", "Hint") else tr("Не то", "Not it")) { onWrong() }
        }
        if (l.similar.isNotEmpty()) {
            val n = l.similar.size
            Chip(tr("Ещё $n ${ruForm(n.toLong(), "похожая", "похожие", "похожих")}, посмотреть", "$n more like it, take a look"), Pal.Orange, onOpen)
        }
    }
}

/** Одна строка: куда легла карточка и что ворон запомнил. */
internal fun lessonShort(l: Teacher.Learned, folder: (String) -> String = { CrowApp.instance.catOf(it).title }): String {
    val moved = tr("Теперь в «${folder(l.to)}».", "Now in «${folder(l.to)}».")
    val named = l.clues.take(3).joinToString(", ") { "«${it.word}»" }
    return when {
        l.to == Category.OTHER.name -> moved
        l.clues.isEmpty() -> moved
        l.clues.size == 1 && !l.picked -> moved + tr(" Ворон приметил слово $named", " The crow noticed the word $named")
        else -> moved + tr(" Ворон запомнил: $named", " The crow will remember: $named")
    }
}

@Composable
internal fun LessonWindow(l: Teacher.Learned, onClose: () -> Unit, onMove: () -> Unit, onCorrect: (List<Lessons.Clue>) -> Unit, words: Boolean = false) {
    var choosing by remember(l) { mutableStateOf(words) }
    var chosen by remember(l) { mutableStateOf(l.clues.map { it.stem }.toSet()) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Pal.Deep,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CrowPicture(Modifier.size(40.dp))
                Spacer(Modifier.width(10.dp))
                Text(if (choosing) tr("Что тут главное?", "What gives it away?") else tr("Переложил", "Moved"), style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (choosing) {
                    Text(tr("Отметь слова, по которым такие скрины сразу видно. Лишние сними.", "Tick the words that give such screenshots away. Untick the rest."), style = MaterialTheme.typography.bodyMedium)
                    Words(l.words, chosen) { s -> chosen = if (s in chosen) chosen - s else chosen + s }
                } else {
                    lessonLines(l).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (l.similar.isNotEmpty()) {
                        Text(tr("Нашёл ещё похожие: ${l.similar.size}", "Found more like it: ${l.similar.size}"), style = MaterialTheme.typography.titleSmall, color = Pal.Gold)
                        l.similar.take(4).forEach { c -> Text("«${c.title.take(40)}» · ${CrowApp.instance.catOf(c.category).title}", style = MaterialTheme.typography.bodySmall) }
                        if (l.similar.size > 4) Text(tr("и ещё ${l.similar.size - 4}", "and ${l.similar.size - 4} more"), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                    }
                }
            }
        },
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (choosing) {
                    GhostButton(if (chosen.isEmpty()) tr("Ничего не запоминать", "Don't remember anything") else tr("Запомнить", "Remember"), Modifier.fillMaxWidth()) { onCorrect(l.words.filter { it.stem in chosen }) }
                    GhostButton(tr("Назад", "Back"), Modifier.fillMaxWidth(), color = Pal.Soft) { choosing = false }
                } else {
                    if (l.similar.isNotEmpty()) GhostButton(tr("Переложить и их", "Move them too"), Modifier.fillMaxWidth(), onClick = onMove)
                    GhostButton(if (l.similar.isEmpty()) tr("Понятно", "Got it") else tr("Их не трогать", "Leave them"), Modifier.fillMaxWidth(), color = if (l.similar.isEmpty()) Pal.Amber else Pal.Soft, onClick = onClose)
                    if (l.words.isNotEmpty()) GhostButton(if (l.clues.isEmpty()) tr("Подсказать слова", "Pick the words") else tr("Не то", "That's not it"), Modifier.fillMaxWidth(), color = Pal.Soft) { choosing = true }
                }
            }
        },
    )
}

/** Слова со скрина: выбранные горят. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Words(words: List<Lessons.Clue>, chosen: Set<String>, onTap: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        words.forEach { w ->
            val on = w.stem in chosen
            Text(
                (if (on) "✓ " else "") + w.word,
                Modifier.background(if (on) Pal.Orange else Pal.Dusk, Corner).clickable { onTap(w.stem) }.padding(horizontal = 12.dp, vertical = 10.dp),
                color = if (on) Pal.Deep else Pal.Text, style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Рассказ ворона: где ошибся и что запомнил. Обещаем только то, что он правда будет делать. */
internal fun lessonLines(l: Teacher.Learned, folder: (String) -> String = { CrowApp.instance.catOf(it).title }): List<String> = buildList {
    val to = folder(l.to); val from = folder(l.from)
    if (l.to == Category.OTHER.name) {
        add(tr("Понял, это не «$from». Эту карточку больше не трогаю.", "Got it, this isn't «$from». I won't touch this card again."))
        return@buildList
    }
    if (!l.picked) when {
        l.culprit != null -> add(tr("Меня сбило слово «${l.culprit}», вот и решил, что это «$from».", "The word «${l.culprit}» misled me, so I thought it was «$from»."))
        l.aiFault -> add(tr("Тут ошибся ИИ: сам я положил бы в «$to».", "The AI got this wrong: I'd have put it in «$to» myself."))
    }
    val named = l.clues.take(if (l.picked) 8 else 5).joinToString(", ") { "«${it.word}»" }
    add(
        when {
            l.clues.isEmpty() -> tr("Эту карточку больше не трогаю. Но слов, по которым узнать похожие, на ней не нашёл.", "I won't touch this card again. But I found no words on it to recognise similar ones.")
            l.clues.size == 1 && l.picked -> tr("Запомнил. Увижу на скрине $named, сразу положу в «$to».", "Got it. When I see $named on a screenshot, I'll put it in «$to» right away.")
            l.clues.size == 1 -> tr("Приметил слово $named, но одного мало. Переложи ещё одну похожую, и пойму точно.", "I noticed the word $named, but one isn't enough. Move one more like it and I'll be sure.")
            else -> tr("Запомнил приметы: $named. Увижу на скрине хотя бы две, сразу положу в «$to», даже без ИИ.", "I'll remember: $named. When I see at least two of them on a screenshot, it goes to «$to» right away, even without AI.")
        }
    )
}

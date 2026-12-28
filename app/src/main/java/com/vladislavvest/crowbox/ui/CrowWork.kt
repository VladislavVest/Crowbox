package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.AiRefiner
import com.vladislavvest.crowbox.tr

/** Что ворон и ИИ делают прямо сейчас: работа, шаг, сколько из скольки, сколько осталось и что уже поменяли. */
@Composable
internal fun CrowWork(ai: AiRefiner.State) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ai.since) {
        while (ai.since > 0) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) }
    }
    Column(Modifier.fillMaxWidth().background(Pal.Panel, Corner).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CrowPicture(Modifier.size(32.dp))
            Spacer(Modifier.width(8.dp))
            Text(ai.scope.ifBlank { tr("Ворон думает…", "The crow is thinking…") }, style = MaterialTheme.typography.titleSmall, color = Pal.Gold, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        if (ai.stage.isNotBlank()) Text(ai.stage, style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
        Text(ai.step, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        if (ai.total > 0) LinearProgressIndicator(
            progress = { ai.done.toFloat() / ai.total }, modifier = Modifier.fillMaxWidth(), color = Pal.Gold, trackColor = Pal.Dusk,
        ) else LinearProgressIndicator(Modifier.fillMaxWidth(), color = Pal.Gold, trackColor = Pal.Dusk)
        val line = workLine(ai, now)
        if (line.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(line, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        GhostButton(tr("Остановить", "Stop"), color = Pal.Muted) { CrowApp.instance.refiner.stop() }
    }
}

/** «Думает 25 с. Осталось примерно 4 мин. Уже переложил 1, переименовал 2». */
internal fun workLine(ai: AiRefiner.State, now: Long): String {
    val sec = if (ai.since > 0) ((now - ai.since) / 1000).coerceAtLeast(0) else 0
    val left = (ai.leftSec - sec).coerceAtLeast(0)
    return listOfNotNull(
        if (sec >= 3) tr("Думает $sec с", "Thinking for $sec s") else null,
        when {
            ai.leftSec == 0 -> null
            left < 60 -> tr("осталось меньше минуты", "less than a minute left")
            else -> ((left + 59) / 60).let { tr("осталось примерно $it мин", "about $it min left") }
        },
        changes(ai).takeIf { it.isNotEmpty() }?.let { tr("уже ", "so far ") + it.joinToString(", ") },
    ).joinToString(". ") { it.replaceFirstChar(Char::uppercase) }
}

internal fun changes(ai: AiRefiner.State): List<String> = buildList {
    if (ai.moved.isNotEmpty()) add(tr("переложил ${ai.moved.size}", "moved ${ai.moved.size}"))
    if (ai.renamed.isNotEmpty()) add(tr("переименовал ${ai.renamed.size}", "renamed ${ai.renamed.size}"))
    if (ai.described.isNotEmpty()) add(tr("уточнил описание у ${ai.described.size}", "refined the summary of ${ai.described.size}"))
}

/** Честно о том, как поработал ИИ: не запустился, не ответил на часть карточек. Всё хорошо — пусто. */
internal fun aiTrouble(ai: AiRefiner.State): String = when {
    ai.noAi != null -> tr("Проверил только правилами: ${ai.noAi}", "Checked by rules only: ${ai.noAi}")
    ai.failed == 1 && ai.failedWhat.isNotBlank() -> tr("ИИ не справился с карточкой ${ai.failedWhat}. Оставил, как разложили правила", "The AI couldn't handle the card ${ai.failedWhat}. Left it as the rules sorted it")
    ai.failed > 0 -> tr("ИИ не смог ответить про ${ai.failed} из ${ai.checked}, там решали правила", "The AI couldn't answer for ${ai.failed} of ${ai.checked}, rules decided there")
    else -> ""
}

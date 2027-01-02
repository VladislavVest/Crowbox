package com.vladislavvest.crowbox.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.ModelManager
import com.vladislavvest.crowbox.tr

/**
 * Скачивание ИИ одинаково отовсюду: по Wi‑Fi сразу, по мобильному интернету сначала вопрос.
 * Второй аргумент вызывается, когда человек решил (качать сейчас или ждать Wi‑Fi).
 */
@Composable
fun rememberAiDownload(): (ModelManager.Kind, () -> Unit) -> Unit {
    var ask by remember { mutableStateOf<Pair<ModelManager.Kind, () -> Unit>?>(null) }
    val models = CrowApp.instance.models
    ask?.let { (kind, then) ->
        MobileDataDialog(kind, onDismiss = { ask = null }) { overMobile -> ask = null; models.download(kind, overMobile); then() }
    }
    return { kind, then -> if (models.meteredNow) ask = kind to then else { models.download(kind); then() } }
}

@Composable
internal fun MobileDataDialog(kind: ModelManager.Kind, onDismiss: () -> Unit, onPick: (overMobile: Boolean) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = Pal.Deep,
    title = { Text(tr("Сейчас мобильный интернет", "You're on mobile data"), style = MaterialTheme.typography.titleMedium) },
    text = {
        Text(
            tr("ИИ весит около ${kind.approxMb} МБ. Могу подождать Wi‑Fi и начать сам.", "The AI is about ${kind.approxMb} MB. I can wait for Wi‑Fi and start by myself."),
            style = MaterialTheme.typography.bodyMedium,
        )
    },
    confirmButton = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(tr("Подождать Wi‑Fi", "Wait for Wi‑Fi"), Modifier.fillMaxWidth()) { onPick(false) }
            GhostButton(tr("Качать сейчас", "Download now"), Modifier.fillMaxWidth(), color = Pal.Soft) { onPick(true) }
            GhostButton(tr("Отмена", "Cancel"), Modifier.fillMaxWidth(), color = Pal.Soft, onClick = onDismiss)
        }
    },
)

/** Как идёт скачивание ИИ, одной строкой. */
internal fun aiLoading(s: ModelManager.State.Downloading): String = when (s.waiting) {
    ModelManager.Wait.WIFI -> tr("ИИ ждёт Wi‑Fi, начнёт сам", "The AI is waiting for Wi‑Fi, it will start by itself")
    ModelManager.Wait.NETWORK -> tr("ИИ ждёт интернет, продолжит сам", "The AI is waiting for the internet, it will go on by itself")
    null -> tr("ИИ скачивается: ${s.percent}% (${s.doneMb} из ${s.totalMb} МБ)", "Downloading AI: ${s.percent}% (${s.doneMb} of ${s.totalMb} MB)")
}

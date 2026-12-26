package com.vladislavvest.crowbox.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vladislavvest.crowbox.BuildConfig
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.tr
import com.vladislavvest.crowbox.watch.CrowWatchService
import com.vladislavvest.crowbox.watch.WatchLog
import com.vladislavvest.crowbox.watch.WatchPerms
import com.vladislavvest.crowbox.watch.Watched
import kotlinx.coroutines.delay

/** Задание «Посторожи меня»: ворон следит за временем в ТикТоке, Ютубе и Инсте. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = CrowApp.instance.prefs
    var on by remember { mutableStateOf(prefs.watchOn) }
    var apps by remember { mutableStateOf(prefs.watchApps) }
    var minutes by remember { mutableStateOf(prefs.watchMinutes) }
    var usage by remember { mutableStateOf(WatchPerms.usage(ctx)) }
    var overlay by remember { mutableStateOf(WatchPerms.overlay(ctx)) }
    var log by remember { mutableStateOf(WatchLog.lines()) }
    // разрешения дают в настройках телефона: вернулись — галочки обновились сами
    LaunchedEffect(Unit) {
        while (true) {
            usage = WatchPerms.usage(ctx); overlay = WatchPerms.overlay(ctx); log = WatchLog.lines()
            delay(1000)
        }
    }
    val allowed = usage && overlay
    CrowDialog(tr("Посторожить тебя в соцсетях?", "Watch your social media time?"), onDismiss, crow = true) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                tr("Слежу за ТикТоком, Ютубом и Инстой. Засидишься в любом из них, и я прилечу прямо туда и каркну.", "I watch TikTok, YouTube and Instagram. Get stuck in any of them and I'll fly right in and caw."),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(tr("Сначала разреши", "Allow these first"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
            Permission(tr("1. Видеть, какое приложение открыто", "1. See which app is open"), usage) { WatchPerms.openUsage(ctx) }
            Permission(tr("2. Показываться поверх других", "2. Show on top of other apps"), overlay) { WatchPerms.openOverlay(ctx) }
            if (!allowed && Build.VERSION.SDK_INT >= 33) Text(
                tr("Переключатель серый и не нажимается? Настройки телефона → Приложения → Crowbox → три точки вверху → «Разрешить ограниченные настройки».", "The switch is greyed out? Phone settings → Apps → Crowbox → three dots at the top → «Allow restricted settings»."),
                style = MaterialTheme.typography.bodySmall,
            )
            if (isXiaomi()) {
                Text(tr("Чтобы Xiaomi меня не усыпил", "So Xiaomi doesn't put me to sleep"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                Permission(tr("3. Автозапуск: включи Crowbox", "3. Autostart: turn on Crowbox"), null) { WatchPerms.openAutostart(ctx) }
                Permission(tr("4. Батарея: «Нет ограничений»", "4. Battery: «No restrictions»"), null) { openBatterySettings(ctx) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Ворон на посту", "Crow on duty"), style = MaterialTheme.typography.titleMedium)
                    if (!allowed) Text(tr("Включится, когда дашь пункты 1 и 2", "Needs steps 1 and 2"), style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = on && allowed, enabled = allowed,
                    onCheckedChange = { on = it; prefs.watchOn = it; CrowWatchService.sync(ctx) },
                    colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                )
            }
            Text(tr("Где сторожить", "Where"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Watched.entries.forEach { w ->
                    Chip(tr(w.ru, w.en), if (w.key in apps) Pal.Orange else Pal.Muted) {
                        apps = if (w.key in apps) apps - w.key else apps + w.key
                        prefs.watchApps = apps
                    }
                }
            }
            Text(tr("Каркать каждые", "Caw every"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ((if (BuildConfig.TEST_BUILD) listOf(1) else emptyList()) + listOf(5, 10, 15, 30, 60)).forEach { m ->
                    Chip(tr("$m мин", "$m min"), if (m == minutes) Pal.Orange else Pal.Muted) { minutes = m; prefs.watchMinutes = m }
                }
            }
            if (on && allowed) GhostButton(tr("Пробный вылет", "Test flight"), Modifier.fillMaxWidth()) { CrowWatchService.demo(ctx) }
            Text(
                tr("Время во всех трёх складывается, после 5 минут перерыва счёт начинается заново. Что ты открываешь, знает только твой телефон.", "Time in all three adds up and starts over after a 5 minute break. What you open stays on your phone."),
                style = MaterialTheme.typography.bodySmall,
            )
            if (BuildConfig.TEST_BUILD && log.isNotEmpty()) {
                Text(tr("Дневник ворона (только в пробной сборке)", "Crow's diary (test build only)"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                Text(log.takeLast(15).reversed().joinToString("\n"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** [given] null — телефон не говорит, дано ли это, поэтому просто кнопка. */
@Composable
private fun Permission(name: String, given: Boolean?, onOpen: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        if (given == true) Text("✓", style = MaterialTheme.typography.titleMedium, color = Pal.Green)
        else Chip(tr("Открыть", "Open"), Pal.Orange, onOpen)
    }
}

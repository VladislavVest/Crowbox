package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vladislavvest.crowbox.CrowApp

/**
 * Один раз, когда ИИ начал думать: просим разрешить Crowbox работать в фоне без ограничений батареи.
 * На Xiaomi без этого свёрнутое приложение выгружается из памяти, и работа ИИ прерывается.
 */
@Composable
fun BatteryHint() {
    val app = CrowApp.instance
    val ctx = LocalContext.current
    val ai by app.refiner.state.collectAsState()
    var asked by remember { mutableStateOf(app.prefs.batteryAsked) }
    if (asked || !ai.running || !needsHint(ctx)) return
    fun close() { app.prefs.batteryAsked = true; asked = true }
    AlertDialog(
        onDismissRequest = { close() },
        containerColor = Pal.Deep,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CrowPicture(Modifier.size(40.dp)); Spacer(Modifier.width(8.dp))
                Text(tr("Чтобы ворон не засыпал", "Keep the crow awake"), style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Text(
                tr("ИИ думает долго. Если свернуть Crowbox, телефон может его выгрузить, и работа прервётся ", "AI takes a while. If you minimize Crowbox, the phone may unload it and the work will stop ") +
                    tr("(потом ворон продолжит с того же места, но дольше).\n\n", "(the crow will pick up where it left off later, but it takes longer).\n\n") +
                    if (isXiaomi()) tr("Открой настройки → «Контроль активности» (или «Экономия энергии») → выбери «Нет ограничений».", "Open settings → «Battery saver» (or «Activity control») → choose «No restrictions».")
                    else tr("Открой настройки и разреши Crowbox работать в фоне без ограничений батареи.", "Open settings and let Crowbox run in the background without battery restrictions."),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = { TextButton(onClick = { close(); openBatterySettings(ctx) }) { Text(tr("Открыть настройки", "Open settings"), color = Pal.Amber) } },
        dismissButton = { TextButton(onClick = { close() }) { Text(tr("Не сейчас", "Not now"), color = Pal.Soft) } },
    )
}

private fun isXiaomi() = Build.MANUFACTURER.lowercase().let { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }

private fun needsHint(ctx: Context): Boolean {
    // на Xiaomi своя экономия батареи, Android о ней не знает — спрашиваем всегда (один раз)
    if (isXiaomi()) return true
    val pm = ctx.getSystemService(PowerManager::class.java) ?: return false
    return !pm.isIgnoringBatteryOptimizations(ctx.packageName)
}

/** Экран настроек батареи: сначала свой у Xiaomi, иначе карточка приложения. */
fun openBatterySettings(ctx: Context) {
    val pkg = ctx.packageName
    val tries = buildList {
        if (isXiaomi()) {
            add(Intent().setComponent(ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"))
                .putExtra("package_name", pkg).putExtra("package_label", "Crowbox"))
        }
        add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
    for (i in tries) {
        if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)) return
    }
}

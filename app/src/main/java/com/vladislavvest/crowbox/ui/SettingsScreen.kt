package com.vladislavvest.crowbox.ui

import com.vladislavvest.crowbox.tr

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.ai.ModelManager
import com.vladislavvest.crowbox.update.Updater
import java.util.Locale
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.rememberCoroutineScope
import com.vladislavvest.crowbox.scan.Access
import com.vladislavvest.crowbox.scan.Bucket
import com.vladislavvest.crowbox.scan.ScreenshotSource
import kotlinx.coroutines.withContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
@OptIn(ExperimentalLayoutApi::class)
/** [start] — сразу открыть этот раздел (с главного), тогда «назад» возвращает на главный. */
fun SettingsScreen(onBack: () -> Unit, openHelp: () -> Unit = {}, start: String? = null) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    val model by app.models.state.collectAsState()
    val upd by app.updater.state.collectAsState()
    var useAi by remember { mutableStateOf(app.prefs.useAi) }
    var supportSoon by remember { mutableStateOf(false) }
    var sound by remember { mutableStateOf(app.prefs.sound) }
    var volume by remember { mutableStateOf(app.prefs.soundVolume) }
    var eventSounds by remember { mutableStateOf(app.prefs.eventSounds) }
    var autoScan by remember { mutableStateOf(app.prefs.autoScan) }
    var weekly by remember { mutableStateOf(app.prefs.weeklyReminder) }
    var bgScan by remember { mutableStateOf(app.prefs.bgScan) }
    val wallpaper by app.wallpaper.collectAsState()
    val wallPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) app.scope.launch(Dispatchers.IO) {
            runCatching {
                ctx.contentResolver.openInputStream(uri)!!.use { inp -> app.wallpaperFile.outputStream().use { inp.copyTo(it) } }
                val stamp = System.currentTimeMillis()
                app.prefs.wallpaperStamp = stamp
                app.wallpaper.value = stamp
            }
        }
    }

    fun open(url: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    // Меню — короткий список разделов, каждый раздел открывается своим экраном
    var section by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(start) }
    androidx.activity.compose.BackHandler(enabled = section != null && start == null) { section = null }
    val sections = menuSections()

    ForestBackground(dim = 0.75f) {
        Column(Modifier.fillMaxSize()) {
            TopBar(sections.firstOrNull { it.first == section }?.second ?: tr("Меню", "Menu"), { if (section != null && start == null) section = null else onBack() }) {}
            ScrollColumn(
                Modifier.padding(horizontal = 16.dp).navigationBarsPadding(),
                outer = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (section == null) {
                    GlowButton(tr("❓  Как всё работает", "❓  How it all works"), Modifier.fillMaxWidth(), onClick = openHelp)
                    Panel(Modifier.fillMaxWidth()) {
                        sections.forEachIndexed { i, (key, title, hint) ->
                            if (i > 0) androidx.compose.material3.HorizontalDivider(color = Pal.PanelBorder.copy(alpha = 0.5f))
                            Row(
                                Modifier.fillMaxWidth().clickable { Sfx.pop(); section = key }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Ico(title.substringBefore(' '), 26.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(title.substringAfter(' '), style = MaterialTheme.typography.titleMedium)
                                    Text(hint, style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                                }
                                Text("›", style = MaterialTheme.typography.titleLarge, color = Pal.Amber)
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.clip(Corner)
                                .background(Pal.Ember)
                                .clickable { Sfx.pop(); if (CrowApp.SUPPORT_URL.isNotBlank()) { app.prefs.supportOpenedAt = System.currentTimeMillis(); open(CrowApp.SUPPORT_URL) } else supportSoon = true }
                                .padding(horizontal = 24.dp, vertical = 11.dp),
                        ) {
                            Text(tr("🧡 Поддержать автора", "🧡 Support the author"), style = MaterialTheme.typography.labelLarge, color = Pal.Text)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(tr("Crowbox бесплатный и без рекламы", "Crowbox is free and has no ads"), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                        Chip(tr("💬 Отзыв", "💬 Feedback"), Pal.Amber) { open(CrowApp.FEEDBACK_URL) }
                    }
                    Text(
                        "Crowbox ${app.updater.currentVersion} · Vestimo Studio · ✈️ @vestimo13",
                        style = MaterialTheme.typography.bodySmall, color = Pal.Muted,
                        modifier = Modifier.fillMaxWidth().clickable { open(CrowApp.TELEGRAM_URL) }.padding(vertical = 6.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Text(
                        tr("© 2026 Vestimo Studio. Все права защищены. Программу можно бесплатно скачивать и использовать. Копировать, изменять, продавать и распространять её без письменного разрешения автора нельзя.",
                            "© 2026 Vestimo Studio. All rights reserved. You may download and use this app for free. Copying, modifying, selling or distributing it without the author's written permission is not allowed."),
                        style = MaterialTheme.typography.labelSmall, color = Pal.Muted,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                // Язык и размер текста
                if (section == "lang") Panel(Modifier.fillMaxWidth()) {
                    val activity = ctx as? android.app.Activity
                    Text(tr("🌍 Язык и текст", "🌍 Language and text"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    var lang by remember { mutableStateOf(app.prefs.lang) }
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("system" to tr("Как в телефоне", "Phone language"), "ru" to "Русский", "en" to "English").forEach { (code, label) ->
                            Chip(label, if (lang == code) Pal.Orange else Pal.Muted) {
                                if (lang != code) {
                                    lang = code; app.prefs.lang = code
                                    com.vladislavvest.crowbox.L.apply(code)
                                    activity?.recreate()
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val scale by app.textScale.collectAsState()
                    Text(tr("Размер текста", "Text size"), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0.9f to tr("Мелкий", "Small"), 1f to tr("Обычный", "Normal"), 1.15f to tr("Крупный", "Large"), 1.3f to tr("Очень крупный", "Extra large")).forEach { (v, label) ->
                            Chip(label, if (kotlin.math.abs(scale - v) < 0.01f) Pal.Orange else Pal.Muted) {
                                app.prefs.textScale = v; app.textScale.value = v
                            }
                        }
                    }
                }
                // ИИ
                if (section == "ai") Panel(Modifier.fillMaxWidth()) {
                    Text(tr("🧠 ИИ на телефоне", "🧠 On-device AI"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("Скрины ворон разбирает сам, а ИИ потом перепроверяет за ним. Скачивать не обязательно, без ИИ просто больше ошибок с папками. ", "The crow sorts screenshots by himself, and the AI then double-checks him. You don't have to download it, there are just more wrong folders without it. ") +
                            tr("Бесплатно и без интернета, модель скачивается один раз (лучше по Wi-Fi).", "Free and offline, the model downloads once (better over Wi-Fi)."),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    var kind by remember { mutableStateOf(app.models.kind) }
                    val recommended = app.models.recommended
                    val loading = model as? ModelManager.State.Downloading
                    val getAi = rememberAiDownload()
                    ModelManager.Kind.entries.forEach { k ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        ) {
                            RadioButton(
                                selected = kind == k,
                                enabled = loading == null,
                                onClick = {
                                    Sfx.pop(); kind = k; app.models.kind = k
                                    app.prefs.aiCrashed = false
                                    if (k != ModelManager.Kind.SMART) { app.prefs.useAi = true; useAi = true }
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = Pal.Orange, unselectedColor = Pal.Muted),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    k.title + (if (k == recommended) tr("  ⭐ для твоего телефона", "  ⭐ for your phone") else "") +
                                        (if (app.models.isDownloaded(k)) tr("  ✓ скачан", "  ✓ downloaded") else ""),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(k.about, style = MaterialTheme.typography.bodySmall)
                                if (k != ModelManager.Kind.LIGHT && app.models.ramGb < k.needRamGb) {
                                    Text(
                                        tr("⚠️ На этом телефоне памяти впритык (%.1f ГБ). Может не поместиться: если ИИ упадёт, ворон сам его выключит, и можно вернуться к лёгкому", "⚠️ Memory is tight on this phone (%.1f GB). It may not fit: if the AI crashes, the crow will turn it off and you can go back to the light one").format(app.models.ramGb),
                                        style = MaterialTheme.typography.bodySmall, color = Pal.Red,
                                    )
                                }
                            }
                        }
                    }
                    if (loading != null) Text(tr("Другую модель можно выбрать, когда эта скачается или ты нажмёшь «Отменить».", "You can pick another model once this one is downloaded or canceled."), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                    if (app.prefs.aiCrashed) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("В прошлый раз ИИ не поместился в память телефона, поэтому я его выключил. Выбери «Лёгкий ИИ» в списке выше, он должен поместиться.", "Last time the AI didn't fit in the phone's memory, so I turned it off. Choose «Light AI» in the list above, it should fit."),
                            style = MaterialTheme.typography.bodySmall, color = Pal.Red,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    when (val s = model) {
                        ModelManager.State.Missing -> GlowButton(tr("Скачать (${app.models.kind.approxMb} МБ)", "Download (${app.models.kind.approxMb} MB)")) { getAi(app.models.kind) {} }
                        is ModelManager.State.Downloading -> {
                            Text(aiLoading(s), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(progress = { s.percent / 100f }, Modifier.fillMaxWidth(), color = Pal.Orange, trackColor = Pal.Dusk)
                            Spacer(Modifier.height(8.dp))
                            if (s.waiting == ModelManager.Wait.WIFI) {
                                GhostButton(tr("Качать по мобильному", "Use mobile data"), Modifier.fillMaxWidth()) { app.models.downloadOverMobile() }
                                Spacer(Modifier.height(8.dp))
                            }
                            GhostButton(tr("Отменить", "Cancel"), Modifier.fillMaxWidth(), color = Pal.Muted) { app.models.cancelOrDelete() }
                        }
                        ModelManager.State.Ready -> {
                            Text(tr("✓ ${app.models.activeTitle} готов", "✓ ${app.models.activeTitle} ready"), style = MaterialTheme.typography.bodyMedium, color = Pal.Green)
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(tr("ИИ перепроверяет за вороном", "AI double-checks the crow"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Switch(
                                    checked = useAi,
                                    onCheckedChange = { useAi = it; app.prefs.useAi = it; if (it) app.prefs.aiCrashed = false },
                                    colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            var auto by remember { mutableStateOf(app.refiner.auto) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(tr("Включаться самому после новых скринов", "Start by itself after new screenshots"), style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        when {
                                            app.refiner.weakPhone -> tr("Карточки появляются мгновенно, а ИИ уточняет их следом в фоне. На этом телефоне лучше выключить и запускать кнопкой на главной.", "Cards appear instantly, and the AI refines them in the background. On this phone it's better to turn it off and run it from the home screen button.")
                                            app.refiner.fastMode -> tr("Карточки появляются мгновенно, а ИИ следом проверяет папку, название и описание. На этом телефоне это может быть до минуты на карточку, ход работы виден на главном.", "Cards appear instantly, and the AI then checks the folder, title and summary. On this phone it can take up to a minute per card, you can follow the progress on the home screen.")
                                            else -> tr("Карточки появляются мгновенно, а ИИ уточняет их следом в фоне.", "Cards appear instantly, and the AI refines them in the background.")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Switch(
                                    checked = auto,
                                    onCheckedChange = { auto = it; app.refiner.auto = it },
                                    colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            var gpu by remember { mutableStateOf(app.prefs.useGpu) }
                            val checkNow by app.refiner.check.collectAsState()
                            // после проверки галочка могла сняться сама — показываем как есть
                            androidx.compose.runtime.LaunchedEffect(checkNow.running) { gpu = app.prefs.useGpu }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(tr("⚡ Считать на видеочипе", "⚡ Use the GPU"), style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        tr("Попробуй: на многих телефонах ИИ так думает в 2–5 раз быстрее, а на слабых может выйти медленнее. Если не заработает, ворон сам вернётся к обычному режиму. Сравни время в «Проверить ИИ».",
                                            "Give it a try: on many phones the AI thinks 2–5 times faster, on slow ones it can be slower. If it doesn't work, the crow switches back by itself. Compare the time in «Test the AI»."),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Switch(
                                    checked = gpu,
                                    onCheckedChange = { gpu = it; app.prefs.useGpu = it; if (it) app.prefs.gpuFailed = "" },
                                    colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                                )
                            }
                            if (!gpu && app.prefs.gpuFailed.isNotBlank() && !checkNow.running) {
                                Text(
                                    tr("Видеочип не подошёл, ворон вернулся к обычному режиму: ", "The GPU didn't work, the crow went back to normal mode: ") + app.prefs.gpuFailed,
                                    style = MaterialTheme.typography.bodySmall, color = Pal.Red,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            val check by app.refiner.check.collectAsState()
                            if (check.running) {
                                ThinkingBar(check.text)
                            } else {
                                GhostButton(tr("🩺 Проверить ИИ", "🩺 Test the AI"), Modifier.fillMaxWidth()) { app.refiner.selfTest() }
                                if (check.text.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        check.text, style = MaterialTheme.typography.bodySmall,
                                        color = when (check.ok) { true -> Pal.Green; false -> Pal.Red; else -> Pal.Muted },
                                    )
                                }
                                if (check.busy) {
                                    Spacer(Modifier.height(6.dp))
                                    GhostButton(tr("⏹ Остановить работу ИИ", "⏹ Stop AI work"), Modifier.fillMaxWidth(), color = Pal.Red) {
                                        app.refiner.stop(); app.refiner.clearCheck()
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                val ctx = androidx.compose.ui.platform.LocalContext.current
                                GhostButton(tr("🔋 Разрешить ИИ работать в фоне", "🔋 Let the AI work in the background"), Modifier.fillMaxWidth(), color = Pal.Muted) { openBatterySettings(ctx) }
                            }
                            Spacer(Modifier.height(8.dp))
                            GhostButton(tr("Удалить модель (освободить место)", "Delete the model (free up space)"), color = Pal.Muted) { app.models.cancelOrDelete() }
                        }
                        is ModelManager.State.Failed -> {
                            Text(s.message, style = MaterialTheme.typography.bodyMedium, color = Pal.Red)
                            Spacer(Modifier.height(8.dp))
                            GlowButton(tr("Попробовать ещё раз", "Try again")) { getAi(app.models.kind) {} }
                        }
                    }
                }

                // Для продвинутых (свёрнуто, в самом низу раздела ИИ)
                if (section == "ai") Panel(Modifier.fillMaxWidth()) {
                    var open by remember { mutableStateOf(false) }
                    Row(
                        Modifier.fillMaxWidth().clickable { open = !open },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tr("🛠 Для продвинутых", "🛠 Advanced"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(if (open) "▲" else "▼", color = Pal.Muted)
                    }
                    if (open) AdvancedAi()
                }

                // Вид и звук
                if (section == "look") Panel(Modifier.fillMaxWidth()) {
                    Text(tr("🎨 Вид и звук", "🎨 Look and sound"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    // одна кнопка туда и обратно; выбранная тема нового стиля запоминается
                    GhostButton(if (Pal.old) tr("🎨  Включить новый стиль", "🎨  Use the new style") else tr("🎨  Вернуть старый стиль", "🎨  Bring back the old style"), Modifier.fillMaxWidth()) {
                        app.prefs.oldStyle = !Pal.old
                        Pal.look = Look.of(app.prefs.shownLook)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(tr("Меняется только вид. Карточки, ворон и всё, что он умеет, остаются.", "Only the look changes. Your cards, the crow and everything it can do stay."), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    if (!Pal.old) Text(tr("Тема", "Theme"), style = MaterialTheme.typography.bodyMedium)
                    if (!Pal.old) Spacer(Modifier.height(6.dp))
                    if (!Pal.old) Look.themes.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { l ->
                                val sel = l == Pal.look
                                Column(
                                    Modifier.weight(1f).clip(Corner)
                                        .background(if (sel) Pal.Orange else Pal.Dusk)
                                        .clickable { app.prefs.look = l.key; Pal.look = l; Sfx.pop() }
                                        .padding(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    LookPreview(l, Modifier.fillMaxWidth().height(84.dp))
                                    Text(l.title, style = MaterialTheme.typography.labelSmall, color = if (sel) Pal.Night else Pal.Text, modifier = Modifier.padding(vertical = 4.dp))
                                }
                            }
                        }
                    }
                    if (wallpaper > 0 && !Pal.old) Text(tr("У тебя свои обои, поэтому лес не виден, меняются только цвета.", "You have your own wallpaper, so the forest is hidden and only colors change."), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("Звук «пузырика» при нажатиях", "Bubble sound on taps"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("Тихий и короткий", "Quiet and short"), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = sound,
                            onCheckedChange = { sound = it; app.prefs.sound = it; Sfx.pop() },
                            colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                        )
                    }
                    if (sound) {
                        Spacer(Modifier.height(8.dp))
                        Text(tr("Громкость: ${(volume * 100).toInt()}%", "Volume: ${(volume * 100).toInt()}%"), style = MaterialTheme.typography.bodySmall)
                        androidx.compose.material3.Slider(
                            value = volume,
                            onValueChange = { volume = it; app.prefs.soundVolume = it },
                            onValueChangeFinished = { Sfx.pop() },
                            valueRange = 0.02f..0.6f,
                            colors = androidx.compose.material3.SliderDefaults.colors(
                                thumbColor = Pal.Orange, activeTrackColor = Pal.Orange, inactiveTrackColor = Pal.Dusk,
                            ),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(tr("«Карр» и «дзынь»", "«Caw» and «ding»"), style = MaterialTheme.typography.bodyMedium)
                                Text(tr("Ворон каркает, когда закончил разбор, и звенит, когда отмечаешь «Готово»", "The crow caws when it finishes sorting and dings when you mark «Done»"), style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = eventSounds,
                                onCheckedChange = { eventSounds = it; app.prefs.eventSounds = it; if (it) Sfx.ding() },
                                colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(tr("Твой ворон", "Your crow"), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    val skin by app.crowSkin.collectAsState()
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        CrowSkins.all.forEach { (key, name) ->
                            val sel = key == skin
                            Column(
                                Modifier.weight(1f)
                                    .clip(Corner)
                                    .background(if (sel) Pal.Teal else Pal.Dusk)
                                    .clickable { app.prefs.crowSkin = key; app.crowSkin.value = key; Sfx.cawTap() }
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                CrowPicture(Modifier.size(60.dp), skin = key)
                                // длинное «Новогодний» уменьшается, а не обрезается
                                androidx.compose.foundation.text.BasicText(
                                    name,
                                    style = MaterialTheme.typography.labelSmall.copy(color = Pal.Text),
                                    maxLines = 1,
                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = MaterialTheme.typography.labelSmall.fontSize),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    val snowOn by app.snow.collectAsState()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("❄️ Снег", "❄️ Snow"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("Падает снег на фоне. На слабом телефоне снежинок меньше", "Snow falls in the background. Fewer flakes on a slow phone"), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = snowOn,
                            onCheckedChange = { app.prefs.snow = it; app.snow.value = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    var talk by remember { mutableStateOf(app.prefs.crowTalk) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("💬 Ворон болтает", "💬 Chatty crow"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("Иногда говорит на главном смешную мудрость", "Now and then says a funny bit of wisdom on the main screen"), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = talk,
                            onCheckedChange = { app.prefs.crowTalk = it; talk = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    var signature by remember { mutableStateOf(app.prefs.shareSignature) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("Подпись «Сохранено в Crowbox»", "«Saved in Crowbox» signature"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("Когда делишься карточкой, внизу короткая строка со ссылкой на Crowbox", "When you share a card, a short line with a link to Crowbox goes at the bottom"), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = signature,
                            onCheckedChange = { signature = it; app.prefs.shareSignature = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    var reorderOpen by remember { mutableStateOf(false) }
                    GhostButton(tr("↕️  Порядок папок", "↕️  Folder order"), Modifier.fillMaxWidth()) { reorderOpen = true }
                    if (reorderOpen) FoldersManager(onDismiss = { reorderOpen = false })
                    Spacer(Modifier.height(12.dp))
                    Text(tr("Обои: ${if (wallpaper > 0) "твоя картинка" else "ночной лес"}", "Wallpaper: ${if (wallpaper > 0) "your picture" else "night forest"}"), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GhostButton(tr("🖼  Выбрать свои", "🖼  Choose my own"), Modifier.weight(1f)) {
                            wallPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        if (wallpaper > 0) {
                            GhostButton(tr("🌲  Вернуть лес", "🌲  Back to the forest"), Modifier.weight(1f), color = Pal.Muted) {
                                app.wallpaperFile.delete()
                                app.prefs.wallpaperStamp = 0L
                                app.wallpaper.value = 0L
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    val bgDim by app.bgDim.collectAsState()
                    Text(tr("Затемнение фона: ${(bgDim * 100).toInt()}%", "Background dimming: ${(bgDim * 100).toInt()}%"), style = MaterialTheme.typography.bodySmall)
                    androidx.compose.material3.Slider(
                        value = bgDim,
                        onValueChange = { app.bgDim.value = it; app.prefs.bgDim = it },
                        valueRange = 0.5f..1.5f,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = Pal.Orange, activeTrackColor = Pal.Orange, inactiveTrackColor = Pal.Dusk,
                        ),
                    )
                    Text(
                        tr("Темнее — текст читается лучше на светлой картинке. 100% — как задумано.", "Darker makes text easier to read on a light picture. 100% is the default."),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                // Скриншоты: когда смотреть и какие папки
                if (section == "shots") Panel(Modifier.fillMaxWidth()) {
                    Text(tr("⏱ Когда разбирать", "⏱ When to sort"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("Проверять скрины при открытии", "Check screenshots on open"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("Не надо жать кнопку: ворон сам посмотрит, что нового", "No need to tap the button: the crow checks what's new by itself"), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = autoScan,
                            onCheckedChange = { autoScan = it; app.prefs.autoScan = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("Разбирать новые скрины в фоне", "Sort new screenshots in the background"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("Раз в день, когда телефон заряжается. Заходишь, а всё уже разложено", "Once a day while the phone is charging. You open the app and everything is already sorted"), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = bgScan,
                            onCheckedChange = {
                                bgScan = it
                                app.prefs.bgScan = it
                                runCatching { com.vladislavvest.crowbox.notify.BgScan.schedule(app) }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(tr("Пересмотреть заново за неделю, месяц или всё время можно на главном экране, кнопка «За период».", "To re-sort for a week, a month or all time, tap «By period» on the home screen."), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                }
                if (section == "shots" && com.vladislavvest.crowbox.scan.DocFolders.supported) Panel(Modifier.fillMaxWidth()) {
                    val docsOn by app.scanner.docsOn.collectAsState()
                    var askDocs by remember { mutableStateOf(false) }
                    DocsSetup(askDocs) { askDocs = false }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("📄 PDF, Word и Excel", "📄 PDF, Word and Excel"), style = MaterialTheme.typography.titleMedium)
                            Text(tr("Сам нахожу новые документы и раскладываю, как скрины", "I find new documents and sort them like screenshots"), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = docsOn,
                            onCheckedChange = { if (it) askDocs = true else app.scanner.setDocsOn(false) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                        )
                    }
                    if (docsOn) {
                        Spacer(Modifier.height(12.dp))
                        DocPlaces()
                        Spacer(Modifier.height(8.dp))
                        GhostButton(tr("📄  Разобрать старые документы", "📄  Sort older documents"), Modifier.fillMaxWidth(), color = Pal.Muted) { askDocs = true }
                    }
                }
                if (section == "shots") ScreenshotsPanel(dataPart = false, showFolders = start != null)

                // Напоминания
                if (section == "remind") Panel(Modifier.fillMaxWidth()) {
                    Text(tr("🔔 Напоминания", "🔔 Reminders"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(tr("Напоминать раз в неделю", "Weekly reminder"), style = MaterialTheme.typography.bodyMedium)
                            Text(tr("Например: «Фильмы: в планах 3»", "For example: «Movies: 3 to do»"), style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = weekly,
                            onCheckedChange = {
                                weekly = it
                                app.prefs.weeklyReminder = it
                                com.vladislavvest.crowbox.notify.Reminder.schedule(app)
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = Pal.Orange, checkedThumbColor = Pal.Night),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(tr("Напомнить про одну карточку: открой её и нажми строчку «Напомню». Сроки (промокоды, билеты) ворон ставит сам.", "To be reminded about one card: open it and tap «Reminder». Deadlines (promo codes, tickets) the crow sets by itself."), style = MaterialTheme.typography.bodySmall, color = Pal.Muted)
                }

                // Секретные папки и данные
                if (section == "data") {
                    Panel(Modifier.fillMaxWidth()) {
                        Text(tr("🔒 Секретные папки", "🔒 Secret folders"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        val lockedNow by app.lockedCats.collectAsState()
                        Text(
                            tr("Чтобы спрятать папку под пароль, открой её и нажми замок 🔓 вверху. Пароль один на все секретные папки.", "To hide a folder behind a password, open it and tap the lock 🔓 at the top. One password for all secret folders.") +
                                if (lockedNow.isEmpty()) tr("\nСейчас секретных папок нет.", "\nNo secret folders yet.")
                                else tr("\nСейчас под паролем: ", "\nLocked now: ") + lockedNow.joinToString(", ") { app.catOf(it).let { c -> "${c.emoji} ${c.title}" } },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    ScreenshotsPanel(dataPart = true)
                    Panel(Modifier.fillMaxWidth()) {
                        Text(tr("🛡 Твои данные", "🛡 Your data"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(tr("Скрины и карточки никуда не отправляются, всё остаётся на телефоне.", "Screenshots and cards are never sent anywhere, everything stays on the phone."), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        GhostButton(tr("🔒  Политика конфиденциальности", "🔒  Privacy policy"), Modifier.fillMaxWidth(), color = Pal.Muted) { open(CrowApp.PRIVACY_URL) }
                    }
                }

                // Обновления
                if (section == "updates") Panel(Modifier.fillMaxWidth()) {
                    Text(tr("🔄 Обновления", "🔄 Updates"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    if (!com.vladislavvest.crowbox.BuildConfig.SELF_UPDATE) {
                        Text(tr("Сейчас установлена версия ${app.updater.currentVersion}. Новые версии приходят через RuStore.", "Installed version: ${app.updater.currentVersion}. New versions come through RuStore."), style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        GhostButton(tr("Открыть Crowbox в RuStore", "Open Crowbox in RuStore")) { open(CrowApp.RUSTORE_URL) }
                    } else {
                    Text(tr("Сейчас установлена версия ${app.updater.currentVersion}. Приложение само проверяет новые версии на GitHub при запуске.", "Installed version: ${app.updater.currentVersion}. The app checks GitHub for new versions on launch."), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    when (val s = upd) {
                        Updater.State.Checking -> Text(tr("Проверяю…", "Checking…"), style = MaterialTheme.typography.bodyMedium)
                        is Updater.State.Preparing -> Text(tr("Версия ${s.version} ещё собирается на GitHub. Загляни через 5–10 минут.", "Version ${s.version} is still building on GitHub. Check back in 5–10 minutes."), style = MaterialTheme.typography.bodyMedium, color = Pal.Gold)
                        Updater.State.UpToDate -> Text(tr("✓ У тебя последняя версия", "✓ You have the latest version"), style = MaterialTheme.typography.bodyMedium, color = Pal.Green)
                        is Updater.State.Available -> GlowButton(tr("Обновить до ${s.version}", "Update to ${s.version}")) { app.updater.download(s) }
                        is Updater.State.Downloading -> {
                            Text(if (s.offline) offlineText() else tr("Скачиваю ${s.version}: ${s.percent}%", "Downloading ${s.version}: ${s.percent}%"), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(progress = { s.percent / 100f }, Modifier.fillMaxWidth(), color = Pal.Orange, trackColor = Pal.Dusk)
                            Spacer(Modifier.height(8.dp))
                            GhostButton(tr("Отменить", "Cancel"), Modifier.fillMaxWidth(), color = Pal.Muted) { app.updater.cancel() }
                        }
                        is Updater.State.Downloaded -> GlowButton(tr("Установить ${s.version}", "Install ${s.version}")) { app.updater.install(s.file) }
                        is Updater.State.Error -> Text(s.message, style = MaterialTheme.typography.bodyMedium, color = Pal.Red)
                        Updater.State.Idle -> {}
                    }
                    if (upd !is Updater.State.Downloading && upd !is Updater.State.Available && upd !is Updater.State.Downloaded) {
                        Spacer(Modifier.height(8.dp))
                        if (upd is Updater.State.Error) GhostButton(tr("Повторить", "Retry")) { app.updater.retry() }
                        else GhostButton(tr("Проверить обновления", "Check for updates")) { app.updater.check() }
                    }
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (supportSoon) {
        AlertDialog(
            onDismissRequest = { supportSoon = false },
            title = { Text(tr("Скоро", "Coming soon"), style = MaterialTheme.typography.titleMedium) },
            text = { Text(tr("Ссылка для поддержки появится в одном из ближайших обновлений. Спасибо! 🧡", "A support link will appear in one of the next updates. Thank you! 🧡"), style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { supportSoon = false }) { Text(tr("Ок", "OK"), color = Pal.Amber) } },
            containerColor = Pal.Deep,
        )
    }
}

/** Всплывающее окно «Доступно обновление», как в Pumpky. */
@Composable
fun UpdateDialog() {
    val app = CrowApp.instance
    val s by app.updater.state.collectAsState()
    when (val st = s) {
        is Updater.State.Available -> {
            if (System.currentTimeMillis() < app.prefs.updateRemindAt) return
            val notes = remember(st.notes) { Updater.fullNotes(st.notes) }
            AlertDialog(
                onDismissRequest = { },
                title = { Row(verticalAlignment = Alignment.CenterVertically) { CrowPicture(Modifier.size(40.dp)); Spacer(Modifier.width(8.dp)); Text(tr("Вышел Crowbox ${st.version}", "Crowbox ${st.version} is out"), style = MaterialTheme.typography.titleMedium) } },
                text = {
                    ScrollColumn(outer = Modifier, fill = false) {
                        if (notes.isNotBlank()) {
                            Text(tr("Что нового:", "What's new:"), style = MaterialTheme.typography.labelMedium, color = Pal.Amber)
                            Spacer(Modifier.height(4.dp))
                            Text(notes, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(10.dp))
                        }
                        Text(tr("Ворон сам скачает обновление, тебе останется нажать «Установить». Карточки и настройки сохранятся.", "The crow will download the update, you just tap «Install». Cards and settings are kept."), style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { app.updater.fromPrompt = true; app.updater.download(st) }) { Text(tr("Обновить", "Update"), color = Pal.Orange) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        app.prefs.updateRemindAt = System.currentTimeMillis() + 24L * 3_600_000
                        app.updater.dismiss()
                    }) { Text(tr("Позже", "Later"), color = Pal.Soft) }
                },
                containerColor = Pal.Deep,
            )
        }
        is Updater.State.Downloading -> if (app.updater.fromPrompt) AlertDialog(
            onDismissRequest = { },
            title = { Text(tr("Скачиваю Crowbox ${st.version}…", "Downloading Crowbox ${st.version}…"), style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { st.percent / 100f }, modifier = Modifier.fillMaxWidth(), color = Pal.Orange, trackColor = Pal.Dusk,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(if (st.offline) offlineText() else "${st.percent}%", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st.offline) GhostButton(tr("Повторить", "Retry"), Modifier.fillMaxWidth()) { app.updater.retry() }
                    GhostButton(tr("Отмена", "Cancel"), Modifier.fillMaxWidth(), color = Pal.Soft) { app.updater.cancel() }
                }
            },
            containerColor = Pal.Deep,
        )
        is Updater.State.Downloaded -> if (app.updater.fromPrompt) AlertDialog(
            onDismissRequest = { },
            title = { Text(tr("Обновление скачано ✓", "Update downloaded ✓"), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    tr("Нажми «Установить». Если телефон попросит разрешение «Установка неизвестных приложений», включи его для Crowbox, вернись сюда и нажми «Установить» ещё раз.", "Tap «Install». If the phone asks for «Install unknown apps», allow it for Crowbox, come back and tap «Install» again."),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton(onClick = { app.updater.install(st.file) }) { Text(tr("Установить", "Install"), color = Pal.Orange) } },
            dismissButton = { TextButton(onClick = { app.updater.fromPrompt = false; app.updater.dismiss() }) { Text(tr("Позже", "Later"), color = Pal.Soft) } },
            containerColor = Pal.Deep,
        )
        is Updater.State.Error -> if (app.updater.fromPrompt) AlertDialog(
            onDismissRequest = { app.updater.fromPrompt = false; app.updater.dismiss() },
            title = { Text(tr("Не получилось обновиться", "Update failed"), style = MaterialTheme.typography.titleMedium) },
            text = { Text(st.message, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { app.updater.retry() }) { Text(tr("Повторить", "Retry"), color = Pal.Orange) } },
            dismissButton = { TextButton(onClick = { app.updater.fromPrompt = false; app.updater.dismiss() }) { Text(tr("Закрыть", "Close"), color = Pal.Soft) } },
            containerColor = Pal.Deep,
        )
        else -> {}
    }
}


private fun offlineText() = tr("Нет интернета. Как только появится, скачаю дальше.", "No internet. I'll go on as soon as it's back.")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScreenshotsPanel(dataPart: Boolean, showFolders: Boolean = false) {
    val ctx = LocalContext.current
    val app = CrowApp.instance
    var dups by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var askReset by remember { mutableStateOf(false) }
    var resetDone by remember { mutableStateOf<String?>(null) }
    if (askReset) {
        AlertDialog(
            onDismissRequest = { askReset = false },
            containerColor = Pal.Deep,
            title = { Text(tr("Удалить все карточки?", "Delete all cards?"), style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    tr("Все карточки удалятся, а ворон забудет, какие скрины уже видел. Сами скриншоты в галерее и твои папки останутся. ", "All cards will be deleted and the crow will forget which screenshots it has seen. Screenshots in the gallery and your folders stay. ") +
                        tr("Потом на главном экране нажми «За период» и выбери, какие скрины пересмотреть.", "Then pick a period on the home screen to re-sort screenshots."),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askReset = false
                    app.refiner.stop()
                    app.scanner.cancel()
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            app.db.cards().deleteAllCards()
                            app.db.cards().forgetProcessed()
                        }
                        resetDone = tr("✓ Всё очищено. Выбери период на главном", "✓ All cleared. Pick a period on the home screen")
                    }
                }) { Text(tr("Удалить всё", "Delete all"), color = Pal.Red) }
            },
            dismissButton = { TextButton(onClick = { askReset = false }) { Text(tr("Отмена", "Cancel"), color = Pal.Soft) } },
        )
    }
    var buckets by remember { mutableStateOf<List<Bucket>?>(null) }
    var chosen by remember { mutableStateOf(app.prefs.screenshotBuckets) }

    if (dataPart) {
        Panel(Modifier.fillMaxWidth()) {
            Text(tr("🧽 Начать с чистого листа", "🧽 Start from scratch"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(tr("Удалит все карточки, и ворон разберёт скрины заново. Сами скриншоты останутся в галерее.", "Deletes all cards so the crow sorts screenshots again. The screenshots stay in the gallery."), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            GhostButton(resetDone ?: tr("🔄  Начать с чистого листа", "🔄  Start from scratch"), color = Pal.Muted) { askReset = true }
        }
        return
    }
    Panel(Modifier.fillMaxWidth()) {
        Text(tr("📷 Скриншоты", "📷 Screenshots"), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            tr("Повторы: если на новом скрине тот же текст, что у карточки, которая уже есть, ", "Duplicates: if a new screenshot has the same text as an existing card, ") +
                tr("новую карточку я не создаю. Другая сумма, код или дата: это уже другая карточка. Удалённые карточки при обычной проверке не возвращаются, ", "I don't create a new card. A different amount, code or date means a different card. Deleted cards don't come back with a normal check, ") +
                tr("а кнопка «За период» на главном экране вернёт их.", "but «By period» on the home screen will bring them back."),
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(6.dp))
        Spacer(Modifier.height(10.dp))
        GhostButton(tr("🔁  Найти повторы среди карточек", "🔁  Find duplicate cards")) { dups = true }
        if (dups) DuplicatesDialog(onDismiss = { dups = false })

        Spacer(Modifier.height(14.dp))
        Text(tr("Папки со скринами", "Screenshot folders"), style = MaterialTheme.typography.bodyMedium)
        Text(
            if (chosen.isEmpty()) tr("Сейчас: ищу сам (папки и файлы со словом «Screenshot»)", "Now: searching by myself (folders and files named «Screenshot»)") else tr("Сейчас: ${chosen.joinToString(", ")}", "Now: ${chosen.joinToString(", ")}"),
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        if (buckets == null) {
            fun load() {
                if (ScreenshotSource.access(ctx) == Access.NONE) {
                    buckets = emptyList()
                } else scope.launch {
                    buckets = withContext(Dispatchers.IO) { runCatching { ScreenshotSource.buckets(ctx) }.getOrDefault(emptyList()) }
                }
            }
            if (showFolders) androidx.compose.runtime.LaunchedEffect(Unit) { load() }
            GhostButton(tr("Показать папки на телефоне", "Show folders on the phone")) { load() }
        } else {
            val list = buckets.orEmpty()
            if (list.isEmpty()) {
                Text(tr("Не вижу ни одной папки. Сначала нажми «Проверить новые скрины» и разреши доступ к фото.", "I don't see any folders. First tap «Check new screenshots» and allow photo access."), style = MaterialTheme.typography.bodySmall, color = Pal.Gold)
            }
            list.forEach { b ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Checkbox(
                        checked = b.name in chosen,
                        onCheckedChange = { on ->
                            Sfx.pop()
                            chosen = if (on) chosen + b.name else chosen - b.name
                            app.prefs.screenshotBuckets = chosen
                        },
                        colors = CheckboxDefaults.colors(checkedColor = Pal.Orange, checkmarkColor = Pal.Night, uncheckedColor = Pal.Muted),
                    )
                    Text(
                        "${b.name} (${b.count})" + if (b.looksLikeScreens) "  📷" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (chosen.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                GhostButton(tr("Искать автоматически", "Search automatically"), color = Pal.Muted) {
                    chosen = emptySet()
                    app.prefs.screenshotBuckets = emptySet()
                }
            }
        }
    }
}


/** Разделы меню: ключ, название, подсказка. */
@Composable
private fun menuSections(): List<Triple<String, String, String>> = listOf(
    Triple("ai", tr("🧠 ИИ", "🧠 AI"), tr("Модель, проверка, видеочип, для продвинутых", "Model, test, GPU, advanced")),
    Triple("shots", tr("📸 Скриншоты", "📸 Screenshots"), tr("Папки, PDF и Word, разбор раз в день, повторы", "Folders, PDF and Word, daily sorting, duplicates")),
    Triple("look", tr("🎨 Вид и звук", "🎨 Look and sound"), tr("Темы, ворон, снег, обои, звуки", "Themes, crow, snow, wallpaper, sounds")),
    Triple("lang", tr("🌐 Язык и текст", "🌐 Language and text"), tr("Русский или английский, размер текста", "Russian or English, text size")),
    Triple("remind", tr("🔔 Напоминания", "🔔 Reminders"), tr("Раз в неделю о том, что в планах", "Weekly about your to-dos")),
    Triple("data", tr("🔒 Секретные папки и данные", "🔒 Secret folders and data"), tr("Пароль, начать с чистого листа", "Password, start from scratch")),
    Triple("updates", tr("🔄 Обновления", "🔄 Updates"), tr("Версия ${CrowApp.instance.updater.currentVersion}", "Version ${CrowApp.instance.updater.currentVersion}")),
)

/** «Для продвинутых»: тонкая настройка ИИ и своя модель из файла. */
@Composable
private fun AdvancedAi() {
    val app = CrowApp.instance
    val ctx = LocalContext.current
    var temp by remember { mutableStateOf(app.prefs.aiTemp) }
    var topK by remember { mutableStateOf(app.prefs.aiTopK.toFloat()) }
    var tokens by remember { mutableStateOf(app.prefs.aiMaxTokens.toFloat()) }
    val sliderColors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Pal.Orange, activeTrackColor = Pal.Orange, inactiveTrackColor = Pal.Dusk)
    Spacer(Modifier.height(6.dp))
    Text(
        tr("Влияет на разбор карточек и «Поправить ИИ». Если стало хуже, нажми «Сбросить».",
            "Affects card sorting and «Fix with AI». If it gets worse, tap «Reset»."),
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(10.dp))
    Text(tr("Фантазия (temperature): %.2f", "Creativity (temperature): %.2f").format(temp), style = MaterialTheme.typography.bodyMedium)
    androidx.compose.material3.Slider(value = temp, onValueChange = { temp = (it * 20).toInt() / 20f; app.prefs.aiTemp = temp }, valueRange = 0f..1f, colors = sliderColors)
    Text(tr("0 — отвечает всегда одинаково и точнее. Больше — разнообразнее, но чаще ошибается.", "0 — always the same and more precise. Higher — more varied, but more mistakes."), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
    Text(tr("Выбор слов (top-k): ${topK.toInt()}", "Word choice (top-k): ${topK.toInt()}"), style = MaterialTheme.typography.bodyMedium)
    androidx.compose.material3.Slider(value = topK, onValueChange = { topK = it; app.prefs.aiTopK = it.toInt() }, valueRange = 1f..40f, colors = sliderColors)
    Text(tr("1 — всегда самое вероятное слово, тогда фантазия не действует. Больше — из скольких слов выбирать.", "1 — always the most likely word, then creativity has no effect. Higher — how many words to choose from."), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(10.dp))
    Text(tr("Длина ответа: ${tokens.toInt()} токенов", "Answer length: ${tokens.toInt()} tokens"), style = MaterialTheme.typography.bodyMedium)
    androidx.compose.material3.Slider(value = tokens, onValueChange = { tokens = it; app.prefs.aiMaxTokens = it.toInt() }, valueRange = 120f..400f, colors = sliderColors)
    Text(tr("Меньше — быстрее, но ответ может оборваться. Больше — медленнее.", "Lower is faster but the answer may get cut. Higher is slower."), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(8.dp))
    GhostButton(tr("↺ Сбросить по умолчанию", "↺ Reset to defaults"), Modifier.fillMaxWidth(), color = Pal.Muted) {
        app.prefs.resetAiTuning()
        temp = app.prefs.aiTemp; topK = app.prefs.aiTopK.toFloat(); tokens = app.prefs.aiMaxTokens.toFloat()
    }

    Spacer(Modifier.height(16.dp))
    Text(tr("📂 Своя модель", "📂 Custom model"), style = MaterialTheme.typography.bodyMedium)
    Text(
        tr("Любая модель в формате LiteRT-LM (файл .litertlm), например с Hugging Face (litert-community). Нужна память: файл модели плюс примерно столько же оперативки.",
            "Any model in LiteRT-LM format (a .litertlm file), e.g. from Hugging Face (litert-community). It needs memory: the file size plus about as much RAM."),
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(6.dp))
    val copying by app.models.customCopy.collectAsState()
    var note by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = runCatching {
            ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()
        note = null
        app.models.installCustom(uri, name) { err ->
            if (err != null) note = err
            else { note = tr("Модель скопирована, проверяю, запускается ли…", "Model copied, checking that it starts…"); app.refiner.selfTest() }
        }
    }
    when {
        copying != null -> ThinkingBar(copying!!)
        app.models.customActive -> {
            Text(tr("Сейчас работает: ", "Now running: ") + app.models.activeTitle, style = MaterialTheme.typography.bodySmall, color = Pal.Green)
            Spacer(Modifier.height(6.dp))
            GhostButton(tr("↩ Вернуть обычную модель", "↩ Back to the regular model"), Modifier.fillMaxWidth(), color = Pal.Muted) {
                app.models.removeCustom(); note = null
            }
        }
        else -> GhostButton(tr("📂 Выбрать файл модели", "📂 Choose a model file"), Modifier.fillMaxWidth()) { picker.launch(arrayOf("*/*")) }
    }
    note?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, style = MaterialTheme.typography.bodySmall, color = if (app.models.customActive) Pal.Muted else Pal.Red)
    }
    val check by app.refiner.check.collectAsState()
    if (app.models.customActive && check.text.isNotBlank() && note != null) {
        Spacer(Modifier.height(4.dp))
        if (check.running) ThinkingBar(check.text)
        else Text(check.text, style = MaterialTheme.typography.bodySmall, color = if (check.ok == true) Pal.Green else Pal.Red)
    }
}

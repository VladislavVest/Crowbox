package com.vladislavvest.crowbox.ui

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vladislavvest.crowbox.CrowApp
import com.vladislavvest.crowbox.scan.photoPermissions
import com.vladislavvest.crowbox.tr
import kotlinx.coroutines.launch

/**
 * Знакомство при первом запуске: 4 коротких экрана.
 * 1) что делает ворон, 2) что где нажимать, 3) доступ к фото, 4) бесплатный ИИ. Подробно — в Меню ☰ → «Как всё работает».
 */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val app = CrowApp.instance
    val ctx = LocalContext.current
    val pager = rememberPagerState { 4 }
    val scope = rememberCoroutineScope()
    fun granted() = photoPermissions().any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var hasAccess by remember { mutableStateOf(granted()) }
    var denied by remember { mutableStateOf(false) }
    fun next() = scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
    fun finish() { app.prefs.helpShown = true; markNewsSeen(); onDone() }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        hasAccess = res.values.any { it } || granted()
        denied = !hasAccess
        if (hasAccess) next()
    }
    val rec = app.models.recommended

    ForestBackground(dim = 0.75f) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            HorizontalPager(pager, Modifier.weight(1f)) { i ->
                ScrollColumn(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    when (i) {
                        0 -> CrowPicture(Modifier.size(130.dp))
                        1 -> Text("🪶", fontSize = 72.sp)
                        2 -> Text("📸", fontSize = 72.sp)
                        else -> Text("🧠", fontSize = 72.sp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        when (i) {
                            0 -> tr("Привет! Я ворон Crowbox", "Hi! I'm Crowbox the crow")
                            1 -> tr("Что где нажимать", "What to tap and where")
                            2 -> tr("Покажи мне скриншоты", "Show me your screenshots")
                            else -> tr("Бесплатный ИИ", "Free AI")
                        },
                        style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        Text(
                            when (i) {
                                0 -> tr("Делаешь скрин фильма, рецепта или реквизитов и забываешь? Я сам найду новые скриншоты, прочитаю текст и разложу по папкам: фильмы, книги, игры, покупки, реквизиты.\n\nВсё прямо на телефоне, скрины никуда не отправляются.",
                                    "Screenshot a movie, a recipe or bank details and forget about it? I find new screenshots, read the text and sort them into folders: movies, books, games, shopping, bank details.\n\nEverything stays on your phone, screenshots are never sent anywhere.")
                                1 -> tr("📸 «Проверить новые скрины» на главном: найду и разложу. При открытии проверяю сам.\n\n🗂 Папки плитками ниже: нажми, чтобы открыть, зажми и тащи, чтобы переставить.\n\n🪶 «Задания ворону»: повторы, уборка, что посмотреть вечером.\n\n🎨 Меню ☰ справа вверху: темы, ворон, звуки, ИИ. Там же «Как всё работает», если что-то забудешь.",
                                    "📸 «Check new screenshots» on the home screen: I find and sort them. When you open the app I check by myself.\n\n🗂 Folder tiles below: tap to open, hold and drag to move.\n\n🪶 «Crow tasks»: duplicates, clean up, what to watch tonight.\n\n🎨 Menu ☰ at the top right: themes, crow, sounds, AI. «How it all works» is there too if you forget something.")
                                2 -> tr("Чтобы найти скрины, мне нужен доступ к фото. Если телефон спросит, выбери «Разрешить все», а не «выбранные»: иначе я не увижу новые скрины.",
                                    "To find screenshots I need access to photos. If the phone asks, choose «Allow all», not «selected»: otherwise I won't see new screenshots.")
                                else -> tr("Скрины я разбираю сам, быстро, по словам на них. ИИ потом перепроверяет за мной и поправляет папки, если я ошибся.\n\nСкачивать не обязательно, можно и позже. Если скачаешь, дальше он включается сам. Бесплатный, работает без интернета, около ${rec.approxMb} МБ, лучше по Wi‑Fi. Модель я подобрал под твой телефон.",
                                    "I sort screenshots by myself, fast, by the words on them. The AI then double-checks me and fixes the folder if I got it wrong.\n\nYou don't have to download it, or you can do it later. Once downloaded, it starts by itself. It's free and works offline, about ${rec.approxMb} MB, better over Wi‑Fi. I picked the model for your phone.")
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    if (i == 2 && hasAccess) {
                        Spacer(Modifier.height(10.dp))
                        Text(tr("✓ Доступ есть", "✓ Access granted"), color = Pal.Green, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (i == 2 && denied) {
                        Spacer(Modifier.height(10.dp))
                        Text(tr("Без доступа я не вижу скрины. Можно разрешить потом, кнопкой на главном.", "Without access I can't see screenshots. You can allow it later from the home screen."), color = Pal.Gold, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) {
                repeat(4) { i ->
                    Box(
                        Modifier.padding(4.dp).size(if (i == pager.currentPage) 10.dp else 7.dp).clip(CircleShape)
                            .background(if (i == pager.currentPage) Pal.Orange else Pal.Muted)
                    )
                }
            }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                when (pager.currentPage) {
                    0, 1 -> GlowButton(tr("Дальше", "Next"), Modifier.fillMaxWidth()) { next() }
                    2 -> {
                        if (hasAccess) GlowButton(tr("Дальше", "Next"), Modifier.fillMaxWidth()) { next() }
                        else {
                            GlowButton(tr("📸  Разрешить доступ к фото", "📸  Allow photo access"), Modifier.fillMaxWidth()) { perm.launch(photoPermissions()) }
                            Spacer(Modifier.height(6.dp))
                            GhostButton(tr("Позже", "Later"), Modifier.fillMaxWidth(), color = Pal.Muted) { next() }
                        }
                    }
                    else -> {
                        if (app.models.isReady) {
                            GlowButton(tr("Начать!", "Let's go!"), Modifier.fillMaxWidth()) { finish() }
                        } else {
                            GlowButton(tr("⬇  Скачать ИИ и начать", "⬇  Download AI and start"), Modifier.fillMaxWidth()) {
                                if (!app.models.isDownloaded(app.models.kind)) app.models.kind = rec
                                app.models.download()
                                finish()
                            }
                            Spacer(Modifier.height(6.dp))
                            GhostButton(tr("Без ИИ, скачаю потом", "Without AI, I'll download later"), Modifier.fillMaxWidth(), color = Pal.Muted) { finish() }
                        }
                    }
                }
            }
        }
    }
}

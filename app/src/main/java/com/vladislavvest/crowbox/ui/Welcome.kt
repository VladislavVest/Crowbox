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
import androidx.compose.material3.Text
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
 * Знакомство при первом запуске: 3 коротких экрана.
 * 1) что делает ворон, 2) доступ к фото, 3) бесплатный ИИ. Подробная справка — в Меню ☰ → ❓ Справка.
 */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val app = CrowApp.instance
    val ctx = LocalContext.current
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    fun granted() = photoPermissions().any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
    var hasAccess by remember { mutableStateOf(granted()) }
    var denied by remember { mutableStateOf(false) }
    fun next() = scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
    fun finish() { app.prefs.helpShown = true; onDone() }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        hasAccess = res.values.any { it } || granted()
        denied = !hasAccess
        if (hasAccess) next()
    }
    val rec = app.models.recommended

    ForestBackground(dim = 0.75f) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            HorizontalPager(pager, Modifier.weight(1f)) { i ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    when (i) {
                        0 -> CrowPicture(Modifier.size(130.dp))
                        1 -> Text("📸", fontSize = 72.sp)
                        else -> Text("🧠", fontSize = 72.sp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        when (i) {
                            0 -> tr("Привет! Я ворон Crowbox", "Hi! I'm Crowbox the crow")
                            1 -> tr("Покажи мне скриншоты", "Show me your screenshots")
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
                                1 -> tr("Чтобы найти скрины, мне нужен доступ к фото. Если телефон спросит, выбери «Разрешить все», а не «выбранные»: иначе я не увижу новые скрины.",
                                    "To find screenshots I need access to photos. If the phone asks, choose «Allow all», not «selected»: otherwise I won't see new screenshots.")
                                else -> tr("Сначала я раскладываю по простым правилам. С ИИ получается точнее: он сам проверит папки и названия. ИИ бесплатный и работает без интернета, скачивается один раз (около ${rec.approxMb} МБ, лучше по Wi‑Fi). Модель я подобрал под твой телефон.",
                                    "At first I sort by simple rules. With AI it's more precise: it checks folders and titles by itself. The AI is free and works offline, it downloads once (about ${rec.approxMb} MB, better over Wi‑Fi). I picked the model for your phone.")
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    if (i == 1 && hasAccess) {
                        Spacer(Modifier.height(10.dp))
                        Text(tr("✓ Доступ есть", "✓ Access granted"), color = Pal.Green, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (i == 1 && denied) {
                        Spacer(Modifier.height(10.dp))
                        Text(tr("Без доступа я не вижу скрины. Можно разрешить потом, кнопкой на главном.", "Without access I can't see screenshots. You can allow it later from the home screen."), color = Pal.Gold, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.Center) {
                repeat(3) { i ->
                    Box(
                        Modifier.padding(4.dp).size(if (i == pager.currentPage) 10.dp else 7.dp).clip(CircleShape)
                            .background(if (i == pager.currentPage) Pal.Orange else Pal.Muted)
                    )
                }
            }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                when (pager.currentPage) {
                    0 -> GlowButton(tr("Дальше", "Next"), Modifier.fillMaxWidth()) { next() }
                    1 -> {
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

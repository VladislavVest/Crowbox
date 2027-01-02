package com.vladislavvest.crowbox

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vladislavvest.crowbox.ui.CardScreen
import com.vladislavvest.crowbox.ui.CategoryScreen
import com.vladislavvest.crowbox.ui.CrowTheme
import com.vladislavvest.crowbox.ui.HelpScreen
import com.vladislavvest.crowbox.ui.WelcomeScreen
import com.vladislavvest.crowbox.ui.HomeScreen
import com.vladislavvest.crowbox.ui.SettingsScreen
import com.vladislavvest.crowbox.ui.SplashScreen
import com.vladislavvest.crowbox.ui.UpdateDialog

class MainActivity : ComponentActivity() {
    private val pendingCard = androidx.compose.runtime.mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as CrowApp
        // заставка раз в день, и не тогда, когда человек пришёл по делу: поделился или нажал на напоминание
        val today = java.time.LocalDate.now().toString()
        val busy = intent?.action in setOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE) || intent?.hasExtra(EXTRA_CARD) == true
        val splash = savedInstanceState == null && !busy && app.prefs.splashDay != today
        if (splash) app.prefs.splashDay = today
        if (savedInstanceState == null) {
            app.updater.check(silent = true)
            handleShare(intent)
        }
        setContent {
            val scale by app.textScale.collectAsState()
            val dens = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * scale)
            ) {
            CrowTheme {
                var splashDone by rememberSaveable { mutableStateOf(!splash) }
                if (!splashDone) {
                    SplashScreen(onFinish = { splashDone = true })
                    return@CrowTheme
                }
                val nav = rememberNavController()
                val start = remember { if (app.prefs.helpShown) "home" else "welcome" }
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                NavHost(navController = nav, startDestination = start) {
                    composable("welcome") {
                        WelcomeScreen(onDone = { nav.navigate("home") { popUpTo("welcome") { inclusive = true } } })
                    }
                    composable("help") {
                        HelpScreen(onDone = {
                            if (!nav.popBackStack()) nav.navigate("home") { popUpTo("help") { inclusive = true } }
                            else if (nav.currentDestination == null) nav.navigate("home")
                        })
                    }
                    composable("home") {
                        HomeScreen(
                            openCategory = { nav.navigate("cat/$it") },
                            openCard = { nav.navigate("card/$it") },
                            openSettings = { nav.navigate("settings") },
                            openHelp = { nav.navigate("help") },
                            openShots = { nav.navigate("folders") },
                            openReview = { nav.navigate("review") },
                        )
                    }
                    composable("cat/{key}", arguments = listOf(navArgument("key") { type = NavType.StringType })) {
                        CategoryScreen(
                            key = it.arguments?.getString("key") ?: "",
                            onBack = { nav.popBackStack() },
                            openCard = { id -> nav.navigate("card/$id") },
                        )
                    }
                    composable("card/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                        CardScreen(id = it.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                    }
                    composable("review") {
                        com.vladislavvest.crowbox.ui.ReviewScreen(onBack = { nav.popBackStack() }, openCard = { id -> nav.navigate("card/$id") })
                    }
                    composable("folders") {
                        SettingsScreen(onBack = { nav.popBackStack() }, start = "shots")
                    }
                    composable("settings") {
                        SettingsScreen(onBack = { nav.popBackStack() }, openHelp = { nav.navigate("help") })
                    }
                }
                com.vladislavvest.crowbox.ui.CrowCheer(androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomEnd).navigationBarsPadding())
                com.vladislavvest.crowbox.ui.LessonBar(androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter))
                com.vladislavvest.crowbox.ui.UndoDeleteBar(androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.BottomCenter))
                }
                // Открыли из напоминания — сразу к карточке
                val openCardId by pendingCard
                androidx.compose.runtime.LaunchedEffect(openCardId) {
                    openCardId?.let { if (it > 0) nav.navigate("card/$it") }
                    pendingCard.value = null
                }
                // Добавили один документ — сразу показываем его карточку
                val docCard by app.scanner.openCard.collectAsState()
                androidx.compose.runtime.LaunchedEffect(docCard) {
                    docCard?.let { app.scanner.openCard.value = null; nav.navigate("card/$it") }
                }
                // после обновления один раз: что нового и где; окно о следующей версии подождёт
                var news by remember { mutableStateOf(com.vladislavvest.crowbox.ui.newsWaiting()) }
                if (news) com.vladislavvest.crowbox.ui.NewsDialog(
                    onHelp = { com.vladislavvest.crowbox.ui.markNewsSeen(); news = false; nav.navigate("help") },
                    onDismiss = { com.vladislavvest.crowbox.ui.markNewsSeen(); news = false },
                ) else UpdateDialog()
                com.vladislavvest.crowbox.ui.BatteryHint()
            }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as CrowApp).prefs.bgSince = 0L
    }

    override fun onResume() {
        super.onResume()
        runCatching { com.vladislavvest.crowbox.watch.CrowWatchService.sync(this) }
        // телефон выгрузил приложение посреди работы ИИ — продолжаем с того же места
        (application as CrowApp).refiner.resumePending()
        // приложение долго висело в памяти — раз в 6 часов тихо проверяем новую версию
        val u = (application as CrowApp).updater
        if (System.currentTimeMillis() - u.lastCheckMs > 6L * 3_600_000) u.check(silent = true)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as CrowApp).prefs.bgSince = System.currentTimeMillis()
        // ушли из приложения — секретные папки снова закрыты
        if (!isChangingConfigurations) (application as CrowApp).secretOpen.value = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    /** Кто-то поделился с Crowbox картинкой или текстом. */
    private fun handleShare(intent: Intent?) {
        intent?.getLongExtra(EXTRA_CARD, -1L)?.takeIf { it > 0 }?.let { pendingCard.value = it; intent.removeExtra(EXTRA_CARD) }
        val app = application as CrowApp
        if (intent?.action == Intent.ACTION_SEND_MULTIPLE) {
            val uris: List<Uri> = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()
            app.scanner.addShared(uris, intent.type)
            if (uris.isNotEmpty()) Toast.makeText(this, tr("Ворон разбирает файлы: ${uris.size}", "The crow is sorting files: ${uris.size}"), Toast.LENGTH_SHORT).show()
            intent.action = null
            return
        }
        if (intent?.action != Intent.ACTION_SEND) return
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
        val text = listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getStringExtra(Intent.EXTRA_TEXT))
            .joinToString("\n").trim()
        when {
            uri != null && intent.type?.startsWith("image/") == true -> {
                app.scanner.addManual(uri)
                Toast.makeText(this, tr("Ворон разбирает картинку…", "The crow is sorting the picture…"), Toast.LENGTH_SHORT).show()
            }
            uri != null -> {
                app.scanner.addShared(listOf(uri), intent.type)
                Toast.makeText(this, tr("Ворон читает документ…", "The crow is reading the document…"), Toast.LENGTH_SHORT).show()
            }
            text.isNotBlank() -> {
                app.scanner.addText(text)
                Toast.makeText(this, tr("Карточка добавлена", "Card added"), Toast.LENGTH_SHORT).show()
            }
        }
        intent.action = null
    }

    companion object {
        const val EXTRA_CARD = "cardId"
    }
}

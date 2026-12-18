package com.vladislavvest.crowbox

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.vladislavvest.crowbox.ui.HomeScreen
import com.vladislavvest.crowbox.ui.SettingsScreen
import com.vladislavvest.crowbox.ui.SplashScreen
import com.vladislavvest.crowbox.ui.UpdateDialog

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as CrowApp
        if (savedInstanceState == null) {
            app.updater.check(silent = true)
            handleShare(intent)
        }
        setContent {
            CrowTheme {
                var splashDone by rememberSaveable { mutableStateOf(savedInstanceState != null) }
                if (!splashDone) {
                    SplashScreen(onFinish = { splashDone = true })
                    return@CrowTheme
                }
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            openCategory = { nav.navigate("cat/$it") },
                            openCard = { nav.navigate("card/$it") },
                            openSettings = { nav.navigate("settings") },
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
                    composable("settings") {
                        SettingsScreen(onBack = { nav.popBackStack() })
                    }
                }
                UpdateDialog()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Кто-то поделился с Crowbox картинкой или текстом. */
    private fun handleShare(intent: Intent?) {
        val app = application as CrowApp
        if (intent?.action == Intent.ACTION_SEND_MULTIPLE) {
            val uris: List<Uri> = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()
            uris.forEach { app.scanner.addManual(it) }
            if (uris.isNotEmpty()) Toast.makeText(this, "🐦‍⬛ Ворон разбирает картинки: ${uris.size}", Toast.LENGTH_SHORT).show()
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
                Toast.makeText(this, "🐦‍⬛ Ворон разбирает картинку…", Toast.LENGTH_SHORT).show()
            }
            text.isNotBlank() -> {
                app.scanner.addText(text)
                Toast.makeText(this, "🐦‍⬛ Карточка добавлена", Toast.LENGTH_SHORT).show()
            }
        }
        intent.action = null
    }
}

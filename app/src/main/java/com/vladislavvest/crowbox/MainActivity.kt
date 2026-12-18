package com.vladislavvest.crowbox

import android.os.Bundle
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
        if (savedInstanceState == null) app.updater.check(silent = true)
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
}

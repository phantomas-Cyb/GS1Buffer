package com.example.parsley.ui

import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.parsley.ui.screens.HelpScreen
import com.example.parsley.ui.screens.MainScreen
import com.example.parsley.ui.screens.SettingsScreen
import com.example.parsley.ui.screens.ExportsScreen

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun AppNav(
    shareCsv: (uri: Uri, displayName: String) -> Unit
) {
    val nav = rememberNavController()

    NavHost(navController = nav, startDestination = "main") {
        composable("main") {
            MainScreen(
                onOpenSettings = { nav.navigate("settings") },
                onOpenHelp = { nav.navigate("help") },
                onOpenExports = { nav.navigate("exports") },
                shareCsv = shareCsv
            )
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
        composable("help") { HelpScreen(onBack = { nav.popBackStack() }) }
        composable("exports") { ExportsScreen(onBack = { nav.popBackStack() }) }
    }
}

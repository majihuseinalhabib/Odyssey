package com.odyssey.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.odyssey.ui.settings.SettingsScreen
import com.odyssey.ui.workspace.WorkspaceScreen

object Routes {
    const val WORKSPACE = "workspace"
    const val SETTINGS = "settings"
}

@Composable
fun OdysseyNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.WORKSPACE) {
        composable(Routes.WORKSPACE) {
            WorkspaceScreen(onOpenSettings = { nav.navigate(Routes.SETTINGS) })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}

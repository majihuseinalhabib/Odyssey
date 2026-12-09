package com.odyssey.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.odyssey.ui.agents.AgentsScreen
import com.odyssey.ui.chat.ChatScreen
import com.odyssey.ui.settings.SettingsScreen
import com.odyssey.ui.workspace.WorkspaceScreen

object Routes {
    const val WORKSPACE = "workspace"
    const val SETTINGS = "settings"
    const val AGENTS = "agents"
    const val CHAT = "chat/{discussionId}"

    fun chat(discussionId: String) = "chat/$discussionId"
}

@Composable
fun OdysseyNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.WORKSPACE) {
        composable(Routes.WORKSPACE) {
            WorkspaceScreen(
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenAgents = { nav.navigate(Routes.AGENTS) },
                onOpenChat = { nav.navigate(Routes.chat(it)) }
            )
        }
        composable(
            Routes.CHAT,
            arguments = listOf(navArgument("discussionId") { type = NavType.StringType })
        ) {
            ChatScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.AGENTS) {
            AgentsScreen(onBack = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}

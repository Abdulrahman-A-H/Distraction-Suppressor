package com.focusshield.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.focusshield.app.AppContainer
import com.focusshield.app.core.permissions.PermissionHelper
import com.focusshield.app.ui.blocker.BlocksScreen
import com.focusshield.app.ui.blocker.RuleEditorScreen
import com.focusshield.app.ui.dashboard.DashboardScreen
import com.focusshield.app.ui.focus.FocusScreen
import com.focusshield.app.ui.onboarding.OnboardingScreen
import com.focusshield.app.ui.settings.SettingsScreen
import com.focusshield.app.ui.stats.AppTimelineScreen
import com.focusshield.app.ui.stats.StatsScreen
import com.focusshield.app.ui.strict.StrictModeScreen
import com.focusshield.app.ui.takebreak.TakeBreakScreen
import android.net.Uri

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

private val bottomTabs = listOf(
    BottomTab("dashboard", "Home", Icons.Default.Home),
    BottomTab("blocks", "Blocks", Icons.Default.Block),
    BottomTab("focus", "Focus", Icons.Default.Timer),
    BottomTab("stats", "Stats", Icons.Default.BarChart),
    BottomTab("settings", "Settings", Icons.Default.Settings)
)

@Composable
fun FocusNavHost(container: AppContainer) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val startRoute = if (PermissionHelper.getStatus(context).allCoreGranted) "dashboard" else "onboarding"
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val showBottomBar = currentRoute in bottomTabs.map { it.route }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    bottomTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo("dashboard") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startRoute,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("onboarding") {
                OnboardingScreen(
                    onContinue = {
                        navController.navigate("dashboard") {
                            popUpTo("onboarding") { inclusive = true }
                        }
                    }
                )
            }
            composable("dashboard") {
                DashboardScreen(
                    container = container,
                    onOpenPermissions = { navController.navigate("onboarding") },
                    onOpenStrictMode = { navController.navigate("strict") },
                    onOpenTakeBreak = { navController.navigate("take_break") },
                    onOpenFocus = { navController.navigate("focus") },
                    onOpenBlocks = { navController.navigate("blocks") }
                )
            }
            composable("blocks") {
                BlocksScreen(
                    container = container,
                    onCreateProfile = { navController.navigate("rule_editor/0") },
                    onEditProfile = { id -> navController.navigate("rule_editor/$id") }
                )
            }
            composable(
                route = "rule_editor/{profileId}",
                arguments = listOf(navArgument("profileId") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("profileId") ?: 0L
                RuleEditorScreen(
                    container = container,
                    profileId = if (id == 0L) null else id,
                    onSaved = { navController.popBackStack() }
                )
            }
            composable("focus") {
                FocusScreen(container = container)
            }
            composable("stats") {
                StatsScreen(
                    container = container,
                    onAppClick = { pkg ->
                        navController.navigate("app_timeline/${Uri.encode(pkg)}")
                    }
                )
            }
            composable(
                route = "app_timeline/{packageName}",
                arguments = listOf(navArgument("packageName") { type = NavType.StringType })
            ) { entry ->
                val pkg = Uri.decode(entry.arguments?.getString("packageName") ?: "")
                AppTimelineScreen(
                    container = container,
                    packageName = pkg,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("take_break") {
                TakeBreakScreen(container = container)
            }
            composable("strict") {
                StrictModeScreen(container = container)
            }
            composable("settings") {
                SettingsScreen(
                    container = container,
                    onOpenPermissions = { navController.navigate("onboarding") },
                    onOpenStrictMode = { navController.navigate("strict") }
                )
            }
        }
    }
}

package com.tgvault.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tgvault.app.RootViewModel
import com.tgvault.app.core.designsystem.MotionConfig
import com.tgvault.app.core.designsystem.MotionSpecs
import com.tgvault.app.core.designsystem.currentMotionConfig
import com.tgvault.app.core.util.FileUtils
import com.tgvault.app.feature.dashboard.DashboardScreen
import com.tgvault.app.feature.files.FilesScreen
import com.tgvault.app.feature.onboarding.SetupGuideDialog
import com.tgvault.app.feature.preview.PlayerScreen
import com.tgvault.app.feature.preview.PreviewScreen
import com.tgvault.app.feature.settings.SettingsScreen
import com.tgvault.app.feature.transfers.TransfersScreen
import com.tgvault.app.feature.trash.TrashScreen

private const val FILES_CATEGORY_ROUTE = "files/category/{category}"

/**
 * Điều hướng chính (TeleVault redesign 2026-12): 5 tab với bottom dock "liquid glass"
 * nổi ([GlassNavDock]); màn mặc định là Tổng quan (dashboard).
 * Chuyển tab: fade-through (SPEC §15.4) qua MotionSpecs.
 */
@Composable
fun TgVaultNavHost(rootViewModel: RootViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val motion = currentMotionConfig()

    // Category results are still part of the Files tab; Player/Preview hide the dock.
    val dockRoute = if (currentRoute == FILES_CATEGORY_ROUTE) TopLevelDestination.FILES.route else currentRoute
    val showDock = TopLevelDestination.entries.any { it.route == dockRoute }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.DASHBOARD.route,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { MotionSpecs.fadeIn(motion, MotionConfig.DURATION_NAV) },
            exitTransition = { MotionSpecs.fadeOut(motion, MotionConfig.DURATION_NAV) },
        ) {
            composable(TopLevelDestination.DASHBOARD.route) {
                DashboardScreen(
                    onOpenFiles = { navController.navigate(TopLevelDestination.FILES.route) },
                    onOpenCategory = { category ->
                        navController.navigate("files/category/${category.name.lowercase()}")
                    },
                    onOpenTransfers = { navController.navigate(TopLevelDestination.TRANSFERS.route) },
                )
            }
            composable(TopLevelDestination.FILES.route) {
                FilesScreen(
                    onOpenFile = { node ->
                        when (FileUtils.mimeKind(node.mimeType)) {
                            FileUtils.MimeKind.VIDEO, FileUtils.MimeKind.AUDIO ->
                                navController.navigate("player/${node.id}")
                            else -> navController.navigate("preview/${node.id}")
                        }
                    },
                )
            }
            composable(
                route = FILES_CATEGORY_ROUTE,
                arguments = listOf(navArgument("category") { type = NavType.StringType }),
            ) {
                FilesScreen(
                    onOpenFile = { node ->
                        when (FileUtils.mimeKind(node.mimeType)) {
                            FileUtils.MimeKind.VIDEO, FileUtils.MimeKind.AUDIO ->
                                navController.navigate("player/${node.id}")
                            else -> navController.navigate("preview/${node.id}")
                        }
                    },
                )
            }
            composable(
                route = "player/{nodeId}",
                arguments = listOf(navArgument("nodeId") { type = NavType.StringType }),
            ) {
                PlayerScreen(
                    onBack = { navController.popBackStack() },
                    onNavigateMedia = { node ->
                        val route =
                            if (FileUtils.mimeKind(node.mimeType) == FileUtils.MimeKind.VIDEO) {
                                "player/${node.id}"
                            } else {
                                "preview/${node.id}"
                            }
                        navController.navigate(route) {
                            navController.currentBackStackEntry?.destination?.id?.let { destinationId ->
                                popUpTo(destinationId) { inclusive = true }
                            }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(
                route = "preview/{nodeId}",
                arguments = listOf(navArgument("nodeId") { type = NavType.StringType }),
            ) {
                PreviewScreen(
                    onBack = { navController.popBackStack() },
                    onNavigateMedia = { node ->
                        val route =
                            if (FileUtils.mimeKind(node.mimeType) == FileUtils.MimeKind.VIDEO) {
                                "player/${node.id}"
                            } else {
                                "preview/${node.id}"
                            }
                        navController.navigate(route) {
                            navController.currentBackStackEntry?.destination?.id?.let { destinationId ->
                                popUpTo(destinationId) { inclusive = true }
                            }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(TopLevelDestination.TRASH.route) { TrashScreen() }
            composable(TopLevelDestination.TRANSFERS.route) { TransfersScreen() }
            composable(TopLevelDestination.SETTINGS.route) { SettingsScreen() }
        }

        if (showDock) {
            GlassNavDock(
                currentRoute = dockRoute,
                onSelect = { dest ->
                    if (dest == TopLevelDestination.DASHBOARD) {
                        // Always collapse any tab/category stack back to the dashboard entry.
                        navController.navigate(TopLevelDestination.DASHBOARD.route) {
                            popUpTo(TopLevelDestination.DASHBOARD.route) { inclusive = false }
                            launchSingleTop = true
                            restoreState = false
                        }
                    } else {
                        navController.navigate(dest.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // Popup hướng dẫn thiết lập — hiện khi thiếu bot/kênh hoặc api_id/api_hash
        SetupGuideDialog(
            rootViewModel = rootViewModel,
            onOpenSettings = {
                navController.navigate(TopLevelDestination.SETTINGS.route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
        )
    }
}

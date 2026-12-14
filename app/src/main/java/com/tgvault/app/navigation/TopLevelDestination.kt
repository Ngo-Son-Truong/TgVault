package com.tgvault.app.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.ui.graphics.vector.ImageVector
import com.tgvault.app.R

/** 5 tab chính (TeleVault redesign 2026-12): Tổng quan · Tệp · Truyền tải · Thùng rác · Cài đặt. */
enum class TopLevelDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    DASHBOARD("dashboard", R.string.tab_dashboard, Icons.Rounded.Dashboard),
    FILES("files", R.string.tab_files, Icons.Rounded.Folder),
    TRANSFERS("transfers", R.string.tab_transfers, Icons.Rounded.SwapVert),
    TRASH("trash", R.string.tab_trash, Icons.Rounded.Delete),
    SETTINGS("settings", R.string.tab_settings, Icons.Rounded.Settings),
}

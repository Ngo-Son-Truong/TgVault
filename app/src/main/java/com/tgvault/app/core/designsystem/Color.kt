package com.tgvault.app.core.designsystem

import androidx.compose.ui.graphics.Color

/**
 * Palette TeleVault (redesign theo bộ thiết kế Stitch, 2026-12):
 * tông indigo-xanh, có surface containers đầy đủ cho kiểu "liquid glass".
 * Seed lịch sử: #2AABEE (Telegram-blue) — thương hiệu mới chuyển sang #1A53C8/#5F8BFF.
 * Dưới đây là light scheme.
 */
val LightPrimary = Color(0xFF1A53C8)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFF3E6EE3)
val LightOnPrimaryContainer = Color(0xFFFEFCFF)
val LightSecondary = Color(0xFF4E5D8A)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFBBCBFE)
val LightOnSecondaryContainer = Color(0xFF465581)
val LightTertiary = Color(0xFF6B5A8E)
val LightOnTertiary = Color(0xFFFFFFFF)
val LightTertiaryContainer = Color(0xFFD8CCF5)
val LightOnTertiaryContainer = Color(0xFF3E2F5E)
val LightError = Color(0xFFBA1A1A)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF93000A)
val LightBackground = Color(0xFFFAF8FF)
val LightOnBackground = Color(0xFF191B22)
val LightSurface = Color(0xFFFAF8FF)
val LightOnSurface = Color(0xFF191B22)
val LightSurfaceVariant = Color(0xFFE2E2EC)
val LightOnSurfaceVariant = Color(0xFF434654)
val LightOutline = Color(0xFF737685)
val LightOutlineVariant = Color(0xFFC3C6D6)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF3F3FD)
val LightSurfaceContainer = Color(0xFFEDEDF7)
val LightSurfaceContainerHigh = Color(0xFFE7E7F2)
val LightSurfaceContainerHighest = Color(0xFFE2E2EC)

// Dark scheme
val DarkPrimary = Color(0xFFB3C5FF)
val DarkOnPrimary = Color(0xFF002A76)
val DarkPrimaryContainer = Color(0xFF5F8BFF)
val DarkOnPrimaryContainer = Color(0xFF00174A)
val DarkSecondary = Color(0xFFB6C5F9)
val DarkOnSecondary = Color(0xFF1F2E59)
val DarkSecondaryContainer = Color(0xFF364571)
val DarkOnSecondaryContainer = Color(0xFFA5B4E6)
val DarkTertiary = Color(0xFFD0BFE8)
val DarkOnTertiary = Color(0xFF3E2F5E)
val DarkTertiaryContainer = Color(0xFF4A3D6E)
val DarkOnTertiaryContainer = Color(0xFFE5DEFF)
val DarkError = Color(0xFFFFB4AB)
val DarkOnError = Color(0xFF690005)
val DarkErrorContainer = Color(0xFF93000A)
val DarkOnErrorContainer = Color(0xFFFFDAD6)
val DarkBackground = Color(0xFF11131A)
val DarkOnBackground = Color(0xFFE2E2EC)
val DarkSurface = Color(0xFF11131A)
val DarkOnSurface = Color(0xFFE2E2EC)
val DarkSurfaceVariant = Color(0xFF33343C)
val DarkOnSurfaceVariant = Color(0xFFC3C6D6)
val DarkOutline = Color(0xFF8D909F)
val DarkOutlineVariant = Color(0xFF434654)
val DarkSurfaceContainerLowest = Color(0xFF0C0E15)
val DarkSurfaceContainerLow = Color(0xFF191B22)
val DarkSurfaceContainer = Color(0xFF1D1F27)
val DarkSurfaceContainerHigh = Color(0xFF282A31)
val DarkSurfaceContainerHighest = Color(0xFF33343C)

/** Màu ngữ nghĩa mở rộng (ngoài ColorScheme M3): trạng thái thành công/cảnh báo. */
object TgSemanticColors {
    val Success = Color(0xFF34D399)
    val OnSuccess = Color(0xFF003823)
    val Warning = Color(0xFFFBBF24)
    val OnWarning = Color(0xFF422C00)
}

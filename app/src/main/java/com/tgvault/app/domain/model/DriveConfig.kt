package com.tgvault.app.domain.model

/** Cấu hình app — SPEC §8 DataStore (KHÔNG để trong Room). */
data class DriveConfig(
    val botUsername: String?,
    val chatId: Long?,
    val chunkSizeBytes: Int,
    val wifiOnly: Boolean,
    val maxParallelTransfers: Int,
    val themeMode: ThemeMode,
    val dynamicColor: Boolean,
    /** null = theo hệ thống; "vi" | "en" */
    val language: String?,
    val encryptionEnabled: Boolean,
    val appLockEnabled: Boolean,
    val appLockTimeoutSec: Int,
    val localRevision: Long,
    val lastIndexBackupAt: Long?,
    val downloadTreeUri: String?,
    val deviceId: String,
    val onboardingDone: Boolean,
    /** MTProto (TDLib): api_id/api_hash từ my.telegram.org — bật để video tải trực tiếp từ DC. */
    val tdlibApiId: Int?,
    val tdlibApiHash: String?,
    val tdlibEnabled: Boolean,
    /** true = nhận bản BETA (pre-release, mới nhất sau mỗi CI build); false = chính thức. */
    val updateBetaChannel: Boolean,
) {
    /**
     * Nhóm cấu hình còn thiếu — popup hướng dẫn hiện mỗi lần mở app khi list không rỗng:
     * BOT_CHANNEL = bot token + id kênh (đường Bot API), MTPROTO = api_id + api_hash.
     */
    val setupGaps: List<SetupGap>
        get() =
            buildList {
                if (chatId == null || botUsername.isNullOrEmpty()) add(SetupGap.BOT_CHANNEL)
                if (tdlibApiId == null || tdlibApiHash.isNullOrBlank()) add(SetupGap.MTPROTO)
            }

    companion object {
        val DEFAULT =
            DriveConfig(
                botUsername = null,
                chatId = null,
                chunkSizeBytes = ChunkRules.DEFAULT_CHUNK_SIZE,
                wifiOnly = false,
                maxParallelTransfers = 2,
                themeMode = ThemeMode.SYSTEM,
                dynamicColor = true,
                language = null,
                encryptionEnabled = false,
                appLockEnabled = false,
                appLockTimeoutSec = 60,
                localRevision = 0L,
                lastIndexBackupAt = null,
                downloadTreeUri = null,
                deviceId = "",
                onboardingDone = false,
                tdlibApiId = null,
                tdlibApiHash = null,
                tdlibEnabled = false,
                updateBetaChannel = false,
            )
    }
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Nhóm cấu hình thiết lập còn thiếu (xem [DriveConfig.setupGaps]). */
enum class SetupGap { BOT_CHANNEL, MTPROTO }

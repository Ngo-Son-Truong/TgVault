package com.tgvault.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Popup hướng dẫn khi mở app: [DriveConfig.setupGaps] quyết định còn thiếu nhóm cấu hình nào. */
class DriveConfigSetupTest {
    @Test
    fun `mặc định thiếu cả hai nhóm cấu hình`() {
        assertEquals(listOf(SetupGap.BOT_CHANNEL, SetupGap.MTPROTO), DriveConfig.DEFAULT.setupGaps)
    }

    @Test
    fun `đủ bot và kênh thì hết gap BOT_CHANNEL`() {
        val config =
            DriveConfig.DEFAULT.copy(
                botUsername = "my_bot",
                chatId = -100123L,
            )

        assertEquals(listOf(SetupGap.MTPROTO), config.setupGaps)
    }

    @Test
    fun `thiếu api hash thì còn gap MTPROTO`() {
        val config =
            DriveConfig.DEFAULT.copy(
                botUsername = "my_bot",
                chatId = -100123L,
                tdlibApiId = 12345,
                tdlibApiHash = "   ",
            )

        assertEquals(listOf(SetupGap.MTPROTO), config.setupGaps)
    }

    @Test
    fun `thiếu id kênh thì còn gap BOT_CHANNEL`() {
        val config =
            DriveConfig.DEFAULT.copy(
                botUsername = "my_bot",
                tdlibApiId = 12345,
                tdlibApiHash = "0123456789abcdef",
            )

        assertEquals(listOf(SetupGap.BOT_CHANNEL), config.setupGaps)
    }

    @Test
    fun `đủ cả hai nhóm thì không còn gap`() {
        val config =
            DriveConfig.DEFAULT.copy(
                botUsername = "my_bot",
                chatId = -100123L,
                tdlibApiId = 12345,
                tdlibApiHash = "0123456789abcdef",
            )

        assertEquals(emptyList<SetupGap>(), config.setupGaps)
    }
}

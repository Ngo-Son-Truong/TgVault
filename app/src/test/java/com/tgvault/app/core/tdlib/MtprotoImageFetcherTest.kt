package com.tgvault.app.core.tdlib

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Test đường tải 1 chunk ảnh qua MTProto (tách riêng khỏi [TdSession]
 * — TDLib native không chạy được dưới Robolectric). Bao gồm hồi quy: sự kiện
 * hoàn tất đến NGAY khi watcher bắt đầu collect thì không được làm lọt.
 */
class MtprotoImageFetcherTest {
    private val payload = ByteArray(128) { it.toByte() }

    private fun state(
        completed: Boolean,
        file: File,
    ) = TdFileState(
        fileId = FILE_ID,
        size = payload.size.toLong(),
        localPath = file.absolutePath,
        downloadOffset = 0L,
        downloadedPrefixSize = if (completed) payload.size.toLong() else 0L,
        completed = completed,
    )

    @Test
    fun `completion update emitted immediately is not missed`() {
        runBlocking {
            val dir = Files.createTempDirectory("tgvault-mtproto-").toFile()
            val pending = File(dir, "pending.bin") // chưa tồn tại trên đĩa
            val done = File(dir, "done.bin").apply { writeBytes(payload) }
            val client = mockk<TdFileClient>()
            coEvery { client.resolveRemoteFile(REMOTE_ID) } returns state(false, pending)
            coEvery { client.startDownload(FILE_ID, 0L, 32, 0L) } returns state(false, pending)
            // Flow phát NGAY sự kiện hoàn tất khi được collect (mô phỏng updateFile
            // đến trước khi vòng lặp quét hàng đợi chạy).
            every { client.watchFile(FILE_ID) } returns flowOf(state(true, done))

            val result = downloadImageChunkWithMtproto(client, REMOTE_ID, payload.size.toLong())

            assertArrayEquals(payload, result)
            coVerify(exactly = 1) { client.startDownload(FILE_ID, 0L, 32, 0L) }
        }
    }

    @Test
    fun `already complete local file is returned without starting a download`() {
        runBlocking {
            val done = File.createTempFile("tgvault-mtproto", ".bin").apply { writeBytes(payload) }
            done.deleteOnExit()
            val client = mockk<TdFileClient>()
            coEvery { client.resolveRemoteFile(REMOTE_ID) } returns state(true, done)

            val result = downloadImageChunkWithMtproto(client, REMOTE_ID, payload.size.toLong())

            assertArrayEquals(payload, result)
            coVerify(exactly = 0) { client.startDownload(any(), any(), any(), any()) }
            verify(exactly = 0) { client.watchFile(any()) }
        }
    }

    @Test
    fun `missing local file returns null so caller can fall back`() {
        runBlocking {
            val missing = File(Files.createTempDirectory("tgvault-mtproto-").toFile(), "absent.bin")
            val client = mockk<TdFileClient>()
            coEvery { client.resolveRemoteFile(REMOTE_ID) } returns state(true, missing)

            assertNull(downloadImageChunkWithMtproto(client, REMOTE_ID, payload.size.toLong()))
        }
    }

    @Test
    fun `local file size mismatch returns null so caller can fall back`() {
        runBlocking {
            val wrong = File.createTempFile("tgvault-mtproto", ".bin").apply { writeBytes(payload) }
            wrong.deleteOnExit()
            val client = mockk<TdFileClient>()
            coEvery { client.resolveRemoteFile(REMOTE_ID) } returns state(true, wrong)

            assertNull(downloadImageChunkWithMtproto(client, REMOTE_ID, payload.size.toLong() + 1))
        }
    }

    @Test
    fun `unresolvable remote file returns null`() {
        runBlocking {
            val client = mockk<TdFileClient>()
            coEvery { client.resolveRemoteFile(REMOTE_ID) } returns null

            assertNull(downloadImageChunkWithMtproto(client, REMOTE_ID, payload.size.toLong()))
        }
    }

    @Test
    fun `oversized chunk is rejected before touching the session`() {
        runBlocking {
            val client = mockk<TdFileClient>(relaxed = true)

            assertNull(downloadImageChunkWithMtproto(client, REMOTE_ID, 64L * 1024 * 1024))

            coVerify(exactly = 0) { client.resolveRemoteFile(any()) }
        }
    }

    private companion object {
        const val REMOTE_ID = "remote-file-id"
        const val FILE_ID = 7
    }
}

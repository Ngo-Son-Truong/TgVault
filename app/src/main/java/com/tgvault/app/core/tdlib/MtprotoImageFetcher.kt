package com.tgvault.app.core.tdlib

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Download one unencrypted Telegram chunk over MTProto and return it once locally complete. */
@Suppress("ReturnCount")
internal suspend fun downloadImageChunkWithMtproto(
    tdFileClient: TdFileClient,
    remoteFileId: String,
    expectedBytes: Long,
): ByteArray? {
    if (expectedBytes > MAX_IMAGE_CHUNK_BYTES) return null
    return try {
        var state = tdFileClient.resolveRemoteFile(remoteFileId) ?: return null
        if (!state.completed) {
            // File đã nằm đủ trên đĩa (TDLib tải sẵn từ lần trước) → đọc ngay,
            // không cần bắt đầu một phiên tải mới.
            val existing = File(state.localPath)
            if (existing.isFile && existing.length() == expectedBytes) return existing.readBytes()
            val fileId = state.fileId
            state =
                withTimeoutOrNull(MT_PROTO_TIMEOUT_MS) {
                    coroutineScope {
                        val updates = Channel<TdFileState>(Channel.CONFLATED)
                        val watcher =
                            launch(start = CoroutineStart.UNDISPATCHED) {
                                tdFileClient.watchFile(fileId).collect { updates.send(it) }
                            }
                        try {
                            var current =
                                tdFileClient.startDownload(fileId, 0L, MT_PROTO_PRIORITY, 0L)
                                    ?: return@coroutineScope null
                            while (!current.completed) {
                                val update = withTimeoutOrNull(MT_PROTO_POLL_MS) { updates.receive() }
                                current = update ?: tdFileClient.resolveRemoteFile(remoteFileId) ?: current
                            }
                            current
                        } finally {
                            watcher.cancel()
                        }
                    }
                } ?: return null
        }
        val file = File(state.localPath)
        if (!file.isFile || file.length() != expectedBytes) return null
        file.readBytes()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

private const val MAX_IMAGE_CHUNK_BYTES = 48L * 1024 * 1024
private const val MT_PROTO_PRIORITY = 32
private const val MT_PROTO_TIMEOUT_MS = 60_000L
private const val MT_PROTO_POLL_MS = 1_000L

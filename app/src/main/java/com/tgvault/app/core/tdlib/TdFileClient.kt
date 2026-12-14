package com.tgvault.app.core.tdlib

import dev.g000sha256.tdl.TdlResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** Trạng thái cache local của một file trong TDLib (rút gọn phục vụ streaming). */
data class TdFileState(
    val fileId: Int,
    val size: Long,
    val localPath: String,
    /** Byte đọc được nằm trong cửa sổ [downloadOffset, downloadOffset + downloadedPrefixSize). */
    val downloadOffset: Long,
    val downloadedPrefixSize: Long,
    val completed: Boolean,
)

/**
 * Trừu tượng hoá phần TDLib mà tầng playback cần — cho phép unit test DataSource
 * bằng fake (TDLib native không chạy được dưới Robolectric).
 */
interface TdFileClient {
    /** file_id kiểu Bot API → file TDLib (id nội bộ + kích thước). null = lỗi. */
    suspend fun resolveRemoteFile(remoteFileId: String): TdFileState?

    /**
     * Bắt đầu (hoặc chuyển cửa sổ) tải; priority 1-32 (cao hơn = được tải trước).
     * [limit] > 0 = tải tối đa limit byte từ offset (cửa sổ có giới hạn — KHÔNG kéo
     * trọn file về); 0 = tới hết file (chỉ dùng cho ảnh cần đủ byte).
     */
    suspend fun startDownload(
        fileId: Int,
        offset: Long,
        priority: Int,
        limit: Long,
    ): TdFileState?

    /** Flow cập nhật trạng thái file (từ updateFile); kết thúc khi client không sẵn sàng. */
    fun watchFile(fileId: Int): Flow<TdFileState>

    suspend fun cancelDownload(fileId: Int)
}

/** Triển khai thật qua TDLib (MTProto trực tiếp tới DC). */
@Singleton
class TdlFileClient
    @Inject
    constructor(
        private val session: TdSession,
    ) : TdFileClient {
        override suspend fun resolveRemoteFile(remoteFileId: String): TdFileState? {
            val c = session.readyClient() ?: return null
            return when (val r = c.getRemoteFile(remoteFileId)) {
                is TdlResult.Success -> r.result.toState()
                is TdlResult.Failure -> {
                    Timber.w("getRemoteFile lỗi %d: %s", r.code, r.message)
                    null
                }
            }
        }

        override suspend fun startDownload(
            fileId: Int,
            offset: Long,
            priority: Int,
            limit: Long,
        ): TdFileState? {
            val c = session.readyClient() ?: return null
            // limit > 0 → tải tối đa limit byte (cửa sổ stream); synchronous = false → trả ngay
            return when (val r = c.downloadFile(fileId, priority, offset, limit, false)) {
                is TdlResult.Success -> r.result.toState()
                is TdlResult.Failure -> {
                    Timber.w("downloadFile(%d) lỗi %d: %s", fileId, r.code, r.message)
                    null
                }
            }
        }

        override fun watchFile(fileId: Int): Flow<TdFileState> =
            flow {
                val c = session.readyClient() ?: return@flow
                emitAll(
                    c.fileUpdates
                        .filter { it.file.id == fileId }
                        .map { it.file.toState() },
                )
            }

        override suspend fun cancelDownload(fileId: Int) {
            val c = session.readyClient() ?: return
            runCatching { c.cancelDownloadFile(fileId, false) }
        }

        private fun dev.g000sha256.tdl.dto.File.toState(): TdFileState =
            TdFileState(
                fileId = id,
                size = size,
                localPath = local.path,
                downloadOffset = local.downloadOffset,
                downloadedPrefixSize = local.downloadedPrefixSize,
                completed = local.isDownloadingCompleted,
            )
    }

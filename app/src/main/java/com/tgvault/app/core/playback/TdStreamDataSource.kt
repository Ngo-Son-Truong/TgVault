package com.tgvault.app.core.playback

import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.tgvault.app.core.tdlib.TdFileClient
import com.tgvault.app.core.tdlib.TdFileState
import com.tgvault.app.domain.model.Chunk
import com.tgvault.app.domain.model.Node
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * DataSource ExoPlayer phát video qua **TDLib (MTProto trực tiếp từ Datacenter)** —
 * thay cho Bot API khi người dùng bật trong Cài đặt (nhanh hơn hẳn vì không qua
 * server trung gian api.telegram.org).
 *
 * Mô hình:
 * - Bot API file_id → TDLib `getRemoteFile` → file nội bộ → `downloadFile(offset, limit)`
 *   tải CỬA SỔ [offset, offset+limit) với limit = [WINDOW_LIMIT_BYTES] — KHÔNG kéo trọn
 *   file về đĩa: cache chỉ lớn bằng phần đã xem + cửa sổ nhìn trước (~2 chunk).
 * - Byte đọc được nằm trong cửa sổ [downloadOffset, downloadOffset+prefix): mở ở giữa chunk
 *   thì đặt offset = vị trí cần; đọc vượt đầu cửa sổ (prefix đã chạm limit) → dời cửa sổ
 *   tới điểm đọc; tua NGƯỢC trước cửa sổ cũng dời về — TDLib giữ phần đã tải trên đĩa.
 * - Prefetch: chunk kế khởi động khi chunk hiện tại được 50%; dây chuyền chỉ khi chunk
 *   ĐÃ TẢI HẾT (tức người xem đã đi qua tới đó) — không tự tải hết file. Đóng player →
 *   [shutdown] huỷ download đang chạy.
 */
@UnstableApi
class TdStreamDataSource(
    private val node: Node,
    private val chunks: List<Chunk>,
    private val td: TdFileClient,
    private val prefetchExecutor: Executor,
    private val shutdown: AtomicBoolean = AtomicBoolean(false),
    private val windowAlignBytes: Long = WINDOW_ALIGN_BYTES,
    private val windowLimitBytes: Long = WINDOW_LIMIT_BYTES,
) : DataSource {
    private var opened = false
    private var position = 0L
    private var bytesRemaining = 0L
    private var currentReader: RandomAccessFile? = null
    private var currentChunkIdx = -1

    private val states = HashMap<Int, ChunkState>()

    @Volatile
    private var lastPrefetchIdx = -1

    private var streamExecutor = Executors.newCachedThreadPool()

    /** Trạng thái cửa sổ tải của một chunk — reader chờ trên [lock] khi cần byte chưa về. */
    private inner class ChunkState(
        val idx: Int,
    ) {
        val lock = Object()

        @Volatile
        var fileId = -1

        @Volatile
        var localPath: String? = null

        @Volatile
        var windowStart = 0L

        @Volatile
        var prefix = 0L

        @Volatile
        var completed = false

        @Volatile
        var failure: IOException? = null

        @Volatile
        var started = false

        /** Một watcher (watchWindow) đang sống cho chunk này — dùng để tránh tái kích hoạt trùng. */
        @Volatile
        var watching = false

        @Volatile
        var overlapFired = false

        /** Byte xa nhất đọc được tính từ [within] (chỉ hợp lệ khi within >= windowStart). */
        fun readableEnd(
            within: Long,
            chunkLen: Long,
        ): Long =
            when {
                completed -> chunkLen
                within >= windowStart -> minOf(chunkLen, windowStart + prefix)
                else -> 0L
            }

        fun update(s: TdFileState) {
            synchronized(lock) {
                // Bỏ qua update TRỄ của cửa sổ cũ: sau khi seek đã dời windowStart lên cao,
                // update cũ (offset nhỏ) mà ghi đè sẽ làm reader chờ nhầm vùng → treo.
                if (!s.completed && s.downloadOffset < windowStart) {
                    lock.notifyAll()
                    return
                }
                fileId = s.fileId
                if (s.localPath.isNotBlank()) localPath = s.localPath
                windowStart = s.downloadOffset
                prefix = s.downloadedPrefixSize
                completed = s.completed
                lock.notifyAll()
            }
        }

        fun fail(cause: Throwable) {
            synchronized(lock) {
                if (failure == null) failure = IOException("td chunk $idx tải lỗi: ${cause.message}", cause)
                lock.notifyAll()
            }
        }
    }

    override fun open(dataSpec: DataSpec): Long {
        val total = node.sizeBytes
        position = dataSpec.position.coerceIn(0L, total)
        bytesRemaining = total - position
        if (streamExecutor.isShutdown) streamExecutor = Executors.newCachedThreadPool()
        lastPrefetchIdx = -1
        opened = true
        return bytesRemaining
    }

    override fun read(
        buffer: ByteArray,
        offset: Int,
        readLength: Int,
    ): Int {
        if (readLength == 0) return 0
        if (!opened || bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        return try {
            readInternal(buffer, offset, readLength)
        } catch (e: Exception) {
            Timber.w(e, "td stream read lỗi tại %d", position)
            throw IOException("đọc td stream thất bại tại $position: ${e.message}", e)
        }
    }

    private fun readInternal(
        buffer: ByteArray,
        offset: Int,
        readLength: Int,
    ): Int {
        val chunkSize = node.chunkSize.toLong()
        val chunkIdx = (position / chunkSize).toInt()
        val within = position % chunkSize
        val chunkLen = chunks[chunkIdx].plainSizeBytes

        val st = ensureChunk(chunkIdx, within, PRIORITY_FOREGROUND)
        // Điểm đọc nằm ngoài cửa sổ (trước windowStart, hoặc cửa sổ đã chạm limit) →
        // dời cửa sổ TDLib tới điểm cần thay vì chờ tải lọt phần giữa ("tua là đứng im").
        requestWindow(st, within)

        val end = waitReadable(st, within, chunkLen)
        val path = st.localPath ?: throw IOException("chunk $chunkIdx chưa có file local trong TDLib")
        val reader = readerFor(chunkIdx, path)
        reader.seek(within)

        val want = minOf(readLength.toLong(), chunkLen - within, end - within, bytesRemaining).toInt()
        if (want <= 0) return C.RESULT_END_OF_INPUT
        val got = reader.read(buffer, offset, want)
        if (got <= 0) return C.RESULT_END_OF_INPUT

        position += got
        bytesRemaining -= got
        return got
    }

    /**
     * Dời cửa sổ tải TDLib tới vị trí cần đọc. Offset align xuống [windowAlignBytes]
     * (TDLib tải theo part 256KB; align tránh lỗi offset lẻ). Cập nhật lạc quan
     * windowStart/prefix — updateFile kế tiếp sẽ chính xác hoá; thất bại → fail để
     * ExoPlayer báo lỗi (nút Thử lại) thay vì treo im.
     */
    private fun requestWindow(
        st: ChunkState,
        within: Long,
    ) {
        if (st.completed) return
        val head = st.windowStart + st.prefix
        val readable = within >= st.windowStart && within < head
        if (readable) return
        // Ngoài cửa sổ hiện tại: vượt [windowStart, windowStart+limit) là cửa sổ đã ĐẦY
        // (TDLib dừng ở limit, KHÔNG tự tải thêm) → phải dời; trước windowStart → tua
        // ngược; còn lại → byte vẫn đang tới, chờ update.
        val tooFar = within >= st.windowStart + windowLimitBytes
        if (within >= st.windowStart && !tooFar) return
        val aligned = within / windowAlignBytes * windowAlignBytes
        st.windowStart = aligned
        st.prefix = 0
        val fid = st.fileId
        if (fid >= 0) {
            streamExecutor.execute {
                runBlocking {
                    val moved = td.startDownload(fid, aligned, PRIORITY_FOREGROUND, windowLimitBytes)
                    if (moved != null) st.update(moved) else st.fail(IOException("downloadFile thất bại khi seek"))
                    // Watcher đã thoát vì cửa sổ cũ đầy → tái kích hoạt cho cửa sổ mới
                    val respawn =
                        synchronized(st.lock) {
                            !st.watching && !st.completed && !shutdown.get() && st.windowStart == aligned
                        }
                    if (respawn) watchWindow(st, fid, PRIORITY_FOREGROUND)
                }
            }
        }
        // fileId chưa có (đang resolve) → runChunk đọc st.windowStart lúc startDownload
    }

    /** Chờ tới khi [within] có ít nhất 1 byte đọc được (hoặc xong/lỗi/đóng). */
    private fun waitReadable(
        st: ChunkState,
        within: Long,
        chunkLen: Long,
    ): Long {
        var lastEnd = -1L
        var stagnantRounds = 0
        synchronized(st.lock) {
            while (opened &&
                st.failure == null &&
                st.readableEnd(within, chunkLen) <= within
            ) {
                st.lock.wait(PROGRESS_WATCHDOG_MS)
                // Watchdog: cửa sổ không nhúc nhích quá nhiều hiệp → lỗi hoá (ExoPlayer
                // hiện nút Thử lại) thay vì treo im vĩnh viễn.
                val e = st.readableEnd(within, chunkLen)
                if (e == lastEnd) {
                    stagnantRounds++
                    if (stagnantRounds >= WATCHDOG_MAX_ROUNDS) {
                        throw IOException("tải chunk ${st.idx} không tiến triển (timeout)")
                    }
                } else {
                    stagnantRounds = 0
                    lastEnd = e
                }
            }
            st.failure?.let { throw it }
        }
        val end = st.readableEnd(within, chunkLen)
        if (end <= within) throw IOException("stream đóng trong lúc chờ byte của chunk ${st.idx}")
        return end
    }

    @Synchronized
    private fun readerFor(
        chunkIdx: Int,
        path: String,
    ): RandomAccessFile {
        currentReader?.takeIf { currentChunkIdx == chunkIdx }?.let { return it }
        currentReader?.close()
        return RandomAccessFile(java.io.File(path), "r").also {
            currentReader = it
            currentChunkIdx = chunkIdx
        }
    }

    /** Đảm bảo chunk đang được TDLib tải (resolve remote id + startDownload + theo dõi). */
    private fun ensureChunk(
        idx: Int,
        fromOffset: Long,
        priority: Int,
    ): ChunkState {
        val st = synchronized(states) { states.getOrPut(idx) { ChunkState(idx) } }
        if (st.started) return st
        st.started = true
        st.windowStart = fromOffset
        streamExecutor.execute { runChunk(st, priority) }
        return st
    }

    /** Nhiệm vụ nền: resolve → theo dõi cửa sổ tải của chunk. */
    private fun runChunk(
        st: ChunkState,
        priority: Int,
    ) {
        runBlocking {
            try {
                val chunk = chunks[st.idx]
                val remoteId = chunk.tgFileId ?: throw IOException("chunk ${st.idx} chưa có fileId")
                val resolved =
                    td.resolveRemoteFile(remoteId)
                        ?: throw IOException("TDLib không resolve được file của chunk ${st.idx}")
                st.update(resolved)
                // Đọc windowStart MỚI NHẤT — seek có thể đã dời cửa sổ trong lúc resolve
                watchWindow(st, resolved.fileId, priority)
            } catch (e: Exception) {
                st.fail(e)
            }
        }
    }

    /**
     * Theo dõi MỘT cửa sổ tải: thoát khi file xong (→ dây chuyền prefetch), khi cửa sổ
     * chạm limit (đọc vượt sẽ dời cửa sổ + tái kích hoạt watcher), hoặc shutdown (→ huỷ).
     */
    private suspend fun watchWindow(
        st: ChunkState,
        fid: Int,
        priority: Int,
    ) {
        var fullyDone = false
        var watchedFrom = -1L
        st.watching = true
        try {
            td.startDownload(fid, st.windowStart, priority, windowLimitBytes)?.let(st::update)
            watchedFrom = st.windowStart
            td.watchFile(fid)
                .takeWhile { s ->
                    st.update(s)
                    maybeOverlapPrefetch(st, s)
                    if (s.completed) fullyDone = true
                    val windowFull =
                        !s.completed &&
                            s.downloadOffset + s.downloadedPrefixSize >= st.windowStart + windowLimitBytes
                    !s.completed && !windowFull && !shutdown.get()
                }
                .collect()
            val respawn =
                synchronized(st.lock) {
                    st.watching = false
                    !st.completed && !shutdown.get() && st.windowStart != watchedFrom
                }
            when {
                fullyDone -> onChunkComplete(st.idx)
                shutdown.get() -> td.cancelDownload(fid)
                respawn -> streamExecutor.execute { runBlocking { watchWindow(st, fid, priority) } }
            }
        } catch (e: Exception) {
            synchronized(st.lock) { st.watching = false }
            throw e
        }
    }

    /** Chunk được 50% → khởi động chunk kế ngay (hai chunk hút băng thông chồng nhau). */
    private fun maybeOverlapPrefetch(
        st: ChunkState,
        s: TdFileState,
    ) {
        if (st.overlapFired) return
        val chunkLen = chunks[st.idx].plainSizeBytes
        val covered = if (s.completed) chunkLen else s.downloadOffset + s.downloadedPrefixSize
        if (covered * 2 >= chunkLen) {
            st.overlapFired = true
            prefetch(st.idx + 1)
        }
    }

    /** Dây chuyền tới hết file — giống chiến lược tải-trọn-video của NodeStreamDataSource. */
    private fun onChunkComplete(idx: Int) {
        val next = idx + 1
        if (next < chunks.size && !shutdown.get()) prefetch(next)
    }

    private fun prefetch(nextIdx: Int) {
        if (nextIdx >= chunks.size || lastPrefetchIdx == nextIdx || shutdown.get()) return
        lastPrefetchIdx = nextIdx
        prefetchExecutor.execute {
            runCatching { ensureChunk(nextIdx, 0L, PRIORITY_BACKGROUND) }
                .onFailure { Timber.w(it, "td prefetch chunk %d lỗi", nextIdx) }
        }
    }

    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
        // Không cần báo cáo băng thông
    }

    override fun getUri() = "tgvault://tdstream/${node.id}".toUri()

    override fun close() {
        opened = false
        // KHÔNG cancel download TDLib: cửa sổ tải tự dừng ở limit của nó — phần đã tải
        // giữ lại để lần mở sau đọc tiếp ngay. Chỉ shutdown (player bị huỷ) mới cancel.
        synchronized(states) {
            states.values.forEach { st -> synchronized(st.lock) { st.lock.notifyAll() } }
        }
        currentReader?.close()
        currentReader = null
        currentChunkIdx = -1
    }

    /** Factory cho DefaultMediaSourceFactory: một node = một stream TDLib. */
    @UnstableApi
    class Factory(
        private val node: Node,
        private val chunks: List<Chunk>,
        private val td: TdFileClient,
    ) : ShutdownableDataSourceFactory {
        private val executor: Executor = Executors.newSingleThreadExecutor()
        private val shutdown = AtomicBoolean(false)

        override fun shutdown() {
            shutdown.set(true)
        }

        override fun createDataSource(): DataSource =
            TdStreamDataSource(
                node = node,
                chunks = chunks,
                td = td,
                prefetchExecutor = executor,
                shutdown = shutdown,
            )
    }

    companion object {
        /** Chunk đang phát — ưu tiên tối đa. */
        private const val PRIORITY_FOREGROUND = 32

        /** Chunk prefetch ngầm — thấp hơn foreground nhưng vẫn cao. */
        private const val PRIORITY_BACKGROUND = 16

        /** Offset cửa sổ tải align 1MB (bội số part 256KB của TDLib). */
        const val WINDOW_ALIGN_BYTES = 1024L * 1024

        /** Giới hạn mỗi cửa sổ tải (limit của downloadFile):16MB — không kéo trọn file. */
        const val WINDOW_LIMIT_BYTES = 16L * 1024 * 1024

        /** Watchdog: 5s/hiệp × 4 hiệp không tiến triển → lỗi hoá thay vì treo im. */
        private const val PROGRESS_WATCHDOG_MS = 5_000L
        private const val WATCHDOG_MAX_ROUNDS = 4
    }
}

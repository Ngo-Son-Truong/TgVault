package com.tgvault.app.core.playback

import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.tgvault.app.data.remote.TelegramGateway
import com.tgvault.app.domain.model.Chunk
import com.tgvault.app.domain.model.Node
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * DataSource của ExoPlayer đọc TRỰC TIẾP từ các chunk trên Telegram (streaming thật):
 * - Vị trí đọc → (chunk idx, offset trong chunk) theo chunkSize đều (chunk cuối ngắn hơn).
 * - READ-THROUGH: chunk đang tải vẫn đọc được — byte nào về tới đâu phát tới đó
 *   (không chờ trọn chunk 19 MiB như trước), cache dần vào `chunk_N.part` → đủ thì đổi tên.
 * - TẢI ĐA LUỒNG: mỗi chunk chia thành nhiều đoạn [SEGMENT_SIZE_BYTES] tải SONG SONG bằng
 *   Range request (Telegram DC xa → 1 kết nối TCP bị giới hạn bởi RTT; 4 kết nối thường
 *   nhanh gấp 3-4 lần). Byte chỉ báo "sẵn sàng" theo prefix liên tục nên playback vẫn tuần
 *   tự, chất lượng file gốc không đổi. Tiến độ từng đoạn lưu sidecar `chunk_N.prog` →
 *   đứt giữa chừng resume đúng từng đoạn (kể cả khi .part là file sparse).
 * - Chunk tải qua Range request (Telegram hỗ trợ 206 — đã xác minh Q6), cache đĩa
 *   `cacheDir/stream/<nodeId>/`, LRU giữ tối đa [MAX_CACHED_CHUNKS] chunk.
 * - TẢI TRỌN VIDEO tối đa song song: chunk xong → nối dây chuyền tải chunk kế TỚI HẾT
 *   file; chunk kế còn khởi động sớm khi chunk hiện tại được 50%. Cache theo TỔNG DUNG
 *   LƯỢNG [MAX_CACHE_BYTES] (không giới hạn số chunk — tránh xoá rồi phải tải lại).
 *   Dừng hẳn khi [shutdown] bật (player bị huỷ — khác với close() của load task).
 *
 * Node mã hoá (M7-2): ciphertext chảy qua ống (PipedInput/Output) → Tink giải mã streaming
 * thẳng xuống file cache plaintext — không còn pha "tải xong rồi giải mã" hai bước.
 * Cache luôn là plaintext, xoá theo LRU + khi khoá app (SPEC §12).
 * Mọi lỗi được gói thành IOException để ExoPlayer đưa về trạng thái lỗi chuẩn.
 */
@UnstableApi
class NodeStreamDataSource(
    private val node: Node,
    private val chunks: List<Chunk>,
    private val gateway: TelegramGateway,
    private val nodeCacheDir: File,
    private val prefetchExecutor: Executor,
    private val cipher: com.tgvault.app.core.crypto.NodeCipher? = null,
    private val segmentSizeBytes: Long = SEGMENT_SIZE_BYTES,
    private val maxCacheBytes: Long = MAX_CACHE_BYTES,
    private val shutdown: java.util.concurrent.atomic.AtomicBoolean =
        java.util.concurrent.atomic.AtomicBoolean(false),
) : DataSource {
    private var opened = false
    private var position = 0L
    private var bytesRemaining = 0L
    private var currentReader: RandomAccessFile? = null
    private var currentChunkIdx = -1

    /** Chống spam prefetch: chunk kế đã được xếp hàng trong phiên open() hiện tại. */
    @Volatile
    private var lastPrefetchIdx = -1

    /** chunk idx → tiến trình tải đang chạy (file .part, byte về dần). */
    private val partials = HashMap<Int, PartialChunk>()

    // ExoPlayer đóng DataSource khi buffer đầy rồi MỞ LẠI cùng instance khi cần thêm dữ liệu —
    // executor shutdown trong close() phải được dựng lại ở open() kế tiếp.
    private var streamExecutor = Executors.newCachedThreadPool()

    /** Trạng thái một chunk đang tải dở — reader chờ trên [lock] khi cần byte chưa về. */
    private inner class PartialChunk(
        val idx: Int,
    ) {
        val lock = Object()
        val partFile = File(nodeCacheDir, "chunk_$idx.part")
        val progressFile = File(nodeCacheDir, "chunk_$idx.prog")

        /** Số byte plaintext SẴN SÀNG = prefix liên tục (đoạn 0..k đã đủ + đoạn k+1 một phần). */
        @Volatile
        var available = 0L

        @Volatile
        var done = false

        @Volatile
        var failure: IOException? = null

        private var segWritten: LongArray? = null
        private var segSize = 0L
        private var segTotal = 0L
        private var pendingFlush = 0L
        private var overlapFired = false

        fun fail(cause: Throwable) {
            synchronized(lock) {
                if (failure == null) failure = IOException("chunk $idx tải lỗi: ${cause.message}", cause)
                done = true
                lock.notifyAll()
            }
        }

        /** Luồng tuần tự (mã hoá): cộng dồn trực tiếp vào prefix. */
        fun addBytes(count: Int) {
            synchronized(lock) {
                available += count
                lock.notifyAll()
            }
        }

        /**
         * Khởi tạo bảng đoạn + resume: đọc sidecar .prog (đúng từng đoạn, kể cả file sparse);
         * không có sidecar mà còn .part → legacy tuần tự: coi độ dài file là prefix liên tục.
         */
        fun initSegments(
            segCount: Int,
            segSize: Long,
            total: Long,
        ) {
            synchronized(lock) {
                this.segSize = segSize
                this.segTotal = total
                val saved = readProgress(segCount, segSize, total)
                val fresh = saved == null && !partFile.exists()
                val counts = saved ?: legacyPrefixCounts(segCount, segSize, total)
                segWritten = counts
                available = computePrefix(counts)
                // File mới tinh: ghi sidecar toàn 0 NGAY để nếu app chết giữa chừng, lần sau
                // resume theo sidecar thay vì nhầm file sparse (.part song song) với prefix
                // tuần tự — legacy fallback chỉ đúng cho .part từ bản tải tuần tự cũ.
                if (fresh) writeProgressLocked()
            }
        }

        private fun legacyPrefixCounts(
            segCount: Int,
            segSize: Long,
            total: Long,
        ): LongArray {
            val len = if (partFile.exists()) partFile.length().coerceIn(0L, total) else 0L
            return LongArray(segCount) { i ->
                val segLen = minOf(segSize, total - i * segSize)
                (len - i * segSize).coerceIn(0L, segLen)
            }
        }

        private fun computePrefix(counts: LongArray): Long {
            var sum = 0L
            for (i in counts.indices) {
                val segLen = minOf(segSize, segTotal - i * segSize)
                if (counts[i] >= segLen) {
                    sum += segLen
                } else {
                    sum += counts[i]
                    break
                }
            }
            return sum
        }

        fun segmentWritten(seg: Int): Long = synchronized(lock) { segWritten?.get(seg) ?: 0L }

        fun segmentRemaining(seg: Int): Long =
            synchronized(lock) {
                val counts = segWritten ?: return@synchronized 0L
                minOf(segSize, segTotal - seg * segSize) - counts[seg]
            }

        /** Đoạn [seg] nhận thêm [count] byte — prefix chỉ dài ra khi các đoạn TRƯỚC đã đủ. */
        fun addBytes(
            seg: Int,
            count: Int,
        ) {
            var fireOverlap = false
            synchronized(lock) {
                val counts = segWritten ?: return
                counts[seg] += count
                available = computePrefix(counts)
                pendingFlush += count
                if (pendingFlush >= PROGRESS_FLUSH_BYTES) {
                    writeProgressLocked()
                    pendingFlush = 0
                }
                // Chunk tải được 50% → khởi động chunk kế NGAY (2 chunk chồng nhau,
                // gấp đôi số kết nối đang hút băng thông thay vì chờ tải xong hẳn).
                if (!overlapFired && segTotal > 0 && available * 2 >= segTotal) {
                    overlapFired = true
                    fireOverlap = true
                }
                lock.notifyAll()
            }
            if (fireOverlap && idx + 1 < chunks.size && !shutdown.get()) prefetch(idx + 1)
        }

        /** Ghi tiến độ đoạn ra sidecar (gọi khi kết thúc/lỗi để resume chính xác). */
        fun flushProgress() {
            synchronized(lock) { writeProgressLocked() }
        }

        private fun writeProgressLocked() {
            val counts = segWritten ?: return
            runCatching {
                progressFile.writeText(
                    buildString {
                        append("v1 ").append(counts.size).append(' ').append(segSize).append(' ').append(segTotal)
                        counts.forEach { append(' ').append(it) }
                    },
                )
            }
        }

        private fun readProgress(
            segCount: Int,
            segSize: Long,
            total: Long,
        ): LongArray? =
            runCatching {
                if (!progressFile.exists() || !partFile.exists()) return null
                val tokens = progressFile.readText().trim().split(" ")
                if (tokens.size != segCount + PROGRESS_HEADER_TOKENS) return null
                val headerOk = tokens[0] == "v1" && tokens[1].toInt() == segCount
                val layoutOk = tokens[2].toLong() == segSize && tokens[3].toLong() == total
                if (!headerOk || !layoutOk) return null
                LongArray(segCount) { i ->
                    val segLen = minOf(segSize, total - i * segSize)
                    tokens[i + PROGRESS_HEADER_TOKENS].toLong().coerceIn(0L, segLen)
                }
            }.getOrNull()

        fun finishOk() {
            synchronized(lock) {
                done = true
                lock.notifyAll()
            }
        }

        /** Còn phải chờ byte: chưa đủ, chưa xong, chưa lỗi và stream còn mở. */
        fun waitingForMore(
            need: Long,
            streamOpened: Boolean,
        ): Boolean = available < need && !done && failure == null && streamOpened
    }

    override fun open(dataSpec: DataSpec): Long {
        val total = node.sizeBytes
        position = dataSpec.position.coerceIn(0L, total)
        bytesRemaining = total - position
        if (streamExecutor.isShutdown) {
            streamExecutor = Executors.newCachedThreadPool()
        }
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
            Timber.w(e, "stream read lỗi tại %d", position)
            throw IOException("đọc chunk stream thất bại tại $position: ${e.message}", e)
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

        // Chờ tới khi có ít nhất 1 byte mới tại vị trí cần đọc (read-through)
        var avail = waitForBytes(chunkIdx, within + 1)
        var reader = openReader(chunkIdx)
        if (reader == null) {
            // Chunk hoàn chỉnh vừa bị evict đúng lúc mở (cache quá nhỏ) → tải lại rồi đọc .part
            synchronized(partials) { partials.remove(chunkIdx) }
            avail = waitForBytes(chunkIdx, within + 1)
            reader = openReader(chunkIdx)
                ?: throw java.io.FileNotFoundException("chunk $chunkIdx bị evict liên tục")
        }
        reader.seek(within)

        val want = minOf(readLength.toLong(), chunkLen - within, avail - within, bytesRemaining).toInt()
        if (want <= 0) return C.RESULT_END_OF_INPUT
        val got = reader.read(buffer, offset, want)
        if (got <= 0) return C.RESULT_END_OF_INPUT

        position += got
        bytesRemaining -= got

        // Prefetch SỚM chunk kế — hai nhịp:
        //  (a) chunk hiện tại đã cache đủ → mạng đang rảnh, tải trước chunk kế NGAY,
        //      không đợi tới byte cuối (trước đây chỉ prefetch ở ranh giới → chunk kế
        //      bắt đầu tải đúng lúc playback cần nó → khựng 1-2s ở mỗi ranh giới);
        //  (b) chạm byte cuối chunk hiện tại → fallback nếu (a) chưa kịp chạy.
        if (chunkIdx + 1 < chunks.size && (isComplete(chunkIdx) || within + got >= chunkLen)) {
            prefetch(chunkIdx + 1)
        }
        return got
    }

    /**
     * Số byte plaintext sẵn sàng của [chunkIdx], chặn tới khi có ≥ [need] byte
     * (hoặc tải xong/lỗi). Ném IOException khi tải lỗi hoặc thiếu byte sau khi xong.
     */
    private fun waitForBytes(
        chunkIdx: Int,
        need: Long,
    ): Long {
        val chunkLen = chunks[chunkIdx].plainSizeBytes
        if (isComplete(chunkIdx)) return chunkLen
        val holder = ensureStreaming(chunkIdx)
        synchronized(holder.lock) {
            while (holder.waitingForMore(need, opened)) {
                holder.lock.wait()
            }
            holder.failure?.let { throw it }
        }
        // done mà thiếu byte → coi như lỗi thay vì trả EOF giữa chừng
        if (holder.available < need && holder.done) {
            throw IOException("chunk $chunkIdx tải thiếu: ${holder.available}/$chunkLen")
        }
        return maxOf(holder.available, completeLength(chunkIdx))
    }

    @Synchronized
    private fun openReader(chunkIdx: Int): RandomAccessFile? {
        if (currentChunkIdx == chunkIdx && currentReader != null) return currentReader
        currentReader?.close()
        if (chunkIdx > currentChunkIdx) evictOldChunks() // dọn chunk đã qua khi tiến tới
        val file =
            if (isComplete(chunkIdx)) {
                chunkFile(chunkIdx).also { it.setLastModified(System.currentTimeMillis()) }
            } else {
                ensureStreaming(chunkIdx).partFile
            }
        currentReader =
            try {
                RandomAccessFile(file, "r")
            } catch (e: java.io.FileNotFoundException) {
                // Race: .part vừa rename thành cache hoàn chỉnh giữa lúc check và mở file
                // (prefetch dây chuyền làm rename xảy ra sớm hơn) → mở lại bản final.
                try {
                    RandomAccessFile(chunkFile(chunkIdx), "r")
                } catch (e2: java.io.FileNotFoundException) {
                    // Chunk hoàn chỉnh cũng vừa bị evict → báo null để readInternal tải lại
                    currentChunkIdx = -1
                    return null
                }
            }
        currentChunkIdx = chunkIdx
        return currentReader
    }

    /** Bắt đầu (hoặc lấy) tiến trình tải chunk — trả ngay, download chạy trên streamExecutor. */
    private fun ensureStreaming(chunkIdx: Int): PartialChunk =
        synchronized(partials) {
            partials.getOrPut(chunkIdx) {
                val holder = PartialChunk(chunkIdx)
                if (isComplete(chunkIdx)) {
                    holder.available = chunks[chunkIdx].plainSizeBytes
                    holder.finishOk()
                } else {
                    streamExecutor.execute { downloadChunk(holder) }
                }
                holder
            }
        }

    /** Tải chunk về file .part (byte về dần); xong → rename thành cache hoàn chỉnh. */
    private fun downloadChunk(holder: PartialChunk) {
        val chunkIdx = holder.idx
        val chunk = chunks[chunkIdx]
        try {
            nodeCacheDir.mkdirs()
            runBlocking {
                val fileId = chunk.tgFileId ?: throw IOException("chunk $chunkIdx chưa có fileId")
                val path = gateway.resolveFilePath(fileId)
                if (cipher == null) {
                    downloadSegments(holder, path, chunk.plainSizeBytes)
                } else {
                    // Mã hoá: Tink streaming cần ciphertext TUẦN TỰ → không chia đoạn, không resume
                    holder.partFile.delete()
                    holder.progressFile.delete()
                    java.io.FileOutputStream(holder.partFile, false).use { rawOut ->
                        val sink = CountingOutputStream(rawOut, holder)
                        downloadEncrypted(path, chunkIdx, sink)
                    }
                }
            }
            // Dù đang đóng DataSource: vẫn cố rename vào cache nếu đã đủ byte (phục vụ lần mở sau)
            finishChunk(holder)
        } catch (e: Exception) {
            // Giữ .part + sidecar để lần thử sau resume đúng từng đoạn; fail holder để reader thoát
            holder.flushProgress()
            holder.fail(e)
            if (cipher != null) holder.partFile.delete()
            synchronized(partials) { if (partials[chunkIdx] === holder) partials.remove(chunkIdx) }
        }
    }

    /**
     * Tải chunk bằng NHIỀU KẾT NỐI SONG SONG: chia thành các đoạn [segmentSizeBytes],
     * mỗi đoạn một Range request ghi tại offset cố định của .part (file sparse).
     * Playback chỉ thấy prefix liên tục ([PartialChunk.available]) nên vẫn tuần tự chuẩn.
     */
    private suspend fun downloadSegments(
        holder: PartialChunk,
        path: String,
        total: Long,
    ) {
        val segSize = segmentSizeBytes
        val segCount = ((total + segSize - 1) / segSize).toInt().coerceAtLeast(1)
        holder.initSegments(segCount, segSize, total)
        if (holder.available == total) return // .part đã đủ từ lần trước — chờ finishChunk rename
        coroutineScope {
            val jobs = mutableListOf<kotlinx.coroutines.Deferred<Unit>>()
            for (seg in 0 until segCount) {
                if (holder.segmentRemaining(seg) <= 0) continue
                jobs +=
                    async(Dispatchers.IO) {
                        if (shutdown.get()) throw IOException("stream đã đóng (player release)")
                        val offset = seg * segSize + holder.segmentWritten(seg)
                        val segEnd = minOf((seg + 1) * segSize, total)
                        RandomAccessFile(holder.partFile, "rw").use { raf ->
                            raf.seek(offset)
                            gateway.download(path, SegmentOutputStream(raf, holder, seg), offset until segEnd)
                        }
                    }
            }
            jobs.forEach { it.await() } // một đoạn lỗi → huỷ các đoạn còn lại, ném ra ngoài
        }
    }

    /** Sink ghi tại offset cố định của một đoạn (mỗi đoạn một RandomAccessFile riêng). */
    private inner class SegmentOutputStream(
        private val raf: RandomAccessFile,
        private val holder: PartialChunk,
        private val seg: Int,
    ) : OutputStream() {
        override fun write(b: Int) {
            raf.write(b)
            holder.addBytes(seg, 1)
        }

        override fun write(
            b: ByteArray,
            off: Int,
            len: Int,
        ) {
            raf.write(b, off, len)
            holder.addBytes(seg, len)
        }

        override fun flush() = Unit

        override fun close() = raf.close()
    }

    /** Ciphertext → ống → Tink giải mã streaming thẳng xuống sink (plaintext về dần). */
    private suspend fun downloadEncrypted(
        path: String,
        chunkIdx: Int,
        sink: OutputStream,
    ) {
        val aad = com.tgvault.app.core.crypto.CryptoScheme.chunkAad(node.id, chunkIdx, node.chunkCount)
        val pipeOut = PipedOutputStream()
        val pipeIn = PipedInputStream(pipeOut, PIPE_BUFFER_BYTES)
        val nodeCipher = checkNotNull(cipher) { "cipher bắt buộc cho chunk mã hoá" }
        val decryptError = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        val decryptThread =
            thread(name = "tgvault-dec-$chunkIdx") {
                try {
                    nodeCipher.newDecryptingStream(pipeIn, aad).use { dec -> dec.copyTo(sink) }
                    sink.flush()
                } catch (e: Throwable) {
                    decryptError.set(e)
                    // Đóng đầu vào để gateway.download thoát khỏi ghi ống ngay
                    runCatching { pipeIn.close() }
                }
            }
        var downloadError: Exception? = null
        try {
            gateway.download(path, pipeOut, null)
        } catch (e: Exception) {
            downloadError = e
        } finally {
            runCatching { pipeOut.close() }
        }
        try {
            decryptThread.join()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("giải mã chunk $chunkIdx bị gián đoạn", e)
        }
        decryptError.get()?.let { throw IOException("giải mã chunk $chunkIdx lỗi: ${it.message}", it) }
        if (downloadError != null) throw downloadError
    }

    /** Download xong: đủ byte → rename .part → cache chính thức; thiếu → lỗi. */
    private fun finishChunk(holder: PartialChunk) {
        val chunkIdx = holder.idx
        val chunk = chunks[chunkIdx]
        if (holder.available == chunk.plainSizeBytes) {
            val target = chunkFile(chunkIdx)
            if (holder.partFile.renameTo(target)) {
                holder.progressFile.delete()
                target.setLastModified(System.currentTimeMillis())
                evictOldChunks()
            }
            // renameTo thất bại: giữ .part — lần sau resumeFrom == full → thử rename lại
            holder.finishOk()
            // DÂY CHUYỀN TỚI HẾT FILE: tải trọn video nhanh nhất có thể — playback chỉ
            // đọc từ cache lớn dần, không bao giờ chờ mạng ở ranh giới chunk. Dừng khi
            // player bị huỷ (shutdown) — tránh tốn băng thông sau khi người dùng thoát.
            val next = chunkIdx + 1
            if (next < chunks.size && !shutdown.get()) {
                prefetch(next)
            }
        } else {
            // Thiếu byte (đứt mạng): giữ .part để resume; fail holder để reader/report lỗi
            holder.fail(IOException("chunk $chunkIdx tải thiếu: ${holder.available}/${chunk.plainSizeBytes}"))
        }
        synchronized(partials) { if (partials[chunkIdx] === holder) partials.remove(chunkIdx) }
    }

    private fun prefetch(nextIdx: Int) {
        if (lastPrefetchIdx == nextIdx || isComplete(nextIdx)) return
        lastPrefetchIdx = nextIdx
        prefetchExecutor.execute {
            runCatching { ensureStreaming(nextIdx) }
                .onFailure { Timber.w(it, "prefetch chunk %d lỗi", nextIdx) }
        }
    }

    private fun isComplete(idx: Int): Boolean = completeLength(idx) == chunks[idx].plainSizeBytes

    private fun completeLength(idx: Int): Long {
        val f = chunkFile(idx)
        return if (f.exists()) f.length() else -1L
    }

    /**
     * LRU theo TỔNG DUNG LƯỢNG: giữ trọn video trong cache, chỉ khi vượt [maxCacheBytes]
     * mới xoá chunk cũ nhất. KHI ĐANG PHÁT (currentChunkIdx >= 0) chỉ xoá chunk PHÍA SAU
     * vị trí đọc — xoá chunk sắp tới sẽ làm reader crash / tải lại tốn băng thông.
     */
    @Synchronized
    private fun evictOldChunks() {
        val files =
            nodeCacheDir.listFiles { f ->
                f.name.startsWith("chunk_") &&
                    f.extension != "tmp" &&
                    f.extension != "part" &&
                    f.extension != "prog"
            } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxCacheBytes) return
        val activeIdx = currentChunkIdx
        files.sortedBy { it.lastModified() }
            .filter { f ->
                val idx = f.name.removePrefix("chunk_").toIntOrNull() ?: return@filter false
                activeIdx < 0 || idx < activeIdx
            }
            .forEach { f ->
                if (total > maxCacheBytes) {
                    total -= f.length()
                    f.delete()
                }
            }
    }

    private fun chunkFile(idx: Int) = File(nodeCacheDir, "chunk_$idx")

    /** Sink đếm byte: mỗi lần ghi → cập nhật [PartialChunk.available] + đánh thức reader. */
    private inner class CountingOutputStream(
        out: OutputStream,
        private val holder: PartialChunk,
    ) : OutputStream() {
        private val delegate = out

        override fun write(b: Int) {
            delegate.write(b)
            holder.addBytes(1)
        }

        override fun write(
            b: ByteArray,
            off: Int,
            len: Int,
        ) {
            delegate.write(b, off, len)
            holder.addBytes(len)
        }

        override fun flush() = delegate.flush()

        override fun close() = delegate.close()
    }

    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
        // Không cần báo cáo băng thông — analytics ngoài phạm vi SPEC
    }

    override fun getUri() = "tgvault://stream/${node.id}".toUri()

    override fun close() {
        opened = false
        // KHÔNG giết download ngầm: để chúng đổ đầy file .part — lần open() sau resume
        // từ đúng byte đã tải thay vì tải lại từ 0 (đây là nguồn gốc khựng định kỳ).
        synchronized(partials) {
            partials.values.forEach { p -> synchronized(p.lock) { p.lock.notifyAll() } }
        }
        currentReader?.close()
        currentReader = null
        currentChunkIdx = -1
    }

    /** Factory cho DefaultMediaSourceFactory: một node = một stream. */
    @UnstableApi
    class Factory(
        private val node: Node,
        private val chunks: List<Chunk>,
        private val gateway: TelegramGateway,
        private val streamCacheRoot: File,
        private val cipher: com.tgvault.app.core.crypto.NodeCipher? = null,
    ) : ShutdownableDataSourceFactory {
        // Executor dùng chung cho mọi DataSource của node này; player release → DataSource đóng.
        private val executor: Executor = Executors.newSingleThreadExecutor()

        /** Bật khi player bị HUỶ hẳn (retry/onCleared) → mọi download ngầm dừng, không tải tiếp. */
        private val shutdown = java.util.concurrent.atomic.AtomicBoolean(false)

        override fun shutdown() {
            shutdown.set(true)
        }

        override fun createDataSource(): DataSource =
            NodeStreamDataSource(
                node = node,
                chunks = chunks,
                gateway = gateway,
                nodeCacheDir = File(streamCacheRoot, node.id),
                prefetchExecutor = executor,
                cipher = cipher,
                shutdown = shutdown,
            )
    }

    companion object {
        /** Cache stream tối đa 3 GiB/node — đủ giữ trọn video thông thường. */
        const val MAX_CACHE_BYTES = 3L * 1024 * 1024 * 1024

        /** Đoạn tải song song 5 MiB — chunk 19 MiB = 4 kết nối đồng thời. */
        const val SEGMENT_SIZE_BYTES = 5L * 1024 * 1024

        /** Ghi sidecar tiến độ đoạn mỗi ~256 KiB (đủ mịn cho resume, không nóng đĩa). */
        private const val PROGRESS_FLUSH_BYTES = 256L * 1024

        /** "v1 <segCount> <segSize> <total>" = 4 token đầu sidecar. */
        private const val PROGRESS_HEADER_TOKENS = 4
        private const val PIPE_BUFFER_BYTES = 512 * 1024
    }
}

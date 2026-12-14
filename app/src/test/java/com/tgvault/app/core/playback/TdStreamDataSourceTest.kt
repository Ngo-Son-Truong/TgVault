package com.tgvault.app.core.playback

import android.net.Uri
import androidx.media3.datasource.DataSpec
import com.tgvault.app.core.tdlib.TdFileClient
import com.tgvault.app.core.tdlib.TdFileState
import com.tgvault.app.domain.model.Chunk
import com.tgvault.app.domain.model.Node
import com.tgvault.app.domain.model.NodeStatus
import com.tgvault.app.domain.model.NodeType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.RandomAccessFile
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** TdStreamDataSource: đọc xuyên prefix TDLib đang tải, xuyên ranh giới chunk, prefetch chain. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TdStreamDataSourceTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val chunkSize = 8
    private val chunkCount = 4

    // Nội dung gốc 30 byte: 4 chunk (8+8+8+6)
    private val content = "abcdefghijklmnopqrstuvwxyz0123".toByteArray()

    private lateinit var node: Node
    private lateinit var chunks: List<Chunk>

    @Before
    fun setUp() {
        node =
            Node(
                id = "n1",
                parentId = null,
                type = NodeType.FILE,
                name = "clip.mp4",
                nameNormalized = "clip.mp4",
                mimeType = "video/mp4",
                sizeBytes = content.size.toLong(),
                sha256 = null,
                chunkCount = chunkCount,
                chunkSize = chunkSize,
                encrypted = false,
                status = NodeStatus.READY,
                createdAt = 0,
                modifiedAt = 0,
                trashedAt = null,
                trashRootId = null,
            )
        chunks =
            (0 until chunkCount).map { i ->
                val start = i * chunkSize
                val len = minOf(chunkSize, content.size - start)
                Chunk(
                    id = i.toLong(),
                    nodeId = "n1",
                    idx = i,
                    plainSizeBytes = len.toLong(),
                    storedSizeBytes = len.toLong(),
                    tgChatId = -100,
                    tgMessageId = i.toLong(),
                    tgFileId = "file-$i",
                    tgFileUniqueId = null,
                    sha256 = null,
                )
            }
    }

    /** Giả lập TDLib: resolve ánh xạ file-N → chunk N; startDownload ghi file dần 2 byte/nhịp. */
    private inner class FakeTdClient : TdFileClient {
        val dir = tmp.newFolder("td")
        val downloads = AtomicInteger(0)
        val offsetByChunk = java.util.concurrent.ConcurrentHashMap<Int, Long>()
        private val flows = HashMap<Int, MutableStateFlow<TdFileState>>()
        private val chunkByFile = HashMap<Int, Int>()
        private var nextId = 0

        override suspend fun resolveRemoteFile(remoteFileId: String): TdFileState {
            val idx = remoteFileId.removePrefix("file-").toInt()
            val id = nextId++
            chunkByFile[id] = idx
            val st =
                TdFileState(
                    fileId = id,
                    size = chunks[idx].plainSizeBytes,
                    localPath = java.io.File(dir, "f$id").absolutePath,
                    downloadOffset = 0,
                    downloadedPrefixSize = 0,
                    completed = false,
                )
            flows[id] = MutableStateFlow(st)
            return st
        }

        override suspend fun startDownload(
            fileId: Int,
            offset: Long,
            priority: Int,
            limit: Long,
        ): TdFileState? {
            downloads.incrementAndGet()
            val flow = flows[fileId] ?: return null
            val idx = chunkByFile.getValue(fileId)
            offsetByChunk[idx] = offset
            thread {
                val start = idx * chunkSize
                val len = chunks[idx].plainSizeBytes.toInt()
                // limit > 0: chỉ ghi tới offset+limit (cửa sổ có giới hạn như TDLib thật)
                val cap = if (limit > 0) minOf(len.toLong(), offset + limit).toInt() else len
                RandomAccessFile(flow.value.localPath, "rw").use { raf ->
                    raf.seek(offset)
                    var p = offset.toInt()
                    while (p < cap) {
                        val n = minOf(2, cap - p)
                        raf.write(content, start + p, n)
                        p += n
                        flow.value =
                            flow.value.copy(
                                downloadOffset = offset,
                                downloadedPrefixSize = p.toLong() - offset,
                                completed = p >= len,
                            )
                        Thread.sleep(1)
                    }
                }
            }
            return flow.value
        }

        override fun watchFile(fileId: Int): Flow<TdFileState> = flows.getValue(fileId)

        override suspend fun cancelDownload(fileId: Int) = Unit
    }

    private fun newSource(
        td: TdFileClient,
        windowLimitBytes: Long = TdStreamDataSource.WINDOW_LIMIT_BYTES,
    ): TdStreamDataSource =
        TdStreamDataSource(
            node = node,
            chunks = chunks,
            td = td,
            prefetchExecutor = Executor { it.run() },
            windowAlignBytes = 1,
            windowLimitBytes = windowLimitBytes,
        )

    private fun readAll(ds: TdStreamDataSource): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(5) // cố tình nhỏ để đọc xuyên ranh giới chunk
        while (true) {
            val got = ds.read(buf, 0, buf.size)
            if (got == androidx.media3.common.C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, got)
        }
        return out.toByteArray()
    }

    private fun waitUntil(
        timeoutMs: Long = 5_000,
        cond: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("hết thời gian chờ điều kiện")
            }
            Thread.sleep(20)
        }
    }

    @Test
    fun `đọc xuyên prefix đang tải khớp nội dung gốc`() {
        val ds = newSource(FakeTdClient())
        ds.open(DataSpec(Uri.parse("tgvault://tdstream/n1")))
        assertArrayEquals(content, readAll(ds))
        ds.close()
    }

    @Test
    fun `seek vào giữa chunk trả đúng đuôi dữ liệu`() {
        val td = FakeTdClient()
        val ds = newSource(td)
        ds.open(DataSpec(Uri.parse("tgvault://tdstream/n1"), 11, androidx.media3.common.C.LENGTH_UNSET.toLong()))
        assertArrayEquals(content.copyOfRange(11, content.size), readAll(ds))
        ds.close()
        // Cửa sổ tải của chunk 1 phải bắt đầu ĐÚNG vị trí tua (offset 3) — không tải lại từ 0
        assertTrue(td.offsetByChunk[1] == 3L)
    }

    @Test
    fun `seek tới vùng chưa tải thì dời cửa sổ tới điểm tua — không chờ tải lọt`() {
        // Tua tới chunk 3 (byte 26, gần cuối file): cửa sổ phải đặt tại within=2 của chunk 3,
        // KHÔNG chờ chunk 0..2 tải xong → playback tiếp tục ngay.
        val td = FakeTdClient()
        val ds = newSource(td)
        ds.open(DataSpec(Uri.parse("tgvault://tdstream/n1"), 26, androidx.media3.common.C.LENGTH_UNSET.toLong()))
        assertArrayEquals(content.copyOfRange(26, content.size), readAll(ds))
        ds.close()
        assertTrue(td.offsetByChunk[3] == 2L)
    }

    @Test
    fun `cửa sổ giới hạn — đọc vượt limit thì dời cửa sổ, không tải trọn chunk`() {
        val td = FakeTdClient()
        // limit=4 byte: cửa sổ đầu của chunk0 chỉ tải [0,4) → đọc byte 4+ phải dời về 4
        val ds = newSource(td, windowLimitBytes = 4)
        ds.open(DataSpec(Uri.parse("tgvault://tdstream/n1")))
        assertArrayEquals(content, readAll(ds))
        ds.close()
        assertTrue("cửa sổ chunk0 phải dời tới byte 4", td.offsetByChunk[0] == 4L)
    }

    @Test
    fun `prefetch dây chuyền tự tải hết các chunk còn lại`() {
        val td = FakeTdClient()
        val ds = newSource(td)
        ds.open(DataSpec(Uri.parse("tgvault://tdstream/n1")))
        val buf = ByteArray(chunkSize)
        var read = 0
        while (read < chunkSize) {
            val got = ds.read(buf, read, chunkSize - read)
            if (got <= 0) break
            read += got
        }
        // Chỉ đọc chunk 0 — overlap 50% + dây chuyền phải khởi động tải chunk 1..3
        waitUntil { td.downloads.get() >= chunkCount }
        ds.close()
    }
}

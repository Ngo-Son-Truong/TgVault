package com.tgvault.app.core.thumb

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import androidx.core.graphics.scale
import com.tgvault.app.core.crypto.CryptoManager
import com.tgvault.app.core.crypto.CryptoScheme
import com.tgvault.app.core.crypto.NodeCipher
import com.tgvault.app.core.tdlib.TdlFileClient
import com.tgvault.app.core.tdlib.downloadImageChunkWithMtproto
import com.tgvault.app.data.local.dao.ChunkDao
import com.tgvault.app.data.local.entity.ChunkEntity
import com.tgvault.app.data.remote.GatewayHolder
import com.tgvault.app.domain.model.Node
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * M9-1: thumbnail ảnh cục bộ (tối đa 320px, WebP).
 *
 * Hai tầng cache: bộ nhớ (LruCache) + đĩa `cacheDir/thumbnails/<nodeId>.webp`.
 * Chỉ tải khi node là ảnh ≤ 1 chunk (tệp lớn hơn → caller dùng icon).
 * Chunk mã hoá (node.encrypted) → giải mã qua NodeCipher; không mở được khoá → null.
 * Tải qua MTProto (TDLib — cùng đường video, trực tiếp từ DC) trước; thất bại → Bot API.
 */
@Singleton
class ThumbnailCache
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val chunkDao: ChunkDao,
        private val gatewayHolder: GatewayHolder,
        private val cryptoManager: CryptoManager,
        private val tdFileClient: TdlFileClient,
    ) {
        private val thumbDir = File(context.cacheDir, "thumbnails")

        private val memoryCache =
            object : LruCache<String, Bitmap>(MEMORY_CACHE_BYTES) {
                override fun sizeOf(
                    key: String,
                    value: Bitmap,
                ): Int = value.byteCount
            }

        /**
         * Lấy thumbnail cho [node] (ảnh, ≤ 1 chunk, READY). Trả null khi không lấy được
         * (không phải ảnh / nhiều chunk / chưa upload xong / không giải mã được / lỗi mạng).
         */
        suspend fun get(node: Node): Bitmap? {
            if (!isImage(node.mimeType)) return null
            readCached(node.id)?.let { return it }
            // Chỉ tải lại từ Telegram khi ảnh ≤ 1 chunk; nhiều chunk mà không có cache → icon
            if (node.chunkCount != 1) return null
            val bmp = runCatching { loadAndDecode(node) }.getOrNull()
            if (bmp != null) {
                storeDisk(node.id, bmp)
                memoryCache.put(node.id, bmp)
            }
            return bmp
        }

        /** Bộ nhớ → đĩa; đọc đĩa trúng thì nạp lại vào bộ nhớ. */
        private fun readCached(nodeId: String): Bitmap? {
            memoryCache.get(nodeId)?.let { return it }
            val diskFile = File(thumbDir, "$nodeId.webp")
            if (!diskFile.exists()) return null
            val bmp = BitmapFactory.decodeFile(diskFile.absolutePath)
            if (bmp == null) diskFile.delete() else memoryCache.put(nodeId, bmp)
            return bmp
        }

        private fun storeDisk(
            nodeId: String,
            bmp: Bitmap,
        ) {
            runCatching {
                thumbDir.mkdirs()
                File(thumbDir, "$nodeId.webp").outputStream().use { out ->
                    bmp.compress(webpFormat(), WEBP_QUALITY, out)
                }
            }
        }

        /** Đọc thumbnail đã cache (bộ nhớ + đĩa) KHÔNG tải mạng — dùng làm placeholder tức thì. */
        fun getCached(nodeId: String): Bitmap? = readCached(nodeId)

        fun invalidate(nodeId: String) {
            memoryCache.remove(nodeId)
            File(thumbDir, "$nodeId.webp").delete()
        }

        /** Sinh thumbnail từ file nguồn cục bộ (gọi lúc upload xong — M9-1: khỏi tải lại). */
        fun putFromFile(
            nodeId: String,
            sourcePath: String?,
        ) {
            if (sourcePath == null) return
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(sourcePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return
                var sample = 1
                while (
                    bounds.outWidth / (sample * 2) >= MAX_DIM &&
                    bounds.outHeight / (sample * 2) >= MAX_DIM
                ) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val decoded = BitmapFactory.decodeFile(sourcePath, opts) ?: return
                val bmp = scaleDown(decoded)
                storeDisk(nodeId, bmp)
                memoryCache.put(nodeId, bmp)
            }
        }

        private suspend fun loadAndDecode(node: Node): Bitmap? =
            withContext(Dispatchers.IO) {
                val chunk = chunkDao.forNode(node.id).singleOrNull() ?: return@withContext null
                val fileId = chunk.tgFileId ?: return@withContext null
                val plain = fetchPlain(node, chunk, fileId) ?: return@withContext null
                decodeBounded(plain)
            }

        /** Tải chunk 0 → giải mã nếu cần → plaintext ByteArray; null khi thiếu byte/sai khoá. */
        private suspend fun fetchPlain(
            node: Node,
            chunk: ChunkEntity,
            fileId: String,
        ): ByteArray? {
            // Ưu tiên MTProto (TDLib) — cùng đường video tải trực tiếp từ Datacenter;
            // thumbnail KHÔNG mã hoá nên lấy nguyên file là xong. Thất bại → Bot API như cũ.
            if (!node.encrypted) {
                val mtproto =
                    downloadImageChunkWithMtproto(tdFileClient, fileId, chunk.storedSizeBytes)
                if (mtproto != null) return mtproto
            }
            val gateway = runCatching { gatewayHolder.current() }.getOrNull() ?: return null
            return when (val cipher = cipherForNode(node)) {
                CipherResult.FAIL -> null
                else -> downloadAndMaybeDecrypt(gateway, node, chunk, fileId, cipher)
            }
        }

        private suspend fun downloadAndMaybeDecrypt(
            gateway: com.tgvault.app.data.remote.TelegramGateway,
            node: Node,
            chunk: ChunkEntity,
            fileId: String,
            cipher: CipherResult,
        ): ByteArray? {
            val path = gateway.resolveFilePath(fileId)
            val raw = ByteArrayOutputStream(chunk.storedSizeBytes.toInt().coerceAtLeast(MIN_BUFFER))
            gateway.download(path, raw, null)
            if (raw.size() != chunk.storedSizeBytes.toInt()) return null
            if (cipher === CipherResult.NONE) return raw.toByteArray()
            val realCipher = (cipher as CipherResult.Ok).cipher
            val aad = CryptoScheme.chunkAad(node.id, 0, node.chunkCount)
            val out = ByteArrayOutputStream(chunk.plainSizeBytes.toInt().coerceAtLeast(MIN_BUFFER))
            realCipher.newDecryptingStream(ByteArrayInputStream(raw.toByteArray()), aad).use { dec ->
                dec.copyTo(out)
            }
            if (out.size() != chunk.plainSizeBytes.toInt()) return null
            return out.toByteArray()
        }

        private sealed interface CipherResult {
            data object NONE : CipherResult

            data object FAIL : CipherResult

            data class Ok(
                val cipher: NodeCipher,
            ) : CipherResult
        }

        private fun cipherForNode(node: Node): CipherResult {
            if (!node.encrypted) return CipherResult.NONE
            if (!cryptoManager.isConfigured() || !cryptoManager.unlock()) return CipherResult.FAIL
            return runCatching { CipherResult.Ok(NodeCipher(cryptoManager.requireKey())) }
                .getOrElse { CipherResult.FAIL }
        }

        private fun decodeBounded(plain: ByteArray): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(plain, 0, plain.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_DIM && bounds.outHeight / (sample * 2) >= MAX_DIM) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = BitmapFactory.decodeByteArray(plain, 0, plain.size, opts) ?: return null
            return scaleDown(decoded)
        }

        @Suppress("DEPRECATION")
        private fun webpFormat(): Bitmap.CompressFormat =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }

        private fun scaleDown(src: Bitmap): Bitmap {
            val maxSide = maxOf(src.width, src.height)
            if (maxSide <= MAX_DIM) return src
            val scale = MAX_DIM.toFloat() / maxSide
            val w = (src.width * scale).toInt().coerceAtLeast(1)
            val h = (src.height * scale).toInt().coerceAtLeast(1)
            val scaled = src.scale(w, h)
            if (scaled != src) src.recycle()
            return scaled
        }

        companion object {
            const val MAX_DIM = 320
            private const val WEBP_QUALITY = 82
            private const val MEMORY_CACHE_BYTES = 16 * 1024 * 1024
            private const val MIN_BUFFER = 64 * 1024

            fun isImage(mimeType: String?): Boolean = mimeType?.startsWith("image/") == true
        }
    }

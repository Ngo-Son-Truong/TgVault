@file:OptIn(UnstableApi::class)

package com.tgvault.app.feature.preview

import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.tgvault.app.core.playback.NodeStreamDataSource
import com.tgvault.app.core.util.FileUtils
import com.tgvault.app.data.remote.GatewayHolder
import com.tgvault.app.domain.model.Node
import com.tgvault.app.domain.repository.NodeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import javax.inject.Inject

data class PlayerUiState(
    val node: Node? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val isVideo: Boolean = false,
    val isAudio: Boolean = false,
)

/** Màn phát video/audio streaming từ Telegram (Range request qua NodeStreamDataSource). */
@HiltViewModel
class PlayerViewModel
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        private val nodeRepository: NodeRepository,
        private val gatewayHolder: GatewayHolder,
        private val cryptoManager: com.tgvault.app.core.crypto.CryptoManager,
        private val tdSession: com.tgvault.app.core.tdlib.TdSession,
        private val tdlFileClient: com.tgvault.app.core.tdlib.TdlFileClient,
        private val galleryQueue: MediaGalleryQueue,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val nodeId: String = checkNotNull(savedStateHandle["nodeId"])

        private val _uiState = MutableStateFlow(PlayerUiState())
        val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

        /** Player tạo sau khi node + chunks sẵn sàng; UI gắn vào PlayerView. */
        var player: ExoPlayer? = null
            private set

        init {
            loadAndPrepare()
        }

        fun adjacentMedia(direction: Int): Node? = galleryQueue.adjacent(nodeId, direction)

        fun galleryPosition(): MediaGalleryPosition? = galleryQueue.position(nodeId)

        private fun loadAndPrepare() {
            viewModelScope.launch {
                try {
                    val node =
                        nodeRepository.getNode(nodeId)
                            ?: error("không tìm thấy node $nodeId")
                    val chunks = nodeRepository.getChunks(nodeId).filter { it.isUploaded }
                    require(chunks.size == node.chunkCount) {
                        "tệp chưa upload đủ chunk (${chunks.size}/${node.chunkCount})"
                    }
                    val kind = FileUtils.mimeKind(node.mimeType)
                    // M7-2: node mã hoá → mở khoá session, DataSource giải mã chunk khi tải cache
                    val cipher =
                        if (node.encrypted) {
                            if (!cryptoManager.unlock()) {
                                error("mã hoá đã bật nhưng không mở được khoá")
                            }
                            com.tgvault.app.core.crypto.NodeCipher(cryptoManager.requireKey())
                        } else {
                            null
                        }
                    // MTProto (TDLib): bật + có api_id/hash + node KHÔNG mã hoá → tải trực
                    // tiếp từ Datacenter (nhanh hơn hẳn Bot API); còn lại giữ đường Bot API.
                    val tdFactory =
                        if (!node.encrypted && tdSession.readyClient() != null) {
                            Timber.i("phát qua MTProto (TDLib)")
                            com.tgvault.app.core.playback.TdStreamDataSource.Factory(
                                node = node,
                                chunks = chunks,
                                td = tdlFileClient,
                            )
                        } else {
                            null
                        }
                    val dataSourceFactory =
                        tdFactory
                            ?: NodeStreamDataSource.Factory(
                                node = node,
                                chunks = chunks,
                                gateway = gatewayHolder.current(),
                                streamCacheRoot = File(context.cacheDir, "stream"),
                                cipher = cipher,
                            )
                    streamFactory = dataSourceFactory
                    prepare(node, dataSourceFactory, kind)
                } catch (e: Exception) {
                    Timber.w(e, "không mở được stream")
                    _uiState.value =
                        _uiState.value.copy(loading = false, error = e.message ?: "lỗi mở stream")
                }
            }
        }

        private fun prepare(
            node: Node,
            dataSourceFactory: androidx.media3.datasource.DataSource.Factory,
            kind: FileUtils.MimeKind,
        ) {
            val mediaItem =
                MediaItem.Builder()
                    .setUri("tgvault://stream/${node.id}".toUri())
                    .setMimeType(node.mimeType ?: "application/octet-stream")
                    .build()
            val mediaSource =
                DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(dataSourceFactory)
                    .createMediaSource(mediaItem)
            // Buffer nhỏ để phát sớm trên stream Telegram (chunk về dần qua read-through):
            // mặc định ExoPlayer đòi 50s min buffer + 2,5s mới bắt đầu → chờ rất lâu.
            val loadControl =
                DefaultLoadControl
                    .Builder()
                    .setBufferDurationsMs(
                        MIN_BUFFER_MS,
                        MAX_BUFFER_MS,
                        BUFFER_FOR_PLAYBACK_MS,
                        BUFFER_FOR_REBUFFER_MS,
                    )
                    .setTargetBufferBytes(TARGET_BUFFER_BYTES)
                    .build()
            val exo =
                ExoPlayer
                    .Builder(context)
                    .setLoadControl(loadControl)
                    .build()
                    .apply {
                        setMediaSource(mediaSource)
                        addListener(
                            object : Player.Listener {
                                override fun onPlayerError(error: PlaybackException) {
                                    Timber.w(error, "phát stream lỗi")
                                    _uiState.value =
                                        _uiState.value.copy(
                                            loading = false,
                                            error = error.errorCodeName,
                                        )
                                }
                            },
                        )
                        prepare()
                        playWhenReady = true
                    }
            player = exo
            _uiState.value =
                PlayerUiState(
                    node = node,
                    loading = false,
                    isVideo = kind == FileUtils.MimeKind.VIDEO,
                    isAudio = kind == FileUtils.MimeKind.AUDIO,
                )
        }

        /** Factory của stream đang phát — giữ tham chiếu để shutdown download ngầm khi huỷ. */
        private var streamFactory: com.tgvault.app.core.playback.ShutdownableDataSourceFactory? = null

        /** Thử lại sau lỗi phát: dựng player + DataSource mới hoàn toàn. */
        fun retry() {
            streamFactory?.shutdown() // dừng download ngầm của stream cũ
            streamFactory = null
            player?.release()
            player = null
            _uiState.value = PlayerUiState(node = _uiState.value.node, loading = true)
            loadAndPrepare()
        }

        override fun onCleared() {
            streamFactory?.shutdown()
            streamFactory = null
            player?.release()
            player = null
        }

        private companion object {
            /** Đệm trước 20s: mạng khựng nhịp ngắn không chạm đáy buffer. */
            const val MIN_BUFFER_MS = 20_000
            const val MAX_BUFFER_MS = 50_000

            /** Bắt đầu phát với 2,5s đệm; hồi sau mỗi lần khựng với 5s — mạng chập chờn
             *  không tái khựng ngay sau 1,5s (nguyên nhân "xem chưa tải là khựng"). */
            const val BUFFER_FOR_PLAYBACK_MS = 2_500
            const val BUFFER_FOR_REBUFFER_MS = 5_000

            /** Buffer RAM lớn (64MB) — đủ giữ 20s+ video bitrate cao, load task sống lâu. */
            const val TARGET_BUFFER_BYTES = 64 * 1024 * 1024
        }
    }

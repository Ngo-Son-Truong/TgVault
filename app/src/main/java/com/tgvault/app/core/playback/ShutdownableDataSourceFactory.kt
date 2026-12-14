package com.tgvault.app.core.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource

/**
 * Factory DataSource có thể ra lệnh DỪNG HẲN download ngầm khi player bị huỷ
 * (retry/thoát màn phát) — khác với DataSource.close() của chu kỳ load task ExoPlayer
 * (close chỉ tạm dừng đọc, download ngầm vẫn nên tiếp tục đổ cache).
 */
@UnstableApi
interface ShutdownableDataSourceFactory : DataSource.Factory {
    fun shutdown()
}

package com.tgvault.app.feature.transfers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgvault.app.data.transfer.TransferScheduler
import com.tgvault.app.domain.model.Transfer
import com.tgvault.app.domain.model.TransferState
import com.tgvault.app.domain.repository.NodeRepository
import com.tgvault.app.domain.repository.TransferRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Calendar
import javax.inject.Inject

/** Transfer + tên node (để hiển thị thay vì id). */
data class TransferUiItem(
    val transfer: Transfer,
    val nodeName: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransfersViewModel
    @Inject
    constructor(
        private val transferRepository: TransferRepository,
        private val nodeRepository: NodeRepository,
        private val transferScheduler: TransferScheduler,
    ) : ViewModel() {
        val items: StateFlow<List<TransferUiItem>> =
            transferRepository.observeAll()
                .combine(kotlinx.coroutines.flow.flowOf(Unit)) { list, _ -> list }
                .mapToItems()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        // Tên node: tra một lần mỗi item (danh sách nhỏ; node đổi tên sẽ cập nhật ở lần emit kế)
        private fun kotlinx.coroutines.flow.Flow<List<Transfer>>.mapToItems() =
            map { list ->
                list.map { t ->
                    TransferUiItem(
                        transfer = t,
                        nodeName = runCatching { nodeRepository.getNode(t.nodeId)?.name }.getOrNull() ?: t.nodeId,
                    )
                }
            }

        fun pause(id: String) = launchSafely { transferScheduler.pause(id) }

        fun resume(id: String) = launchSafely { transferScheduler.resume(id) }

        fun cancel(id: String) = launchSafely { transferScheduler.cancel(id) }

        fun retry(id: String) = launchSafely { transferScheduler.retry(id) }

        /** Xoá lịch sử truyền tải đã kết thúc (DONE/FAILED/CANCELLED) — FR-TR-3. */
        fun clearFinished() = launchSafely { transferRepository.clearFinished() }

        private fun launchSafely(block: suspend () -> Unit) {
            viewModelScope.launch {
                runCatching { block() }.onFailure { Timber.w(it, "transfer action lỗi") }
            }
        }
    }

/** Trạng thái còn đang xử lý (hiển thị progress + nút điều khiển). */
internal val ACTIVE_STATES = setOf(TransferState.QUEUED, TransferState.RUNNING, TransferState.PAUSED)

/** Mốc 00:00 hôm nay — nhóm "Đã hoàn tất hôm nay". */
internal fun startOfTodayMillis(): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

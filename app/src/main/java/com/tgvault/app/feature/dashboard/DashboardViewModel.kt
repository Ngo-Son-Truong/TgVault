package com.tgvault.app.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgvault.app.core.util.FileUtils
import com.tgvault.app.domain.model.TransferDirection
import com.tgvault.app.domain.model.TransferState
import com.tgvault.app.domain.repository.ConfigRepository
import com.tgvault.app.domain.repository.NodeRepository
import com.tgvault.app.domain.repository.TransferRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.util.Calendar
import javax.inject.Inject

/** Một nhóm phân loại tệp trên dashboard (Ảnh / Video / Tài liệu / Khác). */
data class CategoryStat(
    val kind: Category,
    val bytes: Long,
    val count: Long,
)

enum class Category { IMAGE, VIDEO, DOC, OTHER }

data class DashboardUiState(
    val totalBytes: Long = 0,
    val fileCount: Long = 0,
    val categories: List<CategoryStat> = emptyList(),
    val todayUploadCount: Int = 0,
    val todayUploadBytes: Long = 0,
    val encryptionEnabled: Boolean = false,
)

/**
 * ViewModel màn Tổng quan (TeleVault redesign): gom số liệu từ Room —
 * tổng dung lượng, phân loại theo mime, hoạt động upload trong ngày.
 */
@HiltViewModel
class DashboardViewModel
    @Inject
    constructor(
        nodeRepository: NodeRepository,
        transferRepository: TransferRepository,
        configRepository: ConfigRepository,
    ) : ViewModel() {
        val uiState =
            combine(
                nodeRepository.observeStorageStats(),
                nodeRepository.observeFileSizesByMime(),
                transferRepository.observeAll(),
                configRepository.config,
            ) { stats, mimeRows, transfers, config ->
                DashboardUiState(
                    totalBytes = stats.totalBytes,
                    fileCount = stats.fileCount,
                    categories = aggregateCategories(mimeRows),
                    todayUploadCount =
                        transfers.count {
                            it.state == TransferState.DONE &&
                                it.direction == TransferDirection.UPLOAD &&
                                it.updatedAt >= startOfTodayMillis()
                        },
                    todayUploadBytes =
                        transfers
                            .filter {
                                it.state == TransferState.DONE &&
                                    it.direction == TransferDirection.UPLOAD &&
                                    it.updatedAt >= startOfTodayMillis()
                            }.sumOf { it.bytesTotal },
                    encryptionEnabled = config.encryptionEnabled,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

        private fun aggregateCategories(rows: List<com.tgvault.app.domain.model.MimeSize>): List<CategoryStat> {
            val grouped = mutableMapOf<Category, Pair<Long, Long>>()
            rows.forEach { row ->
                val cat =
                    when (FileUtils.mimeKind(row.mimeType)) {
                        FileUtils.MimeKind.IMAGE -> Category.IMAGE
                        FileUtils.MimeKind.VIDEO, FileUtils.MimeKind.AUDIO -> Category.VIDEO
                        FileUtils.MimeKind.PDF,
                        FileUtils.MimeKind.DOC,
                        FileUtils.MimeKind.SHEET,
                        FileUtils.MimeKind.SLIDE,
                        FileUtils.MimeKind.TEXT,
                        -> Category.DOC
                        else -> Category.OTHER
                    }
                val (bytes, count) = grouped[cat] ?: (0L to 0L)
                grouped[cat] = (bytes + row.sizeBytes) to (count + 1)
            }
            // Thứ tự cố định theo thiết kế: Ảnh, Video, Tài liệu, Khác
            return listOf(Category.IMAGE, Category.VIDEO, Category.DOC, Category.OTHER)
                .mapNotNull { cat ->
                    grouped[cat]?.let { (bytes, count) -> CategoryStat(cat, bytes, count) }
                }
        }

        private fun startOfTodayMillis(): Long {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
    }

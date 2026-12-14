package com.tgvault.app.feature.transfers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgvault.app.R
import com.tgvault.app.core.designsystem.Spacing
import com.tgvault.app.core.designsystem.TgTextStyles
import com.tgvault.app.core.designsystem.components.EmptyState
import com.tgvault.app.core.designsystem.liquidBackdrop
import com.tgvault.app.core.designsystem.liquidGlass
import com.tgvault.app.core.util.FileUtils
import com.tgvault.app.domain.model.TransferDirection
import com.tgvault.app.domain.model.TransferState

/**
 * Màn Truyền tải (TeleVault redesign): header nhỏ + "Xoá lịch sử", filter tabs
 * (Tất cả / Đang tải / Hoàn tất), nhóm "Đã hoàn tất hôm nay" kèm mono tổng bytes.
 * Mỗi mục: badge hướng tròn + tên + mono X/Y + chip trạng thái + progress.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransfersScreen(viewModel: TransfersViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(TransferFilter.ALL.name) }
    val activeFilter = TransferFilter.valueOf(filter)

    Scaffold(
        modifier = Modifier.fillMaxSize().liquidBackdrop(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(R.string.tab_transfers), style = MaterialTheme.typography.headlineLarge)
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                actions = {
                    TextButton(
                        onClick = { viewModel.clearFinished() },
                        enabled = items.any { it.transfer.state !in ACTIVE_STATES },
                    ) {
                        Text(stringResource(R.string.tr_clear_history))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            FilterTabs(
                allCount = items.size,
                activeCount = items.count { it.transfer.state in ACTIVE_STATES },
                doneCount = items.count { it.transfer.state !in ACTIVE_STATES },
                selected = activeFilter,
                onSelect = { filter = it.name },
            )
            val filtered =
                when (activeFilter) {
                    TransferFilter.ALL -> items
                    TransferFilter.ACTIVE -> items.filter { it.transfer.state in ACTIVE_STATES }
                    TransferFilter.DONE -> items.filter { it.transfer.state !in ACTIVE_STATES }
                }
            if (filtered.isEmpty()) {
                Box(Modifier.weight(1f)) {
                    EmptyState(
                        icon = Icons.Rounded.SwapVert,
                        title = stringResource(R.string.transfers_empty_title),
                        message = stringResource(R.string.transfers_empty_message),
                    )
                }
            } else {
                TransferList(filtered, viewModel, Modifier.weight(1f))
            }
        }
    }
}

private enum class TransferFilter { ALL, ACTIVE, DONE }

@Composable
private fun FilterTabs(
    allCount: Int,
    activeCount: Int,
    doneCount: Int,
    selected: TransferFilter,
    onSelect: (TransferFilter) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.x2),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x1)
                .liquidGlass(CircleShape, elevation = 2.dp)
                .padding(Spacing.x1),
    ) {
        FilterTab(pluralStringResource(R.plurals.tr_filter_all, allCount, allCount), selected == TransferFilter.ALL) {
            onSelect(TransferFilter.ALL)
        }
        FilterTab(stringResource(R.string.tr_filter_active) + " ($activeCount)", selected == TransferFilter.ACTIVE) {
            onSelect(TransferFilter.ACTIVE)
        }
        FilterTab(stringResource(R.string.tr_filter_done) + " ($doneCount)", selected == TransferFilter.DONE) {
            onSelect(TransferFilter.DONE)
        }
    }
}

@Composable
private fun FilterTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .clip(CircleShape)
                .then(if (selected) Modifier.liquidGlass(CircleShape, elevation = 2.dp) else Modifier)
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.x3, vertical = Spacing.x1 + 2.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TransferList(
    items: List<TransferUiItem>,
    viewModel: TransfersViewModel,
    modifier: Modifier = Modifier,
) {
    val active = items.filter { it.transfer.state in ACTIVE_STATES }
    val doneToday =
        items.filter {
            it.transfer.state == TransferState.DONE && it.transfer.updatedAt >= startOfTodayMillis()
        }
    val doneEarlier =
        items.filter {
            it.transfer.state !in ACTIVE_STATES &&
                (it.transfer.state != TransferState.DONE || it.transfer.updatedAt < startOfTodayMillis())
        }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Spacing.x2),
    ) {
        if (active.isNotEmpty()) {
            item(key = "h-active") { GroupHeader(stringResource(R.string.tr_filter_active)) }
            items(active, key = { it.transfer.id }) { TransferRow(it, viewModel) }
        }
        if (doneToday.isNotEmpty()) {
            val todayBytes = doneToday.sumOf { it.transfer.bytesTotal }
            item(key = "h-done-today") {
                GroupHeader(
                    stringResource(R.string.tr_done_today),
                    trailing = FileUtils.formatBytes(todayBytes),
                )
            }
            items(doneToday, key = { it.transfer.id }) { TransferRow(it, viewModel) }
        }
        if (doneEarlier.isNotEmpty()) {
            item(key = "h-done-earlier") { GroupHeader(stringResource(R.string.tr_filter_done)) }
            items(doneEarlier, key = { it.transfer.id }) { TransferRow(it, viewModel) }
        }
        item { Spacer(Modifier.height(Spacing.x8)) }
    }
}

@Composable
private fun GroupHeader(
    title: String,
    trailing: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = Spacing.x4, end = Spacing.x4, top = Spacing.x3, bottom = Spacing.x1),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            Text(
                trailing,
                style = TgTextStyles.monoSm,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TransferRow(
    item: TransferUiItem,
    viewModel: TransfersViewModel,
) {
    val t = item.transfer
    val progress =
        if (t.bytesTotal > 0) {
            (t.bytesDone.toFloat() / t.bytesTotal).coerceIn(0f, 1f)
        } else {
            0f
        }
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4)
                .liquidGlass(RoundedCornerShape(24.dp), elevation = 4.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(Spacing.x3),
        ) {
            DirectionBadge(t.direction)
            Spacer(Modifier.width(Spacing.x3))
            Column(Modifier.weight(1f)) {
                Text(
                    item.nodeName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(Spacing.x1))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${FileUtils.formatBytes(t.bytesDone)} / ${FileUtils.formatBytes(t.bytesTotal)}",
                        style = TgTextStyles.monoSm,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (t.state == TransferState.DONE) {
                        Spacer(Modifier.width(Spacing.x2))
                        DoneChip()
                    } else {
                        Spacer(Modifier.width(Spacing.x2))
                        Text(
                            stateLabel(t.state),
                            style = MaterialTheme.typography.labelSmall,
                            color = stateColor(t.state),
                        )
                    }
                }
                if (t.state in ACTIVE_STATES) {
                    Spacer(Modifier.height(Spacing.x2))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(Spacing.x2))
                        Text(
                            stringResource(R.string.tr_percent, (progress * 100).toInt()),
                            style = TgTextStyles.monoSm,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            TransferActions(t.state, t.id, viewModel)
        }
    }
}

/** Chip "✓ Xong" theo thiết kế Stitch. */
@Composable
private fun DoneChip() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = Spacing.x2, vertical = 2.dp),
    ) {
        Icon(
            Icons.Rounded.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(2.dp))
        Text(
            stringResource(R.string.tr_state_done),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

/** Icon hướng truyền trong vòng tròn tonal: upload = primary, download = tertiary. */
@Composable
private fun DirectionBadge(direction: TransferDirection) {
    val isUpload = direction == TransferDirection.UPLOAD
    Box(
        modifier =
            Modifier
                .size(BADGE_SIZE_DP.dp)
                .background(
                    if (isUpload) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    CircleShape,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (isUpload) Icons.Rounded.CloudUpload else Icons.Rounded.CloudDownload,
            contentDescription = null,
            tint =
                if (isUpload) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                },
        )
    }
}

@Composable
private fun TransferActions(
    state: TransferState,
    id: String,
    viewModel: TransfersViewModel,
) {
    when (state) {
        TransferState.RUNNING ->
            IconButton(onClick = { viewModel.pause(id) }) {
                Icon(Icons.Rounded.Pause, contentDescription = stringResource(R.string.tr_pause))
            }
        TransferState.QUEUED ->
            IconButton(onClick = { viewModel.cancel(id) }) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.tr_cancel))
            }
        TransferState.PAUSED ->
            Row {
                IconButton(onClick = { viewModel.resume(id) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.tr_resume))
                }
                IconButton(onClick = { viewModel.cancel(id) }) {
                    Icon(Icons.Rounded.Cancel, contentDescription = stringResource(R.string.tr_cancel))
                }
            }
        TransferState.FAILED, TransferState.CANCELLED ->
            IconButton(onClick = { viewModel.retry(id) }) {
                Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.tr_retry))
            }
        TransferState.DONE -> Unit
    }
}

@Composable
private fun stateLabel(state: TransferState): String =
    when (state) {
        TransferState.QUEUED -> stringResource(R.string.tr_state_queued)
        TransferState.RUNNING -> stringResource(R.string.tr_state_running)
        TransferState.PAUSED -> stringResource(R.string.tr_state_paused)
        TransferState.FAILED -> stringResource(R.string.tr_state_failed)
        TransferState.DONE -> stringResource(R.string.tr_state_done)
        TransferState.CANCELLED -> stringResource(R.string.tr_state_cancelled)
    }

@Composable
private fun stateColor(state: TransferState) =
    when (state) {
        TransferState.FAILED -> MaterialTheme.colorScheme.error
        TransferState.DONE -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

private const val BADGE_SIZE_DP = 44

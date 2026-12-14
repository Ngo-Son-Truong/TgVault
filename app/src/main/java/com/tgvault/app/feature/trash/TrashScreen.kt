package com.tgvault.app.feature.trash

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgvault.app.R
import com.tgvault.app.core.designsystem.Spacing
import com.tgvault.app.core.designsystem.TgTextStyles
import com.tgvault.app.core.designsystem.components.EmptyState
import com.tgvault.app.core.designsystem.components.TgSecondaryButton
import com.tgvault.app.core.designsystem.liquidBackdrop
import com.tgvault.app.core.designsystem.liquidGlass
import com.tgvault.app.core.util.FileUtils
import com.tgvault.app.domain.model.Node
import java.text.DateFormat
import java.util.Date

/**
 * Màn Thùng rác (TeleVault redesign): header nhỏ + nút "Dọn sạch" (xoá hết, có confirm),
 * banner tự-xoá-30-ngày, hàng có icon tonal + khôi phục / xoá vĩnh viễn.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(viewModel: TrashViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var deleteTarget by remember { mutableStateOf<Node?>(null) }
    var confirmEmptyAll by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize().liquidBackdrop(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.trash_title), style = MaterialTheme.typography.headlineLarge) },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                actions = {
                    TextButton(
                        onClick = { confirmEmptyAll = true },
                        enabled = state.roots.isNotEmpty(),
                    ) {
                        Text(
                            stringResource(R.string.trash_clear_all),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TrashBanner()
            if (state.roots.isEmpty() && !state.loading) {
                Box(Modifier.weight(1f)) {
                    EmptyState(
                        icon = Icons.Rounded.DeleteSweep,
                        title = stringResource(R.string.trash_empty),
                        message = stringResource(R.string.trash_empty_message),
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(state.roots, key = { it.id }) { node ->
                        TrashRow(
                            node = node,
                            onRestore = { viewModel.restore(node) },
                            onDeleteForever = { deleteTarget = node },
                        )
                    }
                    item { Spacer(Modifier.height(Spacing.x8)) }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.trash_delete_confirm_title)) },
            text = { Text(stringResource(R.string.trash_delete_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteForever(target)
                        deleteTarget = null
                    },
                ) {
                    Text(stringResource(R.string.trash_delete_forever))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (confirmEmptyAll) {
        AlertDialog(
            onDismissRequest = { confirmEmptyAll = false },
            title = { Text(stringResource(R.string.trash_clear_confirm_title)) },
            text = { Text(stringResource(R.string.trash_clear_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.emptyTrash()
                        confirmEmptyAll = false
                    },
                ) {
                    Text(
                        stringResource(R.string.trash_clear_all),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmptyAll = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

/** Banner "tự xoá sau 30 ngày" — icon history (auto_delete) theo thiết kế Stitch. */
@Composable
private fun TrashBanner() {
    Card(
        modifier = Modifier.fillMaxWidth().padding(Spacing.x4).liquidGlass(RoundedCornerShape(24.dp), elevation = 4.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(Spacing.x3),
        ) {
            Icon(
                Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(Spacing.x3))
            Text(
                stringResource(R.string.trash_banner),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TrashRow(
    node: Node,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.x4, vertical = Spacing.x1)
                .liquidGlass(RoundedCornerShape(20.dp), elevation = 2.dp)
                .padding(horizontal = Spacing.x3, vertical = Spacing.x1),
    ) {
        Box(
            modifier =
                Modifier
                    .size(BADGE_SIZE_DP.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (node.isFolder) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(Modifier.weight(1f).padding(start = Spacing.x3)) {
            Text(
                node.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub =
                buildString {
                    if (!node.isFolder) append(FileUtils.formatBytes(node.sizeBytes)).append(" · ")
                    node.trashedAt?.let {
                        append(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)))
                    }
                }
            Text(
                sub,
                style = TgTextStyles.monoSm,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TgSecondaryButton(onClick = onRestore) {
            Text(stringResource(R.string.trash_restore))
        }
        IconButton(
            onClick = onDeleteForever,
            colors =
                IconButtonDefaults.iconButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
        ) {
            Icon(
                Icons.Rounded.DeleteForever,
                contentDescription = stringResource(R.string.trash_delete_forever),
            )
        }
    }
}

private const val BADGE_SIZE_DP = 44

package com.tgvault.app.feature.dashboard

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgvault.app.R
import com.tgvault.app.core.designsystem.Spacing
import com.tgvault.app.core.designsystem.TgTextStyles
import com.tgvault.app.core.designsystem.liquidBackdrop
import com.tgvault.app.core.designsystem.liquidGlass
import com.tgvault.app.core.util.FileUtils
import java.text.NumberFormat

/**
 * Màn Tổng quan (TeleVault redesign): hero dung lượng + thanh phân bổ theo loại,
 * lưới phân loại 2×2, hoạt động gần đây. Header có badge E2E khi bật mã hoá.
 */
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = hiltViewModel(),
    onOpenFiles: () -> Unit = {},
    onOpenCategory: (Category) -> Unit = {},
    onOpenTransfers: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = Modifier.fillMaxSize().liquidBackdrop(),
        containerColor = Color.Transparent,
        topBar = {
            Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = Spacing.x4, vertical = Spacing.x3)) {
                DashboardHeader(encryptionEnabled = state.encryptionEnabled, onUpload = onOpenFiles)
            }
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.x4),
        ) {
            Spacer(Modifier.height(Spacing.x4))
            StorageHeroCard(state)
            Spacer(Modifier.height(Spacing.x6))
            SectionLabelRow(
                label = stringResource(R.string.dash_categories),
                actionLabel = stringResource(R.string.dash_see_all),
                onAction = onOpenFiles,
            )
            Spacer(Modifier.height(Spacing.x2))
            CategoryGrid(state.categories, onOpenCategory)
            Spacer(Modifier.height(Spacing.x6))
            SectionLabelRow(label = stringResource(R.string.dash_recent_activity))
            Spacer(Modifier.height(Spacing.x2))
            RecentActivityRow(state, onOpenTransfers)
            Spacer(Modifier.height(Spacing.x8))
        }
    }
}

@Composable
private fun DashboardHeader(
    encryptionEnabled: Boolean,
    onUpload: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Text(
                stringResource(R.string.tab_dashboard),
                style = MaterialTheme.typography.headlineLarge,
            )
            if (encryptionEnabled) {
                Spacer(Modifier.height(Spacing.x1))
                Surface(
                    modifier = Modifier.liquidGlass(CircleShape, elevation = 1.dp),
                    shape = CircleShape,
                    color = Color.Transparent,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = Spacing.x2, vertical = 2.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(Spacing.x1))
                        Text(
                            stringResource(R.string.dash_e2e_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        IconButton(modifier = Modifier.liquidGlass(CircleShape, elevation = 2.dp), onClick = onUpload) {
            Icon(
                Icons.Rounded.UploadFile,
                contentDescription = stringResource(R.string.files_upload),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Hero: tổng dung lượng + số tệp + thanh phân bổ phân đoạn có chú thích. */
@Composable
private fun StorageHeroCard(state: DashboardUiState) {
    Card(
        modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(Modifier.padding(Spacing.x6)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text(
                        stringResource(R.string.dash_total_storage),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        FileUtils.formatBytes(state.totalBytes),
                        style = TgTextStyles.monoHero,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        stringResource(R.string.dash_files_uploaded),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        NumberFormat.getInstance().format(state.fileCount),
                        style = TgTextStyles.monoHero,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (state.totalBytes > 0 && state.categories.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.x4))
                SegmentedBar(state)
                Spacer(Modifier.height(Spacing.x2))
                CategoryLegend(state)
            }
        }
    }
}

@Composable
private fun SegmentedBar(state: DashboardUiState) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        state.categories.forEach { cat ->
            val fraction = (cat.bytes.toFloat() / state.totalBytes).coerceIn(0f, 1f)
            if (fraction > 0f) {
                Box(
                    Modifier
                        .weight(fraction)
                        .height(8.dp)
                        .background(categoryColor(cat.kind)),
                )
            }
        }
    }
}

@Composable
private fun CategoryLegend(state: DashboardUiState) {
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.x3)) {
        state.categories.forEach { cat ->
            val percent = ((cat.bytes.toFloat() / state.totalBytes) * 100).toInt()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(categoryColor(cat.kind), CircleShape),
                )
                Spacer(Modifier.width(Spacing.x1))
                Text(
                    stringResource(categoryLabelRes(cat.kind)) + " " +
                        stringResource(R.string.tr_percent, percent),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Lưới 2×2 tĩnh (đúng 4 nhóm) — tránh lồng LazyGrid trong scroll. */
@Composable
private fun CategoryGrid(
    categories: List<CategoryStat>,
    onOpenCategory: (Category) -> Unit,
) {
    categories.chunked(2).forEach { rowItems ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.x3),
            modifier = Modifier.fillMaxWidth(),
        ) {
            rowItems.forEach { cat ->
                CategoryCard(cat, { onOpenCategory(cat.kind) }, Modifier.weight(1f))
            }
            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(Spacing.x3))
    }
    if (categories.isEmpty()) {
        Text(
            stringResource(R.string.dash_no_files_yet),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CategoryCard(
    cat: CategoryStat,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.liquidGlass(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Column(Modifier.padding(Spacing.x3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier =
                        Modifier
                            .size(36.dp)
                            .background(
                                categoryColor(cat.kind).copy(alpha = 0.18f),
                                CircleShape,
                            ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        categoryIcon(cat.kind),
                        contentDescription = null,
                        tint = categoryColor(cat.kind),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    FileUtils.formatBytes(cat.bytes),
                    style = TgTextStyles.monoSm,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(Spacing.x2))
            Text(
                stringResource(categoryLabelRes(cat.kind)),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                pluralStringResource(R.plurals.dash_files_count, cat.count.toInt(), cat.count.toInt()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentActivityRow(
    state: DashboardUiState,
    onOpenTransfers: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(20.dp)).clickable(onClick = onOpenTransfers),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(Spacing.x3),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer,
                            CircleShape,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(Spacing.x3))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.dash_uploaded_today),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    pluralStringResource(
                        R.plurals.dash_uploaded_today_sub,
                        state.todayUploadCount,
                        state.todayUploadCount,
                        FileUtils.formatBytes(state.todayUploadBytes),
                    ),
                    style = TgTextStyles.monoSm,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionLabelRow(
    label: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.weight(1f))
            Text(
                actionLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onAction),
            )
        }
    }
}

private fun categoryLabelRes(kind: Category): Int =
    when (kind) {
        Category.IMAGE -> R.string.dash_cat_images
        Category.VIDEO -> R.string.dash_cat_videos
        Category.DOC -> R.string.dash_cat_docs
        Category.OTHER -> R.string.dash_cat_other
    }

private fun categoryIcon(kind: Category): ImageVector =
    when (kind) {
        Category.IMAGE -> Icons.Rounded.Image
        Category.VIDEO -> Icons.Rounded.Movie
        Category.DOC -> Icons.Rounded.Description
        Category.OTHER -> Icons.Rounded.FolderZip
    }

@Composable
private fun categoryColor(kind: Category): Color =
    when (kind) {
        Category.IMAGE -> MaterialTheme.colorScheme.secondary
        Category.VIDEO -> MaterialTheme.colorScheme.primary
        Category.DOC -> MaterialTheme.colorScheme.tertiary
        Category.OTHER -> MaterialTheme.colorScheme.outline
    }

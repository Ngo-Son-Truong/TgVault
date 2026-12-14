package com.tgvault.app.feature.files

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tgvault.app.R
import com.tgvault.app.core.designsystem.Spacing
import com.tgvault.app.core.designsystem.TgTextStyles
import com.tgvault.app.core.designsystem.components.EmptyState
import com.tgvault.app.core.designsystem.components.TgTextField
import com.tgvault.app.core.designsystem.liquidBackdrop
import com.tgvault.app.core.designsystem.liquidGlass
import com.tgvault.app.core.thumb.ThumbnailCache
import com.tgvault.app.core.util.FileUtils
import com.tgvault.app.domain.model.FolderStat
import com.tgvault.app.domain.model.Node
import com.tgvault.app.domain.model.NodeSortField
import com.tgvault.app.domain.model.NodeStatus
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Màn Tệp (SPEC §15.3 màn 3): breadcrumbs, list, sort, search, FAB Upload/Tạo thư mục,
 * trình đơn Đổi tên/Xoá. Trạng thái PENDING/UPLOADING hiển thị huy hiệu "Đang tải lên"
 * với chỉ báo bất định (FR-FILE-1).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    viewModel: FilesViewModel = hiltViewModel(),
    onOpenFile: (Node) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.nodes) { viewModel.updateMediaGallery(state.nodes) }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    // Staging nội bộ cho upload (SPEC: stagingPath thay sourceUri với SAF)
    val stagingDir = remember { File(context.filesDir, "staging") }

    val pickLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (!uris.isNullOrEmpty()) viewModel.uploadUris(uris, context.contentResolver, stagingDir)
        }

    // Nút back hệ thống: lên thư mục cha trước, hết cha mới thoát tab
    BackHandler(enabled = state.searching || state.categoryFilter != null || state.breadcrumbs.isNotEmpty()) {
        viewModel.navigateUp()
    }

    LaunchedEffect(state.error) {
        state.error?.let { snackbar.showSnackbar(it) }
    }

    var showCreateFolder by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Node?>(null) }

    // Share-out: tải về Downloads trước, xong mở chooser (FR-FILE-4)
    var shareTarget by remember { mutableStateOf<Node?>(null) }
    ShareOutEffect(shareTarget, viewModel) { shareTarget = null }

    val shareNode: (Node) -> Unit = { node ->
        shareTarget = node
        viewModel.download(node)
    }

    Box(modifier = Modifier.fillMaxSize().liquidBackdrop()) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = { FilesTopAppBar(state, viewModel) },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (state.breadcrumbs.isNotEmpty() && !state.hasSearchQuery) {
                    Breadcrumbs(state.breadcrumbs) { index ->
                        // index -1 = gốc; i = lên tới crumbs[i] (lùi size-1-i lần)
                        val steps = if (index < 0) state.breadcrumbs.size else state.breadcrumbs.size - 1 - index
                        repeat(steps) { viewModel.navigateUp() }
                    }
                    HorizontalDivider()
                }
                if (state.nodes.isEmpty()) {
                    if (state.hasSearchQuery) {
                        EmptyState(
                            icon = Icons.Rounded.Search,
                            title = stringResource(R.string.files_search_empty),
                        )
                    } else {
                        EmptyState(
                            icon = Icons.Rounded.CloudUpload,
                            title = stringResource(R.string.files_empty_title),
                            message = stringResource(R.string.files_empty_message),
                            actionLabel = stringResource(R.string.files_upload),
                            onAction = { pickLauncher.launch(arrayOf("*/*")) },
                        )
                    }
                } else {
                    // Khi duyệt thường: nhóm "Thư mục (N)" trước rồi "Tệp (N)" (thiết kế Stitch);
                    // khi search: danh sách phẳng kèm đường dẫn.
                    val folders = if (state.hasSearchQuery) emptyList() else state.nodes.filter { it.isFolder }
                    val files = state.nodes.filter { !it.isFolder }
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (folders.isNotEmpty()) {
                            item(key = "h-folders") {
                                SectionHeader(
                                    stringResource(R.string.files_folders_header, folders.size),
                                    trailing =
                                        FileUtils.formatBytes(
                                            folders.sumOf { state.folderStats[it.id]?.totalBytes ?: 0L },
                                        ),
                                )
                            }
                            items(folders, key = { it.id }) { node ->
                                NodeRow(
                                    node = node,
                                    parentPath = null,
                                    folderStat = state.folderStats[node.id],
                                    onClick = { onNodeTap(node, viewModel, onOpenFile) },
                                    onDownload = { viewModel.download(node) },
                                    onShare = { shareNode(node) },
                                    onRename = { renameTarget = node },
                                    onTrash = { viewModel.trash(node) },
                                )
                            }
                        }
                        if (files.isNotEmpty()) {
                            item(key = "h-files") {
                                SectionHeader(stringResource(R.string.files_files_header, files.size))
                            }
                            items(files, key = { it.id }) { node ->
                                NodeRow(
                                    node = node,
                                    parentPath = state.searchPaths[node.id],
                                    folderStat = null,
                                    onClick = { onNodeTap(node, viewModel, onOpenFile) },
                                    onDownload = { viewModel.download(node) },
                                    onShare = { shareNode(node) },
                                    onRename = { renameTarget = node },
                                    onTrash = { viewModel.trash(node) },
                                )
                            }
                        }
                        item { Spacer(Modifier.size(DOCK_CLEARANCE)) }
                    }
                }
            }
        }

        // 2 nút pill nổi (thiết kế Stitch): "Thư mục mới" (secondary) + "Tải lên" (primary),
        // đặt cao hơn dock điều hướng tròn.
        Row(
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = Spacing.x4, bottom = DOCK_CLEARANCE),
        ) {
            Surface(
                onClick = { showCreateFolder = true },
                shape = RoundedCornerShape(999.dp),
                color = Color.Transparent,
                modifier = Modifier.liquidGlass(RoundedCornerShape(999.dp), elevation = 6.dp),
                shadowElevation = 0.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = Spacing.x3, vertical = Spacing.x2),
                ) {
                    Icon(
                        Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Spacing.x2))
                    Text(
                        stringResource(R.string.files_new_folder),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.width(Spacing.x2))
            Surface(
                onClick = { pickLauncher.launch(arrayOf("*/*")) },
                shape = RoundedCornerShape(999.dp),
                color = Color.Transparent,
                modifier = Modifier.liquidGlass(RoundedCornerShape(999.dp), elevation = 6.dp),
                shadowElevation = 0.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = Spacing.x3, vertical = Spacing.x2),
                ) {
                    Icon(
                        Icons.Rounded.UploadFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Spacing.x2))
                    Text(
                        stringResource(R.string.files_upload),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    if (showCreateFolder) {
        NameDialog(
            title = stringResource(R.string.files_new_folder),
            initial = "",
            onDismiss = { showCreateFolder = false },
            onConfirm = {
                viewModel.createFolder(it)
                showCreateFolder = false
            },
        )
    }
    renameTarget?.let { target ->
        NameDialog(
            title = stringResource(R.string.files_rename),
            initial = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = {
                viewModel.rename(target, it)
                renameTarget = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilesTopAppBar(
    state: FilesUiState,
    viewModel: FilesViewModel,
) {
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(state.searching) {
        if (state.searching) searchFocusRequester.requestFocus()
    }

    TopAppBar(
        title = {
            if (state.searching) {
                TgTextField(
                    value = state.query,
                    onValueChange = viewModel::onQueryChange,
                    label = stringResource(R.string.files_search_hint),
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(state.categoryFilter?.labelRes ?: R.string.tab_files),
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    if (state.encryptionEnabled) {
                        Spacer(Modifier.width(Spacing.x2))
                        Surface(
                            modifier = Modifier.liquidGlass(RoundedCornerShape(999.dp), elevation = 1.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = Color.Transparent,
                        ) {
                            Text(
                                stringResource(R.string.dash_e2e_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = Spacing.x2, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        },
        navigationIcon = {
            when {
                state.searching ->
                    IconButton(onClick = viewModel::closeSearch) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.desc_close_search),
                        )
                    }
                state.categoryFilter != null || state.breadcrumbs.isNotEmpty() ->
                    IconButton(onClick = { viewModel.navigateUp() }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
            }
        },
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
        actions = {
            if (!state.searching) {
                IconButton(onClick = viewModel::startSearch) {
                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.desc_search))
                }
                SortMenu(state.sort.field, state.sort.ascending, viewModel::setSort)
            }
        },
    )
}

@Composable
private fun SectionHeader(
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
private fun Breadcrumbs(
    breadcrumbs: List<Node>,
    onCrumbClick: (Int) -> Unit,
) {
    LazyRow(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.x4, vertical = Spacing.x2)) {
        item {
            AssistChip(
                onClick = { onCrumbClick(-1) },
                label = { Text(stringResource(R.string.files_root)) },
            )
        }
        items(breadcrumbs.size) { index ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(" / ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                AssistChip(
                    onClick = { onCrumbClick(index) },
                    label = {
                        Text(
                            breadcrumbs[index].name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun SortMenu(
    current: NodeSortField,
    ascending: Boolean,
    onSelect: (NodeSortField, Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.Sort, contentDescription = stringResource(R.string.desc_sort))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.files_sort_name)) },
                onClick = {
                    onSelect(NodeSortField.NAME, if (current == NodeSortField.NAME) !ascending else true)
                    open = false
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.files_sort_date)) },
                onClick = {
                    onSelect(NodeSortField.DATE, false)
                    open = false
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.files_sort_size)) },
                onClick = {
                    onSelect(NodeSortField.SIZE, false)
                    open = false
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NodeRow(
    node: Node,
    parentPath: String?,
    folderStat: FolderStat?,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onTrash: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = {
            Text(node.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Column {
                if (parentPath != null && parentPath.isNotEmpty()) {
                    Text(
                        parentPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (node.isFolder) {
                    // "18 mục · 4,2 GB" (mono) — thay nhãn "Thư mục" đơn lẻ
                    val childCount = folderStat?.childCount?.toInt() ?: 0
                    Text(
                        pluralStringResource(R.plurals.files_folder_sub, childCount, childCount) +
                            if (folderStat != null) " · " + FileUtils.formatBytes(folderStat.totalBytes) else "",
                        style = TgTextStyles.monoSm,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            FileUtils.formatBytes(node.sizeBytes) +
                                " · " + DateFormat.getDateInstance(DateFormat.SHORT).format(Date(node.createdAt)),
                            style = TgTextStyles.monoSm,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (node.status == NodeStatus.PENDING || node.status == NodeStatus.UPLOADING) {
                            Spacer(Modifier.width(Spacing.x2))
                            Text(
                                stringResource(R.string.files_uploading),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        },
        leadingContent = {
            NodeLeadingIcon(node)
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!node.isFolder && (node.status == NodeStatus.PENDING || node.status == NodeStatus.UPLOADING)) {
                    LinearProgressIndicator(modifier = Modifier.width(Spacing.x8))
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.desc_more_actions))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (!node.isFolder && node.status == NodeStatus.READY) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.files_download)) },
                                leadingIcon = { Icon(Icons.Rounded.CloudDownload, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onDownload()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.files_share)) },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onShare()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.files_rename)) },
                            onClick = {
                                menuOpen = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.files_trash)) },
                            onClick = {
                                menuOpen = false
                                onTrash()
                            },
                        )
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier =
            Modifier
                .padding(horizontal = Spacing.x4, vertical = Spacing.x1)
                .liquidGlass(RoundedCornerShape(20.dp), elevation = 3.dp)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                ),
    )
}

@Composable
private fun NodeLeadingIcon(node: Node) {
    if (ThumbnailCache.isImage(node.mimeType) && node.status == NodeStatus.READY) {
        // Fallback icon khi đang tải / lỗi / không có thumbnail (ảnh nhiều chunk chưa cache)
        SubcomposeAsyncImage(
            model =
                ImageRequest
                    .Builder(LocalPlatformContext.current)
                    .data(node)
                    .crossfade(true)
                    .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(LeadingThumbSize).clip(RoundedCornerShape(ThumbCorner)),
            loading = { FileTypeBadge(node) },
            error = { FileTypeBadge(node) },
        )
    } else {
        FileTypeBadge(node)
    }
}

/** Icon loại tệp trong hộp tonal bo góc (redesign UX/UI); folder = primary, file = surface. */
@Composable
private fun FileTypeBadge(node: Node) {
    Box(
        modifier =
            Modifier
                .size(LeadingThumbSize)
                .clip(RoundedCornerShape(ThumbCorner))
                .background(
                    if (node.isFolder) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            iconFor(node),
            contentDescription = null,
            tint =
                if (node.isFolder) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
}

private val LeadingThumbSize = 44.dp
private val ThumbCorner = 10.dp

private fun iconFor(node: Node): ImageVector =
    if (node.isFolder) {
        Icons.Rounded.Folder
    } else {
        when (FileUtils.mimeKind(node.mimeType)) {
            FileUtils.MimeKind.IMAGE -> Icons.Rounded.Image
            FileUtils.MimeKind.VIDEO -> Icons.Rounded.VideoFile
            FileUtils.MimeKind.AUDIO -> Icons.Rounded.AudioFile
            FileUtils.MimeKind.PDF -> Icons.Rounded.PictureAsPdf
            FileUtils.MimeKind.SHEET -> Icons.Rounded.TableChart
            FileUtils.MimeKind.SLIDE -> Icons.Rounded.Slideshow
            FileUtils.MimeKind.DOC, FileUtils.MimeKind.TEXT -> Icons.Rounded.Description
            else -> Icons.Rounded.InsertDriveFile
        }
    }

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            TgTextField(
                value = value,
                onValueChange = { value = it },
                label = stringResource(R.string.files_name_label),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (value.isNotBlank()) onConfirm(value.trim()) },
                enabled = value.isNotBlank(),
            ) {
                Text(stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Tap vào file: mở player nếu video/audio READY; thư mục thì mở; còn lại để menu xử lý. */
private fun onNodeTap(
    node: Node,
    viewModel: FilesViewModel,
    onOpenFile: (Node) -> Unit,
) {
    if (node.isFolder) {
        viewModel.openFolder(node)
        return
    }
    val previewable =
        when (FileUtils.mimeKind(node.mimeType)) {
            FileUtils.MimeKind.VIDEO, FileUtils.MimeKind.AUDIO -> true
            FileUtils.MimeKind.IMAGE, FileUtils.MimeKind.TEXT, FileUtils.MimeKind.PDF -> true
            else -> false
        }
    if (node.status == NodeStatus.READY && previewable) onOpenFile(node)
}

/** Chờ download xong rồi mở share chooser qua FileProvider. */
@Composable
private fun ShareOutEffect(
    shareTarget: Node?,
    viewModel: FilesViewModel,
    onConsumed: () -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(shareTarget) {
        val node = shareTarget ?: return@LaunchedEffect
        val file = viewModel.downloadAndAwait(node) ?: return@LaunchedEffect
        val shareUri =
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = node.mimeType ?: "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        context.startActivity(Intent.createChooser(send, node.name))
        onConsumed()
    }
}

private val DOCK_CLEARANCE = 96.dp

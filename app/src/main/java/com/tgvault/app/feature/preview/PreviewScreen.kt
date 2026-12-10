package com.tgvault.app.feature.preview

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tgvault.app.R
import com.tgvault.app.core.designsystem.Spacing
import com.tgvault.app.core.designsystem.TgTextStyles
import com.tgvault.app.core.designsystem.liquidGlass
import com.tgvault.app.core.util.FileUtils
import com.tgvault.app.domain.model.Node
import java.io.File

/**
 * M9-2: xem trước ảnh (zoom/pan), văn bản (≤1 MiB đầu), PDF (PdfRenderer).
 * Nội dung đã giải mã sẵn trong PreviewViewModel — màn này chỉ hiển thị.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewScreen(
    onBack: () -> Unit,
    onNavigateMedia: (Node) -> Unit = {},
    viewModel: PreviewViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val imageContent = state.content as? PreviewContent.Image
    val imageNode = state.node
    if (imageContent != null) {
        if (imageNode != null) {
            if (!state.loading) {
                if (state.error == null) {
                    ImmersiveImageViewer(
                        imageContent.bitmap,
                        imageNode,
                        onBack,
                        viewModel.galleryPosition()?.let { "${it.index} / ${it.total}" } ?: "1 / 1",
                        { direction -> viewModel.adjacentMedia(direction)?.let(onNavigateMedia) },
                    )
                    return
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.node?.name ?: "") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                state.error != null ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(R.string.preview_error),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(Spacing.x6),
                        )
                    }
                state.content != null -> state.content?.let { PreviewBody(it) }
            }
        }
    }
}

@Composable
private fun PreviewBody(content: PreviewContent) {
    when (content) {
        is PreviewContent.Image -> ImagePreview(content.bitmap, null, {})
        is PreviewContent.TextContent -> TextPreview(content.text, content.truncated)
        is PreviewContent.Pdf -> PdfPreview(content.file)
    }
}

// ---------------- Ảnh: full-screen canvas + floating glass chrome ----------------

@Composable
private fun ImagePreview(
    bitmap: Bitmap,
    node: Node?,
    onBack: () -> Unit,
) {
    ImmersiveImageViewer(bitmap, node, onBack, "1 / 1", {})
}

@Composable
private fun ImmersiveImageViewer(
    bitmap: Bitmap,
    node: Node?,
    onBack: () -> Unit,
    positionLabel: String,
    onSwipe: (Int) -> Unit,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var swipeDistance by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0C0E15)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = node?.name,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            if (scale <= 1f) {
                                swipeDistance += pan.x
                                if (swipeDistance > 120f || swipeDistance < -120f) {
                                    onSwipe(if (swipeDistance < 0f) 1 else -1)
                                    swipeDistance = 0f
                                }
                                offset = Offset.Zero
                            } else {
                                swipeDistance = 0f
                                offset += pan
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                scale = if (scale > 1f) 1f else 2.5f
                                if (scale == 1f) offset = Offset.Zero
                            },
                        )
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
        )

        Surface(
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = Spacing.x4, vertical = Spacing.x2)
                    .liquidGlass(RoundedCornerShape(24.dp), elevation = 10.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color.Transparent,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = Spacing.x2, vertical = Spacing.x1),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.liquidGlass(CircleShape, elevation = 1.dp)) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
                Spacer(Modifier.width(Spacing.x2))
                Column(Modifier.weight(1f)) {
                    Text(
                        node?.name ?: stringResource(R.string.preview_image_title),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (node != null) {
                            "${FileUtils.formatBytes(node.sizeBytes)} · ${bitmap.width}×${bitmap.height}"
                        } else {
                            "${bitmap.width}×${bitmap.height}"
                        },
                        style = TgTextStyles.monoSm,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(Spacing.x2))
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier.liquidGlass(CircleShape, elevation = 1.dp),
                ) {
                    Text(
                        positionLabel,
                        style = TgTextStyles.monoSm,
                        modifier = Modifier.padding(horizontal = Spacing.x3, vertical = Spacing.x2),
                    )
                }
            }
        }

        Surface(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.x4, vertical = Spacing.x3)
                    .liquidGlass(CircleShape, elevation = 12.dp),
            shape = CircleShape,
            color = Color.Transparent,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(Spacing.x1)) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.width(Spacing.x2))
                Text(positionLabel, style = TgTextStyles.monoSm)
                Spacer(Modifier.width(Spacing.x2))
                val zoomOutDescription = stringResource(R.string.preview_zoom_out)
                val resetZoomDescription = stringResource(R.string.preview_reset_zoom)
                val zoomInDescription = stringResource(R.string.preview_zoom_in)
                TextButton(
                    onClick = {
                        scale = (scale / 1.4f).coerceAtLeast(1f)
                        if (scale == 1f) offset = Offset.Zero
                    },
                    modifier =
                        Modifier.semantics {
                            contentDescription = zoomOutDescription
                        },
                ) {
                    Text("−", style = MaterialTheme.typography.titleLarge)
                }
                TextButton(
                    onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    },
                    modifier =
                        Modifier.semantics {
                            contentDescription = resetZoomDescription
                        },
                ) {
                    Text("1×", style = TgTextStyles.monoSm)
                }
                TextButton(
                    onClick = { scale = (scale * 1.4f).coerceAtMost(6f) },
                    modifier =
                        Modifier.semantics {
                            contentDescription = zoomInDescription
                        },
                ) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}

// ---------------- Văn bản ----------------

@Composable
private fun TextPreview(
    text: String,
    truncated: Boolean,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(Spacing.x4),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
        if (truncated) {
            Text(
                stringResource(R.string.preview_text_truncated),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.x2),
            )
        }
    }
}

// ---------------- PDF: PdfRenderer qua ParcelFileDescriptor ----------------

@Composable
private fun PdfPreview(file: File) {
    val bitmaps =
        remember(file) {
            runCatching { renderPdfPages(file, MAX_PDF_PAGES) }.getOrElse { emptyList() }
        }
    if (bitmaps.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.preview_error),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(Spacing.x6),
            )
        }
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.x2),
    ) {
        bitmaps.forEach { page ->
            Image(
                bitmap = page.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.x2),
            )
        }
    }
}

private fun renderPdfPages(
    file: File,
    maxPages: Int,
): List<Bitmap> {
    val pfd =
        android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
    return pfd.use { descriptor ->
        android.graphics.pdf.PdfRenderer(descriptor).use { renderer ->
            val pages = mutableListOf<Bitmap>()
            val count = minOf(renderer.pageCount, maxPages)
            for (i in 0 until count) {
                renderer.openPage(i).use { page ->
                    val width = (page.width * PDF_RENDER_SCALE).toInt()
                    val height = (page.height * PDF_RENDER_SCALE).toInt()
                    val bmp = createBitmap(width, height)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pages.add(bmp)
                }
            }
            pages
        }
    }
}

private const val MAX_PDF_PAGES = 10
private const val PDF_RENDER_SCALE = 2.0f

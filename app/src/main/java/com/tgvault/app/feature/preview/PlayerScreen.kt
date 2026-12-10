@file:OptIn(UnstableApi::class)

package com.tgvault.app.feature.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.tgvault.app.R
import com.tgvault.app.core.designsystem.Spacing
import com.tgvault.app.core.designsystem.TgTextStyles
import com.tgvault.app.core.designsystem.components.TgPrimaryButton
import com.tgvault.app.core.designsystem.liquidBackdrop
import com.tgvault.app.core.designsystem.liquidGlass
import com.tgvault.app.core.util.FileUtils
import com.tgvault.app.domain.model.Node
import kotlinx.coroutines.delay

/** Video stream player with floating Liquid Glass transport chrome; audio keeps native controls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    onNavigateMedia: (Node) -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = viewModel.player
    if (!state.loading) {
        if (state.error == null) {
            if (state.isVideo) {
                if (player != null) {
                    ImmersiveVideoViewer(
                        player = player,
                        fileName = state.node?.name.orEmpty(),
                        sizeBytes = state.node?.sizeBytes ?: 0L,
                        onBack = onBack,
                        positionLabel = viewModel.galleryPosition()?.let { "${it.index} / ${it.total}" } ?: "1 / 1",
                        onSwipe = { direction -> viewModel.adjacentMedia(direction)?.let(onNavigateMedia) },
                    )
                    return
                }
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        modifier = Modifier.fillMaxSize().liquidBackdrop(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.node?.name ?: stringResource(R.string.player_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center,
        ) {
            when {
                state.loading ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(Spacing.x3))
                        Text(stringResource(R.string.player_buffering))
                    }
                state.error != null ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(Spacing.x6),
                    ) {
                        Text(
                            stringResource(R.string.player_error),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(Spacing.x2))
                        Text(
                            state.error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(Spacing.x3))
                        TgPrimaryButton(onClick = viewModel::retry) {
                            Text(stringResource(R.string.player_retry))
                        }
                    }
                else ->
                    player?.let { exo ->
                        if (state.isAudio) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(Spacing.x6),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(96.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.height(Spacing.x4))
                                PlayerAndroidView(exo, Modifier.fillMaxWidth())
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun ImmersiveVideoViewer(
    player: Player,
    fileName: String,
    sizeBytes: Long,
    onBack: () -> Unit,
    positionLabel: String,
    onSwipe: (Int) -> Unit,
) {
    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    var controlsVisible by remember(player) { mutableStateOf(true) }
    var positionMs by remember(player) { mutableLongStateOf(0L) }
    var durationMs by remember(player) { mutableLongStateOf(0L) }
    var isSeeking by remember(player) { mutableStateOf(false) }
    var playbackSpeed by remember(player) { mutableFloatStateOf(1f) }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlayingNow: Boolean) {
                    isPlaying = isPlayingNow
                }
            }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        while (true) {
            if (!isSeeking) positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.coerceAtLeast(0L)
            delay(400L)
        }
    }

    val progress = if (durationMs > 0L) positionMs.toFloat() / durationMs else 0f
    Box(Modifier.fillMaxSize().background(Color(0xFF0C0E15))) {
        PlayerAndroidView(player, Modifier.fillMaxSize(), useController = false)
        var dragDistance by remember(player) { mutableFloatStateOf(0f) }
        Box(
            Modifier
                .fillMaxSize()
                .clickable { controlsVisible = !controlsVisible }
                .pointerInput(player) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragDistance = 0f },
                        onHorizontalDrag = { _, amount -> dragDistance += amount },
                        onDragEnd = {
                            if (dragDistance > 90f) {
                                onSwipe(-1)
                            } else if (dragDistance < -90f) {
                                onSwipe(1)
                            }
                            dragDistance = 0f
                        },
                    )
                },
        )
        if (controlsVisible) {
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
                            fileName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            FileUtils.formatBytes(sizeBytes),
                            style = TgTextStyles.monoSm,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(Spacing.x2))
                    Surface(
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier.liquidGlass(CircleShape, elevation = 1.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = Spacing.x2, vertical = Spacing.x1),
                        ) {
                            Icon(
                                Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(Spacing.x1))
                            Text(
                                "${stringResource(R.string.player_video_label)} · $positionLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            IconButton(
                onClick = { if (player.isPlaying) player.pause() else player.play() },
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .size(80.dp)
                        .liquidGlass(CircleShape, elevation = 14.dp),
            ) {
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                    modifier = Modifier.size(40.dp),
                )
            }

            Surface(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = Spacing.x4, vertical = Spacing.x3)
                        .liquidGlass(RoundedCornerShape(24.dp), elevation = 12.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent,
            ) {
                Column(Modifier.padding(horizontal = Spacing.x4, vertical = Spacing.x2)) {
                    Slider(
                        value = progress.coerceIn(0f, 1f),
                        onValueChange = {
                            isSeeking = true
                            positionMs = (it * durationMs).toLong()
                        },
                        onValueChangeFinished = {
                            player.seekTo(positionMs)
                            isSeeking = false
                        },
                        enabled = durationMs > 0L,
                        colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${formatPlayerTime(positionMs)} / ${formatPlayerTime(durationMs)}",
                            style = TgTextStyles.monoSm,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                val speeds = listOf(1f, 1.25f, 1.5f, 2f)
                                val next = speeds[(speeds.indexOf(playbackSpeed).coerceAtLeast(0) + 1) % speeds.size]
                                playbackSpeed = next
                                player.setPlaybackParameters(PlaybackParameters(next))
                            },
                        ) {
                            Text("$playbackSpeed×", style = TgTextStyles.monoSm)
                        }
                        IconButton(onClick = { controlsVisible = false }) {
                            Icon(
                                Icons.Rounded.Fullscreen,
                                contentDescription = stringResource(R.string.player_fullscreen),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerAndroidView(
    player: Player,
    modifier: Modifier,
    useController: Boolean = true,
) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                this.player = player
                this.useController = useController
                controllerShowTimeoutMs = -1
            }
        },
        update = { view ->
            view.player = player
            view.useController = useController
        },
        modifier = modifier,
    )
}

private fun formatPlayerTime(timeMs: Long): String {
    val seconds = (timeMs.coerceAtLeast(0L) / 1_000L).toInt()
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

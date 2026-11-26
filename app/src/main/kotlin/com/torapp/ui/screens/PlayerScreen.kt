package com.torapp.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.util.Rational
import android.view.LayoutInflater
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.torapp.R
import com.torapp.TorApp
import com.torapp.data.resolveMediaFiles
import com.torapp.stream.StreamService
import com.torapp.ui.components.EmptyState
import java.io.File
import java.net.URI

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    id: String,
    stream: Boolean = false,
    directUrl: String? = null,
    directTitle: String? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as TorApp).container }
    val history by container.repository.history.collectAsStateWithLifecycle()
    val downloads by container.repository.downloads.collectAsStateWithLifecycle()
    val historyRecord = remember(history, id) { history.firstOrNull { it.id == id } }
    val downloadRecord = remember(downloads, id) { downloads.firstOrNull { it.id == id } }
    val isDirect = directUrl != null
    val recordTitle = directTitle ?: historyRecord?.name ?: downloadRecord?.name ?: "Player"
    val files = remember(historyRecord, stream, isDirect) {
        if (stream || isDirect) emptyList() else historyRecord?.let(::resolveMediaFiles).orEmpty()
    }
    val streamUrl = remember(stream, id) {
        if (stream) container.streamServer.urlFor(id, 0) else null
    }
    val activity = remember(context) { context.findActivity() }

    var showPlaylist by remember { mutableStateOf(false) }
    var currentIndex by remember { mutableStateOf(0) }

    if (!isDirect && historyRecord == null && downloadRecord == null) {
        EmptyState(
            icon = Icons.Rounded.VideoLibrary,
            title = "Download not found",
            body = "It may have been removed from the library.",
            actionLabel = "Back",
            onAction = onBack,
        )
        return
    }

    if (stream && streamUrl == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyState(
                icon = Icons.Rounded.VideoLibrary,
                title = "Stream not ready",
                body = "Torrent metadata and at least one media file are required before streaming can start.",
            )
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }

    if (!isDirect && !stream && files.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EmptyState(
                icon = Icons.Rounded.VideoLibrary,
                title = "Nothing to play",
                body = "This torrent has no audio or video file that TorApp recognises.",
            )
            TextButton(onClick = onBack) { Text("Back") }
        }
        return
    }

    LaunchedEffect(stream) {
        if (stream) StreamService.start(context)
    }

    val player = remember { ExoPlayer.Builder(context).build() }
    val exoPlayer = player

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(files, streamUrl, directUrl) {
        val uris = when {
            directUrl != null -> listOf(android.net.Uri.parse(directUrl))
            stream && streamUrl != null -> listOf(android.net.Uri.parse(streamUrl))
            else -> files.map { file -> android.net.Uri.fromFile(file) }
        }
        player.setMediaItems(uris.map { uri -> MediaItem.fromUri(uri) })
        player.prepare()
        player.playWhenReady = true
    }

    // Hide the status/navigation bars while the player owns the screen.
    DisposableEffect(Unit) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    val enterPip: () -> Unit = {
        activity?.enterPictureInPictureMode(
            PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build(),
        )
        Unit
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_player, null) as PlayerView).apply {
                    this.player = exoPlayer
                    useController = true
                    controllerShowTimeoutMs = 3500
                    keepScreenOn = true
                }
            },
            update = { view -> view.player = exoPlayer },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                    ),
                )
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        directUrl != null -> directTitle ?: "Debrid stream"
                        stream -> recordTitle
                        else -> files.getOrNull(currentIndex)?.name ?: recordTitle
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        directUrl != null -> "Debrid direct stream"
                        stream -> "Streaming · $recordTitle"
                        else -> "${currentIndex + 1} of ${files.size} · $recordTitle"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!stream && !isDirect && files.size > 1) {
                IconButton(onClick = { showPlaylist = true }) {
                    Icon(Icons.Rounded.PlaylistPlay, contentDescription = "Playlist", tint = Color.White)
                }
            }
            if (activity != null) {
                IconButton(onClick = enterPip) {
                    Icon(
                        Icons.Rounded.PictureInPictureAlt,
                        contentDescription = "Picture in picture",
                        tint = Color.White,
                    )
                }
            }
        }
    }

    if (showPlaylist) {
        ModalBottomSheet(
            onDismissRequest = { showPlaylist = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Text(
                    text = "Up next",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    itemsIndexed(files) { index, file ->
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = file.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (index == currentIndex) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = "${formatSize(file)} · ${index + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            modifier = Modifier.clickable {
                                player.seekTo(index, 0L)
                                player.play()
                                showPlaylist = false
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun formatSize(file: File): String {
    val bytes = runCatching { file.length() }.getOrDefault(0L)
    return com.torapp.core.format.formatBytes(bytes)
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

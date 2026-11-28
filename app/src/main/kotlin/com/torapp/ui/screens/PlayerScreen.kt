package com.torapp.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.util.Rational
import android.view.LayoutInflater
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.torapp.R
import com.torapp.TorApp
import com.torapp.data.resolveMediaFiles
import com.torapp.data.SubtitleResult
import com.torapp.player.OffsetRenderersFactory
import com.torapp.player.PlaybackBridge
import com.torapp.player.PlaybackService
import com.torapp.player.SubtitleOffsetState
import com.torapp.stream.StreamService
import com.torapp.ui.components.EmptyState
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    id: String,
    stream: Boolean = false,
    directUrl: String? = null,
    directTitle: String? = null,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as TorApp).container }
    val history by container.repository.history.collectAsStateWithLifecycle()
    val downloads by container.repository.downloads.collectAsStateWithLifecycle()
    val historyRecord = remember(history, id) { history.firstOrNull { it.id == id } }
    val downloadRecord = remember(downloads, id) { downloads.firstOrNull { it.id == id } }
    val appSettings by container.settings.settings.collectAsStateWithLifecycle()
    var autoDeleted by remember(id) { mutableStateOf(false) }
    val isDirect = directUrl != null
    val recordTitle = directTitle ?: historyRecord?.name ?: downloadRecord?.name ?: "Player"
    val files = remember(historyRecord, stream, isDirect) {
        if (stream || isDirect) emptyList() else historyRecord?.let(::resolveMediaFiles).orEmpty()
    }
    val streamUrl = remember(stream, id) {
        if (stream) container.streamServer.urlFor(id, 0) else null
    }
    val streamFile = remember(stream, id) {
        if (stream) container.repository.streamEntry(id, 0)?.file else null
    }
    val mediaItems = remember(files, streamUrl, directUrl, streamFile, recordTitle) {
        when {
            directUrl != null -> listOf(buildMediaItem(Uri.parse(directUrl), null, recordTitle))
            stream && streamUrl != null -> listOf(buildMediaItem(Uri.parse(streamUrl), streamFile, recordTitle))
            else -> files.map { file -> buildMediaItem(Uri.fromFile(file), file, file.name) }
        }
    }
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }

    var showPlaylist by remember { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var tracks by remember { mutableStateOf<Tracks?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val playerPrefs = remember {
        context.getSharedPreferences("torapp_player", Context.MODE_PRIVATE)
    }
    var speed by remember { mutableFloatStateOf(playerPrefs.getFloat("speed", 1f)) }
    var resizeMode by remember {
        mutableIntStateOf(
            playerPrefs.getInt("resize", AspectRatioFrameLayout.RESIZE_MODE_FIT),
        )
    }
    var subtitleScale by remember {
        mutableFloatStateOf(playerPrefs.getFloat("subtitle_scale", 1f))
    }
    var subtitleBackground by remember {
        mutableStateOf(playerPrefs.getBoolean("subtitle_background", true))
    }
    var subtitleColor by remember {
        mutableIntStateOf(
            playerPrefs.getInt("subtitle_color", android.graphics.Color.WHITE),
        )
    }
    var subtitleEdge by remember {
        mutableIntStateOf(
            playerPrefs.getInt("subtitle_edge", CaptionStyleCompat.EDGE_TYPE_NONE),
        )
    }
    var subtitleOffsetMs by remember {
        mutableIntStateOf(playerPrefs.getInt("subtitle_offset_ms", 0))
    }
    var showSubtitleSearch by remember { mutableStateOf(false) }
    var showSubtitleKeyPrompt by remember { mutableStateOf(false) }
    var subtitleQuery by remember { mutableStateOf(recordTitle) }
    var subtitleLanguage by remember { mutableStateOf("en") }
    var subtitleResults by remember { mutableStateOf<List<SubtitleResult>>(emptyList()) }
    var subtitleSearching by remember { mutableStateOf(false) }
    var subtitleSearchError by remember { mutableStateOf<String?>(null) }
    val subtitleOffsetState = remember {
        SubtitleOffsetState().apply { setMillis(subtitleOffsetMs) }
    }
    var nextCountdown by remember { mutableStateOf<Int?>(null) }
    var countdownJob by remember { mutableStateOf<Job?>(null) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    var audioOnly by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }
    var sleepUntil by remember { mutableStateOf<Long?>(null) }
    var dragPosition by remember { mutableStateOf<Long?>(null) }
    var gestureMode by remember { mutableStateOf<GestureMode?>(null) }
    var gestureText by remember { mutableStateOf("") }
    val lastTapAt = remember { mutableLongStateOf(0L) }
    val lastTapX = remember { mutableFloatStateOf(0f) }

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

    val player = remember {
        ExoPlayer.Builder(
            context,
            OffsetRenderersFactory(context) { subtitleOffsetState.micros() },
        ).build()
    }
    val exoPlayer = player
    val playerScope = rememberCoroutineScope()
    player.pauseAtEndOfMediaItems = true

    fun cancelNextCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        nextCountdown = null
    }

    fun startNextCountdown() {
        if (!player.hasNextMediaItem()) return
        cancelNextCountdown()
        countdownJob = playerScope.launch {
            for (remaining in 5 downTo 1) {
                nextCountdown = remaining
                delay(1_000)
            }
            nextCountdown = null
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.play()
            }
        }
    }

    fun playNextNow() {
        cancelNextCountdown()
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.play()
        }
    }
    val resumePrefs = remember {
        context.getSharedPreferences("torapp_resume", Context.MODE_PRIVATE)
    }
    val resumeId = id.ifBlank { directTitle ?: "direct" }
    var resumeLoadedFor by remember { mutableIntStateOf(-1) }
    fun resumeKey(index: Int): String = "$resumeId:${index.coerceAtLeast(0)}"
    fun savePosition() {
        if (player.playbackState != Player.STATE_READY) return
        val duration = player.duration
        val position = player.currentPosition
        val value = if (duration > 0 && position >= duration - 10_000) 0L else position
        resumePrefs.edit()
            .putLong(resumeKey(player.currentMediaItemIndex), value.coerceAtLeast(0L))
            .apply()
    }

    fun subtitleMime(uri: Uri): String {
        context.contentResolver.getType(uri)?.takeIf { it.isNotBlank() }?.let { return it }
        return when (uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()) {
            "vtt" -> "text/vtt"
            "ass", "ssa" -> "text/x-ssa"
            "srt" -> "application/x-subrip"
            else -> "text/plain"
        }
    }

    fun attachSubtitle(uri: Uri) {        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val index = player.currentMediaItemIndex
        val current = player.currentMediaItem ?: return
        val config = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(subtitleMime(uri))
            .setLabel(uri.lastPathSegment ?: "External subtitle")
            .build()
        val existing = current.localConfiguration?.subtitleConfigurations.orEmpty()
        val updated = current.buildUpon()
            .setSubtitleConfigurations(existing + config)
            .build()
        val position = player.currentPosition
        player.replaceMediaItem(index, updated)
        player.prepare()
        player.seekTo(index, position)
        player.play()
        controlsVisible = true
    }

    fun openOnlineSubtitles() {
        if (appSettings.subtitleApiKey.isBlank()) {
            showSubtitleKeyPrompt = true
            return
        }
        subtitleQuery = recordTitle
        subtitleResults = emptyList()
        subtitleSearchError = null
        showSubtitleSearch = true
    }

    fun runSubtitleSearch() {
        val query = subtitleQuery.trim()
        if (query.isBlank()) return
        playerScope.launch {
            subtitleSearching = true
            subtitleSearchError = null
            runCatching {
                container.subtitleRepository.search(
                    query,
                    subtitleLanguage.trim().ifBlank { "en" },
                )
            }.onSuccess {
                subtitleResults = it
            }.onFailure {
                subtitleSearchError = it.message ?: "Subtitle search failed"
            }
            subtitleSearching = false
        }
    }

    fun downloadSubtitle(result: SubtitleResult) {
        playerScope.launch {
            subtitleSearching = true
            subtitleSearchError = null
            runCatching { container.subtitleRepository.download(result) }
                .onSuccess { file ->
                    if (file != null) {
                        attachSubtitle(Uri.fromFile(file))
                        showSubtitleSearch = false
                        showTracks = false
                    } else {
                        subtitleSearchError = "Could not download subtitle"
                    }
                }
                .onFailure {
                    subtitleSearchError = it.message ?: "Subtitle download failed"
                }
            subtitleSearching = false
        }
    }

    val subtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let(::attachSubtitle)
    }

    LaunchedEffect(Unit) {
        player.setPlaybackSpeed(speed)
    }

    LaunchedEffect(audioOnly) {
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)
            .build()
    }

    LaunchedEffect(sleepUntil) {
        val target = sleepUntil ?: return@LaunchedEffect
        delay((target - System.currentTimeMillis()).coerceAtLeast(0L))
        if (sleepUntil == target) {
            player.pause()
            sleepUntil = null
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                resumeLoadedFor = -1
                cancelNextCountdown()
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) cancelNextCountdown()
                if (!playing) savePosition()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    val index = player.currentMediaItemIndex
                    if (resumeLoadedFor != index) {
                        val saved = resumePrefs.getLong(resumeKey(index), 0L)
                        if (saved > 3_000L) player.seekTo(index, saved)
                        resumeLoadedFor = index
                    }
                }
                if (playbackState == Player.STATE_ENDED) startNextCountdown()
            }

            // pauseAtEndOfMediaItems stops between files without ever reaching
            // STATE_ENDED, so this is what starts the countdown mid-playlist.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    startNextCountdown()
                }
            }

            override fun onPlayerError(playerError: PlaybackException) {
                error = playerError.message ?: "Playback failed"
            }

            override fun onTracksChanged(currentTracks: Tracks) {
                tracks = currentTracks
            }
        }
        player.addListener(listener)
        player.setHandleAudioBecomingNoisy(true)
        player.repeatMode = Player.REPEAT_MODE_OFF
        val playbackRoute = if (isDirect || stream) "downloads" else "player/$id"
        PlaybackBridge.attach(player, playbackRoute) { player.pause() }
        onDispose {
            savePosition()
            countdownJob?.cancel()
            PlaybackBridge.detach(player)
            player.removeListener(listener)
            player.release()
        }
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (player.isPlaying && appSettings.playbackNotifications) {
                        PlaybackService.start(context)
                    }
                }
                Lifecycle.Event.ON_START -> PlaybackService.stop(context)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            PlaybackService.stop(context)
        }
    }

    DisposableEffect(player, historyRecord?.id, appSettings.autoDeleteWatched) {
        // Removing an item deletes every file in it, so wait until each media
        // file has played to the end, possibly across several sessions.
        fun onFileFinished() {
            val record = historyRecord ?: return
            if (!appSettings.autoDeleteWatched || autoDeleted) return
            val finished = if (stream) streamFile else files.getOrNull(player.currentMediaItemIndex)
            if (finished == null) return
            // completedAt keeps a later re-download from inheriting old marks.
            val key = "watched:${record.id}:${record.completedAt}"
            val watched = resumePrefs.getStringSet(key, emptySet()).orEmpty() +
                finished.absolutePath
            val all = resolveMediaFiles(record)
            if (all.isNotEmpty() && all.all { it.absolutePath in watched }) {
                autoDeleted = true
                resumePrefs.edit().remove(key).apply()
                container.repository.removeHistory(record.id, true)
            } else {
                resumePrefs.edit().putStringSet(key, watched).apply()
            }
        }
        val deleteListener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) onFileFinished()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    onFileFinished()
                }
            }
        }
        player.addListener(deleteListener)
        onDispose { player.removeListener(deleteListener) }
    }

    LaunchedEffect(mediaItems) {
        if (mediaItems.isEmpty()) return@LaunchedEffect
        player.setMediaItems(mediaItems)
        player.prepare()
        player.playWhenReady = true
    }

    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
            buffered = player.bufferedPosition.coerceAtLeast(0L)
            delay(250)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, showPlaylist, showTracks, speedMenu, dragPosition) {
        if (controlsVisible && isPlaying && !showPlaylist && !showTracks && !speedMenu && dragPosition == null) {
            delay(3500)
            controlsVisible = false
        }
    }

    LaunchedEffect(gestureMode, gestureText) {
        if (gestureMode != null) {
            delay(850)
            gestureMode = null
            gestureText = ""
        }
    }

    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        val originalBrightness = window?.attributes?.screenBrightness ?: -1f
        val originalOrientation = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.let { it.attributes = it.attributes.apply { screenBrightness = originalBrightness } }
            activity?.requestedOrientation =
                originalOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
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
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .semantics { contentDescription = "Video player" }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause -> {
                        if (player.isPlaying) player.pause() else player.play()
                        controlsVisible = true
                        true
                    }
                    Key.DirectionLeft -> {
                        player.seekBy(-10_000L)
                        true
                    }
                    Key.DirectionRight -> {
                        player.seekBy(10_000L)
                        true
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        controlsVisible = true
                        true
                    }
                    else -> false
                }
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_player, null) as PlayerView).apply {
                    this.player = exoPlayer
                    useController = false
                    keepScreenOn = true
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = resizeMode
                view.subtitleView?.apply {
                    setApplyEmbeddedStyles(false)
                    setApplyEmbeddedFontSizes(false)
                    setFractionalTextSize(0.055f * subtitleScale)
                    setBottomPaddingFraction(0.08f)
                    setStyle(
                        CaptionStyleCompat(
                            subtitleColor,
                            if (subtitleBackground) 0x99000000.toInt() else android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                            subtitleEdge,
                            if (subtitleEdge == CaptionStyleCompat.EDGE_TYPE_NONE) {
                                android.graphics.Color.WHITE
                            } else {
                                android.graphics.Color.BLACK
                            },
                            null,
                        ),
                    )
                }
            },
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(player, activity) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = down.position
                        var last = start
                        var total = Offset.Zero
                        var mode: GestureMode? = null
                        var seekStart = 0L
                        var seekMax = Long.MAX_VALUE
                        var seekTarget = 0L
                        var brightnessStart = 0.5f
                        var volumeStart = 0
                        var maxVolume = 1
                        var up = false
                        val slop = viewConfiguration.touchSlop

                        while (!up) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            total += change.positionChange()
                            last = change.position
                            if (mode == null && total.getDistance() > slop) {
                                mode = when {
                                    abs(total.x) > abs(total.y) -> GestureMode.SEEK
                                    start.x < size.width / 2f -> GestureMode.BRIGHTNESS
                                    else -> GestureMode.VOLUME
                                }
                                gestureMode = mode
                                gestureText = ""
                                when (mode) {
                                    GestureMode.SEEK -> {
                                        seekStart = player.currentPosition.coerceAtLeast(0L)
                                        seekMax = player.duration
                                            .takeIf { it != C.TIME_UNSET && it > 0L }
                                            ?: Long.MAX_VALUE
                                        seekTarget = seekStart
                                    }
                                    GestureMode.BRIGHTNESS -> {
                                        brightnessStart = activity?.window?.attributes
                                            ?.screenBrightness
                                            ?.takeIf { it >= 0f }
                                            ?: 0.5f
                                    }
                                    GestureMode.VOLUME -> {
                                        volumeStart = audioManager
                                            ?.getStreamVolume(AudioManager.STREAM_MUSIC)
                                            ?: 0
                                        maxVolume = audioManager
                                            ?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                            ?.coerceAtLeast(1)
                                            ?: 1
                                    }
                                }
                            }

                            when (mode) {
                                GestureMode.SEEK -> {
                                    val deltaMs = (total.x / size.width * 120_000f).toLong()
                                    seekTarget = (seekStart + deltaMs).coerceIn(0L, seekMax)
                                    gestureText = signedSeconds(seekTarget - seekStart)
                                }
                                GestureMode.BRIGHTNESS -> {
                                    val value = (brightnessStart - total.y / size.height * 0.9f)
                                        .coerceIn(0.02f, 1f)
                                    activity?.window?.let { window ->
                                        window.attributes = window.attributes.apply {
                                            screenBrightness = value
                                        }
                                    }
                                    gestureText = "${(value * 100).roundToInt()}%"
                                }
                                GestureMode.VOLUME -> {
                                    val value = (volumeStart - total.y / size.height * maxVolume)
                                        .roundToInt()
                                        .coerceIn(0, maxVolume)
                                    audioManager?.setStreamVolume(
                                        AudioManager.STREAM_MUSIC,
                                        value,
                                        0,
                                    )
                                    gestureText = "${(value * 100f / maxVolume).roundToInt()}%"
                                }
                                null -> Unit
                            }

                            if (mode != null) change.consume()
                            if (!change.pressed) up = true
                        }

                        when (mode) {
                            GestureMode.SEEK -> player.seekTo(seekTarget)
                            GestureMode.BRIGHTNESS, GestureMode.VOLUME -> Unit
                            null -> {
                                if ((last - start).getDistance() > slop) return@awaitEachGesture
                                val now = SystemClock.uptimeMillis()
                                val sameSpot = abs(start.x - lastTapX.floatValue) < size.width * 0.2f
                                if (now - lastTapAt.longValue < 320L && sameSpot) {
                                    val delta = if (start.x < size.width / 2f) -10_000L else 10_000L
                                    val max = player.duration
                                        .takeIf { it != C.TIME_UNSET && it > 0L }
                                        ?: Long.MAX_VALUE
                                    player.seekTo((player.currentPosition + delta).coerceIn(0L, max))
                                    gestureMode = GestureMode.SEEK
                                    gestureText = if (delta < 0) "-10s" else "+10s"
                                    lastTapAt.longValue = 0L
                                } else {
                                    lastTapAt.longValue = now
                                    lastTapX.floatValue = start.x
                                    controlsVisible = !controlsVisible
                                }
                            }
                        }
                    }
                },
        )

        if (isBuffering && error == null) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(46.dp),
                color = Color.White,
                strokeWidth = 3.dp,
            )
        }

        AnimatedVisibility(visible = controlsVisible && error == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.82f),
                            0.25f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.88f),
                        ),
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isDirect -> directTitle ?: "Debrid stream"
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
                                isDirect -> "Debrid direct stream"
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
                            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = "Playlist", tint = Color.White)
                        }
                    }
                    IconButton(onClick = { showTracks = true }) {
                        Icon(Icons.Rounded.Subtitles, contentDescription = "Subtitles and tracks", tint = Color.White)
                    }
                    IconButton(onClick = { audioOnly = !audioOnly }) {
                        Icon(
                            Icons.Rounded.Headphones,
                            contentDescription = if (audioOnly) "Show video" else "Audio only",
                            tint = if (audioOnly) MaterialTheme.colorScheme.primary else Color.White,
                        )
                    }
                    Box {
                        IconButton(onClick = { sleepMenu = true }) {
                            Icon(Icons.Rounded.Timer, contentDescription = "Sleep timer", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = sleepMenu,
                            onDismissRequest = { sleepMenu = false },
                        ) {
                            listOf(15, 30, 45, 60).forEach { minutes ->
                                DropdownMenuItem(
                                    text = { Text("$minutes minutes") },
                                    onClick = {
                                        sleepUntil = System.currentTimeMillis() + minutes * 60_000L
                                        sleepMenu = false
                                    },
                                )
                            }
                            if (sleepUntil != null) {
                                DropdownMenuItem(
                                    text = { Text("Turn off timer") },
                                    onClick = {
                                        sleepUntil = null
                                        sleepMenu = false
                                    },
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { speedMenu = true }) {
                            Icon(Icons.Rounded.Speed, contentDescription = "Playback speed", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = speedMenu,
                            onDismissRequest = { speedMenu = false },
                        ) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(if (option == 1f) "Normal" else "${option}x") },
                                    onClick = {
                                        player.setPlaybackSpeed(option)
                                        speed = option
                                        playerPrefs.edit().putFloat("speed", option).apply()
                                        speedMenu = false
                                    },
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = {
                            val next = nextResizeMode(resizeMode)
                            resizeMode = next
                            playerPrefs.edit().putInt("resize", next).apply()
                        },
                    ) {
                        Icon(
                            Icons.Rounded.AspectRatio,
                            contentDescription = "Resize: ${resizeLabel(resizeMode)}",
                            tint = Color.White,
                        )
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

                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { player.seekBy(-10_000L) }) {
                        Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds", tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                    FilledIconButton(
                        onClick = { if (player.isPlaying) player.pause() else player.play() },
                        modifier = Modifier.size(64.dp),
                    ) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(42.dp),
                        )
                    }
                    IconButton(onClick = { player.seekBy(10_000L) }) {
                        Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                    if (player.hasNextMediaItem()) {
                        IconButton(onClick = ::playNextNow) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next item", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = formatTime(if (dragPosition != null) dragPosition!! else position),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = if (duration > 0L) formatTime(duration) else "--:--",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.7f),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        val fraction = if (duration > 0L) {
                            (buffered.toFloat() / duration).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(fraction)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    Slider(
                        value = (dragPosition ?: position).coerceIn(0L, duration.coerceAtLeast(0L)).toFloat(),
                        onValueChange = { dragPosition = it.toLong() },
                        onValueChangeFinished = {
                            dragPosition?.let { player.seekTo(it) }
                            dragPosition = null
                        },
                        valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Speed ${if (speed == 1f) "1x" else "${speed}x"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.55f),
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = resizeLabel(resizeMode),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.55f),
                        )
                    }
                }
            }
        }

        nextCountdown?.let { remaining ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 92.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.86f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Next in ${remaining}s",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    TextButton(onClick = { cancelNextCountdown() }) { Text("Cancel") }
                    TextButton(onClick = { playNextNow() }) { Text("Play next") }
                }
            }
        }

        if (gestureMode != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.78f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = when (gestureMode) {
                            GestureMode.SEEK -> Icons.Rounded.Forward10
                            GestureMode.BRIGHTNESS -> Icons.Rounded.Brightness6
                            GestureMode.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
                            null -> Icons.Rounded.Forward10
                        },
                        contentDescription = null,
                        tint = Color.White,
                    )
                    Text(gestureText, color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        error?.let { message ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(42.dp),
                )
                Text("Playback failed", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    message,
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        error = null
                        player.prepare()
                    }) { Text("Retry") }
                    TextButton(onClick = onBack) { Text("Back") }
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

    if (showTracks) {
        TracksSheet(
            player = player,
            tracks = tracks,
            onDismiss = { showTracks = false },
            onLoadSubtitle = {
                showTracks = false
                subtitlePicker.launch(
                    arrayOf(
                        "application/x-subrip",
                        "text/vtt",
                        "text/plain",
                        "application/octet-stream",
                    ),
                )
            },
            onSearchOnline = ::openOnlineSubtitles,
            subtitleScale = subtitleScale,
            onSubtitleScale = { value ->
                subtitleScale = value
                playerPrefs.edit().putFloat("subtitle_scale", value).apply()
            },
            subtitleBackground = subtitleBackground,
            onSubtitleBackground = { value ->
                subtitleBackground = value
                playerPrefs.edit().putBoolean("subtitle_background", value).apply()
            },
            subtitleColor = subtitleColor,
            onSubtitleColor = { value ->
                subtitleColor = value
                playerPrefs.edit().putInt("subtitle_color", value).apply()
            },
            subtitleEdge = subtitleEdge,
            onSubtitleEdge = { value ->
                subtitleEdge = value
                playerPrefs.edit().putInt("subtitle_edge", value).apply()
            },
            subtitleOffsetMs = subtitleOffsetMs,
            onSubtitleOffset = { value ->
                subtitleOffsetMs = value
                subtitleOffsetState.setMillis(value)
                playerPrefs.edit().putInt("subtitle_offset_ms", value).apply()
                player.seekTo(player.currentPosition)
            },
        )
    }

    if (showSubtitleKeyPrompt) {
        AlertDialog(
            onDismissRequest = { showSubtitleKeyPrompt = false },
            title = { Text("OpenSubtitles API key required") },
            text = {
                Text(
                    "Add a free OpenSubtitles API key in Settings → Subtitles before searching online. " +
                        "Each person supplies their own key.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSubtitleKeyPrompt = false
                    onOpenSettings()
                }) { Text("Open Settings") }
            },
            dismissButton = {
                TextButton(onClick = { showSubtitleKeyPrompt = false }) { Text("Cancel") }
            },
        )
    }

    if (showSubtitleSearch) {
        ModalBottomSheet(
            onDismissRequest = { showSubtitleSearch = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text("Online subtitles", style = MaterialTheme.typography.titleLarge)
                }
                item {
                    OutlinedTextField(
                        value = subtitleQuery,
                        onValueChange = { subtitleQuery = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = subtitleLanguage,
                            onValueChange = { subtitleLanguage = it },
                            label = { Text("Language") },
                            singleLine = true,
                            modifier = Modifier.width(120.dp),
                        )
                        Button(
                            onClick = ::runSubtitleSearch,
                            enabled = !subtitleSearching,
                        ) {
                            Text(if (subtitleSearching) "Searching…" else "Search")
                        }
                    }
                }
                subtitleSearchError?.let { message ->
                    item {
                        Text(
                            message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (subtitleSearching) {
                    item {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
                items(subtitleResults) { result ->
                    ListItem(
                        headlineContent = {
                            Text(
                                result.title.ifBlank { result.fileName },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            Text(
                                "${result.language} · ${result.release} · ${result.downloads} downloads",
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        modifier = Modifier.clickable { downloadSubtitle(result) },
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TracksSheet(
    player: Player,
    tracks: Tracks?,
    onDismiss: () -> Unit,
    onLoadSubtitle: () -> Unit,
    onSearchOnline: () -> Unit,
    subtitleScale: Float,
    onSubtitleScale: (Float) -> Unit,
    subtitleBackground: Boolean,
    onSubtitleBackground: (Boolean) -> Unit,
    subtitleColor: Int,
    onSubtitleColor: (Int) -> Unit,
    subtitleEdge: Int,
    onSubtitleEdge: (Int) -> Unit,
    subtitleOffsetMs: Int,
    onSubtitleOffset: (Int) -> Unit,
) {
    val textChoices = trackChoices(tracks, C.TRACK_TYPE_TEXT)
    val audioChoices = trackChoices(tracks, C.TRACK_TYPE_AUDIO)
    val videoChoices = trackChoices(tracks, C.TRACK_TYPE_VIDEO)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            item {
                Text(
                    text = "Audio & subtitles",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            item {
                TextButton(
                    onClick = onLoadSubtitle,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("Load subtitle file…") }
                TextButton(
                    onClick = onSearchOnline,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("Search online subtitles…") }
            }
            item {
                Text(
                    text = "Subtitle size",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                Slider(
                    value = subtitleScale,
                    onValueChange = onSubtitleScale,
                    valueRange = 0.7f..1.6f,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Subtitle background", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = subtitleBackground,
                        onCheckedChange = onSubtitleBackground,
                    )
                }
            }
            item {
                Text(
                    text = "Subtitle colour",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        android.graphics.Color.WHITE to "White",
                        android.graphics.Color.YELLOW to "Yellow",
                        android.graphics.Color.CYAN to "Cyan",
                    ).forEach { (colour, label) ->
                        FilterChip(
                            selected = subtitleColor == colour,
                            onClick = { onSubtitleColor(colour) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            item {
                Text(
                    text = "Subtitle edge",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        CaptionStyleCompat.EDGE_TYPE_NONE to "None",
                        CaptionStyleCompat.EDGE_TYPE_OUTLINE to "Outline",
                        CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW to "Shadow",
                    ).forEach { (edge, label) ->
                        FilterChip(
                            selected = subtitleEdge == edge,
                            onClick = { onSubtitleEdge(edge) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            item {
                Text(
                    text = "Subtitle offset",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                Text(
                    text = buildString {
                        if (subtitleOffsetMs >= 0) append("+")
                        append(String.format(java.util.Locale.US, "%.1f", subtitleOffsetMs / 1000.0))
                        append(" s")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Slider(
                    value = subtitleOffsetMs / 1000f,
                    onValueChange = { onSubtitleOffset((it * 1000).toInt()) },
                    valueRange = -5f..5f,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
            if (tracks == null) {
                item {
                    Text(
                        text = "Tracks will appear when the media is ready.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            } else {
                item { TrackSection("Subtitles") }
                item {
                    TrackRow(
                        title = "Off",
                        detail = "Hide all subtitles",
                        selected = textChoices.none { it.selected },
                        onClick = {
                            player.trackSelectionParameters = player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .build()
                            onDismiss()
                        },
                    )
                }
                items(textChoices) { choice ->
                    TrackRow(
                        title = choice.title,
                        detail = choice.detail,
                        selected = choice.selected,
                        onClick = {
                            selectTrack(player, choice)
                            onDismiss()
                        },
                    )
                }
                if (audioChoices.isNotEmpty()) {
                    item { TrackSection("Audio") }
                    items(audioChoices) { choice ->
                        TrackRow(
                            title = choice.title,
                            detail = choice.detail,
                            selected = choice.selected,
                            onClick = {
                                selectTrack(player, choice)
                                onDismiss()
                            },
                        )
                    }
                }
                if (videoChoices.size > 1) {
                    item { TrackSection("Video") }
                    items(videoChoices) { choice ->
                        TrackRow(
                            title = choice.title,
                            detail = choice.detail,
                            selected = choice.selected,
                            onClick = {
                                selectTrack(player, choice)
                                onDismiss()
                            },
                        )
                    }
                }
                if (textChoices.isEmpty() && audioChoices.isEmpty() && videoChoices.isEmpty()) {
                    item {
                        Text(
                            text = "No selectable tracks for this file.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun TrackSection(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun TrackRow(
    title: String,
    detail: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = if (detail.isNullOrBlank()) {
            null
        } else {
            { Text(detail, style = MaterialTheme.typography.labelSmall) }
        },
        trailingContent = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = "Selected") }
        } else {
            null
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private data class TrackChoice(
    val group: Tracks.Group,
    val index: Int,
    val type: Int,
    val title: String,
    val detail: String?,
    val selected: Boolean,
)

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun trackChoices(tracks: Tracks?, type: Int): List<TrackChoice> =
    tracks?.groups
        ?.filter { it.type == type }
        ?.flatMap { group ->
            (0 until group.length).mapNotNull { index ->
                if (!group.isTrackSupported(index)) return@mapNotNull null
                val format = group.getTrackFormat(index)
                TrackChoice(
                    group = group,
                    index = index,
                    type = type,
                    title = format.label
                        ?: format.language?.uppercase()
                        ?: "Track ${index + 1}",
                    detail = listOfNotNull(
                        format.codecs,
                        format.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" },
                    ).joinToString(" · ").ifBlank { null },
                    selected = group.isTrackSelected(index),
                )
            }
        }
        .orEmpty()

private fun selectTrack(player: Player, choice: TrackChoice) {
    player.trackSelectionParameters = player.trackSelectionParameters
        .buildUpon()
        .setTrackTypeDisabled(choice.type, false)
        .setOverrideForType(TrackSelectionOverride(choice.group.mediaTrackGroup, choice.index))
        .build()
}

private fun Player.seekBy(deltaMs: Long) {
    val max = duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE
    seekTo((currentPosition + deltaMs).coerceIn(0L, max))
}

private fun buildMediaItem(uri: Uri, localFile: File?, title: String): MediaItem {
    val builder = MediaItem.Builder()
        .setUri(uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
    val subtitles = localFile?.let(::findSubtitleConfigurations).orEmpty()
    if (subtitles.isNotEmpty()) builder.setSubtitleConfigurations(subtitles)
    return builder.build()
}

private fun findSubtitleConfigurations(media: File): List<MediaItem.SubtitleConfiguration> {
    val parent = media.parentFile ?: return emptyList()
    val base = media.nameWithoutExtension.substringBeforeLast('.', media.nameWithoutExtension)
    val subtitles = parent.listFiles()
        ?.asSequence()
        ?.filter { it.isFile && it.name != media.name }
        ?.filter { it.extension.lowercase() in SUBTITLE_EXTENSIONS }
        ?.filter { it.nameWithoutExtension.startsWith(base, ignoreCase = true) }
        ?.sortedBy { it.name.lowercase() }
        ?.take(8)
        ?.toList()
        .orEmpty()

    return subtitles.mapIndexed { index, subtitle ->
        val extension = subtitle.extension.lowercase()
        val language = subtitle.nameWithoutExtension
            .removePrefix(base)
            .trim('.', '-', '_')
            .takeIf { it.isNotBlank() && it.length <= 8 }
        MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(subtitle))
            .setMimeType(subtitleMime(extension))
            .setLabel(subtitle.name)
            .setId(subtitle.name)
            .setSelectionFlags(if (index == 0) C.SELECTION_FLAG_DEFAULT else 0)
            .apply { if (language != null) setLanguage(language) }
            .build()
    }
}

private fun subtitleMime(extension: String): String = when (extension) {
    "srt" -> "application/x-subrip"
    "vtt" -> "text/vtt"
    "ass", "ssa" -> "text/x-ssa"
    else -> "application/octet-stream"
}

private val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")

private enum class GestureMode { SEEK, BRIGHTNESS, VOLUME }

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun nextResizeMode(mode: Int): Int = when (mode) {
    AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun resizeLabel(mode: Int): String = when (mode) {
    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Fill"
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
    AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> "Fixed width"
    else -> "Fit"
}

private fun formatTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

private fun signedSeconds(deltaMs: Long): String {
    val seconds = (abs(deltaMs) / 1000).coerceAtLeast(1)
    return if (deltaMs < 0) "-${seconds}s" else "+${seconds}s"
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

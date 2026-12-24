package com.torapp.ui.screens

import androidx.media3.session.MediaSession
import com.torapp.i18n.str
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.util.Rational
import android.view.LayoutInflater
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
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
import com.torapp.data.DownloadRepository
import com.torapp.data.MediaChoice
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import com.torapp.core.media.Chapter
import com.torapp.core.media.ReleaseName
import com.torapp.core.media.episodeLabel
import com.torapp.core.media.parseReleaseName
import com.torapp.core.media.readChapters
import com.torapp.ui.components.frameAt
import com.torapp.core.format.formatBytes
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.media3.exoplayer.DefaultLoadControl
import com.torapp.data.DownloadStatus
import com.torapp.stream.StreamServer
import com.torapp.core.format.formatBytesPerSec
import androidx.activity.ComponentActivity
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.torapp.player.OffsetRenderersFactory
import com.torapp.player.PlaybackBridge
import com.torapp.player.PlaybackService
import com.torapp.player.SubtitleOffsetState
import com.torapp.stream.StreamService
import com.torapp.ui.components.EmptyState
import java.io.File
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
    /** File to open first, for a chosen episode or "Continue watching". */
    startPath: String? = null,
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
    val recordTitle = directTitle ?: historyRecord?.name ?: downloadRecord?.name ?: str(R.string.player)
    val files = remember(historyRecord, stream, isDirect) {
        if (stream || isDirect) emptyList() else historyRecord?.let(::resolveMediaFiles).orEmpty()
    }
    // Resolving touches the torrent engine and disk, so it stays off the main
    // thread, and it retries until a magnet has its metadata and a file.
    var streamSource by remember(stream, id) { mutableStateOf<StreamSource?>(null) }
    var streamKey by rememberSaveable(id) { mutableStateOf<Int?>(null) }
    var streamChoices by remember(id) { mutableStateOf<List<MediaChoice>>(emptyList()) }
    var downloadedShare by remember(stream, id) { mutableFloatStateOf(0f) }
    var readyBytes by remember(stream, id) { mutableLongStateOf(0L) }
    LaunchedEffect(stream, id, streamKey) {
        if (!stream) return@LaunchedEffect
        var warmed = false
        while (true) {
            val repository = container.repository
            streamChoices = withContext(Dispatchers.IO) { repository.mediaChoices(id) }
            // With several episodes, nothing starts until one is picked.
            if (startPath == null && streamKey == null &&
                episodeChoices(streamChoices).size > 1
            ) {
                delay(1_000)
                continue
            }
            val wanted = streamKey
                ?: streamChoices.firstOrNull { it.path == startPath }?.key
            val resolved = withContext(Dispatchers.IO) {
                val key = wanted ?: DownloadRepository.DEFAULT_MEDIA
                // A skipped file has nothing on disk until it is asked for.
                repository.prioritizeStream(id, key, 0)
                val entry = repository.streamEntry(id, key) ?: return@withContext null
                val url = container.streamServer.urlFor(id, entry.mediaIndex)
                    ?: return@withContext null
                if (!warmed) {
                    repository.warmUpStream(id, entry.torrentFileIndex)
                    warmed = true
                }
                url to entry
            }
            if (resolved != null) {
                val (url, entry) = resolved
                if (streamSource?.key != entry.mediaIndex) {
                    streamSource = StreamSource(entry.mediaIndex, url, entry.file)
                }
                downloadedShare = (entry.available.toFloat() / entry.size).coerceIn(0f, 1f)
                readyBytes = entry.available
            }
            delay(1_000)
        }
    }
    val streamUrl = streamSource?.url
    val streamFile = streamSource?.file
    val streamStatus = downloadRecord
        ?.takeIf { stream && it.status != DownloadStatus.SEEDING }
        ?.let {
            StreamStatus(
                downloaded = downloadedShare,
                progress = it.progress,
                speed = formatBytesPerSec(it.speed),
                peers = it.peers,
                paused = it.status == DownloadStatus.PAUSED,
                queued = it.status == DownloadStatus.QUEUED,
                ready = formatBytes(readyBytes),
            )
        }
    val mediaItems = remember(files, streamUrl, directUrl, streamFile, recordTitle) {
        when {
            directUrl != null -> listOf(buildMediaItem(Uri.parse(directUrl), null, recordTitle))
            stream && streamUrl != null ->
                listOf(buildMediaItem(Uri.parse(streamUrl), streamFile, recordTitle))
            else -> files.map { file -> buildMediaItem(Uri.fromFile(file), file, file.name) }
        }
    }
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }

    var showPlaylist by remember { mutableStateOf(false) }
    var showTracks by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var inPip by remember { mutableStateOf(false) }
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
    var audioOnly by remember { mutableStateOf(false) }
    var sleepMinutes by remember { mutableStateOf<Int?>(null) }
    var sleepUntil by remember { mutableStateOf<Long?>(null) }
    var dragPosition by remember { mutableStateOf<Long?>(null) }
    var gestureMode by remember { mutableStateOf<GestureMode?>(null) }
    var gestureText by remember { mutableStateOf("") }
    var locked by remember { mutableStateOf(false) }
    var unlockVisible by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var holding by remember { mutableStateOf(false) }
    var holdSpeed by remember { mutableFloatStateOf(2f) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var chapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }
    var showChapters by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }

    if (!isDirect && historyRecord == null && downloadRecord == null) {
        EmptyState(
            icon = Icons.Rounded.VideoLibrary,
            title = str(R.string.download_not_found),
            body = str(R.string.it_may_have_been_removed_from),
            actionLabel = str(R.string.back),
            onAction = onBack,
        )
        return
    }

    if (stream && startPath == null && streamKey == null) {
        val episodes = episodeChoices(streamChoices)
        if (episodes.size > 1) {
            EpisodePicker(
                title = recordTitle,
                id = id,
                episodes = episodes,
                resume = container.resume,
                onPick = { streamKey = it.key },
                onBack = onBack,
            )
            return
        }
    }

    if (stream && streamUrl == null) {
        val health by container.repository.health.collectAsStateWithLifecycle()
        PreparingStream(
            record = downloadRecord,
            health = health[id],
            onReconnect = { container.repository.reconnect(id) },
            onBack = onBack,
        )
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
                title = str(R.string.nothing_to_play),
                body = str(R.string.this_torrent_has_no_audio_or),
            )
            TextButton(onClick = onBack) { Text(str(R.string.back)) }
        }
        return
    }

    LaunchedEffect(stream) {
        if (stream) StreamService.start(context)
    }

    val player = remember {
        val builder = ExoPlayer.Builder(
            context,
            OffsetRenderersFactory(context) { subtitleOffsetState.micros() },
        )
        // Pauses for calls and for other apps that start playing, and lowers the
        // volume for short sounds such as directions.
        builder.setAudioAttributes(
            androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
        if (stream) {
            // Start as soon as a little is buffered; the rest arrives behind it.
            builder.setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(50_000, 50_000, 1_000, 2_000)
                    .build(),
            )
            val http = DefaultHttpDataSource.Factory()
                .setReadTimeoutMs((StreamServer.STALL_TIMEOUT_MS + 30_000L).toInt())
            builder.setMediaSourceFactory(
                DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(DefaultDataSource.Factory(context, http)),
            )
        }
        builder.build()
    }
    val exoPlayer = player
    val playerScope = rememberCoroutineScope()
    player.pauseAtEndOfMediaItems = true

    fun cancelNextCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        nextCountdown = null
    }

    val resumePrefs = remember {
        context.getSharedPreferences("torapp_resume", Context.MODE_PRIVATE)
    }
    val resumeId = id.ifBlank { directTitle ?: "direct" }
    var resumeLoadedFor by remember { mutableStateOf<String?>(null) }
    fun savePosition() {
        val path = player.currentMediaItem?.mediaId ?: return
        // Until the saved position has been applied, it must not be overwritten.
        if (resumeLoadedFor != path) return
        val length = player.duration
        val at = player.currentPosition
        if (length <= 0 || at < 5_000L) return
        container.resume.save(resumeId, path, at, length)
    }

    // In a stream the playlist is the torrent's file list; otherwise it is the
    // player's own. Both are read from state, so the listener sees current values.
    fun streamIndex(): Int = streamChoices.indexOfFirst { it.key == streamSource?.key }
    fun hasNext(): Boolean = if (stream) {
        streamIndex() in 0 until streamChoices.lastIndex
    } else {
        player.hasNextMediaItem()
    }

    fun openStreamFile(key: Int) {
        cancelNextCountdown()
        savePosition()
        error = null
        streamKey = key
    }

    fun playNextNow() {
        cancelNextCountdown()
        if (!hasNext()) return
        if (stream) {
            openStreamFile(streamChoices[streamIndex() + 1].key)
        } else {
            savePosition()
            player.seekToNextMediaItem()
            player.play()
        }
    }

    fun playPrevious() {
        cancelNextCountdown()
        if (stream) {
            streamChoices.getOrNull(streamIndex() - 1)?.let { openStreamFile(it.key) }
        } else {
            savePosition()
            player.seekToPreviousMediaItem()
            player.play()
        }
    }

    fun startNextCountdown() {
        if (!hasNext()) return
        cancelNextCountdown()
        countdownJob = playerScope.launch {
            for (remaining in 5 downTo 1) {
                nextCountdown = remaining
                delay(1_000)
            }
            nextCountdown = null
            // This job is the one playNextNow() would cancel.
            countdownJob = null
            playNextNow()
        }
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

    fun attachSubtitle(uri: Uri, language: String? = null) {        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        // Replacing the item restores the saved position, so save this one first.
        savePosition()
        val index = player.currentMediaItemIndex
        val current = player.currentMediaItem ?: return
        val config = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(subtitleMime(uri))
            .setLabel(uri.lastPathSegment ?: str(R.string.external_subtitle))
            .setLanguage(language)
            // Shown at once; the user asked for it.
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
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

    fun currentRelease(): ReleaseName {
        val path = player.currentMediaItem?.mediaId.orEmpty()
        val own = parseReleaseName(path.substringAfterLast('/'))
        val named = own.title.any { it.isLetter() } && !own.title.matches(EPISODE_ONLY)
        val item = parseReleaseName(recordTitle)
        return if (own.isSeries && named) {
            own
        } else {
            item.copy(
                season = own.season ?: item.season,
                episode = own.episode ?: item.episode,
            )
        }
    }

    fun applyTrackPreference() {
        val memory = container.trackMemory.get(currentRelease().key)
        val subtitle = memory.subtitle
            ?: appSettings.subtitleLanguage.takeIf { appSettings.autoSubtitles }
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            // Overrides name tracks of the previous file.
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setPreferredAudioLanguage(memory.audio)
            .setPreferredTextLanguage(subtitle)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, memory.subtitlesOff)
            .build()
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
                subtitleSearchError = it.message ?: str(R.string.subtitle_search_failed)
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
                        attachSubtitle(Uri.fromFile(file), result.language)
                        showSubtitleSearch = false
                        showTracks = false
                    } else {
                        subtitleSearchError = str(R.string.could_not_download_subtitle)
                    }
                }
                .onFailure {
                    subtitleSearchError = it.message ?: str(R.string.subtitle_download_failed)
                }
            subtitleSearching = false
        }
    }

    val subtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { attachSubtitle(it) }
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
            sleepMinutes = null
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
                resumeLoadedFor = null
                error = null
                chapters = emptyList()
                zoom = 1f
                pan = Offset.Zero
                applyTrackPreference()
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
                    val path = player.currentMediaItem?.mediaId
                    if (path != null && resumeLoadedFor != path) {
                        // Older versions stored positions by playlist index.
                        val saved = container.resume.position(resumeId, path)
                            ?: resumePrefs.getLong("$resumeId:$index", 0L)
                        resumePrefs.edit().remove("$resumeId:$index").apply()
                        if (saved > 3_000L) player.seekTo(index, saved)
                        resumeLoadedFor = path
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    savePosition()
                    startNextCountdown()
                }
            }

            // pauseAtEndOfMediaItems stops between files without ever reaching
            // STATE_ENDED, so this is what starts the countdown mid-playlist.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    savePosition()
                    startNextCountdown()
                }
            }

            override fun onPlayerError(playerError: PlaybackException) {
                error = playerError.message ?: str(R.string.playback_failed)
            }

            override fun onTracksChanged(currentTracks: Tracks) {
                tracks = currentTracks
            }
        }
        player.addListener(listener)
        player.setHandleAudioBecomingNoisy(true)
        player.repeatMode = Player.REPEAT_MODE_OFF
        val playbackRoute = if (isDirect || stream) "downloads" else "player/$id"
        // Lets the lock screen, headset buttons and car controls drive playback.
        // The name is unique because a new player can open before an old one closes.
        val session = runCatching {
            MediaSession.Builder(context, player)
                .setId("torplayer-${System.nanoTime()}")
                .build()
        }.getOrNull()
        PlaybackBridge.attach(player, session, playbackRoute) { player.pause() }
        onDispose {
            savePosition()
            countdownJob?.cancel()
            PlaybackBridge.detach(player)
            player.removeListener(listener)
            session?.release()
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

    DisposableEffect(
        player,
        historyRecord,
        downloadRecord?.deleteAfterWatching,
        appSettings.autoDeleteWatched,
    ) {
        // Removing an item deletes every file in it, so wait until each media
        // file has played to the end, possibly across several sessions.
        fun onFileFinished() {
            if (autoDeleted) return
            val record = historyRecord
            val marked = record?.deleteAfterWatching
                ?: downloadRecord?.deleteAfterWatching
                ?: false
            if (!appSettings.autoDeleteWatched && !marked) return
            val finished = player.currentMediaItem?.mediaId ?: return
            // Episodes watched while the rest is still downloading.
            val pendingKey = "watched:$id:pending"
            val pending = resumePrefs.getStringSet(pendingKey, emptySet()).orEmpty()
            if (record == null) {
                resumePrefs.edit().putStringSet(pendingKey, pending + finished).apply()
                return
            }
            // completedAt keeps a later re-download from inheriting old marks.
            val key = "watched:${record.id}:${record.completedAt}"
            val watched = resumePrefs.getStringSet(key, emptySet()).orEmpty() +
                pending + finished
            val all = resolveMediaFiles(record)
            if (all.isNotEmpty() && all.all { it.absolutePath in watched }) {
                autoDeleted = true
                resumePrefs.edit().remove(key).remove(pendingKey).apply()
                container.repository.removeHistory(record.id, true)
                onBack()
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

    // Chapters of the playing file. A partly downloaded one may have none yet.
    LaunchedEffect(resumeLoadedFor) {
        val path = resumeLoadedFor ?: return@LaunchedEffect
        chapters = withContext(Dispatchers.IO) { readChapters(File(path)) }
    }

    // A frame to aim by while scrubbing, taken in five second steps.
    LaunchedEffect(dragPosition?.div(PREVIEW_STEP_MS), resumeLoadedFor) {
        val target = dragPosition
        val path = resumeLoadedFor
        if (target == null || path == null || !File(path).isFile) {
            preview = null
            return@LaunchedEffect
        }
        // Frames past the downloaded part of a stream do not exist yet.
        val reachable = streamStatus == null ||
            (duration > 0 && target.toFloat() / duration < downloadedShare)
        preview = if (reachable) frameAt(path, target) else null
    }

    // Fetch subtitles once the file's own tracks are known.
    val triedSubtitles = remember { HashSet<String>() }
    LaunchedEffect(tracks, resumeLoadedFor) {
        val path = resumeLoadedFor ?: return@LaunchedEffect
        val known = tracks?.takeIf { it.groups.isNotEmpty() } ?: return@LaunchedEffect
        val language = appSettings.subtitleLanguage
        if (!appSettings.autoSubtitles || appSettings.subtitleApiKey.isBlank()) {
            return@LaunchedEffect
        }
        val release = currentRelease()
        val memory = container.trackMemory.get(release.key)
        if (memory.subtitlesOff) return@LaunchedEffect
        val wanted = memory.subtitle ?: language
        // A track of unknown language may well be the right one.
        val present = trackChoices(known, C.TRACK_TYPE_TEXT).any { choice ->
            val found = choice.group.getTrackFormat(choice.index).language
            found == null || found.take(2).equals(wanted.take(2), ignoreCase = true)
        }
        if (present || !triedSubtitles.add(path)) return@LaunchedEffect

        val saved = container.trackMemory.downloadedSubtitle(path, wanted)
            ?.let(::File)
            ?.takeIf { it.isFile }
        val file = saved ?: runCatching {
            val query = listOf(release.title, episodeLabel(release.season, release.episode))
                .filter { it.isNotBlank() }
                .joinToString(" ")
            val match = container.subtitleRepository.search(query, wanted).firstOrNull()
            match?.let { container.subtitleRepository.download(it) }
        }.getOrNull()
        // The player may have moved on while the request was running.
        if (file != null && player.currentMediaItem?.mediaId == path) {
            container.trackMemory.saveDownloadedSubtitle(path, wanted, file.absolutePath)
            attachSubtitle(Uri.fromFile(file), wanted)
        }
    }

    LaunchedEffect(mediaItems) {
        if (mediaItems.isEmpty()) return@LaunchedEffect
        val start = mediaItems.indexOfFirst { it.mediaId == startPath }.coerceAtLeast(0)
        player.setMediaItems(mediaItems, start, C.TIME_UNSET)
        currentIndex = start
        applyTrackPreference()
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

    // Keep the position even if the process is killed during playback.
    LaunchedEffect(player, isPlaying) {
        while (isPlaying) {
            delay(5_000)
            savePosition()
        }
    }

    LaunchedEffect(locked, unlockVisible) {
        if (locked && unlockVisible) {
            delay(3_000)
            unlockVisible = false
        }
    }
    BackHandler(enabled = locked) { unlockVisible = true }

    val sheetOpen = showPlaylist || showTracks || showSettings || showChapters
    LaunchedEffect(controlsVisible, isPlaying, sheetOpen, dragPosition) {
        if (controlsVisible && isPlaying && !sheetOpen && dragPosition == null) {
            delay(3500)
            controlsVisible = false
        }
    }
    // With the controls hidden the remote drives playback from the root.
    LaunchedEffect(controlsVisible) {
        if (!controlsVisible) runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    DisposableEffect(activity) {
        val host = activity as? ComponentActivity
        val listener = Consumer<PictureInPictureModeChangedInfo> {
            inPip = it.isInPictureInPictureMode
        }
        host?.addOnPictureInPictureModeChangedListener(listener)
        onDispose { host?.removeOnPictureInPictureModeChangedListener(listener) }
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
        // Throws on devices that do not support picture in picture.
        runCatching {
            activity?.enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build(),
            )
        }
        Unit
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .semantics { contentDescription = str(R.string.video_player) }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val toggle = { if (player.isPlaying) player.pause() else player.play() }
                if (locked) {
                    // The remote's centre button is the way out of the lock.
                    if (event.key == Key.DirectionCenter || event.key == Key.Enter) {
                        locked = false
                        controlsVisible = true
                        return@onKeyEvent true
                    }
                    return@onKeyEvent event.key != Key.Back
                }
                if (event.key == Key.MediaPlayPause) {
                    toggle()
                    controlsVisible = true
                    return@onKeyEvent true
                }
                if (controlsVisible) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> {
                        toggle()
                        controlsVisible = true
                    }
                    Key.DirectionLeft -> player.seekBy(-10_000L)
                    Key.DirectionRight -> player.seekBy(10_000L)
                    Key.DirectionUp, Key.DirectionDown -> controlsVisible = true
                    else -> return@onKeyEvent false
                }
                true
            },
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewSize = it }
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = pan.x
                    translationY = pan.y
                },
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

        if (!inPip && locked) {
            LockedOverlay(
                unlockVisible = unlockVisible,
                onTap = { unlockVisible = !unlockVisible },
                onUnlock = {
                    locked = false
                    controlsVisible = true
                },
            )
        }

        if (!inPip && !locked) {
            PlayerGestureLayer(
                player = player,
                activity = activity,
                audioManager = audioManager,
                onTap = { controlsVisible = !controlsVisible },
                onFeedback = { mode, text ->
                    gestureMode = mode
                    gestureText = text
                },
                onZoom = { factor, moved ->
                    zoom = (zoom * factor).coerceIn(1f, 4f)
                    // Never drag the picture past its own edges.
                    val maxX = viewSize.width * (zoom - 1f) / 2f
                    val maxY = viewSize.height * (zoom - 1f) / 2f
                    pan = Offset(
                        (pan.x + moved.x * zoom).coerceIn(-maxX, maxX),
                        (pan.y + moved.y * zoom).coerceIn(-maxY, maxY),
                    )
                    gestureMode = GestureMode.ZOOM
                    gestureText = "${(zoom * 100).roundToInt()}%"
                },
                onHold = { active ->
                    // Only worth doing while something is playing.
                    if (active && player.isPlaying) {
                        holding = true
                        holdSpeed = 2f
                        player.setPlaybackSpeed(2f)
                    } else if (!active && holding) {
                        holding = false
                        player.setPlaybackSpeed(speed)
                    }
                },
                onHoldSlide = { share ->
                    if (holding) {
                        // Half the width either way covers 0.75x to 3x, in tenths.
                        val next = ((2f + share * 2.5f) * 10).roundToInt().coerceIn(5, 30) / 10f
                        if (next != holdSpeed) {
                            holdSpeed = next
                            player.setPlaybackSpeed(next)
                        }
                    }
                },
            )

            if (holding) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 80.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GestureFeedback(
                        mode = GestureMode.SPEED,
                        text = if (holdSpeed % 1f == 0f) "${holdSpeed.toInt()}x" else "${holdSpeed}x",
                    )
                    Text(
                        text = str(R.string.swipe_sideways_for_speed),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }

            PlayerControlsOverlay(
                visible = controlsVisible && error == null,
                title = when {
                    isDirect -> directTitle ?: str(R.string.debrid_stream)
                    stream -> streamFile?.name ?: recordTitle
                    else -> files.getOrNull(currentIndex)?.name ?: recordTitle
                },
                subtitle = when {
                    isDirect -> str(R.string.debrid_direct_stream)
                    streamStatus != null && streamChoices.size > 1 ->
                        str(R.string.of_streaming_while_downloading, streamIndex() + 1, streamChoices.size)
                    streamStatus != null -> str(R.string.streaming_while_downloading)
                    stream -> str(R.string.local_stream)
                    else -> str(R.string.of, currentIndex + 1, files.size, recordTitle)
                },
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                position = dragPosition ?: position,
                duration = duration,
                buffered = buffered,
                stream = streamStatus,
                resizeMode = resizeMode,
                hasPrevious = if (stream) streamIndex() > 0 else currentIndex > 0,
                hasNext = if (stream) hasNext() else currentIndex < mediaItems.lastIndex,
                showPlaylist = files.size > 1 || streamChoices.size > 1 && stream,
                showPip = activity != null,
                onBack = onBack,
                onPlayPause = { if (player.isPlaying) player.pause() else player.play() },
                onSeekBy = { player.seekBy(it) },
                onScrub = { dragPosition = it },
                onScrubFinished = {
                    dragPosition?.let {
                        player.seekTo(it)
                        position = it
                    }
                    dragPosition = null
                },
                onPrevious = ::playPrevious,
                onNext = ::playNextNow,
                onPlaylist = { showPlaylist = true },
                onTracks = { showTracks = true },
                onSettings = { showSettings = true },
                onResize = {
                    resizeMode = nextResizeMode(resizeMode)
                    playerPrefs.edit().putInt("resize", resizeMode).apply()
                },
                onPip = enterPip,
                onLock = {
                    locked = true
                    unlockVisible = true
                },
                chapters = chapters,
                preview = preview,
                scrubbing = dragPosition != null,
                onChapters = { showChapters = true },
            )

            if (isBuffering && error == null) {
                BufferingStatus(
                    stream = streamStatus,
                    // Below the centre controls' middle button when explaining.
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(top = if (streamStatus != null) 72.dp else 0.dp),
                    onResume = { container.repository.resume(id) },
                )
            }

            nextCountdown?.let { remaining ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 24.dp, bottom = 104.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.86f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            str(R.string.next_in_s, remaining),
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        TextButton(onClick = { cancelNextCountdown() }) { Text(str(R.string.cancel)) }
                        TextButton(onClick = { playNextNow() }) { Text(str(R.string.play_next)) }
                    }
                }
            }

            gestureMode?.let {
                GestureFeedback(
                    mode = it,
                    text = gestureText,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 80.dp),
                )
            }

            error?.let { message ->
                PlaybackError(
                    message = message,
                    modifier = Modifier.align(Alignment.Center),
                    onRetry = {
                        error = null
                        player.prepare()
                    },
                    onBack = onBack,
                )
            }
        }
    }

    if (showChapters) {
        ChapterSheet(
            chapters = chapters,
            position = position,
            onSelect = {
                player.seekTo(it.startMs)
                showChapters = false
            },
            onDismiss = { showChapters = false },
        )
    }

    if (showSettings) {
        PlaybackSettingsSheet(
            speed = speed,
            onSpeed = {
                speed = it
                player.setPlaybackSpeed(it)
                playerPrefs.edit().putFloat("speed", it).apply()
            },
            resizeMode = resizeMode,
            onResizeMode = {
                resizeMode = it
                playerPrefs.edit().putInt("resize", it).apply()
            },
            sleepMinutes = sleepMinutes,
            onSleep = {
                sleepMinutes = it
                sleepUntil = it?.let { minutes -> System.currentTimeMillis() + minutes * 60_000L }
            },
            audioOnly = audioOnly,
            onAudioOnly = { audioOnly = it },
            onDismiss = { showSettings = false },
        )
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
                    text = str(R.string.up_next),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    val playlist = if (stream) streamChoices.map { File(it.path) } else files
                    itemsIndexed(playlist) { index, file ->
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = file.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (index == if (stream) streamIndex() else currentIndex) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = if (stream) {
                                        formatBytes(streamChoices[index].size) + " · ${index + 1}"
                                    } else {
                                        "${formatSize(file)} · ${index + 1}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            modifier = Modifier.clickable {
                                if (stream) {
                                    openStreamFile(streamChoices[index].key)
                                } else {
                                    savePosition()
                                    player.seekTo(index, 0L)
                                    player.play()
                                }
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
            onChosen = { type, language ->
                val key = currentRelease().key
                if (type == C.TRACK_TYPE_AUDIO && language != null) {
                    container.trackMemory.rememberAudio(key, language)
                } else if (type == C.TRACK_TYPE_TEXT) {
                    container.trackMemory.rememberSubtitle(key, language)
                }
            },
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
            title = { Text(str(R.string.opensubtitles_api_key_required)) },
            text = {
                Text(
                    str(R.string.add_a_free_opensubtitles_api_key),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSubtitleKeyPrompt = false
                    onOpenSettings()
                }) { Text(str(R.string.open_settings)) }
            },
            dismissButton = {
                TextButton(onClick = { showSubtitleKeyPrompt = false }) { Text(str(R.string.cancel)) }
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
                    Text(str(R.string.online_subtitles), style = MaterialTheme.typography.titleLarge)
                }
                item {
                    OutlinedTextField(
                        value = subtitleQuery,
                        onValueChange = { subtitleQuery = it },
                        label = { Text(str(R.string.title)) },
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
                            label = { Text(str(R.string.language)) },
                            singleLine = true,
                            modifier = Modifier.width(120.dp),
                        )
                        Button(
                            onClick = ::runSubtitleSearch,
                            enabled = !subtitleSearching,
                        ) {
                            Text(if (subtitleSearching) str(R.string.searching) else str(R.string.search))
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
                                str(R.string.downloads_2, result.language, result.release, result.downloads),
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
    /** Track type and chosen language; null when subtitles are switched off. */
    onChosen: (Int, String?) -> Unit,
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
                    text = str(R.string.audio_subtitles),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            item {
                TextButton(
                    onClick = onLoadSubtitle,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text(str(R.string.load_subtitle_file)) }
                TextButton(
                    onClick = onSearchOnline,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text(str(R.string.search_online_subtitles)) }
            }
            item {
                Text(
                    text = str(R.string.subtitle_size),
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
                    Text(str(R.string.subtitle_background), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = subtitleBackground,
                        onCheckedChange = onSubtitleBackground,
                    )
                }
            }
            item {
                Text(
                    text = str(R.string.subtitle_colour),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        android.graphics.Color.WHITE to str(R.string.white),
                        android.graphics.Color.YELLOW to str(R.string.yellow),
                        android.graphics.Color.CYAN to str(R.string.cyan),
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
                    text = str(R.string.subtitle_edge),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        CaptionStyleCompat.EDGE_TYPE_NONE to str(R.string.none),
                        CaptionStyleCompat.EDGE_TYPE_OUTLINE to str(R.string.outline),
                        CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW to str(R.string.shadow),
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
                    text = str(R.string.subtitle_offset),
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
                        text = str(R.string.tracks_will_appear_when_the_media),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            } else {
                item { TrackSection(str(R.string.subtitles)) }
                item {
                    TrackRow(
                        title = str(R.string.off),
                        detail = str(R.string.hide_all_subtitles),
                        selected = textChoices.none { it.selected },
                        onClick = {
                            player.trackSelectionParameters = player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                .build()
                            onChosen(C.TRACK_TYPE_TEXT, null)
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
                            // A track without a language cannot be matched later.
                            choice.group.getTrackFormat(choice.index).language
                                ?.let { onChosen(C.TRACK_TYPE_TEXT, it) }
                            onDismiss()
                        },
                    )
                }
                if (audioChoices.isNotEmpty()) {
                    item { TrackSection(str(R.string.audio)) }
                    items(audioChoices) { choice ->
                        TrackRow(
                            title = choice.title,
                            detail = choice.detail,
                            selected = choice.selected,
                            onClick = {
                                selectTrack(player, choice)
                                choice.group.getTrackFormat(choice.index).language
                                    ?.let { onChosen(C.TRACK_TYPE_AUDIO, it) }
                                onDismiss()
                            },
                        )
                    }
                }
                if (videoChoices.size > 1) {
                    item { TrackSection(str(R.string.video)) }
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
                            text = str(R.string.no_selectable_tracks_for_this_file),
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
            { Icon(Icons.Rounded.Check, contentDescription = str(R.string.selected_2)) }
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
                        ?: str(R.string.track, index + 1),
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

private const val PREVIEW_STEP_MS = 5_000L
private val EPISODE_ONLY = Regex("(?i)s\\d+\\s*e\\d+.*")

private data class StreamSource(val key: Int, val url: String, val file: File)

private fun buildMediaItem(uri: Uri, localFile: File?, title: String): MediaItem {
    val builder = MediaItem.Builder()
        // Identifies the file for resume positions and watched marks.
        .setMediaId(localFile?.absolutePath ?: title)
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

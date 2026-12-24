package com.torapp.ui.screens

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.AnimatedContent
import com.torapp.R
import com.torapp.i18n.str
import android.app.Activity
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ListItem
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.torapp.core.media.Chapter
import com.torapp.ui.components.focusOutline
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class GestureMode { SEEK, BRIGHTNESS, VOLUME, ZOOM, SPEED }

/** What the player shows about the torrent behind an in-progress stream. */
internal data class StreamStatus(
    /** Contiguous share of the playing file that is on disk, 0..1. */
    val downloaded: Float,
    val progress: Int,
    val speed: String,
    val peers: Int,
    val paused: Boolean,
    val queued: Boolean,
    /** How much of the playing file can be played from its start. */
    val ready: String,
) {
    val summary: String
        get() = when {
            paused -> str(R.string.paused_2, progress)
            queued -> str(R.string.queued_3, progress)
            else -> listOf("$progress%", speed, str(R.string.peers, peers))
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        }
}

private const val SKIP_INTRO_MS = 85_000L
private const val HOLD_MS = 600L
private val Scrim = Color.Black
private val Muted = Color.White.copy(alpha = 0.7f)

/**
 * Tap to show or hide controls, double tap a side to skip ten seconds, drag
 * sideways to seek, drag vertically for brightness (left) or volume (right),
 * pinch to zoom, and hold to play at double speed.
 */
@Composable
internal fun PlayerGestureLayer(
    player: Player,
    activity: Activity?,
    audioManager: AudioManager?,
    onTap: () -> Unit,
    onFeedback: (GestureMode, String) -> Unit,
    /** A pinch step: the scale factor and how far the fingers moved. */
    onZoom: (Float, Offset) -> Unit,
    /** True while a finger is held still, false when it lifts. */
    onHold: (Boolean) -> Unit,
    /** How far a held finger has slid sideways, as a share of the width. */
    onHoldSlide: (Float) -> Unit,
) {
    val currentOnZoom by rememberUpdatedState(onZoom)
    val currentOnHold by rememberUpdatedState(onHold)
    val currentOnHoldSlide by rememberUpdatedState(onHoldSlide)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnFeedback by rememberUpdatedState(onFeedback)
    val lastTap = remember { LongArray(1) }
    val lastTapX = remember { FloatArray(1) }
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
                    var seekTarget = 0L
                    var brightnessStart = 0.5f
                    var volumeStart = 0
                    var maxVolume = 1
                    var up = false
                    val slop = viewConfiguration.touchSlop

                    var pinching = false
                    var held = false
                    try {
                    while (!up) {
                        // No movement for a moment means the finger is being held.
                        val waiting = mode == null && !held && !pinching
                        val event = if (waiting) {
                            val remaining = down.uptimeMillis + HOLD_MS - SystemClock.uptimeMillis()
                            withTimeoutOrNull(remaining.coerceAtLeast(1L)) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }
                        if (event == null) {
                            held = true
                            currentOnHold(true)
                            continue
                        }
                        if (event.changes.count { it.pressed } >= 2) {
                            // A second finger turns any other gesture into a pinch.
                            if (held) {
                                held = false
                                currentOnHold(false)
                            }
                            pinching = true
                            mode = null
                            currentOnZoom(event.calculateZoom(), event.calculatePan())
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (pinching || held) {
                            // A held finger may slide to change the speed; a pinch does
                            // nothing more.
                            if (held && !pinching && change.pressed) {
                                currentOnHoldSlide((change.position.x - start.x) / size.width)
                            }
                            change.consume()
                            if (!change.pressed) up = true
                            continue
                        }
                        total += change.positionChange()
                        last = change.position
                        if (mode == null && total.getDistance() > slop) {
                            mode = when {
                                abs(total.x) > abs(total.y) -> GestureMode.SEEK
                                start.x < size.width / 2f -> GestureMode.BRIGHTNESS
                                else -> GestureMode.VOLUME
                            }
                            seekStart = player.currentPosition.coerceAtLeast(0L)
                            seekTarget = seekStart
                            brightnessStart = activity?.window?.attributes?.screenBrightness
                                ?.takeIf { it >= 0f } ?: 0.5f
                            volumeStart = audioManager
                                ?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                            maxVolume = audioManager
                                ?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                ?.coerceAtLeast(1) ?: 1
                        }

                        when (mode) {
                            GestureMode.SEEK -> {
                                val delta = (total.x / size.width * 120_000f).toLong()
                                seekTarget = (seekStart + delta).coerceIn(0L, player.seekLimit())
                                currentOnFeedback(
                                    GestureMode.SEEK,
                                    "${formatTime(seekTarget)}  (${signedSeconds(seekTarget - seekStart)})",
                                )
                            }
                            GestureMode.BRIGHTNESS -> {
                                val value = (brightnessStart - total.y / size.height * 0.9f)
                                    .coerceIn(0.02f, 1f)
                                activity?.window?.let { window ->
                                    window.attributes = window.attributes.apply {
                                        screenBrightness = value
                                    }
                                }
                                currentOnFeedback(
                                    GestureMode.BRIGHTNESS,
                                    "${(value * 100).roundToInt()}%",
                                )
                            }
                            GestureMode.VOLUME -> {
                                val value = (volumeStart - total.y / size.height * maxVolume)
                                    .roundToInt()
                                    .coerceIn(0, maxVolume)
                                audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
                                currentOnFeedback(
                                    GestureMode.VOLUME,
                                    "${(value * 100f / maxVolume).roundToInt()}%",
                                )
                            }
                            GestureMode.ZOOM, GestureMode.SPEED, null -> Unit
                        }

                        if (mode != null) change.consume()
                        if (!change.pressed) up = true
                    }
                    } finally {
                        if (held) currentOnHold(false)
                    }
                    if (pinching || held) return@awaitEachGesture

                    when (mode) {
                        GestureMode.SEEK -> player.seekTo(seekTarget)
                        GestureMode.BRIGHTNESS, GestureMode.VOLUME,
                        GestureMode.ZOOM, GestureMode.SPEED,
                        -> Unit
                        null -> {
                            if ((last - start).getDistance() > slop) return@awaitEachGesture
                            val now = SystemClock.uptimeMillis()
                            val sameSpot = abs(start.x - lastTapX[0]) < size.width * 0.2f
                            if (now - lastTap[0] < 320L && sameSpot) {
                                val delta = if (start.x < size.width / 2f) -10_000L else 10_000L
                                player.seekBy(delta)
                                currentOnFeedback(
                                    GestureMode.SEEK,
                                    if (delta < 0) "-10s" else "+10s",
                                )
                                lastTap[0] = 0L
                            } else {
                                lastTap[0] = now
                                lastTapX[0] = start.x
                                currentOnTap()
                            }
                        }
                    }
                }
            },
    )
}

@Composable
internal fun PlayerControlsOverlay(
    visible: Boolean,
    title: String,
    subtitle: String,
    isPlaying: Boolean,
    isBuffering: Boolean,
    position: Long,
    duration: Long,
    buffered: Long,
    stream: StreamStatus?,
    resizeMode: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    showPlaylist: Boolean,
    showPip: Boolean,
    onBack: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPlaylist: () -> Unit,
    onTracks: () -> Unit,
    onSettings: () -> Unit,
    onResize: () -> Unit,
    onPip: () -> Unit,
    onLock: () -> Unit,
    chapters: List<Chapter>,
    preview: ImageBitmap?,
    scrubbing: Boolean,
    onChapters: () -> Unit,
) {
    val bar = remember { mutableStateOf(Rect.Zero) }
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Scrim.copy(alpha = 0.75f),
                        0.3f to Scrim.copy(alpha = 0.25f),
                        0.65f to Scrim.copy(alpha = 0.25f),
                        1f to Scrim.copy(alpha = 0.85f),
                    ),
                ),
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ControlButton(Icons.AutoMirrored.Rounded.ArrowBack, str(R.string.back), onBack)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showPlaylist) {
                    ControlButton(Icons.AutoMirrored.Rounded.PlaylistPlay, str(R.string.playlist), onPlaylist)
                }
                ControlButton(Icons.Rounded.Subtitles, str(R.string.subtitles_and_tracks), onTracks)
                if (showPip) {
                    ControlButton(Icons.Rounded.PictureInPictureAlt, str(R.string.picture_in_picture), onPip)
                }
                ControlButton(Icons.Rounded.Lock, str(R.string.lock_controls), onLock)
                ControlButton(Icons.Rounded.Settings, str(R.string.playback_settings), onSettings)
            }

            Row(
                modifier = Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasPrevious || hasNext) {
                    ControlButton(
                        Icons.Rounded.SkipPrevious,
                        str(R.string.previous_item),
                        onPrevious,
                        enabled = hasPrevious,
                        size = 52,
                    )
                }
                ControlButton(Icons.Rounded.Replay10, str(R.string.back_10_seconds), { onSeekBy(-10_000L) }, size = 56)
                Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                    // The buffering spinner is drawn by the status overlay.
                    if (!isBuffering) {
                        IconButton(
                            onClick = onPlayPause,
                            modifier = Modifier
                                .size(76.dp)
                                .focusOutline(CircleShape)
                                .background(MaterialTheme.colorScheme.primary, CircleShape),
                        ) {
                            AnimatedContent(
                                targetState = isPlaying,
                                transitionSpec = {
                                    (scaleIn(initialScale = 0.6f) + fadeIn()) togetherWith
                                        (scaleOut(targetScale = 0.6f) + fadeOut())
                                },
                                label = "playPause",
                            ) { playing ->
                                Icon(
                                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playing) str(R.string.pause) else str(R.string.play),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(48.dp),
                                )
                            }
                        }
                    }
                }
                ControlButton(Icons.Rounded.Forward10, str(R.string.forward_10_seconds), { onSeekBy(10_000L) }, size = 56)
                if (hasPrevious || hasNext) {
                    ControlButton(
                        Icons.Rounded.SkipNext,
                        str(R.string.next_item),
                        onNext,
                        enabled = hasNext,
                        size = 52,
                    )
                }
            }

            AnimatedVisibility(
                visible = scrubbing,
                enter = fadeIn() + scaleIn(initialScale = 0.8f),
                exit = fadeOut() + scaleOut(targetScale = 0.8f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    // Only from below, so that its x is the bar's x.
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                    .padding(bottom = 112.dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minWidth = 0))
                        val share = if (duration > 0L) {
                            (position.toFloat() / duration).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        // The thumb travels between the bar's two insets.
                        val inset = 8.dp.toPx()
                        val thumb = bar.value.left + inset + (bar.value.width - inset * 2) * share
                        layout(constraints.maxWidth, placeable.height) {
                            val x = (thumb - placeable.width / 2f).toInt()
                                .coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                            placeable.place(x, 0)
                        }
                    },
            ) {
                SeekPreview(
                    image = preview,
                    label = formatTime(position),
                    chapter = chapters.lastOrNull { it.startMs <= position }?.title.orEmpty(),
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val chapter = chapters.lastOrNull { it.startMs <= position }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (stream != null) {
                        Surface(color = Color.White.copy(alpha = 0.14f), shape = CircleShape) {
                            Text(
                                text = stream.summary,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                    if (chapters.isNotEmpty()) {
                        PlayerChip(onClick = onChapters) {
                            AnimatedContent(
                                targetState = chapter?.title?.ifBlank { null } ?: str(R.string.chapters),
                                transitionSpec = {
                                    (slideInVertically { it } + fadeIn()) togetherWith
                                        (slideOutVertically { -it } + fadeOut())
                                },
                                label = "chapter",
                            ) { name ->
                                Text(
                                    name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 160.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    // The usual length of a series opening.
                    PlayerChip(onClick = { onSeekBy(SKIP_INTRO_MS) }) {
                        Text("+85 s", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                    PlayerChip(onClick = onResize) {
                        Icon(
                            Icons.Rounded.AspectRatio,
                            contentDescription = str(R.string.resize),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            resizeLabel(resizeMode),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = formatTime(position),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.widthIn(min = 48.dp),
                    )
                    SeekBar(
                        chapters = chapters,
                        position = position,
                        duration = duration,
                        buffered = buffered,
                        downloaded = stream?.downloaded,
                        onScrub = onScrub,
                        onScrubFinished = onScrubFinished,
                        onSeekBy = onSeekBy,
                        modifier = Modifier
                            .weight(1f)
                            .onGloballyPositioned { bar.value = it.boundsInRoot() },
                    )
                    Text(
                        text = if (duration > 0L) formatTime(duration) else "--:--",
                        style = MaterialTheme.typography.labelLarge,
                        color = Muted,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 48.dp),
                    )
                }
            }
        }
    }
}

/** A small rounded button for the extras under the picture. */
@Composable
private fun PlayerChip(onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .focusOutline(CircleShape)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Int = 48,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(size.dp)
            .focusOutline(CircleShape)
            .then(if (size > 48) Modifier.background(Scrim.copy(alpha = 0.35f), CircleShape) else Modifier),
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.35f),
            modifier = Modifier.size((size * 0.6f).dp),
        )
    }
}

/** Played, buffered and (while streaming) downloaded progress on one track. */
@Composable
private fun SeekBar(
    chapters: List<Chapter>,
    position: Long,
    duration: Long,
    buffered: Long,
    downloaded: Float?,
    onScrub: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onSeekBy: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val scrub by rememberUpdatedState(onScrub)
    val finish by rememberUpdatedState(onScrubFinished)
    var dragging by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    fun fraction(value: Long): Float =
        if (duration > 0L) (value.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Canvas(
        modifier = modifier
            .height(48.dp)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> onSeekBy(-10_000L)
                    Key.DirectionRight -> onSeekBy(10_000L)
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable()
            .semantics {
                contentDescription = str(R.string.seek_bar)
                progressBarRangeInfo = ProgressBarRangeInfo(fraction(position), 0f..1f)
                setProgress { target ->
                    if (duration <= 0L) return@setProgress false
                    scrub((target.coerceIn(0f, 1f) * duration).toLong())
                    finish()
                    true
                }
            }
            .pointerInput(duration) {
                if (duration <= 0L) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun report(x: Float) {
                        val inset = 8.dp.toPx()
                        val width = (size.width - inset * 2).coerceAtLeast(1f)
                        scrub((((x - inset) / width).coerceIn(0f, 1f) * duration).toLong())
                    }
                    dragging = true
                    down.consume()
                    report(down.position.x)
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        report(change.position.x)
                        change.consume()
                        if (!change.pressed) break
                    }
                    dragging = false
                    finish()
                }
            },
    ) {
        val inset = 8.dp.toPx()
        val width = size.width - inset * 2
        val thickness = if (dragging || focused) 8.dp.toPx() else 4.dp.toPx()
        val top = center.y - thickness / 2
        fun bar(share: Float, color: Color) {
            if (share <= 0f) return
            drawRoundRect(
                color = color,
                topLeft = Offset(inset, top),
                size = Size(width * share, thickness),
                cornerRadius = CornerRadius(thickness / 2),
            )
        }
        bar(1f, Color.White.copy(alpha = 0.18f))
        downloaded?.let { bar(it.coerceIn(0f, 1f), Color.White.copy(alpha = 0.38f)) }
        bar(fraction(buffered), Color.White.copy(alpha = 0.6f))
        bar(fraction(position), accent)
        chapters.filter { it.startMs in 1 until duration }.forEach { chapter ->
            // A dark gap marks where each chapter begins.
            drawRect(
                color = Scrim,
                topLeft = Offset(inset + width * fraction(chapter.startMs) - 1.dp.toPx(), top),
                size = Size(2.dp.toPx(), thickness),
            )
        }
        drawCircle(
            color = accent,
            radius = if (dragging || focused) 12.dp.toPx() else 8.dp.toPx(),
            center = Offset(inset + width * fraction(position), center.y),
        )
    }
}

@Composable
private fun SeekPreview(
    image: ImageBitmap?,
    label: String,
    chapter: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = Scrim.copy(alpha = 0.85f),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = 192.dp, height = 108.dp),
                )
            }
            Text(label, style = MaterialTheme.typography.titleSmall, color = Color.White)
            if (chapter.isNotBlank()) {
                Text(chapter, style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChapterSheet(
    chapters: List<Chapter>,
    position: Long,
    onSelect: (Chapter) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = chapters.lastOrNull { it.startMs <= position }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        LazyColumn(modifier = Modifier.navigationBarsPadding()) {
            itemsIndexed(chapters) { index, chapter ->
                ListItem(
                    headlineContent = {
                        Text(
                            chapter.title.ifBlank { str(R.string.chapter, index + 1) },
                            color = if (chapter == current) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                    trailingContent = { Text(formatTime(chapter.startMs)) },
                    modifier = Modifier.clickable { onSelect(chapter) },
                )
            }
        }
    }
}

/** Blocks touches while locked; a tap reveals the unlock button. */
@Composable
internal fun LockedOverlay(unlockVisible: Boolean, onTap: () -> Unit, onUnlock: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { tap() } },
    ) {
        if (unlockVisible) {
            Button(
                onClick = onUnlock,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 32.dp),
            ) {
                Icon(Icons.Rounded.LockOpen, contentDescription = null)
                Text(str(R.string.unlock))
            }
        }
    }
}

/** Centre spinner, with an explanation when playback is waiting on the torrent. */
@Composable
internal fun BufferingStatus(
    stream: StreamStatus?,
    modifier: Modifier = Modifier,
    onResume: () -> Unit,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (stream?.paused != true) {
            CircularProgressIndicator(
                modifier = Modifier.size(52.dp),
                color = Color.White,
                strokeWidth = 4.dp,
            )
        }
        if (stream != null) {
            Surface(color = Scrim.copy(alpha = 0.75f), shape = RoundedCornerShape(12.dp)) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = when {
                            stream.paused -> str(R.string.download_paused)
                            stream.queued -> str(R.string.waiting_for_a_download_slot)
                            else -> str(R.string.waiting_for_this_part_to_download)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Text(stream.summary, style = MaterialTheme.typography.labelMedium, color = Muted)
                    if (!stream.paused && !stream.queued) {
                        Text(
                            str(R.string.ready_from_start, stream.ready),
                            style = MaterialTheme.typography.labelMedium,
                            color = Muted,
                        )
                    }
                    if (stream.paused) {
                        Button(onClick = onResume) { Text(str(R.string.resume_download)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GestureFeedback(mode: GestureMode, text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = Scrim.copy(alpha = 0.78f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = when (mode) {
                    GestureMode.SEEK ->
                        if (text.contains('-')) Icons.Rounded.Replay10 else Icons.Rounded.Forward10
                    GestureMode.BRIGHTNESS -> Icons.Rounded.Brightness6
                    GestureMode.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
                    GestureMode.ZOOM -> Icons.Rounded.ZoomIn
                    GestureMode.SPEED -> Icons.Rounded.FastForward
                },
                contentDescription = null,
                tint = Color.White,
            )
            Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun PlaybackError(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(48.dp),
        )
        Text(str(R.string.playback_failed), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Text(
            message,
            color = Muted,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onRetry) { Text(str(R.string.retry)) }
            TextButton(onClick = onBack) { Text(str(R.string.back)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackSettingsSheet(
    speed: Float,
    onSpeed: (Float) -> Unit,
    resizeMode: Int,
    onResizeMode: (Int) -> Unit,
    sleepMinutes: Int?,
    onSleep: (Int?) -> Unit,
    audioOnly: Boolean,
    onAudioOnly: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(str(R.string.playback_settings), style = MaterialTheme.typography.titleLarge)
            Text(str(R.string.speed), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { option ->
                    FilterChip(
                        selected = speed == option,
                        onClick = { onSpeed(option) },
                        label = { Text(if (option == 1f) str(R.string.normal) else "${option}x") },
                    )
                }
            }
            Text(str(R.string.picture_size), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RESIZE_MODES.forEach { mode ->
                    FilterChip(
                        selected = resizeMode == mode,
                        onClick = { onResizeMode(mode) },
                        label = { Text(resizeLabel(mode)) },
                    )
                }
            }
            Text(str(R.string.sleep_timer), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null, 15, 30, 45, 60).forEach { minutes ->
                    FilterChip(
                        selected = sleepMinutes == minutes,
                        onClick = { onSleep(minutes) },
                        label = { Text(if (minutes == null) str(R.string.off) else str(R.string.minutes_short, minutes)) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(str(R.string.audio_only), style = MaterialTheme.typography.titleSmall)
                    Text(
                        str(R.string.turn_the_video_track_off),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = audioOnly, onCheckedChange = onAudioOnly)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private val RESIZE_MODES = listOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT,
    AspectRatioFrameLayout.RESIZE_MODE_FILL,
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
    AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
)

internal fun nextResizeMode(mode: Int): Int =
    RESIZE_MODES[(RESIZE_MODES.indexOf(mode) + 1) % RESIZE_MODES.size]

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun resizeLabel(mode: Int): String = when (mode) {
    AspectRatioFrameLayout.RESIZE_MODE_FILL -> str(R.string.fill)
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> str(R.string.zoom)
    AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> str(R.string.fixed_width)
    else -> str(R.string.fit)
}

private fun Player.seekLimit(): Long =
    duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: Long.MAX_VALUE

internal fun Player.seekBy(deltaMs: Long) {
    seekTo((currentPosition + deltaMs).coerceIn(0L, seekLimit()))
}

internal fun formatTime(ms: Long): String {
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

package com.torapp.ui.screens

import com.torapp.ui.components.searchFieldColors
import com.torapp.ui.components.SectionHeading
import com.torapp.ui.components.SelectionBar
import com.torapp.data.SavedList
import androidx.core.content.FileProvider
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import com.torapp.ui.components.isWideScreen
import com.torapp.ui.components.relativeTime
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.Bookmark
import com.torapp.R
import com.torapp.i18n.str
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.torapp.data.DownloadRecord
import com.torapp.data.DownloadStatus
import com.torapp.data.ResumeEntry
import com.torapp.data.ResumeStore
import com.torapp.ui.components.VideoThumbnail
import com.torapp.ui.components.MediaInfoDialog
import com.torapp.ui.components.Poster
import com.torapp.ui.components.rememberMediaInfo
import com.torapp.core.media.LibraryFile
import com.torapp.core.media.Show
import com.torapp.core.media.groupShows
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Cast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.data.HistoryRecord
import com.torapp.data.resolveMediaFiles
import com.torapp.ui.DownloadsViewModel
import com.torapp.ui.components.EmptyState
import com.torapp.ui.components.focusOutline
import com.torapp.ui.components.PageHeader
import com.torapp.ui.components.SourceTag
import com.torapp.ui.components.StatPill
import com.torapp.core.format.cleanText
import com.torapp.core.format.formatBytes
import com.torapp.core.model.SourceId
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile

@Composable
fun LibraryScreen(
    viewModel: DownloadsViewModel,
    onPlay: (String) -> Unit,
    onStream: (String) -> Unit,
    onDetails: (String) -> Unit,
    onNotice: (String) -> Unit,
    onExportFolder: (String) -> Unit,
    onExportDownloads: (String) -> Unit,
    resume: ResumeStore,
    /** Offer an item's videos to other devices on the network. */
    onShare: (String) -> Unit,
    /** (item id, file path, whether the item is still downloading) */
    onContinue: (String, String, Boolean) -> Unit,
    /** Ids of the items marked as favourites. */
    favourites: SavedList,
    focusId: String? = null,
) {
    val liked by favourites.items.collectAsStateWithLifecycle()
    var onlyLiked by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var removingPicked by remember { mutableStateOf(false) }
    val history by viewModel.history.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val resumeEntries by resume.entries.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.NEWEST) }
    var byShow by rememberSaveable { mutableStateOf(false) }
    var openShows by rememberSaveable { mutableStateOf(listOf<String>()) }
    val watched by resume.watched.collectAsStateWithLifecycle()
    // Listing files touches the disk, so it happens off the main thread.
    var grouped by remember {
        mutableStateOf(emptyList<Show>() to emptyList<LibraryFile>())
    }
    LaunchedEffect(history, byShow) {
        if (!byShow) return@LaunchedEffect
        grouped = withContext(Dispatchers.IO) {
            groupShows(
                history.flatMap { record ->
                    resolveMediaFiles(record).map {
                        LibraryFile(record.id, record.name, it.absolutePath)
                    }
                },
            )
        }
    }
    val showLiked = onlyLiked && history.any { it.id in liked }
    val shown = remember(history, query, sort, showLiked, liked) {
        val matching = history.filter {
            it.name.contains(query.trim(), ignoreCase = true) && (!showLiked || it.id in liked)
        }
        when (sort) {
            LibrarySort.NEWEST -> matching.sortedByDescending { it.completedAt }
            LibrarySort.NAME -> matching.sortedBy { it.name.lowercase() }
            LibrarySort.SIZE -> matching.sortedByDescending { it.sizeBytes }
        }
    }
    // Only offer what can still be opened.
    val inProgress = remember(resumeEntries, history, downloads) {
        resumeEntries.filter { entry ->
            (history.any { it.id == entry.id } || downloads.any { it.id == entry.id }) &&
                File(entry.path).isFile
        }.take(10)
    }
    val showContinue = inProgress.isNotEmpty() && query.isBlank() && !showLiked
    val shows = if (byShow && !showLiked) {
        grouped.first.filter { it.title.contains(query.trim(), ignoreCase = true) }
    } else {
        emptyList()
    }
    // In the shows view, items made only of episodes appear under their show.
    val listed = if (byShow && !showLiked) {
        val episodeIds = grouped.first.flatMap { show -> show.episodes.map { it.file.itemId } }
        val otherIds = grouped.second.map { it.itemId }.toSet()
        shown.filterNot { it.id in episodeIds && it.id !in otherIds }
    } else {
        shown
    }
    val context = LocalContext.current
    val uiPrefs = remember { context.getSharedPreferences("torapp_ui", Context.MODE_PRIVATE) }
    var grid by remember { mutableStateOf(uiPrefs.getBoolean("library_grid", true)) }
    // As many posters across as fit at a readable size.
    val side = if (isWideScreen()) 120 else 40
    val columns = ((LocalConfiguration.current.screenWidthDp - side) / 120).coerceIn(2, 8)
    var pendingDelete by remember { mutableStateOf<HistoryRecord?>(null) }
    var deleteFiles by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val nowSeconds = remember(history) { System.currentTimeMillis() / 1000 }

    LaunchedEffect(focusId, history) {
        val target = focusId?.let { id -> shown.indexOfFirst { it.id == id } } ?: -1
        val row = if (grid) target / columns else target
        if (target >= 0) listState.animateScrollToItem(row + if (showContinue) 2 else 1)
    }

    // Anything that has gone since it was ticked no longer counts.
    val chosen = history.filter { it.id in picked }
    val selecting = chosen.isNotEmpty()
    fun toggle(id: String) {
        picked = if (id in picked) picked - id else picked + id
    }
    BackHandler(enabled = selecting) { picked = emptyList() }

    val card: @Composable (HistoryRecord) -> Unit = { record ->
        LibraryCard(
            record = record,
            nowSeconds = nowSeconds,
            highlight = record.id == focusId,
            onPlay = {
                if (resolveMediaFiles(record).isEmpty()) {
                    onNotice(str(R.string.no_playable_media_in_this_torrent))
                } else {
                    onPlay(record.id)
                }
            },
            onCopy = {
                copyText(context, record.magnet)
                onNotice(str(R.string.magnet_copied))
            },
            onStream = { onStream(record.id) },
            onDetails = { onDetails(record.id) },
            onExportFolder = { onExportFolder(record.id) },
            onExportDownloads = { onExportDownloads(record.id) },
            onShare = { shareText(context, record.magnet) },
            onShareNetwork = { onShare(record.id) },
            onKeep = { viewModel.keep(record.id) },
            onDelete = {
                pendingDelete = record
                deleteFiles = false
            },
            grid = grid,
            favourite = record.id in liked,
            onFavourite = { favourites.toggle(record.id) },
            selecting = selecting,
            picked = record.id in picked,
            onSelect = { toggle(record.id) },
            progress = if (grid) {
                remember(record, watched, resumeEntries) {
                    watchedShare(record, watched, resumeEntries)
                }
            } else {
                0f
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (selecting) {
            SelectionBar(
                count = chosen.size,
                onClose = { picked = emptyList() },
                onSelectAll = { picked = listed.map { it.id } },
            ) {
                val allLiked = chosen.all { it.id in liked }
                IconButton(onClick = {
                    chosen.forEach { favourites.set(it.id, !allLiked) }
                    picked = emptyList()
                }) {
                    Icon(
                        if (allLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = str(
                            if (allLiked) {
                                R.string.remove_from_favourites
                            } else {
                                R.string.add_to_favourites
                            },
                        ),
                    )
                }
                IconButton(onClick = {
                    if (shareFiles(context, chosen.flatMap(::resolveMediaFiles))) {
                        picked = emptyList()
                    } else {
                        onNotice(str(R.string.cannot_share_files))
                    }
                }) { Icon(Icons.Rounded.Share, contentDescription = str(R.string.share_files)) }
                IconButton(onClick = {
                    deleteFiles = false
                    removingPicked = true
                }) { Icon(Icons.Rounded.Delete, contentDescription = str(R.string.remove)) }
            }
        } else {
            PageHeader(
                title = str(R.string.library),
                subtitle = if (history.isEmpty()) str(R.string.finished_downloads_live_here) else str(R.string.finished_count, history.size),
            )
        }

        if (history.isEmpty() && !showContinue) {
            EmptyState(
                icon = Icons.Rounded.VideoLibrary,
                title = str(R.string.your_library_is_empty),
                body = str(R.string.when_a_download_finishes_it_lands),
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (history.isNotEmpty()) {
                    item(key = "filters") {
                        Column {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text(str(R.string.search_library)) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) {
                                        IconButton(onClick = { query = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = str(R.string.clear))
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.extraLarge,
                                colors = searchFieldColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = grid,
                                    onClick = {
                                        grid = !grid
                                        uiPrefs.edit().putBoolean("library_grid", grid).apply()
                                    },
                                    label = { Text(str(R.string.grid)) },
                                )
                                FilterChip(
                                    selected = byShow,
                                    onClick = { byShow = !byShow },
                                    label = { Text(str(R.string.by_show)) },
                                )
                                if (history.any { it.id in liked }) {
                                    FilterChip(
                                        selected = onlyLiked,
                                        onClick = { onlyLiked = !onlyLiked },
                                        label = { Text(str(R.string.favourites)) },
                                    )
                                }
                                LibrarySort.entries.forEach { option ->
                                    FilterChip(
                                        selected = sort == option,
                                        onClick = { sort = option },
                                        label = { Text(option.label) },
                                    )
                                }
                            }
                        }
                    }
                }
                if (showContinue) {
                    item(key = "continue-watching") {
                        ContinueRow(inProgress, history, downloads, onContinue)
                    }
                }
                showItems(
                    shows = shows,
                    open = openShows.toSet(),
                    watched = watched,
                    onToggle = { key ->
                        openShows = if (key in openShows) openShows - key else openShows + key
                    },
                    onPlay = { onContinue(it.file.itemId, it.file.path, false) },
                    onWatched = { episode, value -> resume.setWatched(episode.file.path, value) },
                )
                if (listed.isEmpty() && shows.isEmpty() && history.isNotEmpty()) {
                    item(key = "no-matches") {
                        Text(
                            str(R.string.nothing_in_the_library_matches, query),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (grid) {
                    items(listed.chunked(columns), key = { it.first().id }) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { record ->
                                Box(Modifier.weight(1f)) { card(record) }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                } else {
                    items(listed, key = { it.id }) { record -> card(record) }
                }
            }
        }
    }

    if (removingPicked && selecting) {
        AlertDialog(
            onDismissRequest = { removingPicked = false },
            title = { Text(str(R.string.remove_count, chosen.size)) },
            text = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { deleteFiles = !deleteFiles },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = deleteFiles, onCheckedChange = { deleteFiles = it })
                    Text(str(R.string.delete_files_from_disk))
                }
            },
            confirmButton = {
                Button(onClick = {
                    chosen.forEach {
                        favourites.set(it.id, false)
                        viewModel.removeHistory(it.id, deleteFiles)
                    }
                    picked = emptyList()
                    removingPicked = false
                    onNotice(str(R.string.removed_from_library))
                }) { Text(str(R.string.remove)) }
            },
            dismissButton = {
                TextButton(onClick = { removingPicked = false }) { Text(str(R.string.cancel)) }
            },
        )
    }

    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(str(R.string.remove_from_library)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(cleanText(record.name))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { deleteFiles = !deleteFiles },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = deleteFiles, onCheckedChange = { deleteFiles = it })
                        Column {
                            Text(str(R.string.delete_files_from_disk), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                str(R.string.this_also_stops_seeding_this_torrent),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeHistory(record.id, deleteFiles)
                        pendingDelete = null
                        onNotice(str(R.string.removed_from_library))
                    },
                ) { Text(str(R.string.remove)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(str(R.string.cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryCard(
    record: HistoryRecord,
    nowSeconds: Long,
    highlight: Boolean,
    onPlay: () -> Unit,
    onCopy: () -> Unit,
    onStream: () -> Unit,
    onDetails: () -> Unit,
    onExportFolder: () -> Unit,
    onExportDownloads: () -> Unit,
    onShare: () -> Unit,
    onShareNetwork: () -> Unit,
    onKeep: () -> Unit,
    onDelete: () -> Unit,
    /** Shown as a poster in a grid rather than as a row. */
    grid: Boolean,
    /** Share of this item already watched, 0..1. */
    progress: Float,
    favourite: Boolean,
    onFavourite: () -> Unit,
    /** Tapping ticks the item instead of playing it. */
    selecting: Boolean,
    picked: Boolean,
    onSelect: () -> Unit,
) {
    val media = remember(record) { resolveMediaFiles(record) }
    val info = rememberMediaInfo(record.name)
    var about by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val overflow: @Composable () -> Unit = {
        if (selecting) {
            Checkbox(checked = picked, onCheckedChange = { onSelect() })
        } else Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(if (media.isEmpty()) str(R.string.no_playable_file) else str(R.string.play)) },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                    enabled = media.isNotEmpty(),
                    onClick = {
                        menu = false
                        onPlay()
                    },
                )
                if (info != null) {
                    DropdownMenuItem(
                        text = { Text(str(R.string.about_this_title)) },
                        leadingIcon = { Icon(Icons.Rounded.Movie, null) },
                        onClick = {
                            menu = false
                            about = true
                        },
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            str(
                                if (favourite) {
                                    R.string.remove_from_favourites
                                } else {
                                    R.string.add_to_favourites
                                },
                            ),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            if (favourite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            null,
                        )
                    },
                    onClick = {
                        menu = false
                        onFavourite()
                    },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.select)) },
                    leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) },
                    onClick = {
                        menu = false
                        onSelect()
                    },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.stream_to_player)) },
                    leadingIcon = { Icon(Icons.Rounded.PlayCircle, null) },
                    enabled = media.isNotEmpty(),
                    onClick = {
                        menu = false
                        onStream()
                    },
                )
                if (record.provider == null) {
                    DropdownMenuItem(
                        text = { Text(str(R.string.torrent_details)) },
                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                        onClick = {
                            menu = false
                            onDetails()
                        },
                    )
                }
                if (record.deleteAfterWatching) {
                    DropdownMenuItem(
                        text = { Text(str(R.string.keep_after_watching)) },
                        leadingIcon = { Icon(Icons.Rounded.Bookmark, null) },
                        onClick = {
                            menu = false
                            onKeep()
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(str(R.string.play_on_another_device)) },
                    leadingIcon = { Icon(Icons.Rounded.Cast, null) },
                    enabled = media.isNotEmpty(),
                    onClick = {
                        menu = false
                        onShareNetwork()
                    },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.export_to_folder)) },
                    leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                    enabled = media.isNotEmpty(),
                    onClick = {
                        menu = false
                        onExportFolder()
                    },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.export_to_downloads)) },
                    leadingIcon = { Icon(Icons.Rounded.Download, null) },
                    enabled = media.isNotEmpty(),
                    onClick = {
                        menu = false
                        onExportDownloads()
                    },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.copy_magnet)) },
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                    onClick = {
                        menu = false
                        onCopy()
                    },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.share_magnet)) },
                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                    onClick = {
                        menu = false
                        onShare()
                    },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.remove_2)) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                    onClick = {
                        menu = false
                        onDelete()
                    },
                )
            }
        }
    }
    if (grid) {
        PosterTile(
            record = record,
            media = media,
            posterUrl = info?.posterUrl,
            progress = progress,
            highlight = highlight || picked,
            favourite = favourite,
            onClick = {
                if (selecting) onSelect() else if (media.isNotEmpty()) onPlay()
            },
            onLongClick = onSelect,
            overflow = overflow,
        )
    } else {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .focusOutline(MaterialTheme.shapes.large)
                .clip(MaterialTheme.shapes.large)
                .combinedClickable(
                    onClick = { if (selecting) onSelect() },
                    onLongClickLabel = str(R.string.select),
                    onLongClick = onSelect,
                ),
            colors = CardDefaults.cardColors(
                containerColor = if (highlight || picked) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
            ),
            shape = MaterialTheme.shapes.large,
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 88.dp, height = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClick = {
                                if (selecting) onSelect() else if (media.isNotEmpty()) onPlay()
                            },
                            onLongClick = onSelect,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (info?.posterUrl != null) {
                        Poster(info.posterUrl, Modifier.matchParentSize())
                    } else {
                        VideoThumbnail(media.firstOrNull(), Modifier.matchParentSize())
                    }
                    if (media.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.PlayCircle,
                            contentDescription = str(R.string.play),
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = (if (favourite) "♥ " else "") + cleanText(record.name),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SourceTag(SourceId.fromKey(record.source.orEmpty()))
                        record.provider?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        StatPill(Icons.AutoMirrored.Rounded.InsertDriveFile, str(R.string.playable, media.size))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(relativeTime(record.completedAt / 1000, nowSeconds))
                            if (record.sizeBytes > 0) {
                                append(" · ")
                                append(formatBytes(record.sizeBytes))
                            }
                            if (media.isEmpty()) {
                                append(" · "); append(str(R.string.no_playable_file))
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (record.deleteAfterWatching) {
                        Text(
                            text = str(R.string.deleted_after_watching),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                overflow()
            }
        }
    }
    if (about) {
        info?.let { MediaInfoDialog(it) { about = false } }
    }
}

private enum class LibrarySort {
    NEWEST,
    NAME,
    SIZE;

    val label: String
        get() = when (this) {
            NEWEST -> str(R.string.newest)
            NAME -> str(R.string.name)
            SIZE -> str(R.string.size)
        }
}

@Composable
internal fun ContinueRow(
    entries: List<ResumeEntry>,
    history: List<HistoryRecord>,
    downloads: List<DownloadRecord>,
    onContinue: (String, String, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(str(R.string.continue_watching))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries, key = { "${it.id}|${it.path}" }) { entry ->
                // Streamed while the item is still in the queue and unfinished.
                val streaming = downloads.any {
                    it.id == entry.id && it.status != DownloadStatus.SEEDING
                } || history.none { it.id == entry.id }
                Column(
                    modifier = Modifier
                        .width(168.dp)
                        .focusOutline(RoundedCornerShape(12.dp))
                        .clickable { onContinue(entry.id, entry.path, streaming) },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    VideoThumbnail(
                        File(entry.path),
                        Modifier
                            .size(width = 168.dp, height = 94.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    LinearProgressIndicator(
                        progress = { entry.fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        cleanText(File(entry.path).nameWithoutExtension),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("TorPlayer", text))
}

/** Hands the files to whatever the person picks; false if they cannot be read. */
private fun shareFiles(context: Context, files: List<File>): Boolean = runCatching {
    // Enough for a season, and within what one request to another app can carry.
    val uris = ArrayList(
        files.take(MAX_SHARED).map {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it)
        },
    )
    check(uris.isNotEmpty())
    val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "video/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        // The permission to read travels with the clip data.
        clipData = ClipData.newRawUri(null, uris.first()).also { clip ->
            uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, str(R.string.share_files)))
}.isSuccess

private const val MAX_SHARED = 100

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, str(R.string.share_magnet)))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterTile(
    record: HistoryRecord,
    media: List<File>,
    posterUrl: String?,
    progress: Float,
    highlight: Boolean,
    favourite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    overflow: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .focusOutline(RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClickLabel = str(R.string.select),
                    onLongClick = onLongClick,
                ),
        ) {
            if (posterUrl != null) {
                Poster(posterUrl, Modifier.matchParentSize())
            } else {
                VideoThumbnail(media.firstOrNull(), Modifier.matchParentSize())
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
            ) {
                CompositionLocalProvider(LocalContentColor provides Color.White) { overflow() }
            }
            if (favourite) {
                Icon(
                    Icons.Rounded.Favorite,
                    contentDescription = str(R.string.favourites),
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(4.dp)
                        .size(20.dp),
                )
            }
            if (progress >= 1f) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = str(R.string.watched),
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                )
            } else if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        Text(
            cleanText(record.name),
            style = MaterialTheme.typography.labelMedium,
            color = if (highlight) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onBackground
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (record.deleteAfterWatching) {
            Text(
                str(R.string.deleted_after_watching),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** How much of an item has been watched, counting a part-watched file in part. */
private fun watchedShare(
    record: HistoryRecord,
    watched: Set<String>,
    entries: List<ResumeEntry>,
): Float {
    val files = resolveMediaFiles(record).map { it.absolutePath }
    if (files.isEmpty()) return 0f
    val done = files.sumOf { path ->
        if (path in watched) {
            1.0
        } else {
            entries.firstOrNull { it.id == record.id && it.path == path }?.fraction?.toDouble()
                ?: 0.0
        }
    }
    return (done / files.size).toFloat().coerceIn(0f, 1f)
}

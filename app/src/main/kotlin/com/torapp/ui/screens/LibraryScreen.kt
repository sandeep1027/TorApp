package com.torapp.ui.screens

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
import com.torapp.ui.components.PageHeader
import com.torapp.ui.components.SourceTag
import com.torapp.ui.components.StatPill
import com.torapp.core.format.cleanText
import com.torapp.core.format.formatBytes
import com.torapp.core.format.formatRelative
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
    /** (item id, file path, whether the item is still downloading) */
    onContinue: (String, String, Boolean) -> Unit,
    focusId: String? = null,
) {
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
    val shown = remember(history, query, sort) {
        val matching = history.filter { it.name.contains(query.trim(), ignoreCase = true) }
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
    val showContinue = inProgress.isNotEmpty() && query.isBlank()
    val shows = if (byShow) {
        grouped.first.filter { it.title.contains(query.trim(), ignoreCase = true) }
    } else {
        emptyList()
    }
    // In the shows view, items made only of episodes appear under their show.
    val listed = if (byShow) {
        val episodeIds = grouped.first.flatMap { show -> show.episodes.map { it.file.itemId } }
        val otherIds = grouped.second.map { it.itemId }.toSet()
        shown.filterNot { it.id in episodeIds && it.id !in otherIds }
    } else {
        shown
    }
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<HistoryRecord?>(null) }
    var deleteFiles by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val nowSeconds = remember(history) { System.currentTimeMillis() / 1000 }

    LaunchedEffect(focusId, history) {
        val target = focusId?.let { id -> shown.indexOfFirst { it.id == id } } ?: -1
        if (target >= 0) listState.animateScrollToItem(target + if (showContinue) 2 else 1)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PageHeader(
            title = "Library",
            subtitle = if (history.isEmpty()) "Finished downloads live here" else "${history.size} finished",
        )

        if (history.isEmpty() && !showContinue) {
            EmptyState(
                icon = Icons.Rounded.VideoLibrary,
                title = "Your library is empty",
                body = "When a download finishes it lands here, ready to play with the built-in player.",
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (history.isNotEmpty()) {
                    item(key = "filters") {
                        Column {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = { Text("Search library") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) {
                                        IconButton(onClick = { query = "" }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = MaterialTheme.shapes.extraLarge,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = byShow,
                                    onClick = { byShow = !byShow },
                                    label = { Text("By show") },
                                )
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
                            "Nothing in the library matches \"$query\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(listed, key = { it.id }) { record ->
                    LibraryCard(
                        record = record,
                        nowSeconds = nowSeconds,
                        highlight = record.id == focusId,
                        onPlay = {
                            if (resolveMediaFiles(record).isEmpty()) {
                                onNotice("No playable media in this torrent")
                            } else {
                                onPlay(record.id)
                            }
                        },
                        onCopy = {
                            copyText(context, record.magnet)
                            onNotice("Magnet copied")
                        },
                        onStream = { onStream(record.id) },
                        onDetails = { onDetails(record.id) },
                        onExportFolder = { onExportFolder(record.id) },
                        onExportDownloads = { onExportDownloads(record.id) },
                        onShare = { shareText(context, record.magnet) },
                        onDelete = {
                            pendingDelete = record
                            deleteFiles = false
                        },
                    )
                }
            }
        }
    }

    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remove from library?") },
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
                            Text("Delete files from disk", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "This also stops seeding this torrent.",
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
                        onNotice("Removed from library")
                    },
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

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
    onDelete: () -> Unit,
) {
    val media = remember(record) { resolveMediaFiles(record) }
    val info = rememberMediaInfo(record.name)
    var about by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) {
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
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = media.isNotEmpty(), onClick = onPlay),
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
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = cleanText(record.name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SourceTag(SourceId.fromKey(record.source.orEmpty()))
                    record.provider?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    StatPill(Icons.AutoMirrored.Rounded.InsertDriveFile, "${media.size} playable")
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildString {
                        append(formatRelative(record.completedAt / 1000, nowSeconds))
                        if (record.sizeBytes > 0) {
                            append(" · ")
                            append(formatBytes(record.sizeBytes))
                        }
                        if (media.isEmpty()) {
                            append(" · no playable file")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (media.isEmpty()) "No playable file" else "Play") },
                        leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                        enabled = media.isNotEmpty(),
                        onClick = {
                            menu = false
                            onPlay()
                        },
                    )
                    if (info != null) {
                        DropdownMenuItem(
                            text = { Text("About this title") },
                            leadingIcon = { Icon(Icons.Rounded.Movie, null) },
                            onClick = {
                                menu = false
                                about = true
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Stream to player") },
                        leadingIcon = { Icon(Icons.Rounded.PlayCircle, null) },
                        enabled = media.isNotEmpty(),
                        onClick = {
                            menu = false
                            onStream()
                        },
                    )
                    if (record.provider == null) {
                        DropdownMenuItem(
                            text = { Text("Torrent details") },
                            leadingIcon = { Icon(Icons.Rounded.Info, null) },
                            onClick = {
                                menu = false
                                onDetails()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Export to folder") },
                        leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                        enabled = media.isNotEmpty(),
                        onClick = {
                            menu = false
                            onExportFolder()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export to Downloads") },
                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                        enabled = media.isNotEmpty(),
                        onClick = {
                            menu = false
                            onExportDownloads()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Copy magnet") },
                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                        onClick = {
                            menu = false
                            onCopy()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Share magnet") },
                        leadingIcon = { Icon(Icons.Rounded.Share, null) },
                        onClick = {
                            menu = false
                            onShare()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove…") },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                        onClick = {
                            menu = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
    if (about) {
        info?.let { MediaInfoDialog(it) { about = false } }
    }
}

private enum class LibrarySort(val label: String) {
    NEWEST("Newest"),
    NAME("Name"),
    SIZE("Size"),
}

@Composable
private fun ContinueRow(
    entries: List<ResumeEntry>,
    history: List<HistoryRecord>,
    downloads: List<DownloadRecord>,
    onContinue: (String, String, Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Continue watching", style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries, key = { "${it.id}|${it.path}" }) { entry ->
                // Streamed while the item is still in the queue and unfinished.
                val streaming = downloads.any {
                    it.id == entry.id && it.status != DownloadStatus.SEEDING
                } || history.none { it.id == entry.id }
                Column(
                    modifier = Modifier
                        .width(168.dp)
                        .clickable { onContinue(entry.id, entry.path, streaming) },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    VideoThumbnail(
                        File(entry.path),
                        Modifier
                            .size(width = 168.dp, height = 94.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    LinearProgressIndicator(
                        progress = { entry.fraction },
                        modifier = Modifier.fillMaxWidth(),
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
    clipboard.setPrimaryClip(ClipData.newPlainText("TorApp", text))
}

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, "Share magnet"))
}

package com.torapp.ui.screens

import androidx.compose.foundation.BorderStroke
import com.torapp.ui.components.timeLeft
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Bookmark
import com.torapp.core.transfer.Stall
import com.torapp.core.transfer.Health
import com.torapp.R
import com.torapp.i18n.str
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.LaunchedEffect
import com.torapp.data.MediaChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.data.DownloadKind
import com.torapp.data.DownloadRecord
import com.torapp.data.DownloadStatus
import com.torapp.data.isMediaFile
import com.torapp.ui.DownloadsViewModel
import com.torapp.ui.components.EmptyState
import com.torapp.ui.components.focusOutline
import com.torapp.ui.components.PageHeader
import com.torapp.ui.components.SourceTag
import com.torapp.ui.components.StatPill
import com.torapp.ui.components.sourceTag
import com.torapp.core.format.cleanText
import com.torapp.core.format.formatBytes
import com.torapp.core.format.formatBytesPerSec
import com.torapp.core.model.SourceId
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Good = Color(0xFF86D6A2)
private val Bad = Color(0xFFEE7D92)

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    /** The path is null when there is only one file to play. */
    onStream: (String, String?) -> Unit,
    onDetails: (String) -> Unit,
    onSelectFiles: (String) -> Unit,
    onShare: (String) -> Unit,
    /** The download whose details are shown beside the list, if any. */
    chosenId: String? = null,
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val health by viewModel.health.collectAsStateWithLifecycle()
    var scheduleFor by remember { mutableStateOf<DownloadRecord?>(null) }
    var removing by remember { mutableStateOf<DownloadRecord?>(null) }
    var picking by remember { mutableStateOf<DownloadRecord?>(null) }
    val canPauseAll = downloads.any {
        it.status == DownloadStatus.DOWNLOADING ||
            (it.status == DownloadStatus.QUEUED && it.scheduledAt == null)
    }
    val canResumeAll = downloads.any { it.status == DownloadStatus.PAUSED }
    val active = downloads.filter {
        it.status == DownloadStatus.DOWNLOADING ||
            (it.status == DownloadStatus.QUEUED && it.scheduledAt == null)
    }
    val seeding = downloads.count { it.status == DownloadStatus.SEEDING }
    val speed = active.sumOf { it.speed }

    Column(modifier = Modifier.fillMaxSize()) {
        PageHeader(
            title = str(R.string.downloads),
            subtitle = when {
                active.isNotEmpty() -> listOfNotNull(
                    str(R.string.active, active.size),
                    formatBytesPerSec(speed).takeIf { it.isNotEmpty() },
                ).joinToString(" · ")
                seeding > 0 -> str(R.string.seeding, seeding)
                downloads.isNotEmpty() -> str(R.string.in_the_list_nothing_running, downloads.size)
                else -> str(R.string.nothing_downloading)
            },
            actions = {
                if (canPauseAll) {
                    IconButton(onClick = viewModel::pauseAll) {
                        Icon(Icons.Rounded.PauseCircle, contentDescription = str(R.string.pause_all))
                    }
                }
                if (canResumeAll) {
                    IconButton(onClick = viewModel::resumeAll) {
                        Icon(Icons.Rounded.PlayCircle, contentDescription = str(R.string.resume_all))
                    }
                }
            },
        )

        if (downloads.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Download,
                title = str(R.string.no_downloads_yet),
                body = str(R.string.find_something_on_the_search_tab),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(downloads, key = { it.id }) { record ->
                    DownloadCard(
                        record = record,
                        onPause = { viewModel.pause(record.id) },
                        onResume = { viewModel.resume(record.id) },
                        onRetry = { viewModel.retry(record.id) },
                        onCancel = { removing = record },
                        onStream = {
                            if (record.filePaths.count { isMediaFile(it) } > 1) {
                                picking = record
                            } else {
                                onStream(record.id, null)
                            }
                        },
                        onDetails = { onDetails(record.id) },
                        onSelectFiles = { onSelectFiles(record.id) },
                        onMoveUp = { viewModel.moveUp(record.id) },
                        onMoveDown = { viewModel.moveDown(record.id) },
                        onSchedule = { scheduleFor = record },
                        onStopSeeding = { viewModel.stopSeeding(record.id) },
                        onShare = { onShare(record.id) },
                        onKeep = { viewModel.keep(record.id) },
                        health = health[record.id],
                        chosen = record.id == chosenId,
                        onReconnect = { viewModel.reconnect(record.id) },
                        onRecheck = { viewModel.recheck(record.id) },
                    )
                }
            }
        }
    }

    removing?.let { record ->
        RemoveDialog(
            record = record,
            onDismiss = { removing = null },
            onRemove = { deleteFiles ->
                viewModel.cancel(record.id, deleteFiles)
                removing = null
            },
        )
    }

    picking?.let { record ->
        FilePickerDialog(
            record = record,
            load = { viewModel.mediaChoices(record.id) },
            onDismiss = { picking = null },
            onPick = { path ->
                picking = null
                onStream(record.id, path)
            },
        )
    }

    scheduleFor?.let { record ->
        ScheduleDialog(
            record = record,
            onDismiss = { scheduleFor = null },
            onSchedule = { atMillis ->
                viewModel.schedule(record.id, atMillis)
                scheduleFor = null
            },
        )
    }
}

@Composable
private fun RemoveDialog(
    record: DownloadRecord,
    onDismiss: () -> Unit,
    onRemove: (deleteFiles: Boolean) -> Unit,
) {
    // A partial direct download is useless once removed, so that starts ticked.
    var deleteFiles by remember(record.id) {
        mutableStateOf(record.kind == DownloadKind.DEBRID)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.remove_download)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(cleanText(record.name), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = deleteFiles, onValueChange = { deleteFiles = it }),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = deleteFiles, onCheckedChange = null)
                    Text(
                        if (record.status == DownloadStatus.SEEDING) {
                            str(R.string.also_delete_the_files_and_the)
                        } else {
                            str(R.string.also_delete_downloaded_files)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onRemove(deleteFiles) }) { Text(str(R.string.remove)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        },
    )
}

@Composable
private fun FilePickerDialog(
    record: DownloadRecord,
    load: () -> List<MediaChoice>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    var choices by remember(record.id) { mutableStateOf(emptyList<MediaChoice>()) }
    LaunchedEffect(record.id) {
        choices = withContext(Dispatchers.IO) { load() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.choose_what_to_play)) },
        text = {
            LazyColumn {
                items(choices, key = { it.key }) { choice ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(choice.path) }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(
                            choice.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            formatBytes(choice.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        },
    )
}

@Composable
private fun ScheduleDialog(
    record: DownloadRecord,
    onDismiss: () -> Unit,
    onSchedule: (Long?) -> Unit,
) {
    val now = System.currentTimeMillis()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.schedule_download)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = cleanText(record.name),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                record.scheduledAt?.let {
                    Text(
                        text = str(R.string.current, formatClock(it)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                listOf(15 to str(R.string.in_15_minutes), 60 to str(R.string.in_1_hour), 180 to str(R.string.in_3_hours), 1440 to str(R.string.in_1_day))
                    .forEach { (minutes, label) ->
                        TextButton(
                            onClick = { onSchedule(now + minutes * 60_000L) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(label) }
                    }
                TextButton(
                    onClick = { onSchedule(null) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(str(R.string.start_now_clear_schedule)) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) }
        },
    )
}

@Composable
private fun DownloadCard(
    record: DownloadRecord,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onStream: () -> Unit,
    onDetails: () -> Unit,
    onSelectFiles: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSchedule: () -> Unit,
    onStopSeeding: () -> Unit,
    onShare: () -> Unit,
    onKeep: () -> Unit,
    health: Health?,
    onReconnect: () -> Unit,
    onRecheck: () -> Unit,
    chosen: Boolean,
) {
    var menu by remember { mutableStateOf(false) }
    val statusColor = when (record.status) {
        DownloadStatus.DOWNLOADING -> MaterialTheme.colorScheme.primary
        DownloadStatus.QUEUED -> MaterialTheme.colorScheme.tertiary
        DownloadStatus.PAUSED -> MaterialTheme.colorScheme.onSurfaceVariant
        DownloadStatus.FAILED -> Bad
        DownloadStatus.SELECTING -> MaterialTheme.colorScheme.secondary
        DownloadStatus.SEEDING -> Good
    }
    val canStream = record.kind == DownloadKind.TORRENT &&
        record.status != DownloadStatus.SELECTING &&
        record.downloadedBytes > 0 &&
        record.status != DownloadStatus.FAILED &&
        record.filePaths.any { isMediaFile(it) }
    // The one thing most likely wanted now; everything else is in the menu.
    val main: Triple<ImageVector, String, () -> Unit> = when {
        canStream && record.status != DownloadStatus.PAUSED ->
            Triple(Icons.Rounded.PlayArrow, str(R.string.stream_2), onStream)
        record.status == DownloadStatus.PAUSED ->
            Triple(Icons.Rounded.PlayArrow, str(R.string.resume), onResume)
        record.status == DownloadStatus.FAILED ->
            Triple(Icons.Rounded.Refresh, str(R.string.retry), onRetry)
        record.status == DownloadStatus.SELECTING ->
            Triple(Icons.Rounded.Checklist, str(R.string.select_files), onSelectFiles)
        record.status == DownloadStatus.SEEDING ->
            Triple(Icons.Rounded.Close, str(R.string.stop_seeding), onStopSeeding)
        else -> Triple(Icons.Rounded.Pause, str(R.string.pause), onPause)
    }
    val status = when (record.status) {
        DownloadStatus.DOWNLOADING -> listOf(
            formatBytesPerSec(record.speed),
            str(R.string.peers, record.peers),
            timeLeft(record.etaSeconds),
        ).filter { it.isNotBlank() }.joinToString(" · ")
        DownloadStatus.QUEUED -> record.scheduledAt?.let { str(R.string.scheduled_2, formatClock(it)) }
            ?: record.error?.let(com.torapp.data.TransferPolicy::display)
            ?: str(R.string.waiting_for_a_download_slot)
        DownloadStatus.PAUSED -> str(R.string.paused)
        DownloadStatus.FAILED -> record.error ?: str(R.string.the_download_stopped)
        DownloadStatus.SELECTING -> str(R.string.select_files)
        DownloadStatus.SEEDING -> str(R.string.seeding_2)
    }
    val amount = listOfNotNull(
        if (record.totalBytes > 0) {
            "${record.progress}% · " + str(
                R.string.size_of,
                formatBytes(record.downloadedBytes),
                formatBytes(record.totalBytes),
            )
        } else {
            str(R.string.size_unknown)
        },
        SourceId.fromKey(record.source.orEmpty())?.let { sourceTag(it) },
        record.provider,
    ).joinToString(" · ")

    Card(
        onClick = {
            when {
                record.status == DownloadStatus.SELECTING -> onSelectFiles()
                record.kind == DownloadKind.TORRENT -> onDetails()
                else -> menu = true
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(MaterialTheme.shapes.large),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        border = if (chosen) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cleanText(record.name),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalIconButton(onClick = main.third) {
                    Icon(main.first, contentDescription = main.second)
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        @Composable
                        fun entry(text: String, icon: ImageVector, action: () -> Unit) {
                            DropdownMenuItem(
                                text = { Text(text) },
                                leadingIcon = { Icon(icon, null) },
                                onClick = { menu = false; action() },
                            )
                        }
                        if (canStream) entry(str(R.string.stream_2), Icons.Rounded.PlayCircle, onStream)
                        if (record.status == DownloadStatus.DOWNLOADING ||
                            record.status == DownloadStatus.QUEUED
                        ) {
                            entry(str(R.string.pause), Icons.Rounded.Pause, onPause)
                        }
                        if (record.status == DownloadStatus.PAUSED) {
                            entry(str(R.string.resume), Icons.Rounded.PlayArrow, onResume)
                        }
                        if (record.status == DownloadStatus.SEEDING) {
                            entry(str(R.string.stop_seeding), Icons.Rounded.Close, onStopSeeding)
                        }
                        if (record.status == DownloadStatus.QUEUED) {
                            entry(str(R.string.move_up), Icons.Rounded.KeyboardArrowUp, onMoveUp)
                            entry(str(R.string.move_down), Icons.Rounded.KeyboardArrowDown, onMoveDown)
                        }
                        if (record.status != DownloadStatus.SEEDING &&
                            record.status != DownloadStatus.SELECTING
                        ) {
                            entry(str(R.string.schedule), Icons.Rounded.Schedule, onSchedule)
                        }
                        if (canStream && record.deleteAfterWatching) {
                            entry(str(R.string.keep_after_watching), Icons.Rounded.Bookmark, onKeep)
                        }
                        if (canStream) {
                            entry(str(R.string.play_on_another_device), Icons.Rounded.Cast, onShare)
                        }
                        if (record.kind == DownloadKind.TORRENT) {
                            entry(str(R.string.torrent_details), Icons.Rounded.Info, onDetails)
                        }
                        entry(str(R.string.remove), Icons.Rounded.Delete, onCancel)
                    }
                }
            }
            LinearProgressIndicator(
                progress = { record.progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp)
                    .height(6.dp)
                    .clip(CircleShape),
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Text(
                text = amount,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (record.status == DownloadStatus.DOWNLOADING && health != null) {
                Text(
                    text = stallText(health, record.progress),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                if (health.stuck) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = onReconnect) { Text(str(R.string.retry)) }
                        // Without a file list there is nothing to compare.
                        if (record.filePaths.isNotEmpty() && health.stall != Stall.NOT_RUNNING) {
                            TextButton(onClick = onRecheck) { Text(str(R.string.recheck_files)) }
                        }
                    }
                }
            }
        }
    }
}

private fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

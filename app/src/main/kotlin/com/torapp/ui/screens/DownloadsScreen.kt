package com.torapp.ui.screens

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
import com.torapp.core.format.formatEta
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
    val statusText = when (record.status) {
        DownloadStatus.DOWNLOADING -> str(R.string.downloading_4)
        DownloadStatus.QUEUED -> record.scheduledAt?.let { str(R.string.scheduled_2, formatClock(it)) } ?: str(R.string.queued_2)
        DownloadStatus.PAUSED -> str(R.string.paused)
        DownloadStatus.FAILED -> str(R.string.failed)
        DownloadStatus.SELECTING -> str(R.string.select_files)
        DownloadStatus.SEEDING -> str(R.string.seeding_2)
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(MaterialTheme.shapes.large),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when (record.status) {
                            DownloadStatus.FAILED -> Icons.Rounded.ErrorOutline
                            DownloadStatus.PAUSED -> Icons.Rounded.Pause
                            DownloadStatus.SELECTING -> Icons.Rounded.Checklist
                            DownloadStatus.SEEDING -> Icons.Rounded.CloudUpload
                            else -> Icons.Rounded.CloudDownload
                        },
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = cleanText(record.name),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                        )
                    }
                }
                when (record.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> IconButton(onClick = onPause) {
                        Icon(Icons.Rounded.Pause, contentDescription = str(R.string.pause))
                    }
                    DownloadStatus.PAUSED -> IconButton(onClick = onResume) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = str(R.string.resume))
                    }
                    DownloadStatus.FAILED -> IconButton(onClick = onRetry) {
                        Icon(Icons.Rounded.Refresh, contentDescription = str(R.string.retry))
                    }
                    DownloadStatus.SELECTING -> IconButton(onClick = onSelectFiles) {
                        Icon(Icons.Rounded.Checklist, contentDescription = str(R.string.select_files))
                    }
                    DownloadStatus.SEEDING -> IconButton(onClick = onStopSeeding) {
                        Icon(Icons.Rounded.Close, contentDescription = str(R.string.stop_seeding))
                    }
                }
                val canStream = record.kind == DownloadKind.TORRENT &&
                    record.status != DownloadStatus.SELECTING &&
                    record.downloadedBytes > 0 &&
                    record.status != DownloadStatus.FAILED &&
                    record.filePaths.any { isMediaFile(it) }
                if (canStream) {
                    IconButton(onClick = onStream) {
                        Icon(Icons.Rounded.PlayCircle, contentDescription = str(R.string.stream_2))
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (record.status == DownloadStatus.QUEUED) {
                            DropdownMenuItem(
                                text = { Text(str(R.string.move_up)) },
                                leadingIcon = { Icon(Icons.Rounded.KeyboardArrowUp, null) },
                                onClick = { menu = false; onMoveUp() },
                            )
                            DropdownMenuItem(
                                text = { Text(str(R.string.move_down)) },
                                leadingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, null) },
                                onClick = { menu = false; onMoveDown() },
                            )
                        }
                        if (record.status != DownloadStatus.SEEDING &&
                            record.status != DownloadStatus.SELECTING
                        ) {
                            DropdownMenuItem(
                                text = { Text(str(R.string.schedule)) },
                                leadingIcon = { Icon(Icons.Rounded.Schedule, null) },
                                onClick = { menu = false; onSchedule() },
                            )
                        }
                        if (canStream) {
                            if (record.deleteAfterWatching) {
                                DropdownMenuItem(
                                    text = { Text(str(R.string.keep_after_watching)) },
                                    onClick = { menu = false; onKeep() },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(str(R.string.play_on_another_device)) },
                                leadingIcon = { Icon(Icons.Rounded.Cast, null) },
                                onClick = { menu = false; onShare() },
                            )
                        }
                        if (record.kind == DownloadKind.TORRENT) {
                            DropdownMenuItem(
                                text = { Text(str(R.string.torrent_details)) },
                                leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                onClick = { menu = false; onDetails() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(str(R.string.remove)) },
                            leadingIcon = { Icon(Icons.Rounded.Close, null) },
                            onClick = { menu = false; onCancel() },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { record.progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape),
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )

            Spacer(Modifier.height(9.dp))

            if (record.status == DownloadStatus.FAILED) {
                Text(
                    text = record.error ?: str(R.string.the_download_stopped),
                    style = MaterialTheme.typography.bodySmall,
                    color = Bad,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${record.progress}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (record.status == DownloadStatus.DOWNLOADING) {
                        StatPill(
                            Icons.Rounded.Speed,
                            formatBytesPerSec(record.speed).ifEmpty { "…" },
                            tint = Good,
                        )
                        StatPill(Icons.Rounded.People, "${record.peers}")
                        formatEta(record.etaSeconds).takeIf { it.isNotEmpty() }?.let {
                            StatPill(Icons.Rounded.Schedule, it)
                        }
                    } else if (record.status == DownloadStatus.QUEUED) {
                        Text(
                            text = record.scheduledAt?.let { str(R.string.scheduled_2, formatClock(it)) }
                                ?: record.error?.let(com.torapp.data.TransferPolicy::display)
                                ?: str(R.string.waiting_for_a_download_slot),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = buildString {
                        if (record.totalBytes > 0) {
                            append(formatBytes(record.downloadedBytes))
                            append(" of ")
                            append(formatBytes(record.totalBytes))
                        } else {
                            append(str(R.string.size_unknown))
                        }
                        val sourceId = SourceId.fromKey(record.source.orEmpty())
                        if (sourceId != null) {
                            append("  ·  ")
                            append(sourceTag(sourceId))
                        }
                        record.provider?.let {
                            append("  ·  ")
                            append(it)
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (record.status == DownloadStatus.DOWNLOADING && health != null) {
                    Spacer(Modifier.height(8.dp))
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
                                TextButton(onClick = onRecheck) {
                                    Text(str(R.string.recheck_files))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

package com.torapp.ui.screens

import com.torapp.R
import com.torapp.i18n.str
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.data.DownloadStatus
import com.torapp.engine.FilePriority
import com.torapp.engine.TorrentDetail
import com.torapp.engine.TorrentFileEntry
import com.torapp.engine.TorrentPeer
import com.torapp.engine.TorrentTracker
import com.torapp.engine.TrackerState
import com.torapp.ui.TorrentDetailsViewModel
import com.torapp.ui.components.EmptyState
import com.torapp.ui.components.SectionCard
import com.torapp.ui.components.StatPill
import com.torapp.core.format.formatBytes
import com.torapp.core.format.formatBytesPerSec
import com.torapp.core.format.formatCount
import java.net.URLEncoder

private val Good = Color(0xFF86D6A2)
private val Bad = Color(0xFFEE7D92)
private val Warn = Color(0xFFE7C46A)

@Composable
fun TorrentDetailsScreen(
    viewModel: TorrentDetailsViewModel,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val detail = state.detail

    LaunchedEffect(viewModel) {
        viewModel.notices.collect { onNotice(it) }
    }

    var tab by rememberSaveable(detail?.id) { mutableIntStateOf(0) }
    var showTrackerEditor by remember { mutableStateOf(false) }
    var trackerDraft by remember { mutableStateOf("") }
    var showLimits by remember { mutableStateOf(false) }
    var limitDown by remember { mutableStateOf("") }
    var limitUp by remember { mutableStateOf("") }

    fun copy(label: String, value: String) {
        copyText(context, label, value)
        onNotice(str(R.string.copied, label))
    }

    Column(Modifier.fillMaxSize()) {
        DetailsHeader(
            detail = detail,
            status = state.status,
            onBack = onBack,
            onPauseResume = viewModel::pauseResume,
            onReannounce = viewModel::reannounce,
            onRecheck = viewModel::recheck,
            onSpeedLimits = {
                val (down, up) = viewModel.limits()
                limitDown = down.takeIf { it > 0 }?.toString().orEmpty()
                limitUp = up.takeIf { it > 0 }?.toString().orEmpty()
                showLimits = true
            },
            onCopyHash = { detail?.let { copy(str(R.string.info_hash_2), it.infoHash) } },
            onCopyMagnet = { detail?.let { copy("magnet", magnetOf(it)) } },
        )

        when {
            detail != null -> {
                ProgressCard(detail)
                TabRow(
                    selectedTabIndex = tab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary,
                ) {
                    listOf(str(R.string.status), str(R.string.files_3), str(R.string.trackers), str(R.string.peers_2)).forEachIndexed { index, title ->
                        Tab(
                            selected = tab == index,
                            onClick = { tab = index },
                            text = { Text(title) },
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        0 -> StatusTab(
                            detail = detail,
                            status = state.status,
                            onCopyHash = { copy(str(R.string.info_hash_2), detail.infoHash) },
                        )
                        1 -> FilesTab(detail, onApply = viewModel::applyFilePriorities)
                        2 -> TrackersTab(
                            detail = detail,
                            onEdit = {
                                trackerDraft = detail.trackers.joinToString("\n") { it.url }
                                showTrackerEditor = true
                            },
                            onReannounce = viewModel::reannounce,
                        )
                        else -> PeersTab(detail)
                    }
                }
            }
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> EmptyState(
                icon = Icons.Rounded.ErrorOutline,
                title = str(R.string.torrent_not_found),
                body = str(R.string.this_download_is_no_longer_in),
            )
        }
    }

    if (showTrackerEditor) {
        AlertDialog(
            onDismissRequest = { showTrackerEditor = false },
            title = { Text(str(R.string.edit_trackers)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        str(R.string.one_announce_url_per_line_http),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = trackerDraft,
                        onValueChange = { trackerDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 8,
                        maxLines = 14,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        label = { Text(str(R.string.trackers)) },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showTrackerEditor = false
                        viewModel.replaceTrackers(trackerDraft)
                    },
                ) { Text(str(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { showTrackerEditor = false }) { Text(str(R.string.cancel)) }
            },
        )
    }

    if (showLimits) {
        AlertDialog(
            onDismissRequest = { showLimits = false },
            title = { Text(str(R.string.torrent_speed_limits)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        str(R.string.s_0_means_the_global_limit_or),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = limitDown,
                        onValueChange = { limitDown = it.filter(Char::isDigit).take(7) },
                        label = { Text(str(R.string.download_kb_s)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = limitUp,
                        onValueChange = { limitUp = it.filter(Char::isDigit).take(7) },
                        label = { Text(str(R.string.upload_kb_s)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLimits = false
                        viewModel.setLimits(
                            limitDown.toIntOrNull() ?: 0,
                            limitUp.toIntOrNull() ?: 0,
                        )
                    },
                ) { Text(str(R.string.apply)) }
            },
            dismissButton = {
                TextButton(onClick = { showLimits = false }) { Text(str(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun DetailsHeader(
    detail: TorrentDetail?,
    status: DownloadStatus?,
    onBack: () -> Unit,
    onPauseResume: () -> Unit,
    onReannounce: () -> Unit,
    onRecheck: () -> Unit,
    onSpeedLimits: () -> Unit,
    onCopyHash: () -> Unit,
    onCopyMagnet: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 6.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = str(R.string.back))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = detail?.name ?: str(R.string.torrent_details),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(
                    text = "${statusLabel(shownState(detail, status))} · " +
                        formatBytes(detail.totalBytes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val paused = status == DownloadStatus.PAUSED
        val canToggle = paused ||
            status == DownloadStatus.DOWNLOADING ||
            status == DownloadStatus.QUEUED
        if (detail?.canModify == true && canToggle) {
            IconButton(onClick = onPauseResume) {
                Icon(
                    if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (paused) str(R.string.resume) else str(R.string.pause),
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(str(R.string.reannounce_trackers)) },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                    onClick = { menu = false; onReannounce() },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.force_recheck)) },
                    leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) },
                    onClick = { menu = false; onRecheck() },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.speed_limits)) },
                    leadingIcon = { Icon(Icons.Rounded.Speed, null) },
                    onClick = { menu = false; onSpeedLimits() },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.copy_info_hash)) },
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                    onClick = { menu = false; onCopyHash() },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.copy_magnet)) },
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                    onClick = { menu = false; onCopyMagnet() },
                )
            }
        }
    }
}

@Composable
private fun ProgressCard(detail: TorrentDetail) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${(detail.progress * 100).toInt()}%",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${formatBytes(detail.downloadedBytes)} of ${formatBytes(detail.totalBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        str(R.string.down_up, formatBytesPerSec(detail.downloadSpeed), formatBytesPerSec(detail.uploadSpeed)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LinearProgressIndicator(
                progress = { detail.progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                StatPill(Icons.Rounded.People, str(R.string.seeds, formatCount(detail.connectedSeeders)), Good)
                StatPill(Icons.Rounded.Person, str(R.string.peers, formatCount(detail.connectedLeechers)))
                StatPill(Icons.Rounded.Schedule, etaText(detail.etaSeconds))
            }
        }
    }
}

@Composable
private fun StatusTab(detail: TorrentDetail, status: DownloadStatus?, onCopyHash: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(str(R.string.transfer)) {
                DetailRow(str(R.string.state), statusLabel(shownState(detail, status)))
                DetailRow(str(R.string.downloaded_2), "${formatBytes(detail.downloadedBytes)} / ${formatBytes(detail.totalBytes)}")
                DetailRow(str(R.string.uploaded), formatBytes(detail.uploadedBytes))
                DetailRow(str(R.string.download_speed), formatBytesPerSec(detail.downloadSpeed))
                DetailRow(str(R.string.upload_speed), formatBytesPerSec(detail.uploadSpeed))
                DetailRow("ETA", etaText(detail.etaSeconds))
                DetailRow(str(R.string.share_ratio), String.format("%.2f", detail.shareRatio))
            }
        }
        item {
            SectionCard(str(R.string.swarm)) {
                DetailRow(str(R.string.seeders), str(R.string.connected_in_swarm, detail.connectedSeeders, detail.seeders))
                DetailRow(str(R.string.leechers), str(R.string.connected_in_swarm, detail.connectedLeechers, detail.leechers))
                DetailRow(str(R.string.peers_2), str(R.string.connected, detail.peers.size))
                DetailRow(str(R.string.availability), String.format("%.3f", detail.availability))
            }
        }
        item {
            SectionCard(str(R.string.torrent)) {
                DetailRow(str(R.string.info_hash), detail.infoHash, mono = true, onClick = onCopyHash)
                DetailRow(str(R.string.save_path), detail.savePath.ifBlank { "—" })
                DetailRow(str(R.string.files_3), detail.files.size.toString())
                DetailRow(
                    str(R.string.pieces),
                    "${detail.piecesDone}/${detail.piecesTotal} · ${formatBytes(detail.pieceLength)}",
                )
            }
        }
    }
}

@Composable
private fun FilesTab(
    detail: TorrentDetail,
    onApply: (List<FilePriority>) -> Unit,
) {
    var draft by remember(detail.id) { mutableStateOf<Map<Int, FilePriority>>(emptyMap()) }
    val effective = detail.files.associate { it.index to (draft[it.index] ?: it.priority) }
    val selectedSize = detail.files
        .filter { effective[it.index] != FilePriority.IGNORE }
        .sumOf { it.size }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = { draft = detail.files.associate { it.index to FilePriority.NORMAL } },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) { Text(str(R.string.all)) }
            OutlinedButton(
                onClick = { draft = detail.files.associate { it.index to FilePriority.IGNORE } },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) { Text(str(R.string.none)) }
            Button(
                onClick = {
                    onApply(detail.files.map { effective[it.index] ?: FilePriority.NORMAL })
                    draft = emptyMap()
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) { Text(str(R.string.apply)) }
            TextButton(onClick = { draft = emptyMap() }) { Text(str(R.string.reset)) }
        }
        Text(
            text = str(R.string.selected, formatBytes(selectedSize)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (detail.files.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Download,
                title = str(R.string.files_are_loading),
                body = str(R.string.the_file_list_appears_after_the),
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(detail.files, key = { it.index }) { file ->
                    FileRow(
                        file = file,
                        priority = effective[file.index] ?: FilePriority.NORMAL,
                        onPriority = { draft = draft + (file.index to it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FileRow(
    file: TorrentFileEntry,
    priority: FilePriority,
    onPriority: (FilePriority) -> Unit,
) {
    val progress = if (file.size > 0) {
        (file.downloaded.toFloat() / file.size).coerceIn(0f, 1f)
    } else {
        0f
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = priority != FilePriority.IGNORE,
                onCheckedChange = {
                    onPriority(if (it) FilePriority.NORMAL else FilePriority.IGNORE)
                },
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${formatBytes(file.size)} · ${file.path}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (progress > 0f && progress < 1f) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .height(3.dp)
                            .clip(CircleShape),
                    )
                }
            }
            AssistChip(
                onClick = { onPriority(nextPriority(priority)) },
                label = { Text(priorityLabel(priority)) },
                leadingIcon = {
                    if (priority == FilePriority.HIGH) {
                        Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(14.dp))
                    }
                },
            )
        }
    }
}

@Composable
private fun TrackersTab(
    detail: TorrentDetail,
    onEdit: () -> Unit,
    onReannounce: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onEdit,
                enabled = detail.canModify,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(str(R.string.edit_trackers))
            }
            OutlinedButton(
                onClick = onReannounce,
                enabled = detail.canModify,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(str(R.string.reannounce))
            }
        }
        Text(
            text = str(R.string.dht_lsd_and_pex_are_used),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (detail.trackers.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.LinkOff,
                title = str(R.string.no_trackers),
                body = str(R.string.add_announce_urls_to_find_peers),
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(detail.trackers, key = { _, tracker -> tracker.url }) { _, tracker ->
                    TrackerRow(tracker)
                }
            }
        }
    }
}

@Composable
private fun TrackerRow(tracker: TorrentTracker) {
    val color = trackerColor(tracker.state)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(color, CircleShape),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = tracker.url,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = trackerLabel(tracker.state),
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                )
            }
            if (tracker.message.isNotBlank()) {
                Text(
                    text = tracker.message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PeersTab(detail: TorrentDetail) {
    if (detail.peers.isEmpty()) {
        EmptyState(
            icon = Icons.Rounded.Person,
            title = str(R.string.no_peers_connected),
            body = str(R.string.peers_appear_when_the_tracker_dht),
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(detail.peers, key = { it.endpoint }) { peer ->
                PeerRow(peer)
            }
        }
    }
}

@Composable
private fun PeerRow(peer: TorrentPeer) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = peer.endpoint,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f),
                )
                if (peer.isSeed) {
                    Text(
                        str(R.string.seed_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = Good,
                    )
                }
            }
            Text(
                text = peer.client.ifBlank { str(R.string.unknown_client) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                StatPill(Icons.Rounded.Download, formatBytesPerSec(peer.downloadSpeed.toLong()), Good)
                StatPill(Icons.Rounded.Storage, "${(peer.progress * 100).toInt()}%")
                StatPill(Icons.Rounded.Schedule, str(R.string.downloaded_from_peer, formatBytes(peer.downloaded)))
            }
        }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    mono: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.38f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            fontFamily = if (mono) FontFamily.Monospace else null,
            modifier = Modifier.weight(0.62f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A user pause or queue wait overrides whatever the engine last reported. */
private fun shownState(detail: TorrentDetail, status: DownloadStatus?): String =
    if (status == DownloadStatus.PAUSED || status == DownloadStatus.QUEUED) {
        status.name
    } else {
        detail.state
    }

private fun statusLabel(state: String): String {
    val normalized = state.replace('_', ' ').lowercase()
    return normalized.replaceFirstChar { it.uppercase() }
}

private fun priorityLabel(priority: FilePriority): String = when (priority) {
    FilePriority.NORMAL -> str(R.string.normal)
    FilePriority.HIGH -> str(R.string.high)
    FilePriority.IGNORE -> str(R.string.skip)
}

private fun nextPriority(priority: FilePriority): FilePriority = when (priority) {
    FilePriority.NORMAL -> FilePriority.HIGH
    FilePriority.HIGH -> FilePriority.IGNORE
    FilePriority.IGNORE -> FilePriority.NORMAL
}

private fun trackerLabel(state: TrackerState): String = when (state) {
    TrackerState.WORKING -> str(R.string.working_2)
    TrackerState.UPDATING -> str(R.string.updating)
    TrackerState.NOT_CONTACTED -> str(R.string.not_contacted)
    TrackerState.NOT_WORKING -> str(R.string.not_working)
}

private fun trackerColor(state: TrackerState): Color = when (state) {
    TrackerState.WORKING -> Good
    TrackerState.UPDATING -> Warn
    TrackerState.NOT_CONTACTED -> Warn
    TrackerState.NOT_WORKING -> Bad
}

private fun etaText(seconds: Long?): String {
    if (seconds == null || seconds <= 0) return "—"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "${seconds}s"
    }
}

private fun magnetOf(detail: TorrentDetail): String {
    val name = URLEncoder.encode(detail.name, "UTF-8")
    return "magnet:?xt=urn:btih:${detail.infoHash}&dn=$name"
}

private fun copyText(context: Context, label: String, value: String) {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, value))
}

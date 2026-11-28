package com.torapp.ui.components

import com.torapp.R
import com.torapp.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.torapp.core.debrid.DebridFile
import com.torapp.core.debrid.DebridProvider
import com.torapp.core.debrid.DebridResolution
import com.torapp.core.debrid.DebridTorrent
import com.torapp.core.debrid.chooseDebridFile
import com.torapp.core.debrid.isVideo
import com.torapp.core.format.formatBytes
import com.torapp.data.DebridRepository
import com.torapp.data.label
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class DebridMode { STREAM, DOWNLOAD }

@Composable
fun DebridActionDialog(
    title: String,
    magnet: String,
    debrid: DebridRepository,
    onDismiss: () -> Unit,
    onStream: (DebridResolution) -> Unit,
    onDownload: (List<DebridResolution>) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val providers = remember(debrid) { debrid.configuredProviders() }
    val preferred = remember(debrid) { debrid.preferredProvider() }
    val scope = rememberCoroutineScope()
    var torrent by remember { mutableStateOf<DebridTorrent?>(null) }
    var provider by remember { mutableStateOf<DebridProvider?>(null) }
    var mode by remember { mutableStateOf(DebridMode.DOWNLOAD) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var cachedOnly by remember { mutableStateOf(debrid.cachedOnlyDefault()) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var autoStarted by remember { mutableStateOf(false) }

    fun loadFiles(target: DebridProvider, targetMode: DebridMode) {
        if (busy) return
        busy = true
        error = null
        progress = str(R.string.contacting, target.label())
        scope.launch {
            try {
                val result = debrid.listFiles(target, magnet, cachedOnly) { progress = it }
                if (result.files.isEmpty()) {
                    error = str(R.string.returned_no_files_for_this_torrent, target.label())
                } else {
                    torrent = result
                    provider = target
                    mode = targetMode
                    selected = if (targetMode == DebridMode.STREAM) {
                        setOfNotNull((chooseDebridFile(result.files) ?: result.files.first()).id)
                    } else {
                        val videos = result.files.filter { it.isVideo() }
                        (videos.ifEmpty { result.files }).map { it.id }.toSet()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: str(R.string.debrid_request_failed)
            } finally {
                busy = false
            }
        }
    }

    fun resolveSelected() {
        if (busy) return
        val currentTorrent = torrent ?: return
        val currentProvider = provider ?: return
        val chosen = currentTorrent.files.filter { it.id in selected }
        if (chosen.isEmpty()) {
            error = str(R.string.choose_at_least_one_file)
            return
        }
        busy = true
        error = null
        progress = str(R.string.resolving_selected_files)
        scope.launch {
            try {
                val resolutions = debrid.resolveFiles(
                    currentProvider,
                    currentTorrent,
                    if (mode == DebridMode.STREAM) listOf(chosen.first()) else chosen,
                )
                if (mode == DebridMode.STREAM) {
                    resolutions.firstOrNull()?.let(onStream)
                } else {
                    onDownload(resolutions)
                }
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: str(R.string.debrid_resolution_failed)
                busy = false
            }
        }
    }

    LaunchedEffect(providers, preferred) {
        if (!autoStarted && providers.isNotEmpty()) {
            autoStarted = true
            loadFiles(preferred ?: providers.first(), DebridMode.DOWNLOAD)
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(str(R.string.debrid, title), maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (providers.isEmpty()) {
                    Text(
                        str(R.string.add_a_torbox_or_real_debrid),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = onOpenSettings) { Text(str(R.string.open_settings)) }
                    return@Column
                }

                if (torrent == null) {
                    Text(
                        str(R.string.pick_a_provider_cached_only_rejects),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(str(R.string.cached_only), style = MaterialTheme.typography.titleSmall)
                            Text(
                                str(R.string.only_resolve_files_the_provider_already),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = cachedOnly, onCheckedChange = { cachedOnly = it }, enabled = !busy)
                    }
                    providers.forEach { candidate ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(candidate.label(), style = MaterialTheme.typography.titleMedium)
                                    if (candidate == preferred) {
                                        Text(
                                            str(R.string.recommended),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { loadFiles(candidate, DebridMode.STREAM) },
                                        enabled = !busy,
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(16.dp))
                                        Text(str(R.string.stream))
                                    }
                                    OutlinedButton(
                                        onClick = { loadFiles(candidate, DebridMode.DOWNLOAD) },
                                        enabled = !busy,
                                    ) {
                                        Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                                        Text(str(R.string.download_2))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "${provider?.label()} · ${torrent?.name}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (mode == DebridMode.STREAM) {
                            str(R.string.choose_one_file_to_stream)
                        } else {
                            str(R.string.choose_the_files_to_download)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyColumn(modifier = Modifier.height(280.dp)) {
                        items(torrent?.files.orEmpty(), key = { it.id }) { file ->
                            FileRow(
                                file = file,
                                checked = file.id in selected,
                                onToggle = {
                                    selected = when {
                                        mode == DebridMode.STREAM && file.id in selected -> emptySet()
                                        mode == DebridMode.STREAM -> setOf(file.id)
                                        file.id in selected -> selected - file.id
                                        else -> selected + file.id
                                    }
                                },
                            )
                        }
                    }
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                torrent = null
                                provider = null
                                selected = emptySet()
                                error = null
                            },
                        ) { Text(str(R.string.back)) }
                        Spacer(Modifier.weight(1f))
                        Button(enabled = !busy && selected.isNotEmpty(), onClick = { resolveSelected() }) {
                            Text(
                                if (mode == DebridMode.STREAM) {
                                    str(R.string.stream_selected)
                                } else {
                                    str(R.string.download_selected, selected.size)
                                },
                            )
                        }
                    }
                }

                if (busy) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(progress.ifBlank { str(R.string.working) }, style = MaterialTheme.typography.bodySmall)
                    }
                }
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(str(R.string.cancel)) }
        },
    )
}

@Composable
private fun FileRow(file: DebridFile, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.path.ifBlank { file.name },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatBytes(file.bytes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

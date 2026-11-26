package com.torapp.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.torapp.data.DebridRepository
import com.torapp.data.label
import com.torapp.core.debrid.DebridProvider
import com.torapp.core.debrid.DebridResolution
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun DebridActionDialog(
    title: String,
    magnet: String,
    debrid: DebridRepository,
    onDismiss: () -> Unit,
    onStream: (DebridResolution) -> Unit,
    onDownload: (DebridResolution) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val providers = remember(debrid) { debrid.configuredProviders() }
    val scope = rememberCoroutineScope()
    var busyProvider by remember { mutableStateOf<DebridProvider?>(null) }
    var progress by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun resolve(provider: DebridProvider, download: Boolean) {
        if (busyProvider != null) return
        busyProvider = provider
        error = null
        progress = "Contacting ${provider.label()}…"
        scope.launch {
            try {
                val resolution = debrid.resolve(provider, magnet) { progress = it }
                if (download) onDownload(resolution) else onStream(resolution)
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Debrid request failed"
                busyProvider = null
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (busyProvider == null) onDismiss() },
        title = {
            Text(
                text = "Debrid · $title",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (providers.isEmpty()) {
                    Text(
                        "Add a TorBox or Real-Debrid API token in Settings first.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = onOpenSettings) { Text("Open Settings") }
                } else {
                    Text(
                        "Resolve this magnet with your provider, then stream the " +
                            "direct file or download it into the library.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    providers.forEach { provider ->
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
                                Text(
                                    text = provider.label(),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { resolve(provider, download = false) },
                                        enabled = busyProvider == null,
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(16.dp))
                                        Text(" Stream")
                                    }
                                    OutlinedButton(
                                        onClick = { resolve(provider, download = true) },
                                        enabled = busyProvider == null,
                                    ) {
                                        Icon(Icons.Rounded.Download, null, Modifier.size(16.dp))
                                        Text(" Download")
                                    }
                                }
                            }
                        }
                    }
                    if (busyProvider != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = progress.ifBlank { "Resolving…" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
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
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = busyProvider == null) { Text("Cancel") }
        },
    )
}

package com.torapp.ui.screens

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.R
import com.torapp.core.format.formatBytes
import com.torapp.data.DownloadRepository
import com.torapp.data.LibraryStorage
import com.torapp.data.StatsStore
import com.torapp.data.Traffic
import com.torapp.data.libraryStorage
import com.torapp.i18n.str
import com.torapp.ui.components.focusOutline
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val SHOWS_LISTED = 15

/** Data moved, share ratio and the space the library takes. */
@Composable
fun StatisticsScreen(
    stats: StatsStore,
    repository: DownloadRepository,
    onBack: () -> Unit,
) {
    val statistics by stats.statistics.collectAsStateWithLifecycle()
    val history by repository.history.collectAsStateWithLifecycle()
    var storage by remember { mutableStateOf<LibraryStorage?>(null) }
    var free by remember { mutableStateOf<Long?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    LaunchedEffect(history) {
        storage = libraryStorage(history)
        free = repository.storageUsage().freeBytes
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 12.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = str(R.string.back))
            }
            Text(str(R.string.statistics), style = MaterialTheme.typography.headlineSmall)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                StatCard(str(R.string.data_used)) {
                    val since = runCatching {
                        LocalDate.parse(statistics.since)
                            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    }.getOrDefault(statistics.since)
                    TrafficBlock(str(R.string.today), statistics.recent(1))
                    TrafficBlock(str(R.string.last_days, 7), statistics.recent(7))
                    TrafficBlock(str(R.string.last_days, 30), statistics.recent(30))
                    TrafficBlock(str(R.string.since_date, since), statistics.total)
                }
            }
            item {
                StatCard(str(R.string.share_ratio)) {
                    val total = statistics.total
                    Text(
                        if (total.downloaded > 0) {
                            String.format(
                                Locale.getDefault(),
                                "%.2f",
                                total.uploaded.toDouble() / total.downloaded,
                            )
                        } else {
                            "–"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Note(str(R.string.share_ratio_explained))
                }
            }
            item {
                StatCard(str(R.string.storage_by_show)) {
                    val current = storage
                    if (current == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        ValueRow(str(R.string.library_total), formatBytes(current.total))
                        free?.let { ValueRow(str(R.string.free_space), formatBytes(it)) }
                        current.shows.take(SHOWS_LISTED).forEach { show ->
                            ValueRow(show.title, formatBytes(show.bytes))
                            LinearProgressIndicator(
                                progress = { show.bytes.toFloat() / current.total.coerceAtLeast(1) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        val rest = current.shows.drop(SHOWS_LISTED)
                        if (rest.isNotEmpty()) {
                            ValueRow(
                                str(R.string.more_shows, rest.size),
                                formatBytes(rest.sumOf { it.bytes }),
                            )
                        }
                        ValueRow(str(R.string.films_and_other), formatBytes(current.other))
                    }
                }
            }
            item {
                OutlinedButton(onClick = { confirmReset = true }) {
                    Text(str(R.string.reset_statistics))
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(str(R.string.reset_statistics)) },
            text = { Text(str(R.string.reset_statistics_question)) },
            confirmButton = {
                TextButton(onClick = {
                    stats.reset()
                    confirmReset = false
                }) { Text(str(R.string.reset_statistics)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(str(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun StatCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        // Focusable, so that a remote can move down the page.
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(MaterialTheme.shapes.large)
            .focusable(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun TrafficBlock(title: String, traffic: Traffic) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        ValueRow(str(R.string.torrent_received), formatBytes(traffic.downloaded))
        ValueRow(str(R.string.torrent_sent), formatBytes(traffic.uploaded))
        if (traffic.direct > 0) {
            ValueRow(str(R.string.direct_downloads), formatBytes(traffic.direct))
        }
    }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

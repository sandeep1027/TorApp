package com.torapp.ui.screens

import com.torapp.ui.components.SectionHeading
import com.torapp.ui.components.BrandTitle
import com.torapp.data.ResumeEntry
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material.icons.rounded.Star
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.AppContainer
import com.torapp.R
import com.torapp.core.format.cleanText
import com.torapp.core.format.formatBytesPerSec
import com.torapp.core.media.episodeLabel
import com.torapp.data.DownloadRecord
import com.torapp.data.DownloadStatus
import com.torapp.data.HistoryRecord
import com.torapp.data.ShowLookup
import com.torapp.data.resolveMediaFiles
import com.torapp.i18n.str
import com.torapp.ui.components.EmptyState
import com.torapp.ui.components.Poster
import com.torapp.ui.components.VideoThumbnail
import com.torapp.ui.components.focusOutline
import com.torapp.ui.components.rememberMediaInfo
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val ROWS_SHOWN = 3
private const val RECENT_SHOWN = 10
private const val EPISODES_SHOWN = 5

private data class Upcoming(val show: String, val label: String, val date: String)

/** What there is to carry on with: watching, downloads and new episodes. */
@Composable
fun HomeScreen(
    container: AppContainer,
    onSearch: () -> Unit,
    onDownloads: () -> Unit,
    onLibrary: () -> Unit,
    onCalendar: () -> Unit,
    onPlay: (String) -> Unit,
    /** (item id, file path, whether the item is still downloading) */
    onContinue: (String, String, Boolean) -> Unit,
    onSavedSearch: (String) -> Unit,
) {
    val saved by container.savedSearches.items.collectAsStateWithLifecycle()
    val liked by container.favourites.items.collectAsStateWithLifecycle()
    val downloads by container.repository.downloads.collectAsStateWithLifecycle()
    val history by container.repository.history.collectAsStateWithLifecycle()
    val resumeEntries by container.resume.entries.collectAsStateWithLifecycle()
    val rules by container.watchManager.rules.collectAsStateWithLifecycle()
    val settings by container.settings.settings.collectAsStateWithLifecycle()

    // Only offer what can still be opened.
    val inProgress = remember(resumeEntries, history, downloads) {
        resumeEntries.filter { entry ->
            (history.any { it.id == entry.id } || downloads.any { it.id == entry.id }) &&
                File(entry.path).isFile
        }.take(RECENT_SHOWN)
    }
    val active = downloads.filter {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
    }
    val recent = remember(history) {
        history.sortedByDescending { it.completedAt }.take(RECENT_SHOWN)
    }
    val followed = remember(rules) {
        rules.filter { it.seriesKey.isNotBlank() && it.enabled }.map { it.name }.sorted()
    }
    val favourites = remember(history, liked) { history.filter { it.id in liked } }
    var episodes by remember { mutableStateOf(emptyList<Upcoming>()) }
    LaunchedEffect(followed, settings.tmdbKey) {
        episodes = if (followed.isEmpty() || settings.tmdbKey.isBlank()) {
            emptyList()
        } else {
            val until = LocalDate.now().plusDays(7).toString()
            container.calendar.load(followed, refresh = false)
                .filterIsInstance<ShowLookup.Found>()
                .flatMap { found ->
                    found.schedule.episodes.filter { it.airDate <= until }.map {
                        Upcoming(found.title, episodeLabel(it.season, it.episode), it.airDate)
                    }
                }
                .sortedBy { it.date }
                .take(EPISODES_SHOWN)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            BrandTitle(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp))
        }
        item {
            HomeCard(onClick = onSearch) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                    Text(
                        str(R.string.search_movies_shows_games),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (saved.isNotEmpty()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(saved, key = { it }) { query ->
                        AssistChip(
                            onClick = { onSavedSearch(query) },
                            label = { Text(query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }
        }
        if (inProgress.isNotEmpty()) {
            item {
                SectionHeading(
                    str(R.string.continue_watching),
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            items(inProgress.take(ROWS_SHOWN), key = { "c-${it.id}|${it.path}" }) { entry ->
                // Streamed while the item is still in the queue and unfinished.
                val streaming = downloads.any {
                    it.id == entry.id && it.status != DownloadStatus.SEEDING
                } || history.none { it.id == entry.id }
                ContinueCard(entry) { onContinue(entry.id, entry.path, streaming) }
            }
        }
        if (active.isNotEmpty()) {
            item { SectionTitle(str(R.string.active_downloads), onDownloads) }
            items(active.take(ROWS_SHOWN), key = { "d-${it.id}" }) { record ->
                ActiveRow(record, onDownloads)
            }
        }
        if (episodes.isNotEmpty()) {
            item { SectionTitle(str(R.string.new_episodes), onCalendar) }
            items(episodes) { episode ->
                HomeCard(onClick = onCalendar) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(episode.show, style = MaterialTheme.typography.titleSmall)
                        val day = runCatching {
                            LocalDate.parse(episode.date).format(
                                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM),
                            )
                        }.getOrDefault(episode.date)
                        Text(
                            "${episode.label} · $day",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (favourites.isNotEmpty()) {
            item { SectionTitle(str(R.string.favourites), onLibrary) }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(favourites, key = { it.id }) { record -> RecentTile(record, onPlay) }
                }
            }
        }
        if (recent.isNotEmpty()) {
            item { SectionTitle(str(R.string.recently_added), onLibrary) }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(recent, key = { it.id }) { record -> RecentTile(record, onPlay) }
                }
            }
        }
        if (inProgress.isEmpty() && active.isEmpty() && recent.isEmpty() && episodes.isEmpty() &&
            saved.isEmpty()
        ) {
            item {
                EmptyState(
                    icon = Icons.Rounded.Home,
                    title = str(R.string.nothing_here_yet),
                    body = str(R.string.home_empty),
                    actionLabel = str(R.string.search),
                    onAction = onSearch,
                )
            }
        }
    }
}

@Composable
private fun HomeCard(onClick: () -> Unit, content: @Composable () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .focusOutline(MaterialTheme.shapes.large),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        content()
    }
}

@Composable
private fun SectionTitle(title: String, onAll: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionHeading(title, Modifier.weight(1f))
        TextButton(onClick = onAll) { Text(str(R.string.see_all)) }
    }
}

@Composable
private fun ContinueCard(entry: ResumeEntry, onClick: () -> Unit) {
    HomeCard(onClick) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VideoThumbnail(
                File(entry.path),
                Modifier
                    .size(width = 84.dp, height = 52.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    cleanText(File(entry.path).nameWithoutExtension),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { entry.fraction },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = str(R.string.play),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@Composable
private fun ActiveRow(record: DownloadRecord, onClick: () -> Unit) {
    HomeCard(onClick) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                cleanText(record.name),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LinearProgressIndicator(
                progress = { record.progress / 100f },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondary,
            )
            Text(
                listOf(
                    "${record.progress}%",
                    if (record.status == DownloadStatus.QUEUED) {
                        str(R.string.queued_2)
                    } else {
                        formatBytesPerSec(record.speed)
                    },
                ).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentTile(record: HistoryRecord, onPlay: (String) -> Unit) {
    val media = remember(record) { resolveMediaFiles(record) }
    val info = rememberMediaInfo(record.name)
    Column(
        modifier = Modifier
            .width(112.dp)
            .focusOutline(RoundedCornerShape(10.dp))
            .clickable(enabled = media.isNotEmpty()) { onPlay(record.id) },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val shape = Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(10.dp))
        if (info?.posterUrl != null) {
            Poster(info.posterUrl, shape)
        } else {
            VideoThumbnail(media.firstOrNull(), shape)
        }
        Text(
            cleanText(record.name),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

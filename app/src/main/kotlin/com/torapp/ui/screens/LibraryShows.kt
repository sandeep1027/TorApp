package com.torapp.ui.screens

import com.torapp.R
import com.torapp.i18n.str
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.torapp.core.format.cleanText
import com.torapp.core.media.Episode
import com.torapp.core.media.Show
import com.torapp.core.media.episodeLabel
import com.torapp.ui.components.MediaInfoDialog
import com.torapp.ui.components.Poster
import com.torapp.ui.components.focusOutline
import com.torapp.ui.components.VideoThumbnail
import com.torapp.ui.components.rememberMediaInfo
import java.io.File

/** Series cards that open into their seasons and episodes. */
internal fun LazyListScope.showItems(
    shows: List<Show>,
    open: Set<String>,
    watched: Set<String>,
    onToggle: (String) -> Unit,
    onPlay: (Episode) -> Unit,
    onWatched: (Episode, Boolean) -> Unit,
) {
    shows.forEach { show ->
        item(key = "show|${show.key}") {
            ShowCard(
                show = show,
                watchedCount = show.episodes.count { it.file.path in watched },
                expanded = show.key in open,
                onToggle = { onToggle(show.key) },
            )
        }
        if (show.key !in open) return@forEach
        show.seasons.forEach { (season, episodes) ->
            item(key = "season|${show.key}|$season") {
                Text(
                    str(R.string.season, season),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                )
            }
            episodes.forEach { episode ->
                item(key = "episode|${episode.file.itemId}|${episode.file.path}") {
                    EpisodeRow(
                        episode = episode,
                        watched = episode.file.path in watched,
                        onPlay = { onPlay(episode) },
                        onWatched = { onWatched(episode, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowCard(show: Show, watchedCount: Int, expanded: Boolean, onToggle: () -> Unit) {
    // "Season 1" makes the lookup search series rather than films.
    val info = rememberMediaInfo("${show.title} Season 1")
    var about by remember { mutableStateOf(false) }
    Card(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(MaterialTheme.shapes.large),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val shape = Modifier.clip(RoundedCornerShape(12.dp))
            if (info?.posterUrl != null) {
                Poster(
                    info.posterUrl,
                    shape
                        .size(width = 56.dp, height = 84.dp)
                        .clickable { about = true },
                )
            } else {
                VideoThumbnail(
                    show.episodes.firstOrNull()?.let { File(it.file.path) },
                    shape.size(width = 88.dp, height = 56.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    cleanText(show.title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val count = show.episodes.size
                Text(
                    str(R.string.episodes_watched, count, watchedCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) str(R.string.hide_episodes) else str(R.string.show_episodes),
            )
        }
    }
    if (about && info != null) MediaInfoDialog(info) { about = false }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    watched: Boolean,
    onPlay: () -> Unit,
    onWatched: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(RoundedCornerShape(12.dp))
            .clickable(onClick = onPlay)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VideoThumbnail(
            File(episode.file.path),
            Modifier
                .size(width = 72.dp, height = 44.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                episode.episode?.let { episodeLabel(episode.season, it) } ?: str(R.string.episode),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                cleanText(File(episode.file.path).name),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { onWatched(!watched) }) {
            Icon(
                if (watched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (watched) str(R.string.watched) else str(R.string.not_watched),
                tint = if (watched) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

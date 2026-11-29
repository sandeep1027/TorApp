package com.torapp.ui.screens

import com.torapp.core.transfer.Stall
import com.torapp.core.transfer.Health
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.R
import com.torapp.core.format.formatBytes
import com.torapp.core.format.formatBytesPerSec
import com.torapp.core.media.episodeLabel
import com.torapp.core.media.episodeOrder
import com.torapp.core.media.parseReleaseName
import com.torapp.data.DownloadRecord
import com.torapp.data.DownloadStatus
import com.torapp.data.MediaChoice
import com.torapp.data.ResumeStore
import com.torapp.data.TransferPolicy
import com.torapp.i18n.str
import com.torapp.ui.components.focusOutline
import java.io.File

private val Faded = Color.White.copy(alpha = 0.7f)

/** The reason a download is not getting anywhere, in words. */
internal fun stallText(health: Health, progress: Int): String = when (health.stall) {
    Stall.CHECKING -> str(R.string.checking_files, progress)
    Stall.FINDING_FILE_LIST -> str(R.string.looking_for_peers_for_list)
    Stall.GETTING_FILE_LIST -> str(R.string.getting_file_list)
    Stall.NO_PEERS -> str(R.string.no_peers_connected)
    Stall.NO_DATA -> str(R.string.peers_sending_nothing)
    Stall.NOT_RUNNING -> str(R.string.transfer_not_running)
}

/** Shown until there is something to play: what is happening, and how fast. */
@Composable
internal fun PreparingStream(
    record: DownloadRecord?,
    health: Health?,
    onReconnect: () -> Unit,
    onBack: () -> Unit,
) {
    val downloading = record?.status == DownloadStatus.DOWNLOADING
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (downloading) CircularProgressIndicator(color = Color.White)
        Spacer(Modifier.height(8.dp))
        Text(
            str(R.string.preparing_stream),
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
        )
        Line(
            // Say what is holding it up, when something is.
            when (record?.status) {
                DownloadStatus.QUEUED -> record.error?.let(TransferPolicy::display)
                    ?: str(R.string.waiting_for_a_download_slot)
                DownloadStatus.PAUSED -> str(R.string.download_paused)
                DownloadStatus.FAILED -> record.error ?: str(R.string.the_download_stopped)
                else -> health?.takeIf { downloading }?.let { stallText(it, record?.progress ?: 0) }
                    ?: if (record?.filePaths.isNullOrEmpty()) {
                        str(R.string.waiting_for_the_torrent_s_file)
                    } else {
                        str(R.string.waiting_for_first_data)
                    }
            },
        )
        if (record != null && downloading) {
            Line(
                listOf(str(R.string.peers, record.peers), formatBytesPerSec(record.speed))
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
            )
            if (record.downloadedBytes > 0 && record.totalBytes > 0) {
                Line(
                    str(
                        R.string.downloaded_of_total,
                        formatBytes(record.downloadedBytes),
                        formatBytes(record.totalBytes),
                    ),
                )
            }
            if (health?.stuck == true) {
                if (record.peers == 0) Line(str(R.string.no_peers_yet))
                TextButton(onClick = onReconnect) { Text(str(R.string.retry)) }
            }
        }
        TextButton(onClick = onBack) { Text(str(R.string.back)) }
    }
}

@Composable
private fun Line(text: String) {
    Text(
        text,
        color = Faded,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
    )
}

internal data class EpisodeChoice(val label: String, val choice: MediaChoice)

/** The files that are episodes, in order; fewer than two leaves nothing to ask. */
internal fun episodeChoices(choices: List<MediaChoice>): List<EpisodeChoice> =
    choices.mapNotNull { choice ->
        val name = parseReleaseName(File(choice.path).name)
        name.episode?.let { episode ->
            episodeOrder(name.season, episode) to
                EpisodeChoice(episodeLabel(name.season, episode), choice)
        }
    }.sortedBy { it.first }.map { it.second }

/** Asks which episode of a season to stream. */
@Composable
internal fun EpisodePicker(
    title: String,
    id: String,
    episodes: List<EpisodeChoice>,
    resume: ResumeStore,
    onPick: (MediaChoice) -> Unit,
    onBack: () -> Unit,
) {
    val watched by resume.watched.collectAsStateWithLifecycle()
    val positions by resume.entries.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding(),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = str(R.string.back),
                    tint = Color.White,
                )
            }
            Column {
                Text(
                    str(R.string.choose_an_episode),
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    title,
                    color = Faded,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
            items(episodes, key = { it.choice.key }) { episode ->
                val path = episode.choice.path
                val position = positions.firstOrNull { it.id == id && it.path == path }
                val seen = path in watched
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusOutline(MaterialTheme.shapes.medium)
                        .clickable { onPick(episode.choice) }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (seen) Icons.Rounded.CheckCircle else Icons.Rounded.PlayArrow,
                        contentDescription = if (seen) str(R.string.watched) else null,
                        tint = Color.White,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            episode.label,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            listOfNotNull(
                                formatBytes(episode.choice.size),
                                position?.let {
                                    str(R.string.percent_watched, (it.fraction * 100).toInt())
                                },
                                File(path).name,
                            ).joinToString(" · "),
                            color = Faded,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

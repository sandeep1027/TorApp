package com.torapp.ui.screens

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.R
import com.torapp.core.media.AiringEpisode
import com.torapp.core.media.episodeLabel
import com.torapp.data.CalendarRepository
import com.torapp.data.ShowLookup
import com.torapp.data.WatchRule
import com.torapp.i18n.str
import com.torapp.ui.components.EmptyState
import com.torapp.ui.components.TMDB_NOTICE
import com.torapp.ui.components.focusOutline
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.StateFlow

private data class Airing(val show: String, val episode: AiringEpisode)

private fun dayTitle(date: String, today: LocalDate): String {
    val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
    return when (day) {
        today -> str(R.string.today)
        today.plusDays(1) -> str(R.string.tomorrow)
        today.minusDays(1) -> str(R.string.yesterday)
        else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
    }
}

/** Recent and coming episodes of the series the user follows. */
@Composable
fun CalendarScreen(
    rules: StateFlow<List<WatchRule>>,
    calendar: CalendarRepository,
    hasKey: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val all by rules.collectAsStateWithLifecycle()
    val titles = remember(all) {
        all.filter { it.seriesKey.isNotBlank() && it.enabled }.map { it.name }.sorted()
    }
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<ShowLookup>?>(null) }
    // Only a press of the button skips what is remembered.
    var refreshed by remember { mutableIntStateOf(attempt) }

    LaunchedEffect(titles, hasKey, attempt) {
        if (!hasKey || titles.isEmpty()) return@LaunchedEffect
        results = null
        val refresh = attempt != refreshed
        refreshed = attempt
        results = calendar.load(titles, refresh)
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
            Text(
                str(R.string.upcoming_episodes),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            if (hasKey && titles.isNotEmpty()) {
                IconButton(onClick = { attempt++ }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = str(R.string.refresh))
                }
            }
        }

        val found = results
        when {
            titles.isEmpty() -> EmptyState(
                icon = Icons.Rounded.CalendarMonth,
                title = str(R.string.no_followed_series),
                body = str(R.string.follow_a_series_to_see_dates),
            )
            !hasKey -> EmptyState(
                icon = Icons.Rounded.CalendarMonth,
                title = str(R.string.tmdb_key_needed),
                body = str(R.string.tmdb_key_needed_for_calendar),
                actionLabel = str(R.string.settings),
                onAction = onOpenSettings,
            )
            found == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> Episodes(found)
        }
    }
}

@Composable
private fun Episodes(results: List<ShowLookup>) {
    val today = LocalDate.now()
    val byDay = remember(results) {
        results.filterIsInstance<ShowLookup.Found>()
            .flatMap { found -> found.schedule.episodes.map { Airing(found.title, it) } }
            .sortedWith(compareBy({ it.episode.airDate }, { it.show }, { it.episode.episode }))
            .groupBy { it.episode.airDate }
    }
    val without = results.mapNotNull { result ->
        when (result) {
            is ShowLookup.Failed -> result.title to str(R.string.could_not_load_dates)
            is ShowLookup.Unknown -> result.title to str(R.string.not_found_on_tmdb)
            is ShowLookup.Found -> if (result.schedule.episodes.isEmpty()) {
                val ended = result.schedule.status == "Ended" ||
                    result.schedule.status == "Canceled"
                result.title to
                    str(if (ended) R.string.series_has_ended else R.string.no_date_announced)
            } else {
                null
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        byDay.forEach { (date, airings) ->
            item(key = date) {
                Text(
                    dayTitle(date, today),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(airings) { airing ->
                CalendarCard(
                    title = airing.show,
                    detail = listOf(
                        episodeLabel(airing.episode.season, airing.episode.episode),
                        airing.episode.name,
                    ).filter { it.isNotBlank() }.joinToString(" · "),
                )
            }
        }
        if (without.isNotEmpty()) {
            item(key = "without") {
                Text(
                    str(R.string.no_dates),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(without) { (title, reason) -> CalendarCard(title, reason) }
        }
        item(key = "notice") {
            Text(
                TMDB_NOTICE,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun CalendarCard(title: String, detail: String) {
    Card(
        // Focusable, so that a remote can move down the list.
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(MaterialTheme.shapes.large)
            .focusable(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

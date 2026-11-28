package com.torapp.ui.screens

import com.torapp.R
import com.torapp.i18n.str
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.data.WatchRule
import com.torapp.ui.WatchlistViewModel
import com.torapp.ui.components.EmptyState
import com.torapp.ui.components.focusOutline
import com.torapp.core.format.formatRelative

@Composable
fun WatchlistScreen(
    viewModel: WatchlistViewModel,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
    onOpenCalendar: () -> Unit,
) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    // A blank rule is a new one; null means the dialog is closed.
    var editing by remember { mutableStateOf<WatchRule?>(null) }

    LaunchedEffect(message) {
        message?.let {
            onNotice(it)
            viewModel.clearMessage()
        }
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
            Column(modifier = Modifier.weight(1f)) {
                Text(str(R.string.watchlist_rss), style = MaterialTheme.typography.headlineMedium)
                Text(
                    str(R.string.automatic_downloads_while_torapp_is_running),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onOpenCalendar) {
                Icon(
                    Icons.Rounded.CalendarMonth,
                    contentDescription = str(R.string.upcoming_episodes),
                )
            }
            IconButton(onClick = { editing = WatchRule(id = "", name = "") }) {
                Icon(Icons.Rounded.Add, contentDescription = str(R.string.add_rule))
            }
        }

        if (rules.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.NotificationsActive,
                title = str(R.string.no_watch_rules),
                body = str(R.string.add_a_search_query_or_an),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(rules, key = { it.id }) { rule ->
                    WatchRuleCard(
                        rule = rule,
                        onToggle = { viewModel.toggle(rule.id, it) },
                        onRun = { viewModel.runNow(rule.id) },
                        onDelete = { viewModel.delete(rule.id) },
                        onEdit = { editing = rule },
                    )
                }
            }
        }
    }

    editing?.let { rule ->
        WatchRuleDialog(
            initial = rule,
            onDismiss = { editing = null },
            onSave = {
                viewModel.save(it)
                editing = null
            },
        )
    }
}

@Composable
private fun WatchRuleCard(
    rule: WatchRule,
    onToggle: (Boolean) -> Unit,
    onRun: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(MaterialTheme.shapes.large),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(rule.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (rule.feedUrl.isNotBlank()) str(R.string.rss, rule.feedUrl) else str(R.string.search_2, rule.query),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
                Switch(checked = rule.enabled, onCheckedChange = onToggle)
            }
            Text(
                listOf(
                    str(R.string.every_min_minimum_seeders, rule.intervalMinutes, rule.minSeeders),
                    rule.lastChecked.takeIf { it > 0 }?.let {
                        str(R.string.checked, formatRelative(it / 1000, System.currentTimeMillis() / 1000))
                    } ?: str(R.string.never_checked),
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val filters = listOf(
                str(R.string.quality) to rule.quality,
                str(R.string.must_include) to rule.includeWords,
                str(R.string.exclude) to rule.excludeWords,
            ).filter { it.second.isNotBlank() }
            if (filters.isNotEmpty()) {
                Text(
                    filters.joinToString(" · ") { "${it.first}: ${it.second}" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRun) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(str(R.string.run_now))
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = str(R.string.edit_rule))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = str(R.string.delete_rule))
                }
            }
        }
    }
}

@Composable
private fun WatchRuleDialog(
    initial: WatchRule,
    onDismiss: () -> Unit,
    onSave: (WatchRule) -> Unit,
) {
    val isNew = initial.id.isBlank()
    var name by remember { mutableStateOf(initial.name) }
    var query by remember { mutableStateOf(initial.query) }
    var feed by remember { mutableStateOf(initial.feedUrl) }
    var quality by remember { mutableStateOf(initial.quality) }
    var include by remember { mutableStateOf(initial.includeWords) }
    var exclude by remember { mutableStateOf(initial.excludeWords) }
    var minSeeders by remember { mutableStateOf(initial.minSeeders.toString()) }
    var interval by remember { mutableStateOf(initial.intervalMinutes.toString()) }
    val valid = query.isNotBlank() || feed.isNotBlank()

    @Composable
    fun field(value: String, label: String, onChange: (String) -> Unit) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) str(R.string.new_watch_rule) else str(R.string.edit_watch_rule)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                field(name, str(R.string.name_optional)) { name = it }
                field(query, str(R.string.search_query)) { query = it }
                field(feed, str(R.string.or_rss_feed_url)) { feed = it }
                field(quality, str(R.string.quality_any_of_e_g_1080p)) { quality = it }
                field(include, str(R.string.title_must_include)) { include = it }
                field(exclude, str(R.string.exclude_words_e_g_cam_ts)) { exclude = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minSeeders,
                        onValueChange = { minSeeders = it.filter(Char::isDigit).take(5) },
                        label = { Text(str(R.string.min_seeders)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = interval,
                        onValueChange = { interval = it.filter(Char::isDigit).take(4) },
                        label = { Text(str(R.string.minutes)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    str(R.string.rss_feeds_must_contain_magnet_links),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    onSave(
                        initial.copy(
                            name = name,
                            query = query,
                            feedUrl = feed,
                            quality = quality.trim(),
                            includeWords = include.trim(),
                            excludeWords = exclude.trim(),
                            minSeeders = minSeeders.toIntOrNull() ?: 1,
                            intervalMinutes = interval.toIntOrNull() ?: 60,
                        ),
                    )
                },
            ) { Text(if (isNew) str(R.string.add) else str(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } },
    )
}

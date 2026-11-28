package com.torapp.ui.screens

import com.torapp.core.search.BrowseSite
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import com.torapp.core.search.bestMatch
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import com.torapp.data.DownloadStatus
import com.torapp.core.model.isWatchable
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.rounded.PlayArrow
import com.torapp.R
import com.torapp.i18n.str
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import com.torapp.core.media.episodeLabel
import com.torapp.core.media.parseReleaseName
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.data.DebridRepository
import com.torapp.ui.SearchUiState
import com.torapp.ui.SearchViewModel
import com.torapp.ui.QualityFilter
import com.torapp.ui.SourceStatus
import com.torapp.ui.components.DebridActionDialog
import com.torapp.ui.components.Dot
import com.torapp.ui.components.EmptyState
import com.torapp.ui.components.focusOutline
import com.torapp.ui.components.PageHeader
import com.torapp.ui.components.MediaInfoPanel
import com.torapp.ui.components.rememberMediaInfo
import com.torapp.ui.components.SourceTag
import com.torapp.ui.components.StatPill
import com.torapp.ui.components.sourceColor
import com.torapp.ui.components.sourceShortLabel
import com.torapp.ui.components.sourceTag
import com.torapp.core.format.cleanText
import com.torapp.core.format.formatBytes
import com.torapp.core.format.formatCount
import com.torapp.core.format.formatRelative
import com.torapp.core.format.stripControl
import com.torapp.core.format.truncate
import com.torapp.core.debrid.DebridResolution
import com.torapp.core.model.SearchCategory
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult
import com.torapp.core.search.sortLabel

private val Good = Color(0xFF86D6A2)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    debrid: DebridRepository,
    debridEnabled: Boolean,
    onNotice: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onDebridStream: (DebridResolution) -> Unit,
    onDebridDownload: (List<DebridResolution>, String) -> Unit,
    onOpenSettings: () -> Unit,
    onImportTorrent: (Uri) -> Unit,
    onChooseFiles: (TorrentResult) -> Unit,
    onFollow: (TorrentResult) -> Unit,
    /** Open the player for a film or series that has just been started. */
    onStream: (String) -> Unit,
    deleteStreamed: Boolean,
    onDeleteStreamedChange: (Boolean) -> Unit,
    /** Search a site in the in-app browser. */
    onBrowse: (BrowseSite, String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recent by viewModel.recentSearches.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val library by viewModel.library.collectAsStateWithLifecycle()
    val queuedIds = remember(downloads) { downloads.map { it.id.lowercase() }.toSet() }
    val libraryIds = remember(library) { library.map { it.id.lowercase() }.toSet() }
    val results = remember(state) { viewModel.visibleResults(state) }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val torrentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onImportTorrent)
    }
    var selected by remember { mutableStateOf<TorrentResult?>(null) }
    var debridResult by remember { mutableStateOf<TorrentResult?>(null) }
    var showFilter by remember { mutableStateOf(false) }
    val nowSeconds = remember(state.results) { System.currentTimeMillis() / 1000 }
    val best = remember(results, state.submittedQuery) {
        bestMatch(results, state.submittedQuery)
    }
    val stream: (TorrentResult) -> Unit = { result ->
        val queued = downloads.firstOrNull { it.id.equals(result.infoHash, ignoreCase = true) }
        if (queued?.status == DownloadStatus.SELECTING) {
            // Its files have not been chosen yet.
            onOpenDownloads()
        } else {
            viewModel.startForStreaming(result)
            onStream(queued?.id ?: result.infoHash)
        }
    }

    LaunchedEffect(Unit) { viewModel.ensureInitialSearch() }

    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val pasteMagnet = {
        val text = clipboard?.primaryClip?.getItemAt(0)
            ?.coerceToText(context)?.toString().orEmpty()
        val match = Regex("magnet:\\?xt=urn:btih:[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
            .find(text)?.value
        val value = match ?: text.trim()
        if (value.isNotEmpty() && viewModel.addMagnet(value)) {
            onNotice(str(R.string.added_magnet))
        } else {
            onNotice(str(R.string.no_magnet_or_info_hash_on))
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            Color.Transparent,
                        ),
                    ),
                ),
        ) {
            Column {
                PageHeader(
                    title = "TorApp",
                    subtitle = str(R.string.curated_torrents_on_your_device),
                    actions = {
                        IconButton(
                            onClick = {
                                torrentPicker.launch(
                                    arrayOf("application/x-bittorrent", "application/octet-stream"),
                                )
                            },
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = str(R.string.import_torrent_file))
                        }
                        IconButton(onClick = pasteMagnet) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = str(R.string.paste_magnet))
                        }
                        IconButton(onClick = viewModel::refresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = str(R.string.refresh))
                        }
                    },
                )

                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    placeholder = { Text(str(R.string.search_movies_shows_games)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = str(R.string.clear))
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboard?.hide()
                            viewModel.submit()
                        },
                    ),
                )

                // Offered while the box is empty.
                if (state.query.isEmpty() && recent.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(recent, key = { it }) { query ->
                            AssistChip(
                                onClick = {
                                    keyboard?.hide()
                                    viewModel.searchRecent(query)
                                },
                                label = { Text(truncate(query, 24)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.History, null, Modifier.size(18.dp))
                                },
                            )
                        }
                        item(key = "clear-recent") {
                            TextButton(onClick = viewModel::clearRecentSearches) { Text(str(R.string.clear)) }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(SearchCategory.entries.toList(), key = { it.name }) { category ->
                        FilterChip(
                            selected = state.category == category,
                            onClick = { viewModel.setCategory(category) },
                            label = { Text(category.label()) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        var qualityMenu by remember { mutableStateOf(false) }
                        FilterChip(
                            selected = state.quality != QualityFilter.ANY,
                            onClick = { qualityMenu = true },
                            label = { Text(state.quality.label) },
                            trailingIcon = {
                                Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp))
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                        DropdownMenu(
                            expanded = qualityMenu,
                            onDismissRequest = { qualityMenu = false },
                        ) {
                            QualityFilter.entries.forEach { quality ->
                                DropdownMenuItem(
                                    text = { Text(quality.label) },
                                    onClick = {
                                        viewModel.setQuality(quality)
                                        qualityMenu = false
                                    },
                                )
                            }
                        }
                    }
                    AssistChip(
                        onClick = viewModel::cycleSort,
                        label = { Text(str(R.string.sort, sortLabel(state.sort))) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, null, Modifier.size(18.dp)) },
                    )
                    FilterChip(
                        selected = state.hideDead,
                        onClick = viewModel::toggleHideDead,
                        label = { Text(str(R.string.alive_only)) },
                        leadingIcon = { Icon(Icons.Rounded.Whatshot, null, Modifier.size(18.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                    AssistChip(
                        onClick = { showFilter = true },
                        label = {
                            Text(
                                if (state.textFilter.isBlank()) str(R.string.filter)
                                else str(R.string.filter_2, truncate(state.textFilter, 12)),
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.FilterAlt, null, Modifier.size(18.dp)) },
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        if (state.submittedQuery.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    str(R.string.also_search_on),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BrowseSite.entries.forEach { site ->
                    AssistChip(
                        onClick = { onBrowse(site, state.submittedQuery) },
                        label = { Text(site.label) },
                        trailingIcon = {
                            Icon(
                                Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }
        }

        SearchStatusRow(state = state, resultCount = results.size, onOpenDownloads = onOpenDownloads)

        when {
            state.loading && results.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(strokeWidth = 3.dp)
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = if (state.submittedQuery.isBlank()) {
                                str(R.string.loading_the_latest_releases)
                            } else {
                                str(R.string.searching_sources, state.done, state.total)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // There are results, but the filters hide all of them.
            results.isEmpty() && state.results.isNotEmpty() -> {
                EmptyState(
                    icon = Icons.Rounded.SearchOff,
                    title = str(R.string.nothing_matches_your_filters),
                    body = str(R.string.results_hidden_by_the_category_quality, state.results.size),
                    actionLabel = str(R.string.clear_filters),
                    onAction = {
                        viewModel.setCategory(SearchCategory.ALL)
                        viewModel.setQuality(QualityFilter.ANY)
                        viewModel.setTextFilter("")
                        if (state.hideDead) viewModel.toggleHideDead()
                    },
                )
            }

            results.isEmpty() -> {
                val errors = state.perSource.count { it.value.error != null }
                EmptyState(
                    icon = Icons.Rounded.SearchOff,
                    title = if (state.submittedQuery.isBlank()) str(R.string.nothing_new_right_now) else str(R.string.no_matches),
                    body = listOfNotNull(
                        if (state.submittedQuery.isBlank()) {
                            str(R.string.the_curated_sources_answered_but_nothing)
                        } else {
                            str(R.string.no_results_for, truncate(state.submittedQuery, 32))
                        },
                        if (errors > 0) str(R.string.sources_offline, errors) else null,
                    ).joinToString(" "),
                    actionLabel = str(R.string.try_again),
                    onAction = viewModel::refresh,
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (best != null) {
                        item(key = "best-match") {
                            BestMatchCard(best) { selected = best }
                        }
                    }
                    items(results, key = { it.infoHash }) { result ->
                        val hash = result.infoHash.lowercase()
                        ResultCard(
                            result = result,
                            added = when (hash) {
                                in queuedIds -> str(R.string.in_downloads)
                                in libraryIds -> str(R.string.in_library)
                                else -> null
                            },
                            canDownload = hash !in queuedIds,
                            nowSeconds = nowSeconds,
                            onClick = { selected = result },
                            onDownload = {
                                viewModel.addDownload(result)
                                onNotice(str(R.string.added, truncate(cleanText(result.name), 40)))
                            },
                            onStream = if (result.isWatchable) {
                                { stream(result) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }

    selected?.let { result ->
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            ResultDetail(
                result = result,
                nowSeconds = nowSeconds,
                onDownload = {
                    viewModel.addDownload(result)
                    selected = null
                    onNotice(str(R.string.added, truncate(cleanText(result.name), 40)))
                },
                onStream = if (result.isWatchable) {
                    {
                        selected = null
                        stream(result)
                    }
                } else {
                    null
                },
                onChooseFiles = {
                    onChooseFiles(result)
                    selected = null
                },
                onCopy = {
                    copyText(context, result.magnet)
                    onNotice(str(R.string.magnet_copied))
                },
                onDebrid = { debridResult = result },
                debridEnabled = debridEnabled,
                onFollow = {
                    onFollow(result)
                    selected = null
                },
                deleteStreamed = deleteStreamed,
                onDeleteStreamedChange = onDeleteStreamedChange,
            )
        }
    }

    debridResult?.let { result ->
        DebridActionDialog(
            title = cleanText(result.name),
            magnet = result.magnet,
            debrid = debrid,
            onDismiss = { debridResult = null },
            onStream = { resolution ->
                debridResult = null
                selected = null
                onDebridStream(resolution)
            },
            onDownload = { resolutions ->
                val magnet = result.magnet
                debridResult = null
                selected = null
                onDebridDownload(resolutions, magnet)
            },
            onOpenSettings = {
                debridResult = null
                selected = null
                onOpenSettings()
            },
        )
    }

    if (showFilter) {
        AlertDialog(
            onDismissRequest = { showFilter = false },
            title = { Text(str(R.string.filter_results)) },
            text = {
                OutlinedTextField(
                    value = state.textFilter,
                    onValueChange = viewModel::setTextFilter,
                    placeholder = { Text(str(R.string.words_in_the_title)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { showFilter = false }) { Text(str(R.string.done)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.setTextFilter("")
                        showFilter = false
                    },
                ) { Text(str(R.string.clear)) }
            },
        )
    }
}

@Composable
private fun SearchStatusRow(
    state: SearchUiState,
    resultCount: Int,
    onOpenDownloads: () -> Unit,
) {
    val errors = state.perSource.count { it.value.error != null }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.loading) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(
                text = str(R.string.searching_2, state.done, state.total),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = listOfNotNull(
                    str(R.string.results, resultCount),
                    if (errors > 0) str(R.string.sources_offline, errors) else null,
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.weight(1f))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(state.perSource.entries.toList(), key = { it.key.key }) { (id, status) ->
                SourceStatusChip(id, status)
            }
        }
    }
}

@Composable
private fun SourceStatusChip(id: SourceId, status: SourceStatus) {
    val color = when {
        status.loading -> MaterialTheme.colorScheme.tertiary
        status.error != null -> MaterialTheme.colorScheme.error
        else -> Good
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = CircleShape,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Dot(color = color, size = 6)
            Text(
                text = sourceShortLabel(id),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ResultCard(
    result: TorrentResult,
    added: String?,
    canDownload: Boolean,
    nowSeconds: Long,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    /** Null for anything that is not a film or series. */
    onStream: (() -> Unit)?,
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(MaterialTheme.shapes.large),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SourceTag(result.source)
                    val relative = formatRelative(result.added, nowSeconds)
                    if (relative.isNotEmpty()) {
                        Text(
                            text = relative,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (added != null) {
                        Text(
                            text = added,
                            style = MaterialTheme.typography.labelSmall,
                            color = Good,
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    text = cleanText(result.name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (result.sizeBytes > 0) {
                        StatPill(Icons.Rounded.Storage, formatBytes(result.sizeBytes))
                    }
                    StatPill(
                        icon = Icons.Rounded.People,
                        text = "${formatCount(result.seeders)}:${formatCount(result.leechers)}",
                        tint = if (result.seeders > 0) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    result.numFiles?.let {
                        StatPill(Icons.AutoMirrored.Rounded.InsertDriveFile, it.toString())
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onStream != null) {
                    FilledIconButton(onClick = onStream, modifier = Modifier.size(44.dp)) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = str(R.string.stream_action),
                        )
                    }
                }
                FilledIconButton(
                    // Streaming is the main action where it is offered.
                    colors = if (onStream != null) {
                        IconButtonDefaults.filledTonalIconButtonColors()
                    } else {
                        IconButtonDefaults.filledIconButtonColors()
                    },
                    onClick = onDownload,
                    enabled = canDownload,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        if (added != null) Icons.Rounded.Check else Icons.Rounded.Download,
                        contentDescription = added ?: str(R.string.download),
                    )
                }
            }
        }
    }
}

/** The release most likely wanted; opens its details to confirm. */
@Composable
private fun BestMatchCard(result: TorrentResult, onClick: () -> Unit) {
    val resolution = remember(result.name) { parseReleaseName(result.name).resolution }
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .focusOutline(MaterialTheme.shapes.large),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                str(R.string.best_match),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                cleanText(result.name),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    resolution,
                    formatBytes(result.sizeBytes).takeIf { result.sizeBytes > 0 },
                    str(
                        R.string.seeders_leechers,
                        formatCount(result.seeders),
                        formatCount(result.leechers),
                    ),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun ResultDetail(
    result: TorrentResult,
    nowSeconds: Long,
    onDownload: () -> Unit,
    /** Null for anything that is not a film or series. */
    onStream: (() -> Unit)?,
    onChooseFiles: () -> Unit,
    onCopy: () -> Unit,
    onDebrid: () -> Unit,
    debridEnabled: Boolean,
    onFollow: () -> Unit,
    deleteStreamed: Boolean,
    onDeleteStreamedChange: (Boolean) -> Unit,
) {
    val release = remember(result.name) { parseReleaseName(result.name) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SourceTag(result.source)
            Text(
                text = formatRelative(result.added, nowSeconds),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = cleanText(result.name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (result.sizeBytes > 0) {
                StatPill(Icons.Rounded.Storage, formatBytes(result.sizeBytes))
            }
            StatPill(
                Icons.Rounded.People,
                str(R.string.seeders_leechers, formatCount(result.seeders), formatCount(result.leechers)),
                tint = if (result.seeders > 0) Good else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            result.numFiles?.let { StatPill(Icons.AutoMirrored.Rounded.InsertDriveFile, str(R.string.files_2, it)) }
        }
        rememberMediaInfo(result.name)?.let { MediaInfoPanel(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = str(R.string.info_hash),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stripControl(result.infoHash),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = str(R.string.magnet),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stripControl(result.magnet),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onStream != null) {
                Button(onClick = onStream, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.stream_action))
                }
                FilledTonalButton(onClick = onDownload, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.download))
                }
            } else {
                Button(onClick = onDownload, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.download))
                }
            }
        }
        if (onStream != null) {
            Text(
                str(R.string.streaming_also_saves),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = deleteStreamed,
                        role = Role.Switch,
                        onValueChange = onDeleteStreamedChange,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    str(R.string.delete_streamed),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = deleteStreamed, onCheckedChange = null)
            }
        }
        OutlinedButton(onClick = onCopy, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(str(R.string.copy))
        }
        OutlinedButton(
            onClick = onChooseFiles,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(str(R.string.choose_files_before_download))
        }
        if (release.episode != null) {
            OutlinedButton(
                onClick = onFollow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.NotificationsActive, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    str(R.string.download_new_episodes_after) +
                        episodeLabel(release.season, release.episode),
                )
            }
        }
        if (debridEnabled) {
            OutlinedButton(
                onClick = onDebrid,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(str(R.string.debrid_stream_or_download))
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

private fun SearchCategory.label(): String = when (this) {
    SearchCategory.ALL -> str(R.string.all)
    SearchCategory.GAMES -> str(R.string.games)
    SearchCategory.MOVIES -> str(R.string.movies)
    SearchCategory.TV -> "TV"
    SearchCategory.ANIME -> str(R.string.anime)
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("TorApp", text))
}

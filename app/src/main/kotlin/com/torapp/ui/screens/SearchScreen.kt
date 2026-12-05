package com.torapp.ui.screens

import com.torapp.ui.components.searchFieldColors
import com.torapp.data.SpaceWarning
import com.torapp.data.SavedList
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Star
import com.torapp.ui.components.hasTwoPanes
import androidx.compose.runtime.key
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.fillMaxHeight
import com.torapp.ui.components.sortName
import com.torapp.ui.components.relativeTime
import com.torapp.core.search.SORT_CYCLE
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.foundation.clickable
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
import com.torapp.ui.components.SkeletonCard
import com.torapp.ui.components.TickIconButton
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
import com.torapp.core.format.stripControl
import com.torapp.core.format.truncate
import com.torapp.core.debrid.DebridResolution
import com.torapp.core.model.SearchCategory
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult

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
    savedSearches: SavedList,
) {
    val saved by savedSearches.items.collectAsStateWithLifecycle()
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
    val nowSeconds = remember(state.results) { System.currentTimeMillis() / 1000 }
    val best = remember(results, state.submittedQuery) {
        bestMatch(results, state.submittedQuery)
    }
    // A download waiting on the answer to "there is not enough space".
    var tight by remember { mutableStateOf<Pair<SpaceWarning, () -> Unit>?>(null) }
    val ifItFits: (TorrentResult, () -> Unit) -> Unit = { result, action ->
        val warning = viewModel.spaceWarning(result)
        if (warning == null) {
            action()
        } else {
            tight = warning to {
                viewModel.acceptSpaceWarning(result)
                action()
            }
        }
    }
    val startStream: (TorrentResult) -> Unit = { result ->
        val queued = downloads.firstOrNull { it.id.equals(result.infoHash, ignoreCase = true) }
        if (queued?.status == DownloadStatus.SELECTING) {
            // Its files have not been chosen yet.
            onOpenDownloads()
        } else {
            viewModel.startForStreaming(result)
            onStream(queued?.id ?: result.infoHash)
        }
    }
    val stream: (TorrentResult) -> Unit = { result ->
        ifItFits(result) { startStream(result) }
    }
    val download: (TorrentResult) -> Unit = { result ->
        ifItFits(result) {
            viewModel.addDownload(result)
            onNotice(str(R.string.added, truncate(cleanText(result.name), 40)))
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

    var showFilters by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val filtersOn = listOf(
        state.quality != QualityFilter.ANY,
        state.sort != null,
        state.hideDead,
        state.textFilter.isNotBlank(),
    ).count { it }

    val twoPanes = hasTwoPanes()
    // The chosen result, in a sheet or beside the list.
    val details: @Composable (TorrentResult) -> Unit = { result ->
        // A sheet goes once something is done; the pane beside the list stays.
        val close = { if (!twoPanes) selected = null }
        ResultDetail(
            result = result,
            nowSeconds = nowSeconds,
            onDownload = {
                close()
                download(result)
            },
            onStream = if (result.isWatchable) {
                {
                    close()
                    stream(result)
                }
            } else {
                null
            },
            onChooseFiles = {
                onChooseFiles(result)
                close()
            },
            onCopy = {
                copyText(context, result.magnet)
                onNotice(str(R.string.magnet_copied))
            },
            onDebrid = { debridResult = result },
            debridEnabled = debridEnabled,
            onFollow = {
                onFollow(result)
                close()
            },
            deleteStreamed = deleteStreamed,
            onDeleteStreamedChange = onDeleteStreamedChange,
            title = parseReleaseName(result.name).title,
            titleSaved = saved.any {
                it.equals(parseReleaseName(result.name).title.trim(), ignoreCase = true)
            },
            onSaveTitle = { savedSearches.toggle(it) },
        )
    }

    Row(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::setQuery,
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { searchFocused = it.isFocused },
                placeholder = {
                    Text(
                        str(R.string.search_movies_shows_games),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        Row {
                            val kept = saved.any { it.equals(state.query.trim(), ignoreCase = true) }
                            IconButton(onClick = {
                                savedSearches.toggle(state.query)
                                onNotice(
                                    str(
                                        if (kept) {
                                            R.string.search_removed
                                        } else {
                                            R.string.search_saved
                                        },
                                    ),
                                )
                            }) {
                                Icon(
                                    if (kept) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = str(
                                        if (kept) {
                                            R.string.remove_saved_search
                                        } else {
                                            R.string.save_search
                                        },
                                    ),
                                )
                            }
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = str(R.string.clear))
                            }
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                colors = searchFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboard?.hide()
                        viewModel.submit()
                    },
                ),
            )
            Box {
                var more by remember { mutableStateOf(false) }
                IconButton(onClick = { more = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.more))
                }
                DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                    DropdownMenuItem(
                        text = { Text(str(R.string.refresh)) },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                        onClick = { more = false; viewModel.refresh() },
                    )
                    DropdownMenuItem(
                        text = { Text(str(R.string.paste_magnet)) },
                        leadingIcon = { Icon(Icons.Rounded.ContentPaste, null) },
                        onClick = { more = false; pasteMagnet() },
                    )
                    DropdownMenuItem(
                        text = { Text(str(R.string.import_torrent_file)) },
                        leadingIcon = { Icon(Icons.Rounded.FileOpen, null) },
                        onClick = {
                            more = false
                            torrentPicker.launch(
                                arrayOf("application/x-bittorrent", "application/octet-stream"),
                            )
                        },
                    )
                    if (state.submittedQuery.isNotBlank()) {
                        BrowseSite.entries.forEach { site ->
                            DropdownMenuItem(
                                text = { Text(str(R.string.search_on, site.label)) },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null)
                                },
                                onClick = {
                                    more = false
                                    onBrowse(site, state.submittedQuery)
                                },
                            )
                        }
                    }
                }
            }
        }

        // Saved searches, and earlier ones while there is nothing else to show.
        val earlier = if (searchFocused || state.submittedQuery.isBlank()) {
            recent.filterNot { query -> saved.any { it.equals(query, ignoreCase = true) } }
        } else {
            emptyList()
        }
        if (state.query.isEmpty() && (saved.isNotEmpty() || earlier.isNotEmpty())) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(saved, key = { "saved-$it" }) { query ->
                    AssistChip(
                        onClick = {
                            keyboard?.hide()
                            viewModel.searchRecent(query)
                        },
                        label = { Text(truncate(query, 24)) },
                        leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(20.dp)) },
                    )
                }
                items(earlier, key = { it }) { query ->
                    AssistChip(
                        onClick = {
                            keyboard?.hide()
                            viewModel.searchRecent(query)
                        },
                        label = { Text(truncate(query, 24)) },
                        leadingIcon = { Icon(Icons.Rounded.History, null, Modifier.size(20.dp)) },
                    )
                }
                if (earlier.isNotEmpty()) {
                    item(key = "clear-recent") {
                        TextButton(onClick = viewModel::clearRecentSearches) {
                            Text(str(R.string.clear))
                        }
                    }
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "filters") {
                FilterChip(
                    selected = filtersOn > 0,
                    onClick = { showFilters = true },
                    label = {
                        Text(
                            if (filtersOn == 0) {
                                str(R.string.filters)
                            } else {
                                str(R.string.filters_count, filtersOn)
                            },
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(20.dp)) },
                )
            }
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

        SearchStatusRow(state = state, resultCount = results.size, onOpenDownloads = onOpenDownloads)

        when {
            state.loading && results.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (state.submittedQuery.isBlank()) {
                            str(R.string.loading_the_latest_releases)
                        } else {
                            str(R.string.searching_sources, state.done, state.total)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    repeat(4) { SkeletonCard() }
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
                if (state.submittedQuery.isNotBlank()) {
                    SiteLinks(state.submittedQuery, onBrowse)
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (best != null) {
                        item(key = "best-match") {
                            BestMatchCard(best) { selected = best }
                        }
                    }
                    val footer = state.submittedQuery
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
                            onDownload = { download(result) },
                            onStream = if (result.isWatchable) {
                                { stream(result) }
                            } else {
                                null
                            },
                        )
                    }
                    if (footer.isNotBlank()) {
                        item(key = "other-sites") { SiteLinks(footer, onBrowse) }
                    }
                }
            }
        }
    }

    if (twoPanes) {
        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(Modifier.weight(1f).fillMaxHeight().padding(top = 16.dp)) {
            // Only while it is still among the results on the left.
            val shown = selected?.takeIf { chosen -> results.any { it.infoHash == chosen.infoHash } }
            if (shown == null) {
                EmptyState(
                    icon = Icons.Rounded.Search,
                    title = str(R.string.details),
                    body = str(R.string.choose_a_result),
                )
            } else {
                key(shown.infoHash) { details(shown) }
            }
        }
    }
    }

    selected?.takeUnless { twoPanes }?.let { result ->
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            details(result)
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

    tight?.let { (warning, goAhead) ->
        AlertDialog(
            onDismissRequest = { tight = null },
            title = { Text(str(R.string.not_enough_space)) },
            text = {
                Text(
                    str(
                        R.string.not_enough_space_body,
                        formatBytes(warning.neededBytes),
                        formatBytes(warning.freeBytes),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    tight = null
                    goAhead()
                }) { Text(str(R.string.continue_anyway)) }
            },
            dismissButton = {
                TextButton(onClick = { tight = null }) { Text(str(R.string.cancel)) }
            },
        )
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            FiltersSheet(viewModel, state) { showFilters = false }
        }
    }
}

/** Searches the sites that are browsed rather than searched by the app. */
@Composable
private fun SiteLinks(query: String, onBrowse: (BrowseSite, String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        BrowseSite.entries.forEach { site ->
            AssistChip(
                onClick = { onBrowse(site, query) },
                label = { Text(str(R.string.search_on, site.label)) },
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

@Composable
private fun FiltersSheet(viewModel: SearchViewModel, state: SearchUiState, onDone: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(str(R.string.quality), style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QualityFilter.entries.forEach { quality ->
                FilterChip(
                    selected = state.quality == quality,
                    onClick = { viewModel.setQuality(quality) },
                    label = { Text(quality.label) },
                )
            }
        }
        Text(str(R.string.sort_by), style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SORT_CYCLE.forEach { sort ->
                FilterChip(
                    selected = state.sort == sort,
                    onClick = { viewModel.setSort(sort) },
                    label = { Text(sortName(sort)) },
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = state.hideDead,
                    role = Role.Switch,
                    onValueChange = { viewModel.toggleHideDead() },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(str(R.string.alive_only), modifier = Modifier.weight(1f))
            Switch(checked = state.hideDead, onCheckedChange = null)
        }
        OutlinedTextField(
            value = state.textFilter,
            onValueChange = viewModel::setTextFilter,
            label = { Text(str(R.string.words_in_the_title)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onDone) { Text(str(R.string.done)) }
            TextButton(onClick = {
                viewModel.setQuality(QualityFilter.ANY)
                viewModel.setSort(null)
                viewModel.setTextFilter("")
                if (state.hideDead) viewModel.toggleHideDead()
            }) { Text(str(R.string.clear_filters)) }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun SearchStatusRow(
    state: SearchUiState,
    resultCount: Int,
    onOpenDownloads: () -> Unit,
) {
    val errors = state.perSource.count { it.value.error != null }
    var showSources by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showSources = !showSources }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.loading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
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
        if (state.loading || showSources) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.perSource.entries.toList(), key = { it.key.key }) { (id, status) ->
                    SourceStatusChip(id, status)
                }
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
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                    val relative = relativeTime(result.added, nowSeconds)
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
                Spacer(Modifier.height(8.dp))
                Text(
                    text = cleanText(result.name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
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
                    TickIconButton(onClick = onStream, modifier = Modifier.size(44.dp)) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = str(R.string.stream_action),
                        )
                    }
                }
                TickIconButton(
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
    /** The film or series this release is of, to search for again later. */
    title: String,
    titleSaved: Boolean,
    onSaveTitle: (String) -> Unit,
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
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SourceTag(result.source)
            Text(
                text = relativeTime(result.added, nowSeconds),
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
        if (title.isNotBlank()) {
            AssistChip(
                onClick = { onSaveTitle(title) },
                label = {
                    Text(
                        str(
                            if (titleSaved) R.string.saved_title else R.string.save_title,
                            truncate(title, 28),
                        ),
                    )
                },
                leadingIcon = {
                    Icon(
                        if (titleSaved) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        null,
                        Modifier.size(20.dp),
                    )
                },
            )
        }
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
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (onStream != null) {
                Button(onClick = onStream, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.stream_action))
                }
                FilledTonalButton(onClick = onDownload, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(str(R.string.download))
                }
            } else {
                Button(onClick = onDownload, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(20.dp))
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
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(str(R.string.copy))
        }
        OutlinedButton(
            onClick = onChooseFiles,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(str(R.string.choose_files_before_download))
        }
        if (release.episode != null) {
            OutlinedButton(
                onClick = onFollow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.NotificationsActive, null, modifier = Modifier.size(20.dp))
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
                Icon(Icons.Rounded.Cloud, contentDescription = null, modifier = Modifier.size(20.dp))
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
    clipboard.setPrimaryClip(ClipData.newPlainText("TorPlayer", text))
}

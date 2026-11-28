package com.torapp.ui.screens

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

    LaunchedEffect(Unit) { viewModel.ensureInitialSearch() }

    val clipboard = context.getSystemService(ClipboardManager::class.java)
    val pasteMagnet = {
        val text = clipboard?.primaryClip?.getItemAt(0)
            ?.coerceToText(context)?.toString().orEmpty()
        val match = Regex("magnet:\\?xt=urn:btih:[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
            .find(text)?.value
        val value = match ?: text.trim()
        if (value.isNotEmpty() && viewModel.addMagnet(value)) {
            onNotice("Added magnet")
        } else {
            onNotice("No magnet or info hash on the clipboard")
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
                    subtitle = "Curated torrents, on your device",
                    actions = {
                        IconButton(
                            onClick = {
                                torrentPicker.launch(
                                    arrayOf("application/x-bittorrent", "application/octet-stream"),
                                )
                            },
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = "Import .torrent file")
                        }
                        IconButton(onClick = pasteMagnet) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste magnet")
                        }
                        IconButton(onClick = viewModel::refresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
                        }
                    },
                )

                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    placeholder = { Text("Search movies, shows, games…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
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
                            TextButton(onClick = viewModel::clearRecentSearches) { Text("Clear") }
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
                        label = { Text("Sort: ${sortLabel(state.sort)}") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, null, Modifier.size(18.dp)) },
                    )
                    FilterChip(
                        selected = state.hideDead,
                        onClick = viewModel::toggleHideDead,
                        label = { Text("Alive only") },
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
                                if (state.textFilter.isBlank()) "Filter"
                                else "Filter: ${truncate(state.textFilter, 12)}",
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.FilterAlt, null, Modifier.size(18.dp)) },
                    )
                }
                Spacer(Modifier.height(10.dp))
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
                                "Loading the latest releases…"
                            } else {
                                "Searching ${state.done}/${state.total} sources…"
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
                    title = "Nothing matches your filters",
                    body = "${state.results.size} results are hidden by the category, " +
                        "quality or text filter.",
                    actionLabel = "Clear filters",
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
                    title = if (state.submittedQuery.isBlank()) "Nothing new right now" else "No matches",
                    body = buildString {
                        if (state.submittedQuery.isBlank()) {
                            append("The curated sources answered, but nothing came back.")
                        } else {
                            append("No results for \"")
                            append(truncate(state.submittedQuery, 32))
                            append("\".")
                        }
                        if (errors > 0) {
                            append(" ")
                            append(errors)
                            append(if (errors == 1) " source is" else " sources are")
                            append(" offline.")
                        }
                    },
                    actionLabel = "Try again",
                    onAction = viewModel::refresh,
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(results, key = { it.infoHash }) { result ->
                        val hash = result.infoHash.lowercase()
                        ResultCard(
                            result = result,
                            added = when (hash) {
                                in queuedIds -> "In downloads"
                                in libraryIds -> "In library"
                                else -> null
                            },
                            canDownload = hash !in queuedIds,
                            nowSeconds = nowSeconds,
                            onClick = { selected = result },
                            onDownload = {
                                viewModel.addDownload(result)
                                onNotice("Added: ${truncate(cleanText(result.name), 40)}")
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
                    onNotice("Added: ${truncate(cleanText(result.name), 40)}")
                },
                onChooseFiles = {
                    onChooseFiles(result)
                    selected = null
                },
                onCopy = {
                    copyText(context, result.magnet)
                    onNotice("Magnet copied")
                },
                onDebrid = { debridResult = result },
                debridEnabled = debridEnabled,
                onFollow = {
                    onFollow(result)
                    selected = null
                },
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
            title = { Text("Filter results") },
            text = {
                OutlinedTextField(
                    value = state.textFilter,
                    onValueChange = viewModel::setTextFilter,
                    placeholder = { Text("Words in the title") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = { showFilter = false }) { Text("Done") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        viewModel.setTextFilter("")
                        showFilter = false
                    },
                ) { Text("Clear") }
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
                text = "Searching ${state.done}/${state.total}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = "$resultCount result${if (resultCount == 1) "" else "s"}" +
                    if (errors > 0) " · $errors down" else "",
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
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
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
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FilledIconButton(
                    onClick = onDownload,
                    enabled = canDownload,
                    modifier = Modifier.size(44.dp),
                ) {
                    Icon(
                        if (added != null) Icons.Rounded.Check else Icons.Rounded.Download,
                        contentDescription = added ?: "Download",
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultDetail(
    result: TorrentResult,
    nowSeconds: Long,
    onDownload: () -> Unit,
    onChooseFiles: () -> Unit,
    onCopy: () -> Unit,
    onDebrid: () -> Unit,
    debridEnabled: Boolean,
    onFollow: () -> Unit,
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
                "${formatCount(result.seeders)} seeders · ${formatCount(result.leechers)} leechers",
                tint = if (result.seeders > 0) Good else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            result.numFiles?.let { StatPill(Icons.AutoMirrored.Rounded.InsertDriveFile, "$it files") }
        }
        rememberMediaInfo(result.name)?.let { MediaInfoPanel(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Info hash",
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
            text = "Magnet",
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
            Button(onClick = onDownload, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Download")
            }
            OutlinedButton(onClick = onCopy) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Copy")
            }
        }
        OutlinedButton(
            onClick = onChooseFiles,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Choose files before download")
        }
        if (release.episode != null) {
            OutlinedButton(
                onClick = onFollow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.NotificationsActive, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(
                    "Download new episodes after " +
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
                Text("Debrid: stream or download")
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

private fun SearchCategory.label(): String = when (this) {
    SearchCategory.ALL -> "All"
    SearchCategory.GAMES -> "Games"
    SearchCategory.MOVIES -> "Movies"
    SearchCategory.TV -> "TV"
    SearchCategory.ANIME -> "Anime"
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("TorApp", text))
}

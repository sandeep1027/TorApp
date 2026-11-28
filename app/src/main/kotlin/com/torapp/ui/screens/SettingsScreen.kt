package com.torapp.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.saveable.rememberSaveable
import com.torapp.ui.components.TMDB_NOTICE
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.BuildConfig
import com.torapp.core.debrid.DebridProvider
import com.torapp.core.format.formatBytes
import com.torapp.data.DebridRepository
import com.torapp.data.PlayerPreference
import com.torapp.data.ThemeMode
import com.torapp.data.label
import com.torapp.stream.ExternalPlayer
import com.torapp.ui.SettingsViewModel
import com.torapp.ui.components.PageHeader
import com.torapp.ui.components.SectionCard
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    debrid: DebridRepository,
    onNotice: (String) -> Unit,
    onOpenWatchlist: () -> Unit,
    /** The flag says whether to include API keys and tokens. */
    onExportBackup: (Uri, Boolean) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onCleanupHistory: (Int) -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val installedPlayers = remember(context) { ExternalPlayer.installed(context) }
    var includeSecrets by rememberSaveable { mutableStateOf(false) }
    val backupExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { onExportBackup(it, includeSecrets) } }
    val backupImport = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportBackup) }
    var storageUsed by remember { mutableStateOf(0L) }
    var storageFree by remember { mutableStateOf(0L) }
    var cleanupDays by remember(settings.cleanupAfterDays) {
        mutableStateOf(settings.cleanupAfterDays.takeIf { it > 0 }?.toString().orEmpty())
    }
    LaunchedEffect(settings.downloadDir) {
        withContext(Dispatchers.IO) {
            val dir = java.io.File(settings.downloadDir)
            storageUsed = if (dir.exists()) {
                dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            } else {
                0L
            }
            storageFree = runCatching {
                android.os.StatFs(dir.absolutePath).availableBytes
            }.getOrDefault(0L)
        }
    }
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.setExportTree(uri.toString())
            onNotice("Export folder selected")
        }
    }
    var trackerText by remember(settings.trackers) {
        mutableStateOf(settings.trackers.joinToString(", "))
    }
    var torboxToken by remember(settings.torboxToken) {
        mutableStateOf(settings.torboxToken)
    }
    var realDebridToken by remember(settings.realDebridToken) {
        mutableStateOf(settings.realDebridToken)
    }
    var subtitleApiKey by remember(settings.subtitleApiKey) {
        mutableStateOf(settings.subtitleApiKey)
    }
    var tmdbKey by remember(settings.tmdbKey) {
        mutableStateOf(settings.tmdbKey)
    }
    var downloadLimit by remember(settings.downloadLimitKbps) {
        mutableStateOf(settings.downloadLimitKbps.takeIf { it > 0 }?.toString().orEmpty())
    }
    var uploadLimit by remember(settings.uploadLimitKbps) {
        mutableStateOf(settings.uploadLimitKbps.takeIf { it > 0 }?.toString().orEmpty())
    }
    var seedRatio by remember {
        mutableStateOf(settings.seedRatioLimit.takeIf { it > 0f }?.toString().orEmpty())
    }
    // Rewrite the field only when the saved value differs from what is typed
    // (backup import, clamping). Otherwise "1" becomes "1.0" mid-typing.
    LaunchedEffect(settings.seedRatioLimit) {
        if ((seedRatio.toFloatOrNull() ?: 0f) != settings.seedRatioLimit) {
            seedRatio = settings.seedRatioLimit.takeIf { it > 0f }?.toString().orEmpty()
        }
    }
    var seedTime by remember(settings.seedTimeLimitMinutes) {
        mutableStateOf(settings.seedTimeLimitMinutes.takeIf { it > 0 }?.toString().orEmpty())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 0.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            PageHeader(
                title = "Settings",
                subtitle = "Tune the client and where files land",
            )
        }

        item {
            SectionCard("Appearance") {
                Text(
                    text = "Theme",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.theme == mode,
                            onClick = { viewModel.setTheme(mode) },
                            label = { Text(mode.label()) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }
        }

        item {
            SectionCard("Player") {
                Text(
                    text = "Preferred player",
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.playerPreference == PlayerPreference.BUILT_IN,
                        onClick = {
                            viewModel.setPlayerPreference(PlayerPreference.BUILT_IN)
                        },
                        label = { Text("Built-in") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                    FilterChip(
                        selected = settings.playerPreference == PlayerPreference.EXTERNAL,
                        onClick = {
                            viewModel.setPlayerPreference(PlayerPreference.EXTERNAL)
                        },
                        label = { Text("External player") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
                if (settings.playerPreference == PlayerPreference.BUILT_IN) {
                    Text(
                        text = "Media3 plays completed files and progressive in-progress streams. " +
                            "Subtitles, tracks, gestures, speed and PiP are built in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "Choose an installed player for completed files. " +
                            "In-progress downloads always use the built-in player.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = settings.externalPlayerPackage.isBlank(),
                            onClick = { viewModel.setExternalPlayer("") },
                            label = { Text("Ask every time") },
                        )
                        installedPlayers.forEach { player ->
                            FilterChip(
                                selected = settings.externalPlayerPackage == player.packageName,
                                onClick = { viewModel.setExternalPlayer(player.packageName) },
                                label = { Text(player.label) },
                            )
                        }
                    }
                    if (installedPlayers.isEmpty()) {
                        Text(
                            text = "No external video players found. Install one from your app store, " +
                                "or switch to Built-in.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            SectionCard("Debrid") {
                Text(
                    text = "Optional provider support. Off by default; TorApp makes no " +
                        "TorBox or Real-Debrid calls until you enable it and use the " +
                        "Debrid action from a search result.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SettingSwitch(
                    title = "Enable Debrid",
                    subtitle = "Show the Debrid action and allow provider API calls.",
                    checked = settings.debridEnabled,
                    onChange = viewModel::setDebridEnabled,
                )
                if (settings.debridEnabled) {
                    SettingSwitch(
                        title = "Cached-only",
                        subtitle = "Reject torrents that the provider has not already cached.",
                        checked = settings.debridCachedOnly,
                        onChange = viewModel::setDebridCachedOnly,
                    )
                    OutlinedTextField(
                        value = torboxToken,
                        onValueChange = { torboxToken = it },
                        label = { Text("TorBox API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = realDebridToken,
                        onValueChange = { realDebridToken = it },
                        label = { Text("Real-Debrid API token") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.setTorboxToken(torboxToken)
                                viewModel.setRealDebridToken(realDebridToken)
                                onNotice("Debrid tokens saved")
                            },
                        ) { Text("Save tokens") }
                        TextButton(
                            onClick = {
                                torboxToken = ""
                                realDebridToken = ""
                                viewModel.setTorboxToken("")
                                viewModel.setRealDebridToken("")
                                onNotice("Debrid tokens cleared")
                            },
                        ) { Text("Clear") }
                    }
                    Text(
                        text = "Tokens are stored encrypted on this device and are sent " +
                            "only to the provider you choose for an action.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (settings.torboxToken.isNotBlank()) {
                        DebridAccountRow(debrid, DebridProvider.TORBOX)
                    }
                    if (settings.realDebridToken.isNotBlank()) {
                        DebridAccountRow(debrid, DebridProvider.REAL_DEBRID)
                    }
                } else {
                    Text(
                        text = "Enable Debrid to add API keys and show the action on results.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard("Downloads") {
                Text(
                    text = "Concurrent downloads",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = if (settings.maxDownloads == 0) {
                        "Unlimited"
                    } else {
                        "${settings.maxDownloads} at a time"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = settings.maxDownloads.toFloat(),
                    onValueChange = { viewModel.setMaxDownloads(it.roundToInt()) },
                    valueRange = 0f..10f,
                    steps = 9,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = downloadLimit,
                        onValueChange = { value ->
                            downloadLimit = value.filter(Char::isDigit).take(7)
                            viewModel.setDownloadLimitKbps(downloadLimit.toIntOrNull() ?: 0)
                        },
                        label = { Text("Download KB/s") },
                        supportingText = { Text("0 = unlimited") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = uploadLimit,
                        onValueChange = { value ->
                            uploadLimit = value.filter(Char::isDigit).take(7)
                            viewModel.setUploadLimitKbps(uploadLimit.toIntOrNull() ?: 0)
                        },
                        label = { Text("Upload KB/s") },
                        supportingText = { Text("0 = unlimited") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = seedRatio,
                        onValueChange = { value ->
                            seedRatio = value.filter { it.isDigit() || it == '.' }.take(6)
                            viewModel.setSeedRatioLimit(seedRatio.toFloatOrNull() ?: 0f)
                        },
                        label = { Text("Seed ratio") },
                        supportingText = { Text("0 = no limit") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = seedTime,
                        onValueChange = { value ->
                            seedTime = value.filter(Char::isDigit).take(6)
                            viewModel.setSeedTimeLimitMinutes(seedTime.toIntOrNull() ?: 0)
                        },
                        label = { Text("Seed minutes") },
                        supportingText = { Text("0 = no limit") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                SettingSwitch(
                    title = "Wi-Fi only",
                    subtitle = "Pause torrent traffic when not on Wi-Fi or Ethernet.",
                    checked = settings.wifiOnly,
                    onChange = viewModel::setWifiOnly,
                )
                SettingSwitch(
                    title = "Charging only",
                    subtitle = "Pause torrent traffic while the device is on battery.",
                    checked = settings.chargingOnly,
                    onChange = viewModel::setChargingOnly,
                )
                SettingSwitch(
                    title = "Sequential download",
                    subtitle = "Fetch pieces in order so media can start sooner.",
                    checked = settings.sequentialDownload,
                    onChange = viewModel::setSequential,
                )
                SettingSwitch(
                    title = "Keep seeding",
                    subtitle = "Keep sharing a torrent after it finishes. Uses battery and data.",
                    checked = settings.keepSeeding,
                    onChange = viewModel::setKeepSeeding,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Download folder",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = settings.downloadDir,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            copyText(context, settings.downloadDir)
                            onNotice("Folder path copied")
                        },
                    ) { Text("Copy path") }
                    TextButton(
                        onClick = {
                            viewModel.resetDownloadDir()
                            onNotice("Download folder reset")
                        },
                    ) { Text("Reset") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Export folder",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = settings.exportTreeUri.ifBlank { "Not selected" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Downloads stay in the app folder. Completed files can be copied to this SAF folder from Library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { exportPicker.launch(null) }) {
                        Text("Choose folder")
                    }
                    if (settings.exportTreeUri.isNotBlank()) {
                        TextButton(onClick = { viewModel.setExportTree("") }) {
                            Text("Clear")
                        }
                    }
                }
            }
        }

        item {
            SectionCard("Search") {
                SettingSwitch(
                    title = "Alive only by default",
                    subtitle = "Hide rows with zero seeders where the source reports swarm health.",
                    checked = settings.hideDead,
                    onChange = viewModel::setHideDead,
                )
            }
        }

        item {
            SectionCard("Extra trackers") {
                Text(
                    text = "Added to every magnet alongside the built-in public trackers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = trackerText,
                    onValueChange = { trackerText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Comma or space separated") },
                    placeholder = { Text("udp://tracker.example:6969/announce") },
                    minLines = 2,
                    maxLines = 4,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = {
                            viewModel.setTrackers(trackerText)
                            onNotice("Trackers saved")
                        },
                    ) { Text("Save") }
                    Text(
                        text = if (settings.trackers.isEmpty()) {
                            "None saved"
                        } else {
                            "${settings.trackers.size} saved"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard("Notifications") {
                SettingSwitch(
                    title = "Download progress",
                    subtitle = "Per-download notifications with pause/resume/cancel actions",
                    checked = settings.downloadNotifications,
                    onChange = viewModel::setDownloadNotifications,
                )
                SettingSwitch(
                    title = "Completed downloads",
                    subtitle = "Notify when a download finishes",
                    checked = settings.completionNotifications,
                    onChange = viewModel::setCompletionNotifications,
                )
                SettingSwitch(
                    title = "Watchlist matches",
                    subtitle = "Notify when a watch rule adds downloads",
                    checked = settings.watchlistNotifications,
                    onChange = viewModel::setWatchlistNotifications,
                )
                SettingSwitch(
                    title = "Background playback",
                    subtitle = "Show playback controls while TorApp is in the background",
                    checked = settings.playbackNotifications,
                    onChange = viewModel::setPlaybackNotifications,
                )
            }
        }

        item {
            SectionCard("Subtitles") {
                Text(
                    "OpenSubtitles API key",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Online subtitle search is disabled until a key is set. Each person supplies their own free key.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = subtitleApiKey,
                    onValueChange = { subtitleApiKey = it },
                    label = { Text("API key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        viewModel.setSubtitleApiKey(subtitleApiKey)
                        onNotice("Subtitle API key saved")
                    }) { Text("Save") }
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://www.opensubtitles.com/en/consumers"),
                            ),
                        )
                    }) { Text("Get free key") }
                }
                SettingSwitch(
                    title = "Fetch subtitles automatically",
                    subtitle = "When a video has none in your language. Uses your key's daily allowance.",
                    checked = settings.autoSubtitles,
                    onChange = viewModel::setAutoSubtitles,
                )
                Text("Preferred language", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SUBTITLE_LANGUAGES, key = { it.first }) { (code, label) ->
                        FilterChip(
                            selected = settings.subtitleLanguage == code,
                            onClick = { viewModel.setSubtitleLanguage(code) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }

        item {
            SectionCard("Posters and descriptions") {
                Text(
                    "Optional. With your own free TMDB key, the titles of films and series " +
                        "in your library and in result details are sent to themoviedb.org " +
                        "to fetch posters, descriptions and ratings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = tmdbKey,
                    onValueChange = { tmdbKey = it },
                    label = { Text("API key or read access token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        viewModel.setTmdbKey(tmdbKey)
                        onNotice(if (tmdbKey.isBlank()) "Posters turned off" else "TMDB key saved")
                    }) { Text("Save") }
                    OutlinedButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.themoviedb.org/settings/api"),
                                ),
                            )
                        }
                    }) { Text("Get free key") }
                }
                Text(
                    TMDB_NOTICE,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard("Storage") {
                Text(
                    "${formatBytes(storageUsed)} used · ${formatBytes(storageFree)} free",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SettingSwitch(
                    title = "Delete after watching",
                    subtitle = "Remove the files when playback reaches the end",
                    checked = settings.autoDeleteWatched,
                    onChange = viewModel::setAutoDeleteWatched,
                )
                OutlinedTextField(
                    value = cleanupDays,
                    onValueChange = { cleanupDays = it.filter(Char::isDigit).take(4) },
                    label = { Text("Delete finished older than days") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val days = cleanupDays.toIntOrNull() ?: 0
                        viewModel.setCleanupDays(days)
                        onNotice(if (days == 0) "Automatic cleanup disabled" else "Cleanup set to $days days")
                    }) { Text("Save") }
                    Button(onClick = {
                        val days = cleanupDays.toIntOrNull() ?: 0
                        viewModel.setCleanupDays(days)
                        onCleanupHistory(days)
                    }) { Text("Clean now") }
                }
            }
        }

        item {
            SectionCard("Watchlist & backup") {
                Button(
                    onClick = onOpenWatchlist,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Watchlist & RSS") }
                SettingSwitch(
                    title = "Include keys in backup",
                    subtitle = "Writes API keys and tokens into the file as plain text.",
                    checked = includeSecrets,
                    onChange = { includeSecrets = it },
                )
                OutlinedButton(
                    onClick = { backupExport.launch("TorApp-backup-${System.currentTimeMillis()}.json") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Export backup") }
                OutlinedButton(
                    onClick = { backupImport.launch(arrayOf("application/json")) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Import backup") }
                Text(
                    "Backups include the queue, history and settings. Keys already on this device are kept when you restore.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard("About") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    androidx.compose.material3.Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "TorApp ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Text(
                    text = "TorApp is a native Android torrent client inspired by torlink. " +
                        "Search, downloads, seeding and playback happen on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Engine: libtorrent4j (libtorrent) · Player: AndroidX Media3 ExoPlayer",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Sources: FitGirl, YTS, The Pirate Bay, EZTV, Nyaa, SubsPlease, BitTorrented",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "TorApp does not host or index content. Downloading copyrighted " +
                        "material may be illegal where you live; you are responsible for what " +
                        "you download and share. This build is for personal sideloading.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun DebridAccountRow(
    debrid: DebridRepository,
    provider: DebridProvider,
) {
    var status by remember(provider) { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            enabled = !loading,
            onClick = {
                loading = true
                scope.launch {
                    status = runCatching { debrid.account(provider) }
                        .fold(
                            { account ->
                                buildString {
                                    append(account.label)
                                    append(if (account.premium) " · Premium" else " · Free")
                                    account.expiresAt?.takeIf { it.isNotBlank() }?.let {
                                        append(" · until ")
                                        append(it)
                                    }
                                    account.detail?.takeIf { it.isNotBlank() }?.let {
                                        append(" · ")
                                        append(it)
                                    }
                                }
                            },
                            { it.message ?: "Account check failed" },
                        )
                    loading = false
                }
            },
        ) { Text("Check ${provider.label()}") }
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
        }
        status?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private val SUBTITLE_LANGUAGES = listOf(
    "en" to "English",
    "es" to "Spanish",
    "fr" to "French",
    "de" to "German",
    "it" to "Italian",
    "pt" to "Portuguese",
    "hi" to "Hindi",
    "ta" to "Tamil",
    "ar" to "Arabic",
    "ja" to "Japanese",
    "ko" to "Korean",
    "zh" to "Chinese",
)

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "System"
    ThemeMode.DARK -> "Dark"
    ThemeMode.LIGHT -> "Light"
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("TorApp", text))
}

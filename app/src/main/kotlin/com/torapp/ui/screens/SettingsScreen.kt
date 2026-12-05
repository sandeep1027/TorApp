package com.torapp.ui.screens

import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.torapp.data.dnsAddress
import com.torapp.data.DnsProvider
import android.os.Build
import com.torapp.R
import com.torapp.i18n.str
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wifi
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
import com.torapp.data.storageVolumes
import com.torapp.data.label
import com.torapp.stream.ExternalPlayer
import com.torapp.ui.SettingsViewModel
import com.torapp.ui.components.PageHeader
import com.torapp.ui.components.focusOutline
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    debrid: DebridRepository,
    onNotice: (String) -> Unit,
    onOpenWatchlist: () -> Unit,
    onOpenStatistics: () -> Unit,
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
            onNotice(str(R.string.export_folder_selected))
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

    // Only one group is open at a time, so the page stays short.
    var openGroup by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun toggle(key: String, index: Int) {
        openGroup = if (openGroup == key) "" else key
        if (openGroup.isEmpty()) return
        scope.launch {
            // Bring the group to the top once it has grown.
            delay(GROUP_ANIMATION_MILLIS)
            listState.animateScrollToItem(index)
        }
    }

    val playerName = str(
        if (settings.playerPreference == PlayerPreference.BUILT_IN) {
            R.string.built_in
        } else {
            R.string.external_player
        },
    )
    val lookSummary = "${settings.theme.label()} · $playerName"
    val downloadsSummary = listOfNotNull(
        if (settings.maxDownloads == 0) {
            str(R.string.unlimited)
        } else {
            str(R.string.at_a_time, settings.maxDownloads)
        },
        str(R.string.keep_seeding).takeIf { settings.keepSeeding },
    ).joinToString(" · ")
    val networkSummary = listOfNotNull(
        str(R.string.wi_fi_only).takeIf { settings.wifiOnly },
        str(R.string.charging_only).takeIf { settings.chargingOnly },
        str(R.string.vpn_only).takeIf { settings.vpnOnly },
        "DNS: ${settings.dnsProvider.label()}".takeIf { settings.dnsEnabled },
    ).joinToString(" · ").ifEmpty { str(R.string.no_transfer_limits) }
    val servicesSummary = listOfNotNull(
        "Debrid".takeIf { settings.debridEnabled },
        "OpenSubtitles".takeIf { settings.subtitleApiKey.isNotBlank() },
        "TMDB".takeIf { settings.tmdbKey.isNotBlank() },
    ).joinToString(" · ").ifEmpty { str(R.string.nothing_set_up) }
    val notificationsOn = listOf(
        settings.downloadNotifications,
        settings.completionNotifications,
        settings.watchlistNotifications,
        settings.playbackNotifications,
    ).count { it }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            top = 0.dp,
            bottom = 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            PageHeader(
                title = str(R.string.settings),
                subtitle = str(R.string.tune_the_client_and_where_files),
            )
        }

        item {
            SettingsGroup(
                icon = Icons.Rounded.Palette,
                title = str(R.string.appearance_and_player),
                summary = lookSummary,
                open = openGroup == "look",
                onToggle = { toggle("look", 1) },
            ) {
                Text(
                    text = str(R.string.theme),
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
                SettingSwitch(
                    title = str(R.string.pure_black),
                    subtitle = str(R.string.pure_black_note),
                    checked = settings.pureBlack,
                    onChange = viewModel::setPureBlack,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SettingSwitch(
                        title = str(R.string.wallpaper_colours),
                        subtitle = str(R.string.wallpaper_colours_note),
                        checked = settings.dynamicColor,
                        onChange = viewModel::setDynamicColor,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = str(R.string.preferred_player),
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.playerPreference == PlayerPreference.BUILT_IN,
                        onClick = {
                            viewModel.setPlayerPreference(PlayerPreference.BUILT_IN)
                        },
                        label = { Text(str(R.string.built_in)) },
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
                        label = { Text(str(R.string.external_player)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
                if (settings.playerPreference == PlayerPreference.BUILT_IN) {
                    Text(
                        text = str(R.string.media3_plays_completed_files_and_progressive),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = str(R.string.choose_an_installed_player_for_completed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = settings.externalPlayerPackage.isBlank(),
                            onClick = { viewModel.setExternalPlayer("") },
                            label = { Text(str(R.string.ask_every_time)) },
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
                            text = str(R.string.no_external_video_players_found_install),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            SettingsGroup(
                icon = Icons.Rounded.Download,
                title = str(R.string.downloads),
                summary = downloadsSummary,
                open = openGroup == "downloads",
                onToggle = { toggle("downloads", 2) },
            ) {
                Text(
                    text = str(R.string.concurrent_downloads),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = if (settings.maxDownloads == 0) {
                        str(R.string.unlimited)
                    } else {
                        str(R.string.at_a_time, settings.maxDownloads)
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
                        label = { Text(str(R.string.download_kb_s)) },
                        supportingText = { Text(str(R.string.s_0_unlimited)) },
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
                        label = { Text(str(R.string.upload_kb_s)) },
                        supportingText = { Text(str(R.string.s_0_unlimited)) },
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
                        label = { Text(str(R.string.seed_ratio)) },
                        supportingText = { Text(str(R.string.s_0_no_limit)) },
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
                        label = { Text(str(R.string.seed_minutes)) },
                        supportingText = { Text(str(R.string.s_0_no_limit)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                SettingSwitch(
                    title = str(R.string.sequential_download),
                    subtitle = str(R.string.fetch_pieces_in_order_so_media),
                    checked = settings.sequentialDownload,
                    onChange = viewModel::setSequential,
                )
                SettingSwitch(
                    title = str(R.string.keep_seeding),
                    subtitle = str(R.string.keep_sharing_a_torrent_after_it),
                    checked = settings.keepSeeding,
                    onChange = viewModel::setKeepSeeding,
                )
            }
        }

        item {
            SettingsGroup(
                icon = Icons.Rounded.Wifi,
                title = str(R.string.network_and_search),
                summary = networkSummary,
                open = openGroup == "network",
                onToggle = { toggle("network", 3) },
            ) {
                SettingSwitch(
                    title = str(R.string.wi_fi_only),
                    subtitle = str(R.string.pause_torrent_traffic_when_not_on),
                    checked = settings.wifiOnly,
                    onChange = viewModel::setWifiOnly,
                )
                SettingSwitch(
                    title = str(R.string.charging_only),
                    subtitle = str(R.string.pause_torrent_traffic_while_the_device),
                    checked = settings.chargingOnly,
                    onChange = viewModel::setChargingOnly,
                )
                SettingSwitch(
                    title = str(R.string.vpn_only),
                    subtitle = str(R.string.vpn_only_explained),
                    checked = settings.vpnOnly,
                    onChange = viewModel::setVpnOnly,
                )
                SettingSwitch(
                    title = str(R.string.alive_only_by_default),
                    subtitle = str(R.string.hide_rows_with_zero_seeders_where),
                    checked = settings.hideDead,
                    onChange = viewModel::setHideDead,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingSwitch(
                    title = str(R.string.encrypted_dns),
                    subtitle = str(R.string.dns_explained),
                    checked = settings.dnsEnabled,
                    onChange = viewModel::setDnsEnabled,
                )
                if (settings.dnsEnabled) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DnsProvider.entries.forEach { provider ->
                            FilterChip(
                                selected = settings.dnsProvider == provider,
                                onClick = { viewModel.setDns(provider) },
                                label = { Text(provider.label()) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                    if (settings.dnsProvider == DnsProvider.CUSTOM) {
                        var address by remember(settings.dnsCustomUrl) {
                            mutableStateOf(settings.dnsCustomUrl)
                        }
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(str(R.string.dns_address)) },
                            placeholder = { Text("https://dns.example/dns-query") },
                            singleLine = true,
                        )
                        // Until a usable address is saved, the system's servers are used.
                        if (dnsAddress(settings.dnsCustomUrl) == null) {
                            Text(
                                text = str(R.string.dns_invalid),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Button(onClick = {
                            if (dnsAddress(address) == null) {
                                onNotice(str(R.string.dns_invalid))
                            } else {
                                viewModel.setDnsAddress(address)
                                onNotice(str(R.string.dns_saved))
                            }
                        }) { Text(str(R.string.save)) }
                    }
                    TextButton(onClick = {
                        viewModel.testDns { works ->
                            onNotice(str(if (works) R.string.dns_works else R.string.dns_failed))
                        }
                    }) { Text(str(R.string.dns_test)) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                GroupHeading(str(R.string.extra_trackers))
                Text(
                    text = str(R.string.added_to_every_magnet_alongside_the),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = trackerText,
                    onValueChange = { trackerText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(str(R.string.comma_or_space_separated)) },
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
                            onNotice(str(R.string.trackers_saved))
                        },
                    ) { Text(str(R.string.save)) }
                    Text(
                        text = if (settings.trackers.isEmpty()) {
                            str(R.string.none_saved)
                        } else {
                            str(R.string.saved_count, settings.trackers.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SettingsGroup(
                icon = Icons.Rounded.Folder,
                title = str(R.string.storage),
                summary = str(R.string.used_free, formatBytes(storageUsed), formatBytes(storageFree)),
                open = openGroup == "storage",
                onToggle = { toggle("storage", 4) },
            ) {
                Text(
                    text = str(R.string.download_folder),
                    style = MaterialTheme.typography.titleMedium,
                )
                // Offered only when there is more than internal storage.
                val volumes = remember(settings.downloadDir) { storageVolumes(context) }
                if (volumes.size > 1) {
                    volumes.forEach { volume ->
                        FilterChip(
                            selected = settings.downloadDir == volume.path,
                            onClick = { viewModel.setDownloadDir(volume.path) },
                            label = {
                                val free = formatBytes(volume.freeBytes)
                                val size = formatBytes(volume.totalBytes)
                                Text(
                                    if (volume.removable) {
                                        str(R.string.sd_card_or_usb_free_of, free, size)
                                    } else {
                                        str(R.string.internal_storage_free_of, free, size)
                                    },
                                )
                            },
                        )
                    }
                    Text(
                        str(R.string.applies_to_new_downloads_existing_ones),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                            onNotice(str(R.string.folder_path_copied))
                        },
                    ) { Text(str(R.string.copy_path)) }
                    TextButton(
                        onClick = {
                            viewModel.resetDownloadDir()
                            onNotice(str(R.string.download_folder_reset))
                        },
                    ) { Text(str(R.string.reset)) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = str(R.string.export_folder),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = settings.exportTreeUri.ifBlank { str(R.string.not_selected) },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = str(R.string.downloads_stay_in_the_app_folder),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { exportPicker.launch(null) }) {
                        Text(str(R.string.choose_folder))
                    }
                    if (settings.exportTreeUri.isNotBlank()) {
                        TextButton(onClick = { viewModel.setExportTree("") }) {
                            Text(str(R.string.clear))
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingSwitch(
                    title = str(R.string.delete_after_watching),
                    subtitle = str(R.string.remove_the_files_when_playback_reaches),
                    checked = settings.autoDeleteWatched,
                    onChange = viewModel::setAutoDeleteWatched,
                )
                SettingSwitch(
                    title = str(R.string.delete_streamed),
                    subtitle = str(R.string.delete_streamed_explained),
                    checked = settings.deleteStreamed,
                    onChange = viewModel::setDeleteStreamed,
                )
                OutlinedTextField(
                    value = cleanupDays,
                    onValueChange = { cleanupDays = it.filter(Char::isDigit).take(4) },
                    label = { Text(str(R.string.delete_finished_older_than_days)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val days = cleanupDays.toIntOrNull() ?: 0
                        viewModel.setCleanupDays(days)
                        onNotice(if (days == 0) str(R.string.automatic_cleanup_disabled) else str(R.string.cleanup_set_to_days, days))
                    }) { Text(str(R.string.save)) }
                    Button(onClick = {
                        val days = cleanupDays.toIntOrNull() ?: 0
                        viewModel.setCleanupDays(days)
                        onCleanupHistory(days)
                    }) { Text(str(R.string.clean_now)) }
                }
            }
        }

        item {
            SettingsGroup(
                icon = Icons.Rounded.Cloud,
                title = str(R.string.online_services),
                summary = servicesSummary,
                open = openGroup == "services",
                onToggle = { toggle("services", 5) },
            ) {
                GroupHeading(str(R.string.debrid_2))
                Text(
                    text = str(R.string.optional_provider_support_off_by_default),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SettingSwitch(
                    title = str(R.string.enable_debrid),
                    subtitle = str(R.string.show_the_debrid_action_and_allow),
                    checked = settings.debridEnabled,
                    onChange = viewModel::setDebridEnabled,
                )
                if (settings.debridEnabled) {
                    SettingSwitch(
                        title = str(R.string.cached_only),
                        subtitle = str(R.string.reject_torrents_that_the_provider_has),
                        checked = settings.debridCachedOnly,
                        onChange = viewModel::setDebridCachedOnly,
                    )
                    OutlinedTextField(
                        value = torboxToken,
                        onValueChange = { torboxToken = it },
                        label = { Text(str(R.string.torbox_api_key)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = realDebridToken,
                        onValueChange = { realDebridToken = it },
                        label = { Text(str(R.string.real_debrid_api_token)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.setTorboxToken(torboxToken)
                                viewModel.setRealDebridToken(realDebridToken)
                                onNotice(str(R.string.debrid_tokens_saved))
                            },
                        ) { Text(str(R.string.save_tokens)) }
                        TextButton(
                            onClick = {
                                torboxToken = ""
                                realDebridToken = ""
                                viewModel.setTorboxToken("")
                                viewModel.setRealDebridToken("")
                                onNotice(str(R.string.debrid_tokens_cleared))
                            },
                        ) { Text(str(R.string.clear)) }
                    }
                    Text(
                        text = str(R.string.tokens_are_stored_encrypted_on_this),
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
                        text = str(R.string.enable_debrid_to_add_api_keys),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                GroupHeading(str(R.string.subtitles))
                Text(
                    str(R.string.opensubtitles_api_key),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    str(R.string.online_subtitle_search_is_disabled_until),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = subtitleApiKey,
                    onValueChange = { subtitleApiKey = it },
                    label = { Text(str(R.string.api_key)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        viewModel.setSubtitleApiKey(subtitleApiKey)
                        onNotice(str(R.string.subtitle_api_key_saved))
                    }) { Text(str(R.string.save)) }
                    OutlinedButton(onClick = {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://www.opensubtitles.com/en/consumers"),
                            ),
                        )
                    }) { Text(str(R.string.get_free_key)) }
                }
                SettingSwitch(
                    title = str(R.string.fetch_subtitles_automatically),
                    subtitle = str(R.string.when_a_video_has_none_in),
                    checked = settings.autoSubtitles,
                    onChange = viewModel::setAutoSubtitles,
                )
                Text(str(R.string.preferred_language), style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SUBTITLE_LANGUAGES, key = { it.first }) { (code, label) ->
                        FilterChip(
                            selected = settings.subtitleLanguage == code,
                            onClick = { viewModel.setSubtitleLanguage(code) },
                            label = { Text(label) },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                GroupHeading(str(R.string.posters_and_descriptions))
                Text(
                    str(R.string.optional_with_your_own_free_tmdb),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = tmdbKey,
                    onValueChange = { tmdbKey = it },
                    label = { Text(str(R.string.api_key_or_read_access_token)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        viewModel.setTmdbKey(tmdbKey)
                        onNotice(if (tmdbKey.isBlank()) str(R.string.posters_turned_off) else str(R.string.tmdb_key_saved))
                    }) { Text(str(R.string.save)) }
                    OutlinedButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.themoviedb.org/settings/api"),
                                ),
                            )
                        }
                    }) { Text(str(R.string.get_free_key)) }
                }
                Text(
                    TMDB_NOTICE,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SettingsGroup(
                icon = Icons.Rounded.Notifications,
                title = str(R.string.notifications),
                summary = str(R.string.of_on, notificationsOn, 4),
                open = openGroup == "notifications",
                onToggle = { toggle("notifications", 6) },
            ) {
                SettingSwitch(
                    title = str(R.string.download_progress),
                    subtitle = str(R.string.per_download_notifications_with_pause_resume),
                    checked = settings.downloadNotifications,
                    onChange = viewModel::setDownloadNotifications,
                )
                SettingSwitch(
                    title = str(R.string.completed_downloads),
                    subtitle = str(R.string.notify_when_a_download_finishes),
                    checked = settings.completionNotifications,
                    onChange = viewModel::setCompletionNotifications,
                )
                SettingSwitch(
                    title = str(R.string.watchlist_matches),
                    subtitle = str(R.string.notify_when_a_watch_rule_adds),
                    checked = settings.watchlistNotifications,
                    onChange = viewModel::setWatchlistNotifications,
                )
                SettingSwitch(
                    title = str(R.string.background_playback),
                    subtitle = str(R.string.show_playback_controls_while_torapp_is),
                    checked = settings.playbackNotifications,
                    onChange = viewModel::setPlaybackNotifications,
                )
            }
        }

        item {
            SettingsGroup(
                icon = Icons.Rounded.Build,
                title = str(R.string.backup_and_tools),
                summary = str(R.string.backup_and_tools_summary),
                open = openGroup == "tools",
                onToggle = { toggle("tools", 7) },
            ) {
                Button(
                    onClick = onOpenWatchlist,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(str(R.string.watchlist_rss)) }
                SettingSwitch(
                    title = str(R.string.include_keys_in_backup),
                    subtitle = str(R.string.writes_api_keys_and_tokens_into),
                    checked = includeSecrets,
                    onChange = { includeSecrets = it },
                )
                OutlinedButton(
                    onClick = { backupExport.launch("TorPlayer-backup-${System.currentTimeMillis()}.json") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(str(R.string.export_backup)) }
                OutlinedButton(
                    onClick = { backupImport.launch(arrayOf("application/json")) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(str(R.string.import_backup)) }
                Text(
                    str(R.string.backups_include_the_queue_history_and),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedButton(
                    onClick = onOpenStatistics,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(str(R.string.statistics)) }
                CrashReportRow()
            }
        }

        item {
            SettingsGroup(
                icon = Icons.Rounded.Info,
                title = str(R.string.about),
                summary = "TorPlayer ${BuildConfig.VERSION_NAME}",
                open = openGroup == "about",
                onToggle = { toggle("about", 8) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "TorPlayer ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                Text(
                    text = str(R.string.torapp_is_a_native_android_torrent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Credits()
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = str(R.string.engine_libtorrent4j_libtorrent_player_androidx_media3),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = str(R.string.sources_fitgirl_yts_the_pirate_bay),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = str(R.string.torapp_does_not_host_or_index),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

private const val GROUP_ANIMATION_MILLIS = 300L

/** Who made the app, and what it grew from. */
@Composable
private fun Credits() {
    val browser = LocalUriHandler.current
    // A device without a browser, such as some TV boxes, must not crash.
    fun open(address: String) {
        runCatching { browser.openUri(address) }
    }
    TextButton(onClick = { open("https://github.com/sandeep1027") }) {
        Text(str(R.string.developed_by_sandeep))
    }
    TextButton(onClick = { open("https://github.com/baairon/torlink") }) {
        Text(str(R.string.inspired_by_torlink_by_baairon))
    }
}

/** One row of the settings page, which opens to show its controls. */
@Composable
private fun SettingsGroup(
    icon: ImageVector,
    title: String,
    summary: String,
    open: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        // The page header brings its own side padding; match it.
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusOutline(MaterialTheme.shapes.large)
                .clickable(
                    onClickLabel = str(if (open) R.string.collapse else R.string.expand),
                    onClick = onToggle,
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = open) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun GroupHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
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
                                    append(" · "); append(if (account.premium) str(R.string.premium) else str(R.string.free))
                                    account.expiresAt?.takeIf { it.isNotBlank() }?.let {
                                        append(" · "); append(str(R.string.valid_until, it))
                                    }
                                    account.detail?.takeIf { it.isNotBlank() }?.let {
                                        append(" · ")
                                        append(it)
                                    }
                                }
                            },
                            { it.message ?: str(R.string.account_check_failed) },
                        )
                    loading = false
                }
            },
        ) { Text(str(R.string.check, provider.label())) }
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.height(20.dp), strokeWidth = 2.dp)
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

private val SUBTITLE_LANGUAGES get() = listOf(
    "en" to "English",
    "es" to str(R.string.spanish),
    "fr" to str(R.string.french),
    "de" to str(R.string.german),
    "it" to str(R.string.italian),
    "pt" to str(R.string.portuguese),
    "hi" to str(R.string.hindi),
    "ta" to str(R.string.tamil),
    "ar" to str(R.string.arabic),
    "ja" to str(R.string.japanese),
    "ko" to str(R.string.korean),
    "zh" to str(R.string.chinese),
)

private fun DnsProvider.label(): String = when (this) {
    DnsProvider.CLOUDFLARE -> "Cloudflare"
    DnsProvider.GOOGLE -> "Google"
    DnsProvider.QUAD9 -> "Quad9"
    DnsProvider.CUSTOM -> str(R.string.dns_custom)
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> str(R.string.system)
    ThemeMode.DARK -> str(R.string.dark)
    ThemeMode.LIGHT -> str(R.string.light)
}

private fun copyText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("TorPlayer", text))
}

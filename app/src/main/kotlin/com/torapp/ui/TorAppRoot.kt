package com.torapp.ui

import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarDuration
import com.torapp.ui.components.isWideScreen
import com.torapp.ui.components.hasTwoPanes
import com.torapp.ui.components.EmptyState
import com.torapp.ui.components.Centered
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.ViewModelStore
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.VerticalDivider
import androidx.compose.material.icons.rounded.Info
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import com.torapp.ui.screens.HomeScreen
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.Home
import com.torapp.ui.screens.SiteBrowserScreen
import com.torapp.ui.screens.BrowserPick
import com.torapp.core.search.BrowseSite
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import com.torapp.R
import com.torapp.i18n.str
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.SelectionContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import com.torapp.ui.components.focusOutline
import com.torapp.ui.components.isTelevision
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.NavType
import com.torapp.TorApp
import com.torapp.data.DownloadStatus
import com.torapp.data.PlayerPreference
import com.torapp.data.ThemeMode
import com.torapp.data.UpdateInfo
import com.torapp.data.UpdateInstallState
import com.torapp.stream.ExternalPlayer
import com.torapp.stream.StreamService
import com.torapp.ui.screens.CalendarScreen
import com.torapp.ui.screens.CrashPrompt
import com.torapp.ui.screens.DownloadsScreen
import com.torapp.ui.screens.StatisticsScreen
import com.torapp.ui.screens.FileSelectionScreen
import com.torapp.ui.screens.LibraryScreen
import com.torapp.ui.screens.PlayerScreen
import com.torapp.ui.screens.SearchScreen
import com.torapp.ui.screens.SettingsScreen
import com.torapp.ui.screens.TorrentDetailsScreen
import com.torapp.ui.screens.WatchlistScreen
import com.torapp.ui.theme.TorAppTheme
import kotlinx.coroutines.launch

private class Tab(
    val route: String,
    val icon: ImageVector,
    private val name: () -> String,
) {
    val label: String get() = name()
}

private val TABS = listOf(
    Tab("home", Icons.Rounded.Home) { str(R.string.home) },
    Tab("search", Icons.Rounded.Search) { str(R.string.search) },
    // Short names, so that five tabs fit in every language.
    Tab("downloads", Icons.Rounded.Download) { str(R.string.tab_downloads) },
    Tab("library", Icons.Rounded.VideoLibrary) { str(R.string.tab_library) },
    Tab("settings", Icons.Rounded.Settings) { str(R.string.settings) },
)

private const val UPDATE_POLL_MILLIS = 60_000L
private val PLAYER_ROUTES = listOf("player/", "stream/", "direct?")

@Composable
fun TorAppRoot(
    deepLinkRoute: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val container = remember {
        (context.applicationContext as TorApp).container
    }
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    val disclaimerAccepted by container.settings.disclaimerAccepted.collectAsStateWithLifecycle()
    val dismissedUpdate by container.settings.dismissedUpdate.collectAsStateWithLifecycle()
    val installerState by container.installer.state.collectAsStateWithLifecycle()
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    // Looked at on every return to the app, and now and then while it stays
    // open, so that a new release does not wait for the app to be restarted.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val info = container.updateChecker.checkIfDue()
                if (info?.updateAvailable == true &&
                    info.latestCommit != container.settings.dismissedUpdate.value
                ) {
                    // A file fetched for an earlier release is no longer wanted.
                    val state = container.installer.state.value
                    if (state is UpdateInstallState.Ready &&
                        state.version != info.latestVersion
                    ) {
                        container.installer.reset()
                    }
                    updateInfo = info
                }
                delay(UPDATE_POLL_MILLIS)
            }
        }
    }
    val darkTheme = when (settings.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    TorAppTheme(
        darkTheme = darkTheme,
        pureBlack = settings.pureBlack,
        dynamicColor = settings.dynamicColor,
    ) {
        val navController = rememberNavController()
        // Every jump to a top-level tab goes through here. A plain navigate()
        // to a tab leaves a stack that the bottom bar's save/restore can bring
        // back when the first tab is tapped, so Home is only ever popped back to.
        val openTab: (String, Boolean) -> Unit = { tabRoute, restore ->
            if (tabRoute == TABS.first().route) {
                navController.popBackStack(tabRoute, inclusive = false, saveState = true)
            } else {
                navController.navigate(tabRoute) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = restore
                }
            }
        }
        LaunchedEffect(deepLinkRoute) {
            val route = deepLinkRoute?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
            runCatching {
                if (TABS.any { it.route == route }) {
                    openTab(route, false)
                } else {
                    navController.navigate(route) { launchSingleTop = true }
                }
            }
            onDeepLinkConsumed()
        }
        val snackbarHostState = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val factory = remember(container) { AppViewModelFactory(container) }
        val preferExternal = settings.playerPreference == PlayerPreference.EXTERNAL

        // Says what was done, with a short while to take it back.
        val offerUndo: (String, () -> Unit, () -> Unit) -> Unit = { message, undo, finish ->
            // A newer action settles the one before it.
            snackbarHostState.currentSnackbarData?.dismiss()
            scope.launch {
                var answered = false
                try {
                    val result = snackbarHostState.showSnackbar(
                        message = message,
                        actionLabel = str(R.string.undo),
                        duration = SnackbarDuration.Long,
                    )
                    answered = true
                    if (result == SnackbarResult.ActionPerformed) undo() else finish()
                } finally {
                    // Left before an answer: nothing is thrown away.
                    if (!answered) undo()
                }
            }
        }

        val openExternalStream: (String) -> Boolean = { id ->
            val entry = container.repository.streamEntry(id)
            when {
                entry == null -> {
                    scope.launch { snackbarHostState.showSnackbar(str(R.string.no_playable_file_yet)) }
                    false
                }
                // External players do not handle our long-lived partial HTTP
                // response reliably. In-progress torrents stay in TorPlayer.
                !entry.complete -> false
                else -> {
                    val url = container.streamServer.urlFor(id)
                    if (url == null) {
                        scope.launch { snackbarHostState.showSnackbar(str(R.string.no_playable_file_yet)) }
                        false
                    } else {
                        StreamService.start(context)
                        val opened = ExternalPlayer.open(
                            context = context,
                            url = url,
                            mime = entry.mime,
                            packageName = settings.externalPlayerPackage,
                        )
                        if (!opened) {
                            scope.launch {
                                snackbarHostState.showSnackbar(str(R.string.no_external_player_available))
                            }
                        }
                        opened
                    }
                }
            }
        }
        fun fileQuery(path: String?): String =
            if (path == null) "" else "?file=${Uri.encode(path)}"
        val playItem: (String) -> Unit = { id ->
            if (preferExternal && openExternalStream(id)) {
                Unit
            } else {
                navController.navigate("player/$id")
            }
        }
        val streamItem: (String) -> Unit = { id ->
            if (preferExternal && openExternalStream(id)) {
                Unit
            } else {
                navController.navigate("stream/$id")
            }
        }
        // Watch something that has just been started from a search.
        val openStream: (String) -> Unit = { id ->
            val active = container.repository.downloads.value.any {
                it.id == id && it.status != DownloadStatus.SEEDING
            }
            // A finished item plays from the library instead.
            if (active) navController.navigate("stream/$id") else playItem(id)
        }
        val sharing by container.lanShare.session.collectAsStateWithLifecycle()
        var showShare by remember { mutableStateOf(false) }
        val shareItem: (String) -> Unit = { id ->
            if (container.lanShare.session.value?.id == id) {
                showShare = true
            } else {
                scope.launch {
                    val name = container.repository.history.value
                        .firstOrNull { it.id == id }?.name
                        ?: container.repository.downloads.value.firstOrNull { it.id == id }?.name
                        ?: "TorPlayer"
                    val started = withContext(Dispatchers.IO) {
                        container.lanShare.start(id, name)
                    }
                    if (started == null) {
                        snackbarHostState.showSnackbar(str(R.string.connect_to_wi_fi_to_share))
                    } else {
                        StreamService.start(context)
                        showShare = true
                    }
                }
            }
        }
        val playDebridUrl: (String, String) -> Unit = { url, title ->
            val opened = preferExternal && ExternalPlayer.open(
                context = context,
                url = url,
                mime = "video/*",
                packageName = settings.externalPlayerPackage,
            )
            if (!opened) {
                navController.navigate(
                    "direct?url=${Uri.encode(url)}&title=${Uri.encode(title)}",
                )
            }
        }

        val searchVm: SearchViewModel = viewModel(factory = factory)
        val downloadsVm: DownloadsViewModel = viewModel(factory = factory)
        val settingsVm: SettingsViewModel = viewModel(factory = factory)

        val downloads by downloadsVm.downloads.collectAsStateWithLifecycle()
        val activeCount = downloads.count {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }

        val notificationPermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) {}
        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        LaunchedEffect(container) {
            container.repository.notices.collect { message ->
                snackbarHostState.showSnackbar(message)
            }
        }

        val currentEntry by navController.currentBackStackEntryAsState()
        val route = currentEntry?.destination?.route
        // During the first frame the NavHost graph may not have published a
        // back-stack entry yet (route == null). Show the bar by default so a
        // cold start never leaves the app without navigation.
        val showBottomBar = route == null || route in TABS.map { it.route }

        // A television gets a side rail within reach of the remote, and a
        // margin for screens that crop their edges.
        val tv = remember(context) { isTelevision(context) }
        val sideRail = tv || isWideScreen()
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showBottomBar && !sideRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        TABS.forEach { tab ->
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = { openTab(tab.route, true) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onSecondary,
                                    selectedTextColor = MaterialTheme.colorScheme.secondary,
                                    indicatorColor = MaterialTheme.colorScheme.secondary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                icon = {
                                    if (tab.route == "downloads" && activeCount > 0) {
                                        BadgedBox(badge = {
                                            Badge { Text(activeCount.toString()) }
                                        }) {
                                            Icon(tab.icon, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                },
                                label = {
                                    Text(
                                        tab.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Row(modifier = Modifier.padding(padding)) {
            if (sideRail && showBottomBar) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    // The scaffold has already kept clear of the system bars.
                    windowInsets = WindowInsets(0),
                ) {
                    Spacer(Modifier.weight(1f))
                    TABS.forEach { tab ->
                        NavigationRailItem(
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onSecondary,
                                selectedTextColor = MaterialTheme.colorScheme.secondary,
                                indicatorColor = MaterialTheme.colorScheme.secondary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            selected = route == tab.route,
                            onClick = { openTab(tab.route, true) },
                            modifier = Modifier.focusOutline(RoundedCornerShape(16.dp)),
                            icon = {
                                if (tab.route == "downloads" && activeCount > 0) {
                                    BadgedBox(badge = { Badge { Text(activeCount.toString()) } }) {
                                        Icon(tab.icon, contentDescription = null)
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            },
                            label = { Text(tab.label, maxLines = 1, softWrap = false) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            NavHost(
                navController = navController,
                startDestination = "home",
                // The player uses the whole screen.
                modifier = Modifier
                    .weight(1f)
                    .padding(
                        horizontal = if (tv && showBottomBar) 24.dp else 0.dp,
                        vertical = if (tv && showBottomBar) 16.dp else 0.dp,
                    ),
            ) {
                composable("home") {
                    Centered {
                        HomeScreen(
                            container = container,
                            onSearch = { openTab("search", true) },
                            onDownloads = { openTab("downloads", false) },
                            onLibrary = { openTab("library", false) },
                            onCalendar = { navController.navigate("calendar") },
                            onPlay = playItem,
                            onContinue = { id, path, streaming ->
                                val screen = if (streaming) "stream" else "player"
                                navController.navigate("$screen/$id${fileQuery(path)}")
                            },
                            onSavedSearch = {
                                searchVm.searchRecent(it)
                                openTab("search", true)
                            },
                        )
                    }
                }
                composable("search") {
                    SearchScreen(
                        viewModel = searchVm,
                        savedSearches = container.savedSearches,
                        onBrowse = { site, query ->
                            navController.navigate("browse/${site.key}?q=${Uri.encode(query)}")
                        },
                        deleteStreamed = settings.deleteStreamed,
                        onDeleteStreamedChange = settingsVm::setDeleteStreamed,
                        onStream = openStream,
                        debrid = container.debrid,
                        debridEnabled = settings.debridEnabled,
                        onNotice = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        onOpenDownloads = { openTab("downloads", false) },
                        onDebridStream = { resolution ->
                            playDebridUrl(resolution.directUrl, resolution.file.name)
                        },
                        onDebridDownload = { resolutions, magnet ->
                            resolutions.forEach { resolution ->
                                container.repository.addDebridDownload(
                                    provider = resolution.provider,
                                    magnet = magnet,
                                    resolution = resolution,
                                )
                            }
                            openTab("downloads", false)
                        },
                        onOpenSettings = { openTab("settings", false) },
                        onImportTorrent = { uri ->
                            scope.launch {
                                val ok = container.repository.importTorrent(uri)
                                snackbarHostState.showSnackbar(
                                    if (ok) str(R.string.torrent_added) else str(R.string.could_not_import_torrent),
                                )
                            }
                        },
                        onFollow = { result ->
                            val message = container.watchManager.follow(result.name)
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        onChooseFiles = { result ->
                            if (searchVm.addForSelection(result)) {
                                openTab("downloads", false)
                            } else {
                                scope.launch {
                                    snackbarHostState.showSnackbar(str(R.string.could_not_queue_this_torrent))
                                }
                            }
                        },
                    )
                }
                composable("downloads") {
                    val twoPanes = hasTwoPanes()
                    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
                    val shown = chosen?.takeIf { id -> downloads.any { it.id == id } }
                    val list: @Composable () -> Unit = {
                        DownloadsScreen(
                            viewModel = downloadsVm,
                            onStream = { id, path ->
                                // A chosen file opens in the built-in player.
                                if (path == null) {
                                    streamItem(id)
                                } else {
                                    navController.navigate("stream/$id${fileQuery(path)}")
                                }
                            },
                            onDetails = {
                                if (twoPanes) chosen = it else navController.navigate("torrent/$it")
                            },
                            onShare = shareItem,
                            onSelectFiles = { navController.navigate("select/$it") },
                            onUndoable = offerUndo,
                            chosenId = shown.takeIf { twoPanes },
                        )
                    }
                    if (!twoPanes || downloads.isEmpty()) {
                        list()
                    } else {
                        Row {
                            Box(Modifier.weight(1f)) { list() }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Box(Modifier.weight(1f)) {
                                if (shown == null) {
                                    EmptyState(
                                        icon = Icons.Rounded.Info,
                                        title = str(R.string.torrent_details),
                                        body = str(R.string.choose_a_download),
                                    )
                                } else {
                                    key(shown) {
                                        // Its updates stop when another one is chosen.
                                        val owner = remember {
                                            object : ViewModelStoreOwner {
                                                override val viewModelStore = ViewModelStore()
                                            }
                                        }
                                        DisposableEffect(Unit) {
                                            onDispose { owner.viewModelStore.clear() }
                                        }
                                        TorrentDetailsScreen(
                                            viewModel = viewModel(
                                                viewModelStoreOwner = owner,
                                                factory = AppViewModelFactory(container, shown),
                                            ),
                                            onBack = { chosen = null },
                                            onNotice = { message ->
                                                scope.launch {
                                                    snackbarHostState.showSnackbar(message)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                composable("library") {
                    LibraryScreen(
                        viewModel = downloadsVm,
                        onPlay = playItem,
                        onShare = shareItem,
                        resume = container.resume,
                        favourites = container.favourites,
                        onContinue = { id, path, streaming ->
                            val screen = if (streaming) "stream" else "player"
                            navController.navigate("$screen/$id${fileQuery(path)}")
                        },
                        onStream = streamItem,
                        onDetails = { navController.navigate("torrent/$it") },
                        onNotice = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        onExportFolder = { id ->
                            scope.launch {
                                val ok = container.repository.exportToFolder(id)
                                snackbarHostState.showSnackbar(
                                    if (ok) str(R.string.exported_to_folder) else str(R.string.choose_an_export_folder_in_settings),
                                )
                            }
                        },
                        onExportDownloads = { id ->
                            scope.launch {
                                val ok = container.repository.exportToDownloads(id)
                                snackbarHostState.showSnackbar(
                                    if (ok) str(R.string.saved_to_downloads_torapp) else str(R.string.export_failed),
                                )
                            }
                        },
                    )
                }
                composable(
                    route = "library/item/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry ->
                    LibraryScreen(
                        viewModel = downloadsVm,
                        focusId = entry.arguments?.getString("id"),
                        onPlay = playItem,
                        onShare = shareItem,
                        resume = container.resume,
                        favourites = container.favourites,
                        onContinue = { id, path, streaming ->
                            val screen = if (streaming) "stream" else "player"
                            navController.navigate("$screen/$id${fileQuery(path)}")
                        },
                        onStream = streamItem,
                        onDetails = { navController.navigate("torrent/$it") },
                        onNotice = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        onExportFolder = { id ->
                            scope.launch {
                                val ok = container.repository.exportToFolder(id)
                                snackbarHostState.showSnackbar(
                                    if (ok) str(R.string.exported_to_folder) else str(R.string.choose_an_export_folder_in_settings),
                                )
                            }
                        },
                        onExportDownloads = { id ->
                            scope.launch {
                                val ok = container.repository.exportToDownloads(id)
                                snackbarHostState.showSnackbar(
                                    if (ok) str(R.string.saved_to_downloads_torapp) else str(R.string.export_failed),
                                )
                            }
                        },
                    )
                }
                composable("settings") {
                    Centered {
                        SettingsScreen(
                            viewModel = settingsVm,
                            debrid = container.debrid,
                            onNotice = { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            },
                            onOpenWatchlist = { navController.navigate("watchlist") },
                            onOpenStatistics = { navController.navigate("statistics") },
                            onExportBackup = { uri, includeSecrets ->
                                scope.launch {
                                    val ok = container.backupManager.export(uri, includeSecrets)
                                    snackbarHostState.showSnackbar(
                                        if (ok) str(R.string.backup_exported) else str(R.string.backup_export_failed),
                                    )
                                }
                            },
                            onImportBackup = { uri ->
                                scope.launch {
                                    val ok = container.backupManager.import(uri)
                                    snackbarHostState.showSnackbar(
                                        if (ok) str(R.string.backup_restored_downloads_are_paused) else str(R.string.restore_failed),
                                    )
                                }
                            },
                            onCleanupHistory = { days ->
                                scope.launch {
                                    val removed = container.repository.cleanupOldHistory(days)
                                    snackbarHostState.showSnackbar(str(R.string.removed_old_item_s, removed))
                                }
                            },
                        )
                    }
                }
                composable("watchlist") {
                    val watchVm: WatchlistViewModel = viewModel(
                        key = "watchlist",
                        factory = factory,
                    )
                    WatchlistScreen(
                        viewModel = watchVm,
                        onOpenCalendar = { navController.navigate("calendar") },
                        onBack = { navController.popBackStack() },
                        onNotice = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                    )
                }
                composable(
                    route = "browse/{site}?q={q}",
                    arguments = listOf(
                        navArgument("site") { type = NavType.StringType },
                        navArgument("q") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                ) { entry ->
                    val site = BrowseSite.fromKey(
                        entry.arguments?.getString("site").orEmpty(),
                    ) ?: BrowseSite.LEET
                    SiteBrowserScreen(
                        site = site,
                        query = entry.arguments?.getString("q").orEmpty(),
                        vpnOnly = settings.vpnOnly,
                        onPick = { pick, stream ->
                            scope.launch {
                                val repository = container.repository
                                val id = when (pick) {
                                    is BrowserPick.Magnet -> pick.magnet.also {
                                        if (stream) {
                                            repository.startForStreaming(
                                                it.infoHash, it.name, it.magnet, null, 0,
                                            )
                                        } else {
                                            repository.add(it.infoHash, it.name, it.magnet, null)
                                        }
                                    }.infoHash
                                    is BrowserPick.TorrentFile -> repository.importTorrentBytes(
                                        pick.bytes, pick.name, forStreaming = stream,
                                    )
                                }
                                if (id != null && stream) openStream(id)
                            }
                        },
                        onNotice = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                        onClose = { navController.popBackStack() },
                    )
                }
                composable("calendar") {
                    CalendarScreen(
                        rules = container.watchManager.rules,
                        calendar = container.calendar,
                        hasKey = settings.tmdbKey.isNotBlank(),
                        onBack = { navController.popBackStack() },
                        onOpenSettings = { openTab("settings", false) },
                    )
                }
                composable("statistics") {
                    StatisticsScreen(
                        stats = container.stats,
                        repository = container.repository,
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    route = "torrent/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val detailsVm: TorrentDetailsViewModel = viewModel(
                        key = "torrent-details-$id",
                        factory = AppViewModelFactory(container, id),
                    )
                    TorrentDetailsScreen(
                        viewModel = detailsVm,
                        onBack = { navController.popBackStack() },
                        onNotice = { message ->
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        },
                    )
                }
                composable(
                    route = "select/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    val selectionVm: TorrentDetailsViewModel = viewModel(
                        key = "select-$id",
                        factory = AppViewModelFactory(container, id),
                    )
                    FileSelectionScreen(
                        viewModel = selectionVm,
                        onBack = { navController.popBackStack() },
                        onStart = { selected ->
                            scope.launch {
                                val ok = container.repository.startSelected(id, selected)
                                if (ok) {
                                    // Opened from Downloads: going back also
                                    // drops the finished selection screen.
                                    navController.popBackStack()
                                } else {
                                    snackbarHostState.showSnackbar(
                                        str(R.string.select_at_least_one_file_after),
                                    )
                                }
                            }
                        },
                    )
                }
                composable(
                    route = "direct?url={url}&title={title}",
                    arguments = listOf(
                        navArgument("url") { type = NavType.StringType },
                        navArgument("title") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                ) { entry ->
                    val rawUrl = entry.arguments?.getString("url").orEmpty()
                    val rawTitle = entry.arguments?.getString("title").orEmpty()
                    val url = if (rawUrl.contains("%3A", ignoreCase = true)) {
                        Uri.decode(rawUrl)
                    } else {
                        rawUrl
                    }
                    val title = if (rawTitle.contains('%')) Uri.decode(rawTitle) else rawTitle
                    PlayerScreen(
                        id = "",
                        directUrl = url,
                        directTitle = title.ifBlank { str(R.string.debrid_stream) },
                        onBack = { navController.popBackStack() },
                        onOpenSettings = { navController.navigate("settings") },
                    )
                }
                composable(
                    route = "player/{id}?file={file}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("file") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    PlayerScreen(
                        id = entry.arguments?.getString("id").orEmpty(),
                        startPath = entry.arguments?.getString("file"),
                        onBack = { navController.popBackStack() },
                        onOpenSettings = { navController.navigate("settings") },
                    )
                }
                composable(
                    route = "stream/{id}?file={file}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.StringType },
                        navArgument("file") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    PlayerScreen(
                        id = entry.arguments?.getString("id").orEmpty(),
                        stream = true,
                        startPath = entry.arguments?.getString("file"),
                        onBack = { navController.popBackStack() },
                        onOpenSettings = { navController.navigate("settings") },
                    )
                }
            }
            }
        }

        sharing?.takeIf { showShare }?.let { session ->
            AlertDialog(
                onDismissRequest = { showShare = false },
                title = { Text(str(R.string.sharing_on_your_network)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(session.name, style = MaterialTheme.typography.titleSmall)
                        Text(str(R.string.on_another_device_on_the_same))
                        SelectionContainer {
                            Text(
                                session.url,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            str(R.string.anyone_with_the_address_can_watch),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showShare = false }) { Text(str(R.string.keep_sharing)) }
                },
                dismissButton = {
                    TextButton(onClick = {
                        container.lanShare.stop()
                        showShare = false
                    }) { Text(str(R.string.stop_sharing)) }
                },
            )
        }

        if (disclaimerAccepted) CrashPrompt()

        if (!disclaimerAccepted) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text(str(R.string.before_you_start)) },
                text = {
                    Text(
                        str(R.string.torapp_searches_public_torrent_indexes_and),
                    )
                },
                confirmButton = {
                    TextButton(onClick = { container.settings.acceptDisclaimer() }) {
                        Text(str(R.string.i_understand))
                    }
                },
            )
        }

        // Never over a video; it appears once the player is left.
        val onScreen = navController.currentBackStackEntryAsState().value?.destination?.route
        val playing = PLAYER_ROUTES.any { onScreen?.startsWith(it) == true }
        updateInfo?.takeUnless { playing }?.let { info ->
            AlertDialog(
                onDismissRequest = {
                    container.settings.dismissUpdate(info.latestCommit)
                    container.installer.reset()
                    updateInfo = null
                },
                title = { Text(str(R.string.update_available)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (info.latestVersion.isNotBlank()) {
                                str(R.string.installed_latest, info.currentVersion, info.latestVersion)
                            } else {
                                str(R.string.installed_new_changes_on_main, info.currentVersion)
                            },
                        )
                        if (info.changelog.isNotEmpty()) {
                            Text(
                                str(R.string.changelog),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            info.changelog.take(5).forEach { line ->
                                Text(
                                    "• $line",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        when (val installState = installerState) {
                            is UpdateInstallState.Downloading -> {
                                LinearProgressIndicator(
                                    progress = { installState.progress / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    str(R.string.downloading_2, installState.progress),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            is UpdateInstallState.Ready -> Text(
                                str(R.string.downloaded_and_signature_verified_tap_install),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            is UpdateInstallState.Error -> Text(
                                installState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            UpdateInstallState.Idle -> Unit
                        }
                    }
                },
                confirmButton = {
                    when (val installState = installerState) {
                        is UpdateInstallState.Ready -> TextButton(
                            onClick = { container.installer.install(installState) },
                        ) { Text(str(R.string.install)) }
                        is UpdateInstallState.Downloading -> TextButton(
                            onClick = {},
                            enabled = false,
                        ) { Text(str(R.string.downloading_3)) }
                        else -> TextButton(
                            onClick = {
                                if (info.apkUrl != null) {
                                    container.installer.download(info)
                                } else {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse(info.releaseUrl),
                                            ),
                                        )
                                    }
                                }
                            },
                        ) { Text(if (info.apkUrl != null) str(R.string.download) else str(R.string.open_release)) }
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        container.settings.dismissUpdate(info.latestCommit)
                        container.installer.reset()
                        updateInfo = null
                    }) { Text(str(R.string.later)) }
                },
            )
        }
    }
}

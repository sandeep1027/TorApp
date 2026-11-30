package com.torapp.ui.screens

import com.torapp.data.AppDns
import com.torapp.core.net.ConnectProxy
import androidx.webkit.WebViewFeature
import androidx.webkit.ProxyController
import androidx.webkit.ProxyConfig
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Spacer
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.torapp.R
import com.torapp.core.magnet.ParsedMagnet
import com.torapp.core.magnet.parseMagnet
import com.torapp.core.search.BrowseSite
import com.torapp.core.search.isOnHosts
import com.torapp.core.search.isTorrentFile
import com.torapp.core.search.looksLikeVideo
import com.torapp.core.search.webHost
import com.torapp.data.fetchTorrentFile
import com.torapp.i18n.str
import kotlinx.coroutines.launch

/** Something the user picked on the site. */
sealed interface BrowserPick {
    val name: String

    data class Magnet(val magnet: ParsedMagnet) : BrowserPick {
        // A link without a title is named after its hash.
        override val name: String get() = magnet.name
    }

    class TorrentFile(override val name: String, val bytes: ByteArray) : BrowserPick
}

/**
 * A small browser for a site the app cannot search itself. The user does the
 * browsing; a magnet link or torrent file they tap comes back to the app.
 *
 * Pages stay on the site: other addresses, which on such sites are mostly
 * advertising, are held back until the user agrees to them.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SiteBrowserScreen(
    site: BrowseSite,
    query: String,
    /** The browser is not covered by the VPN only setting. */
    vpnOnly: Boolean,
    onPick: (BrowserPick, stream: Boolean) -> Unit,
    onNotice: (String) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf<WebView?>(null) }
    val saved = rememberSaveable { Bundle() }
    var allowed by rememberSaveable { mutableStateOf(listOf(site.host)) }
    var host by remember { mutableStateOf(site.host) }
    var loading by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<BrowserPick?>(null) }

    val relay = rememberDnsRelay()

    BackHandler {
        val web = view
        if (web != null && web.canGoBack()) web.goBack() else onClose()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = str(R.string.close))
            }
            IconButton(onClick = { view?.goBack() }, enabled = canGoBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = str(R.string.back))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(site.label, style = MaterialTheme.typography.titleMedium)
                Text(
                    host,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { view?.reload() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = str(R.string.refresh))
            }
        }
        Text(
            str(if (vpnOnly) R.string.browser_not_covered_by_vpn else R.string.tap_a_magnet_link),
            style = MaterialTheme.typography.bodySmall,
            color = if (vpnOnly) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        if (relay == DnsRelay.UNSUPPORTED) {
            Text(
                str(R.string.browser_dns_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        blocked?.let { address ->
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    str(R.string.blocked_a_page_from, webHost(address).orEmpty()),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    webHost(address)?.let { allowed = allowed + it }
                    blocked = null
                    view?.loadUrl(address)
                }) { Text(str(R.string.open_anyway)) }
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        // Nothing may be loaded before the lookups go where they should.
        if (relay == DnsRelay.STARTING) {
            Spacer(Modifier.weight(1f))
        } else {
            AndroidView(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        // Web pages have no business with files on the device.
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                web: WebView,
                                request: WebResourceRequest,
                            ): Boolean {
                                val address = request.url.toString()
                                if (request.url.scheme.equals("magnet", ignoreCase = true)) {
                                    val magnet = parseMagnet(address)
                                    if (magnet == null) {
                                        onNotice(str(R.string.no_magnet_or_info_hash_found))
                                    } else {
                                        picked = BrowserPick.Magnet(magnet)
                                    }
                                    return true
                                }
                                // Frames inside a page are the page's own business.
                                if (!request.isForMainFrame) return false
                                // Other apps are never opened from here.
                                if (webHost(address) == null) return true
                                if (isOnHosts(address, allowed.toSet()) || isTorrentFile(address)) {
                                    blocked = null
                                    return false
                                }
                                blocked = address
                                return true
                            }

                            override fun onPageStarted(web: WebView, url: String, icon: Bitmap?) {
                                loading = true
                                webHost(url)?.let { host = it }
                            }

                            override fun onPageFinished(web: WebView, url: String) {
                                loading = false
                            }

                            override fun doUpdateVisitedHistory(
                                web: WebView,
                                url: String,
                                isReload: Boolean,
                            ) {
                                canGoBack = web.canGoBack()
                            }
                        }
                        // Only torrent files are accepted; nothing else is saved.
                        setDownloadListener { url, agent, disposition, mime, _ ->
                            loading = false
                            if (!isTorrentFile(url, mime.orEmpty(), disposition.orEmpty())) {
                                onNotice(str(R.string.only_torrent_files))
                                return@setDownloadListener
                            }
                            val cookies = CookieManager.getInstance().getCookie(url)
                            scope.launch {
                                val file = fetchTorrentFile(url, agent, cookies, disposition)
                                if (file == null) {
                                    onNotice(str(R.string.could_not_read_torrent_file))
                                } else {
                                    picked = BrowserPick.TorrentFile(file.first, file.second)
                                }
                            }
                        }
                        if (saved.isEmpty || restoreState(saved) == null) {
                            loadUrl(site.searchUrl(query))
                        }
                        view = this
                    }
                },
                onRelease = { web ->
                    web.saveState(saved)
                    view = null
                    web.destroy()
                },
            )
        }
    }

    picked?.let { pick ->
        // A magnet without a title cannot be judged, so both are offered.
        val untitled = pick is BrowserPick.Magnet && pick.name == pick.magnet.infoHash
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text(pick.name, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            text = { Text(str(R.string.add_to_torapp)) },
            confirmButton = {
                Row {
                    if (untitled || looksLikeVideo(pick.name)) {
                        TextButton(onClick = {
                            picked = null
                            onPick(pick, true)
                        }) { Text(str(R.string.stream_action)) }
                    }
                    TextButton(onClick = {
                        picked = null
                        onPick(pick, false)
                    }) { Text(str(R.string.download)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { picked = null }) { Text(str(R.string.cancel)) }
            },
        )
    }
}

private enum class DnsRelay { NOT_NEEDED, STARTING, READY, UNSUPPORTED }

/**
 * With a DNS service chosen, sends the browser through a relay on this device
 * that looks names up with it, for as long as the browser is open.
 */
@Composable
private fun rememberDnsRelay(): DnsRelay {
    val context = LocalContext.current
    var state by remember {
        mutableStateOf(
            when {
                !AppDns.active -> DnsRelay.NOT_NEEDED
                WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) ->
                    DnsRelay.STARTING
                else -> DnsRelay.UNSUPPORTED
            },
        )
    }
    DisposableEffect(Unit) {
        if (state != DnsRelay.STARTING) return@DisposableEffect onDispose {}
        val executor = ContextCompat.getMainExecutor(context)
        val proxy = runCatching { ConnectProxy(AppDns::lookup) }.getOrNull()
        if (proxy == null) {
            state = DnsRelay.UNSUPPORTED
            return@DisposableEffect onDispose {}
        }
        val config = ProxyConfig.Builder().addProxyRule("127.0.0.1:${proxy.port}").build()
        ProxyController.getInstance().setProxyOverride(config, executor) { state = DnsRelay.READY }
        onDispose {
            ProxyController.getInstance().clearProxyOverride(executor) {}
            proxy.close()
        }
    }
    return state
}

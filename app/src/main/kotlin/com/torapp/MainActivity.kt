package com.torapp

import com.torapp.R
import com.torapp.i18n.str
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.torapp.ui.TorAppRoot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val deepLink = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val route by deepLink.collectAsState()
            TorAppRoot(
                deepLinkRoute = route,
                onDeepLinkConsumed = { deepLink.value = null },
            )
        }
        // A recreated activity, or one reopened from Recents, still carries the
        // intent that first launched it. Handling it again would re-add the
        // magnet or repeat the deep link.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as TorApp).container.repository.onAppForeground()
    }

    override fun onStop() {
        super.onStop()
        val repository = (application as TorApp).container.repository
        repository.onAppBackground()
        repository.persistNow()
    }

    /**
     * Magnets from browsers/share sheets and imported .torrent content URIs
     * both go straight into the queue.
     */
    private fun handleIntent(intent: Intent?) {
        val container = (application as TorApp).container
        intent?.getStringExtra(EXTRA_ROUTE)?.takeIf { it.isNotBlank() }?.let {
            deepLink.value = it
            return
        }
        val torrentUri = torrentUriFrom(intent)
        if (torrentUri != null) {
            val displayName = displayName(torrentUri)
            lifecycleScope.launch {
                val ok = container.repository.importTorrent(torrentUri, displayName)
                Toast.makeText(
                    this@MainActivity,
                    if (ok) str(R.string.torrent_added) else str(R.string.could_not_read_torrent_file),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            return
        }

        val raw = when {
            intent?.data?.scheme == "magnet" -> intent.data?.toString()
            intent?.action == Intent.ACTION_SEND ->
                intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        }?.trim().orEmpty()
        if (raw.isEmpty()) return

        val magnet = Regex("magnet:\\?xt=urn:btih:[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
            .find(raw)?.value
            ?: raw
        if (!container.repository.addMagnet(magnet)) {
            Toast.makeText(this, str(R.string.no_magnet_or_info_hash_found), Toast.LENGTH_SHORT).show()
        }
    }

    private fun torrentUriFrom(intent: Intent?): Uri? {
        if (intent == null) return null
        val data = intent.data
        val mime = intent.type
        val isTorrentMime = mime == "application/x-bittorrent"
        val path = data?.path ?: data?.lastPathSegment
        val isTorrentPath = path?.endsWith(".torrent", ignoreCase = true) == true
        return when {
            intent.action == Intent.ACTION_VIEW && data != null &&
                (isTorrentMime || isTorrentPath) -> data
            intent.action == Intent.ACTION_SEND && isTorrentMime -> {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
            }
            else -> null
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    companion object {
        const val EXTRA_ROUTE = "com.torapp.extra.ROUTE"
    }
}

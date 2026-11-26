package com.torapp

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.torapp.ui.TorAppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { TorAppRoot() }
        handleIntent(intent)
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
     * A magnet opened from a browser, or pasted through Android's share sheet,
     * goes straight into the queue. A .torrent content URI is not handled yet;
     * the toast says so rather than silently doing nothing.
     */
    private fun handleIntent(intent: Intent?) {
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
        val container = (application as TorApp).container
        if (!container.repository.addMagnet(magnet)) {
            Toast.makeText(this, "No magnet or info hash found", Toast.LENGTH_SHORT).show()
        }
    }
}

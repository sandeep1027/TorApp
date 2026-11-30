package com.torapp.stream

import android.util.Log
import com.torapp.data.DownloadRepository
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The one item currently offered to the local network. */
data class ShareSession(val id: String, val name: String, val url: String)

/**
 * Serves the videos of a single download to other devices on the same network,
 * at an address that contains a random code.
 *
 * It exists only while the user is sharing. It listens on the device's private
 * network address, answers only private addresses, and shuts itself down after
 * repeated wrong codes. Traffic is plain HTTP, so the code keeps strangers out
 * but does not hide what is sent from someone watching the network.
 */
class LanShare(
    private val repository: DownloadRepository,
    private val streams: StreamServer,
) {
    private class Active(val socket: ServerSocket, val code: String, val session: ShareSession) {
        val failures = AtomicInteger()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val random = SecureRandom()
    private val _session = MutableStateFlow<ShareSession?>(null)
    val session: StateFlow<ShareSession?> = _session.asStateFlow()

    @Volatile
    private var active: Active? = null

    /** Start sharing [id], replacing anything shared before. Null if there is no network. */
    @Synchronized
    fun start(id: String, name: String): ShareSession? {
        stop()
        val address = privateAddress() ?: return null
        val socket = runCatching { ServerSocket(PORT, BACKLOG, address) }
            .recoverCatching { ServerSocket(0, BACKLOG, address) }
            .onFailure { Log.w(TAG, "could not open the sharing port", it) }
            .getOrNull() ?: return null
        val code = buildString {
            repeat(CODE_LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        }
        val url = "http://${address.hostAddress}:${socket.localPort}/$code"
        val started = Active(socket, code, ShareSession(id, name, url))
        active = started
        _session.value = started.session
        scope.launch { accept(started) }
        return started.session
    }

    @Synchronized
    fun stop() {
        runCatching { active?.socket?.close() }
        active = null
        _session.value = null
    }

    private fun accept(share: Active) {
        while (!share.socket.isClosed) {
            val client = runCatching { share.socket.accept() }.getOrNull() ?: break
            scope.launch { handle(share, client) }
        }
    }

    private suspend fun handle(share: Active, client: Socket) {
        if (!client.inetAddress.isPrivatePeer()) {
            runCatching { client.close() }
            return
        }
        streams.withRequest(client) { socket, request ->
            val segments = request.segments
            // Browsers ask for this on their own; it is not a guess at the code.
            if (segments.firstOrNull() == "favicon.ico") {
                streams.sendError(socket, 404, "Not Found", "none")
                return@withRequest
            }
            if (active !== share || segments.firstOrNull() != share.code) {
                streams.sendError(socket, 404, "Not Found", "wrong code")
                if (share.failures.incrementAndGet() >= MAX_FAILURES) {
                    Log.w(TAG, "too many wrong codes; sharing stopped")
                    if (active === share) stop()
                }
                return@withRequest
            }
            val key = segments.getOrNull(1)?.toIntOrNull()
            if (key == null) {
                sendIndex(socket, share, request.method == "HEAD")
            } else {
                streams.serve(socket, request, share.session.id, key)
            }
        }
    }

    private fun sendIndex(socket: Socket, share: Active, head: Boolean) {
        val items = repository.mediaChoices(share.session.id).joinToString("") { choice ->
            val file = File(choice.path).name
            val link = "/${share.code}/${choice.key}/" +
                URLEncoder.encode(file, "UTF-8").replace("+", "%20")
            "<li><a href=\"$link\">${escape(file)}</a></li>"
        }
        val body = (
            "<!doctype html><meta charset=\"utf-8\">" +
                "<meta name=\"viewport\" content=\"width=device-width\">" +
                "<title>TorPlayer</title><body style=\"font-family:sans-serif;padding:16px\">" +
                "<h2>${escape(share.session.name)}</h2><ul>$items</ul>"
            ).toByteArray(Charsets.UTF_8)
        val out = socket.getOutputStream()
        out.write(
            (
                "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                    "Content-Length: ${body.size}\r\nCache-Control: no-store\r\n" +
                    "Referrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
                ).toByteArray(Charsets.US_ASCII),
        )
        if (!head) out.write(body)
        out.flush()
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /** The Wi-Fi or Ethernet address on a home network, never a mobile or VPN one. */
    private fun privateAddress(): InetAddress? = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback }
            .filter { it.name.startsWith("wlan") || it.name.startsWith("eth") }
            .sortedByDescending { it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.asSequence() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
    }.getOrNull()

    private fun InetAddress.isPrivatePeer(): Boolean =
        isSiteLocalAddress || isLoopbackAddress || isLinkLocalAddress

    private companion object {
        const val TAG = "TorAppShare"
        const val PORT = 8765
        const val BACKLOG = 16
        const val CODE_LENGTH = 8
        const val MAX_FAILURES = 20
        // No letters or digits that are easy to confuse when typed.
        const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"
    }
}

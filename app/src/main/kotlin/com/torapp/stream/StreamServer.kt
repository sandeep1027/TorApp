package com.torapp.stream

import android.content.Context
import android.util.Log
import com.torapp.data.DownloadRepository
import com.torapp.data.StreamEntry
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * A tiny loopback HTTP server so an external player (Just Player, VLC, a
 * browser) can stream a torrent's media file with Range support. Completed
 * history items are served in full; active downloads are served up to the
 * contiguous downloaded prefix and a range request that starts beyond it waits
 * briefly for sequential download to catch up.
 *
 * Bound to 127.0.0.1 only, with an unguessable token in the path.
 */
class StreamServer(
    context: Context,
    private val repository: DownloadRepository,
) {
    data class Info(val port: Int, val token: String)

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(MAX_CLIENTS)
    private val active = AtomicInteger(0)
    private val _activeStreams = MutableStateFlow(0)
    val activeStreams: StateFlow<Int> = _activeStreams.asStateFlow()

    @Volatile
    private var socket: ServerSocket? = null
    @Volatile
    private var serverInfo: Info? = null
    private var acceptJob: Job? = null

    @Synchronized
    fun ensureStarted(): Info? {
        serverInfo?.let { return it }
        return runCatching {
            val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            val info = Info(server.localPort, UUID.randomUUID().toString().replace("-", ""))
            socket = server
            serverInfo = info
            acceptJob = scope.launch { acceptLoop(server, info.token) }
            info
        }.onFailure {
            Log.w(TAG, "could not start stream server", it)
        }.getOrNull()
    }

    /**
     * URL for the largest playable file of [id]. Returns null until metadata and
     * at least one playable file exist; the player can then issue Range requests
     * while the download continues.
     */
    fun urlFor(id: String, mediaIndex: Int = 0): String? {
        val info = ensureStarted() ?: return null
        val entry = repository.streamEntry(id, mediaIndex) ?: return null
        val name = URLEncoder.encode(entry.name, "UTF-8").replace("+", "%20")
        return "http://127.0.0.1:${info.port}/s/${info.token}/$id/$mediaIndex/$name"
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { socket?.close() }
        socket = null
        serverInfo = null
    }

    private suspend fun acceptLoop(server: ServerSocket, token: String) {
        while (scope.isActive && !server.isClosed) {
            val client = try {
                server.accept()
            } catch (e: SocketException) {
                break
            } catch (e: Exception) {
                Log.w(TAG, "accept failed", e)
                continue
            }
            scope.launch { handle(client, token) }
        }
    }

    private suspend fun handle(client: Socket, token: String) {
        if (!gate.tryAcquire()) {
            runCatching { client.use { sendError(it, 503, "Service Unavailable", "busy") } }
            return
        }
        try {
            client.use { socket ->
                socket.soTimeout = HEADER_TIMEOUT_MS
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(' ').filter { it.isNotEmpty() }
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                if (method != "GET" && method != "HEAD") {
                    sendError(socket, 405, "Method Not Allowed", "GET or HEAD only")
                    return
                }
                val headers = readHeaders(reader)
                val path = parts[1].substringBefore('?')
                val segments = path.split('/').filter { it.isNotEmpty() }
                if (segments.size < 4 || segments[0] != "s" || segments[1] != token) {
                    sendError(socket, 404, "Not Found", "unknown stream")
                    return
                }
                val id = segments[2]
                if (!ID_RE.matches(id)) {
                    sendError(socket, 404, "Not Found", "bad id")
                    return
                }
                val mediaIndex = segments[3].toIntOrNull() ?: 0
                val initial = repository.streamEntry(id, mediaIndex)
                if (initial == null) {
                    sendError(socket, 404, "Not Found", "no playable file")
                    return
                }

                if (method == "HEAD") {
                    val total = initial.size
                    val range = parseRange(headers["range"], total)
                    val length = if (range != null) {
                        (range.end - range.start + 1).coerceAtLeast(0)
                    } else {
                        total
                    }
                    sendHeaders(socket, initial, range, total, length, head = true)
                    return
                }

                val total = initial.size
                val range = parseRange(headers["range"], total)
                if (range != null && (range.start >= total || range.end < range.start)) {
                    sendError(socket, 416, "Range Not Satisfiable", "range outside file", total)
                    return
                }
                if (range == null && !initial.complete && initial.available < total) {
                    sendError(socket, 503, "Service Unavailable", "still downloading", retry = true)
                    return
                }

                val start = range?.start ?: 0L
                val requestedEnd = (range?.end ?: (total - 1)).coerceAtMost(total - 1)
                if (!initial.complete && initial.torrentFileIndex >= 0) {
                    repository.prioritizeStream(id, initial.torrentFileIndex, start)
                }
                Log.d(
                    TAG,
                    "REQ $id media=$mediaIndex start=$start end=$requestedEnd " +
                        "available=${initial.available}/${initial.size} complete=${initial.complete}",
                )
                active.incrementAndGet()
                _activeStreams.value = active.get()
                try {
                    val entry = awaitAvailable(id, mediaIndex, start) ?: run {
                        sendError(socket, 404, "Not Found", "stream disappeared")
                        return
                    }
                    if (!entry.complete && entry.available <= start) {
                        sendError(socket, 503, "Service Unavailable", "still downloading", retry = true)
                        return
                    }
                    Log.d(
                        TAG,
                        "GET $id range=$start-$requestedEnd available=${entry.available}/${entry.size} complete=${entry.complete}",
                    )
                    sendHeaders(
                        socket,
                        entry,
                        range,
                        total,
                        requestedEnd - start + 1,
                        head = false,
                    )
                    sendBody(socket, id, mediaIndex, entry, start, requestedEnd)
                } finally {
                    active.decrementAndGet()
                    _activeStreams.value = active.get()
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "stream request ended: ${e.message}")
        } finally {
            gate.release()
        }
    }

    private suspend fun awaitAvailable(id: String, mediaIndex: Int, start: Long): StreamEntry? {        val deadline = System.currentTimeMillis() + WAIT_FOR_PIECE_MS
        while (true) {
            val entry = repository.streamEntry(id, mediaIndex) ?: return null
            if (entry.complete || entry.available > start) return entry
            if (System.currentTimeMillis() >= deadline) return entry
            delay(200)
        }
    }

    private fun sendHeaders(
        socket: Socket,
        entry: StreamEntry,
        range: ByteRange?,
        total: Long,
        length: Long,
        head: Boolean,
    ) {
        val status = if (range != null) 206 else 200
        val reason = if (range != null) "Partial Content" else "OK"
        val out = socket.getOutputStream()
        val headers = linkedMapOf(
            "Content-Type" to entry.mime,
            "Accept-Ranges" to "bytes",
            "Content-Length" to length.toString(),
            "Cache-Control" to "no-store",
            "Content-Disposition" to "inline; filename=\"${entry.name.replace("\"", "'")}\"",
        )
        if (range != null) {
            headers["Content-Range"] = "bytes ${range.start}-${range.end}/$total"
        }
        val headText = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            headers.forEach { (key, value) -> append(key).append(": ").append(value).append("\r\n") }
            append("Connection: close\r\n\r\n")
        }
        out.write(headText.toByteArray(Charsets.US_ASCII))
        out.flush()
        if (head) return
    }

    /**
     * Keep the response open for an in-progress file: write the requested range
     * as pieces arrive, waiting between chunks. This is what lets a player start
     * at 4% and continue while the torrent downloads, instead of getting a short
     * range or a 503.
     */
    private suspend fun sendBody(
        socket: Socket,
        id: String,
        mediaIndex: Int,
        entry: StreamEntry,
        start: Long,
        end: Long,
    ) {
        RandomAccessFile(entry.file, "r").use { file ->
            val out = BufferedOutputStream(socket.getOutputStream(), 64 * 1024)
            val buffer = ByteArray(64 * 1024)
            var offset = start
            var sinceFlush = 0
            var lastProgress = System.currentTimeMillis()
            while (offset <= end && currentCoroutineContext().isActive) {
                val current = repository.streamEntry(id, mediaIndex) ?: break
                val availableEnd = if (current.complete) {
                    current.size - 1
                } else {
                    current.available - 1
                }
                if (availableEnd < offset) {
                    if (System.currentTimeMillis() - lastProgress > STREAM_STALL_MS) break
                    delay(250)
                    continue
                }
                val chunkEnd = minOf(end, availableEnd)
                val want = minOf(buffer.size.toLong(), chunkEnd - offset + 1).toInt()
                file.seek(offset)
                val read = file.read(buffer, 0, want)
                if (read <= 0) {
                    if (System.currentTimeMillis() - lastProgress > STREAM_STALL_MS) break
                    delay(100)
                    continue
                }
                out.write(buffer, 0, read)
                offset += read
                sinceFlush += read
                lastProgress = System.currentTimeMillis()
                if (sinceFlush >= 1 shl 20) {
                    out.flush()
                    sinceFlush = 0
                }
            }
            out.flush()
        }
    }

    private fun sendError(
        socket: Socket,
        status: Int,
        reason: String,
        message: String,
        total: Long? = null,
        retry: Boolean = false,
    ) {
        val body = "$message\n".toByteArray(Charsets.UTF_8)
        val out = socket.getOutputStream()
        val head = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            if (total != null) append("Content-Range: bytes */").append(total).append("\r\n")
            if (retry) append("Retry-After: 2\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun readHeaders(reader: BufferedReader): Map<String, String> {
        val headers = HashMap<String, String>()
        var count = 0
        while (count++ < MAX_HEADERS) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            headers[line.substring(0, colon).trim().lowercase()] =
                line.substring(colon + 1).trim()
        }
        return headers
    }

    private data class ByteRange(val start: Long, val end: Long)

    private fun parseRange(header: String?, total: Long): ByteRange? {
        if (header == null || total <= 0) return null
        val raw = header.trim()
        if (!raw.startsWith("bytes=", ignoreCase = true)) return null
        val spec = raw.substringAfter('=').substringBefore(',').trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val startRaw = spec.substring(0, dash).trim()
        val endRaw = spec.substring(dash + 1).trim()
        if (startRaw.isEmpty()) {
            val suffix = endRaw.toLongOrNull() ?: return null
            if (suffix <= 0) return null
            return ByteRange((total - suffix).coerceAtLeast(0), total - 1)
        }
        val start = startRaw.toLongOrNull() ?: return null
        val end = if (endRaw.isEmpty()) total - 1 else (endRaw.toLongOrNull() ?: total - 1)
        return ByteRange(start, end.coerceAtMost(total - 1))
    }

    private companion object {
        const val TAG = "TorAppStream"
        const val MAX_CLIENTS = 8
        const val MAX_HEADERS = 64
        const val HEADER_TIMEOUT_MS = 15_000
        const val WAIT_FOR_PIECE_MS = 30_000L
        const val STREAM_STALL_MS = 120_000L
        val ID_RE = Regex("^[a-f0-9]{40}$")
    }
}

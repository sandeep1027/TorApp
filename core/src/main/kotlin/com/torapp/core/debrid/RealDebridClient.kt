package com.torapp.core.debrid

import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.HttpResponse
import com.torapp.core.net.queryString
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Real-Debrid: add a magnet, select the largest video, wait for `downloaded`,
 * then unrestrict the resulting hoster link.
 */
class RealDebridClient(
    private val fetcher: HttpFetcher,
    private val apiKey: String,
) : DebridClient {
    override val provider: DebridProvider = DebridProvider.REAL_DEBRID

    private val headers = mapOf(
        "Authorization" to "Bearer $apiKey",
        "Accept" to "application/json",
    )

    override suspend fun account(): DebridAccount {
        val data = json(fetcher.get("$BASE/user", headers), "account")
        return DebridAccount(
            provider = provider,
            label = data.string("username") ?: data.string("email") ?: "Real-Debrid account",
            premium = data.int("premium") == 1,
            expiresAt = data.string("expiration"),
            detail = data.int("points")?.let { "Points: $it" },
        )
    }

    override suspend fun resolveTorrent(
        magnet: String,
        cachedOnly: Boolean,
        onProgress: (String) -> Unit,
        pollMillis: Long,
        timeoutMillis: Long,
    ): DebridTorrent {
        if (cachedOnly && !isCached(magnet)) {
            throw DebridException(provider, "This torrent is not cached on Real-Debrid.")
        }
        onProgress("Real-Debrid: adding magnet")
        val id = addMagnet(magnet)
        var lastStatus = "queued"
        val result = withTimeoutOrNull(timeoutMillis) {
            while (true) {
                val info = torrent(id)
                lastStatus = info.status
                onProgress("Real-Debrid: ${info.status} (${(info.progress * 100).toInt()}%)")
                when (info.status.lowercase()) {
                    "waiting_files_selection", "downloaded" ->
                        return@withTimeoutOrNull info.copy(ready = true)
                    "magnet_error", "error", "virus", "dead" ->
                        throw DebridException(
                            provider,
                            "Real-Debrid could not process this torrent ($lastStatus).",
                        )
                    else -> Unit
                }
                delay(pollMillis)
            }
            @Suppress("UNREACHABLE_CODE") null
        }
        return result ?: throw DebridException(
            provider,
            "Real-Debrid timed out after ${timeoutMillis / 1000}s while the torrent was $lastStatus.",
        )
    }

    override suspend fun resolveFile(
        torrent: DebridTorrent,
        file: DebridFile,
    ): DebridResolution {
        selectFiles(torrent.id, listOf(file.id))
        val ready = awaitDownloaded(torrent.id)
        val link = ready.links.firstOrNull()
            ?: throw DebridException(provider, "Real-Debrid returned no hoster link.")
        return unrestrict(torrent.id, torrent.name, file, link)
    }

    override suspend fun resolveFiles(
        torrent: DebridTorrent,
        files: List<DebridFile>,
    ): List<DebridResolution> {
        if (files.isEmpty()) return emptyList()
        selectFiles(torrent.id, files.map { it.id })
        val ready = awaitDownloaded(torrent.id)
        if (ready.links.size < files.size) {
            throw DebridException(provider, "Real-Debrid returned fewer links than selected files.")
        }
        return files.mapIndexed { index, file ->
            unrestrict(torrent.id, torrent.name, file, ready.links[index])
        }
    }

    private suspend fun awaitDownloaded(torrentId: String): DebridTorrent {
        val result = withTimeoutOrNull(120_000L) {
            while (true) {
                val info = torrent(torrentId)
                when (info.status.lowercase()) {
                    "downloaded" -> return@withTimeoutOrNull info.copy(ready = true)
                    "magnet_error", "error", "virus", "dead" ->
                        throw DebridException(provider, "Real-Debrid could not download this selection.")
                    else -> Unit
                }
                delay(2_000L)
            }
            @Suppress("UNREACHABLE_CODE") null
        }
        return result ?: throw DebridException(provider, "Real-Debrid timed out making the selection ready.")
    }

    private suspend fun isCached(magnet: String): Boolean {
        val hash = Regex("urn:btih:([a-fA-F0-9]{40})", RegexOption.IGNORE_CASE)
            .find(magnet)
            ?.groupValues
            ?.getOrNull(1)
            ?: return false
        val response = fetcher.get("$BASE/torrents/instantAvailability/$hash", headers)
        if (!response.ok) return false
        val root = runCatching { parseJsonObject(response.body) }.getOrNull() ?: return false
        val entry = root.entries
            .firstOrNull { it.key.equals(hash, ignoreCase = true) }
            ?.value
            ?.asObjectOrNull()
            ?: return false
        val rd = runCatching { entry["rd"]?.jsonArray }.getOrNull() ?: return false
        return rd.isNotEmpty()
    }

    private suspend fun addMagnet(magnet: String): String {
        val response = fetcher.post(
            url = "$BASE/torrents/addMagnet",
            body = queryString(listOf("magnet" to magnet)),
            headers = headers,
        )
        return json(response, "add magnet").string("id")
            ?: throw DebridException(provider, "Real-Debrid returned no torrent id.")
    }

    private suspend fun torrent(id: String): DebridTorrent {
        val data = json(fetcher.get("$BASE/torrents/info/$id", headers), "torrent status")
        val files = data.objects("files").mapIndexed { index, file ->
            val rawPath = file.string("path") ?: "file-$index"
            DebridFile(
                id = file.long("id")?.toString() ?: file.int("id")?.toString() ?: index.toString(),
                name = rawPath.fileName(),
                path = rawPath.trimStart('/'),
                bytes = file.long("bytes") ?: 0,
            )
        }
        val status = data.string("status") ?: "unknown"
        return DebridTorrent(
            id = data.long("id")?.toString() ?: id,
            name = data.string("filename") ?: files.firstOrNull()?.name ?: id,
            status = status,
            progress = progressFraction(
                data.float("progress"),
                finished = status.equals("downloaded", ignoreCase = true),
            ),
            files = files,
            links = data.strings("links"),
            ready = status.equals("downloaded", ignoreCase = true),
        )
    }

    private suspend fun selectFiles(id: String, fileIds: List<String>) {
        val response = fetcher.post(
            url = "$BASE/torrents/selectFiles/$id",
            body = queryString(listOf("files" to fileIds.joinToString(","))),
            headers = headers,
        )
        if (!response.ok) throw error(response, "select files")
    }

    private suspend fun unrestrict(
        torrentId: String,
        torrentName: String,
        file: DebridFile,
        link: String,
    ): DebridResolution {
        val data = json(
            fetcher.post(
                url = "$BASE/unrestrict/link",
                body = queryString(listOf("link" to link)),
                headers = headers,
            ),
            "unrestrict link",
        )
        val filename = data.string("filename") ?: file.name
        val size = data.long("filesize") ?: file.bytes
        return DebridResolution(
            provider = provider,
            torrentId = torrentId,
            torrentName = torrentName,
            file = file.copy(name = filename, bytes = size),
            directUrl = requireUrl(data.string("download"), provider),
        )
    }

    private fun json(response: HttpResponse, action: String): JsonObject {
        if (!response.ok) throw error(response, action)
        return runCatching { parseJsonObject(response.body) }.getOrElse {
            throw DebridException(provider, "Real-Debrid returned invalid JSON for $action.")
        }
    }

    private fun error(response: HttpResponse, action: String): DebridException {
        val root = runCatching { parseJsonObject(response.body) }.getOrNull()
        return DebridException(
            provider = provider,
            message = root?.string("error")
                ?: root?.string("detail")
                ?: "Real-Debrid $action failed (HTTP ${response.status}).",
            code = root?.string("error_code"),
            status = response.status,
        )
    }

    private companion object {
        const val BASE = "https://api.real-debrid.com/rest/1.0"
    }
}

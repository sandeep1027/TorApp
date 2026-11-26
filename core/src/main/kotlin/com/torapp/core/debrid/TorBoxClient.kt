package com.torapp.core.debrid

import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.HttpResponse
import com.torapp.core.net.queryString
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * TorBox: add a magnet, poll /torrents/mylist until the torrent is present,
 * then request a CDN link for the largest video file.
 */
class TorBoxClient(
    private val fetcher: HttpFetcher,
    private val apiKey: String,
) : DebridClient {
    override val provider: DebridProvider = DebridProvider.TORBOX

    private val headers = mapOf(
        "Authorization" to "Bearer $apiKey",
        "Accept" to "application/json",
    )

    override suspend fun account(): DebridAccount {
        val data = envelope(fetcher.get("$BASE/v1/api/user/me", headers), "account")
            .asObjectOrNull()
            ?: throw DebridException(provider, "TorBox returned no account data.")
        return DebridAccount(
            provider = provider,
            label = data.string("email") ?: data.string("base_email") ?: "TorBox account",
            premium = data.bool("is_subscribed") ?: true,
            expiresAt = data.string("premium_expires_at"),
        )
    }

    override suspend fun resolveMagnet(
        magnet: String,
        onProgress: (String) -> Unit,
        pollMillis: Long,
        timeoutMillis: Long,
    ): DebridResolution {
        onProgress("TorBox: adding magnet")
        val added = createTorrent(magnet)
        var lastStatus = "queued"
        val result = withTimeoutOrNull(timeoutMillis) {
            while (true) {
                val torrent = torrent(added.id)
                lastStatus = torrent.status
                onProgress("TorBox: ${torrent.status} (${(torrent.progress * 100).toInt()}%)")
                if (torrent.ready) {
                    val file = chooseDebridFile(torrent.files)
                        ?: throw DebridException(provider, "TorBox returned no files for this torrent.")
                    onProgress("TorBox: creating a link for ${file.name}")
                    return@withTimeoutOrNull resolution(added.id, torrent.name, file)
                }
                delay(pollMillis)
            }
            @Suppress("UNREACHABLE_CODE") null
        }
        return result ?: throw DebridException(
            provider,
            "TorBox timed out after ${timeoutMillis / 1000}s while the torrent was $lastStatus.",
        )
    }

    private suspend fun createTorrent(magnet: String): AddedTorrent {
        val boundary = "----TorApp${System.nanoTime()}"
        val fields = listOf(
            "magnet" to magnet,
            "seed" to "3",
            "allow_zip" to "false",
            "as_queued" to "false",
            "add_only_if_cached" to "false",
        )
        val body = buildString {
            for ((name, value) in fields) {
                append("--").append(boundary).append("\r\n")
                append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
                append(value).append("\r\n")
            }
            append("--").append(boundary).append("--\r\n")
        }
        val response = fetcher.post(
            url = "$BASE/v1/api/torrents/createtorrent",
            body = body,
            contentType = "multipart/form-data; boundary=$boundary",
            headers = headers,
        )
        val data = envelope(response, "add torrent").asObjectOrNull()
            ?: throw DebridException(provider, "TorBox returned no torrent id.")
        val id = data.long("torrent_id")?.toString()
            ?: data.int("torrent_id")?.toString()
        if (id != null) return AddedTorrent(id)
        val hash = data.string("hash")
        if (hash != null) {
            findTorrentByHash(hash)?.let { return AddedTorrent(it) }
        }
        throw DebridException(
            provider,
            data.string("detail")
                ?: "TorBox queued this torrent instead of creating it. Try again when the queue clears.",
        )
    }

    private suspend fun findTorrentByHash(hash: String): String? {
        val response = fetcher.get(
            "$BASE/v1/api/torrents/mylist?" + queryString(
                listOf(
                    "bypass_cache" to "true",
                    "files" to "true",
                    "limit" to "1000",
                ),
            ),
            headers,
        )
        val data = envelope(response, "list torrents")
        val items = when (data) {
            is kotlinx.serialization.json.JsonArray -> data.mapNotNull { it.asObjectOrNull() }
            else -> data.asObjectOrNull()?.let { listOf(it) }.orEmpty()
        }
        return items.firstOrNull { it.string("hash").equals(hash, ignoreCase = true) }
            ?.let { it.long("id")?.toString() ?: it.int("id")?.toString() }
    }

    private suspend fun torrent(id: String): DebridTorrent {
        val response = fetcher.get(
            "$BASE/v1/api/torrents/mylist?" + queryString(
                listOf(
                    "id" to id,
                    "bypass_cache" to "true",
                    "files" to "true",
                ),
            ),
            headers,
        )
        val data = envelope(response, "torrent status")
        val item = when (data) {
            is kotlinx.serialization.json.JsonArray -> data.firstOrNull()?.asObjectOrNull()
            else -> data.asObjectOrNull()
        } ?: throw DebridException(provider, "TorBox returned no torrent status.")
        val finished = item.bool("download_finished") == true
        val status = item.string("download_state")
            ?: if (finished) "completed" else "unknown"
        val files = item.objects("files").mapIndexed { index, file ->
            val path = file.string("absolute_path") ?: file.string("name") ?: "file-$index"
            DebridFile(
                id = file.long("id")?.toString() ?: file.int("id")?.toString() ?: index.toString(),
                name = file.string("short_name") ?: file.string("name") ?: path.fileName(),
                path = path,
                bytes = file.long("size") ?: 0,
                mimeType = file.string("mimetype"),
            )
        }
        return DebridTorrent(
            id = item.long("id")?.toString() ?: id,
            name = item.string("name") ?: id,
            status = status,
            progress = progressFraction(item.float("progress"), finished),
            files = files,
            ready = finished ||
                item.bool("download_present") == true ||
                status.equals("cached", ignoreCase = true) ||
                status.equals("completed", ignoreCase = true) ||
                status.equals("finished", ignoreCase = true),
        )
    }

    private suspend fun resolution(id: String, name: String, file: DebridFile): DebridResolution {
        val url = "$BASE/v1/api/torrents/requestdl?" + queryString(
            listOf(
                "token" to apiKey,
                "torrent_id" to id,
                "file_id" to file.id,
                "redirect" to "false",
            ),
        )
        val response = fetcher.get(url, headers)
        val envelope = envelope(response, "download link")
        val direct = (envelope as? JsonPrimitive)?.contentOrNull
            ?: envelope.asObjectOrNull()?.string("url")
            ?: envelope.asObjectOrNull()?.string("download")
        return DebridResolution(
            provider = provider,
            torrentId = id,
            torrentName = name,
            file = file,
            directUrl = requireUrl(direct, provider),
        )
    }

    private fun envelope(response: HttpResponse, action: String): JsonElement {
        val root = runCatching { parseJsonObject(response.body) }.getOrNull()
        val detail = root?.string("detail") ?: root?.string("error")
        if (!response.ok || root?.bool("success") == false) {
            throw DebridException(
                provider = provider,
                message = detail ?: "TorBox $action failed (HTTP ${response.status}).",
                code = root?.string("error"),
                status = response.status,
            )
        }
        return root?.get("data") ?: JsonNull
    }

    private data class AddedTorrent(val id: String)

    private companion object {
        const val BASE = "https://api.torbox.app"
    }
}

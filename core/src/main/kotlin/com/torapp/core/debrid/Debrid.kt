package com.torapp.core.debrid

import com.torapp.core.net.HttpFetcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

enum class DebridProvider {
    TORBOX,
    REAL_DEBRID,
}

data class DebridAccount(
    val provider: DebridProvider,
    val label: String,
    val premium: Boolean,
    val expiresAt: String? = null,
    /** Optional plan/usage detail surfaced in Settings. */
    val detail: String? = null,
)

data class DebridFile(
    val id: String,
    val name: String,
    val path: String,
    val bytes: Long,
    val mimeType: String? = null,
)

data class DebridTorrent(
    val id: String,
    val name: String,
    val status: String,
    val progress: Float,
    val files: List<DebridFile>,
    val links: List<String> = emptyList(),
    val ready: Boolean = false,
)

data class DebridResolution(
    val provider: DebridProvider,
    val torrentId: String,
    val torrentName: String,
    val file: DebridFile,
    val directUrl: String,
)

class DebridException(
    val provider: DebridProvider,
    message: String,
    val code: String? = null,
    val status: Int? = null,
) : Exception(message)

interface DebridClient {
    val provider: DebridProvider

    suspend fun account(): DebridAccount

    /**
     * Add [magnet] and wait until the provider has file metadata. It returns
     * the file list without selecting or unrestricting a file. Set
     * [cachedOnly] to reject torrents that are not already cached.
     */
    suspend fun resolveTorrent(
        magnet: String,
        cachedOnly: Boolean = false,
        onProgress: (String) -> Unit = {},
        pollMillis: Long = 2_000,
        timeoutMillis: Long = 120_000,
    ): DebridTorrent

    /** Select and unrestrict one file from [torrent]. */
    suspend fun resolveFile(torrent: DebridTorrent, file: DebridFile): DebridResolution

    /** Select and unrestrict several files in one provider operation when possible. */
    suspend fun resolveFiles(
        torrent: DebridTorrent,
        files: List<DebridFile>,
    ): List<DebridResolution> = files.map { resolveFile(torrent, it) }

    /**
     * Convenience for the legacy one-file flow: choose the largest video,
     * then resolve it.
     */
    suspend fun resolveMagnet(
        magnet: String,
        onProgress: (String) -> Unit = {},
        pollMillis: Long = 2_000,
        timeoutMillis: Long = 120_000,
    ): DebridResolution {
        val torrent = resolveTorrent(
            magnet = magnet,
            cachedOnly = false,
            onProgress = onProgress,
            pollMillis = pollMillis,
            timeoutMillis = timeoutMillis,
        )
        val file = chooseDebridFile(torrent.files)
            ?: throw DebridException(provider, "$provider returned no files for this torrent.")
        return resolveFile(torrent, file)
    }
}

fun createDebridClient(
    provider: DebridProvider,
    token: String,
    fetcher: HttpFetcher,
): DebridClient = when (provider) {
    DebridProvider.TORBOX -> TorBoxClient(fetcher, token)
    DebridProvider.REAL_DEBRID -> RealDebridClient(fetcher, token)
}

/** The largest video file, or the largest file when nothing looks playable. */
fun chooseDebridFile(files: List<DebridFile>): DebridFile? {
    val videos = files.filter { it.isVideo() }
    return (videos.ifEmpty { files }).maxByOrNull { it.bytes }
}

fun DebridFile.isVideo(): Boolean =
    mimeType?.startsWith("video/", ignoreCase = true) == true ||
        name.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS

private val VIDEO_EXTENSIONS = setOf(
    "mp4", "m4v", "mkv", "avi", "mov", "webm", "wmv", "flv", "ts", "m2ts", "mpg", "mpeg",
)

internal fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

internal fun JsonObject.long(key: String): Long? =
    (this[key] as? JsonPrimitive)?.longOrNull

internal fun JsonObject.int(key: String): Int? =
    (this[key] as? JsonPrimitive)?.intOrNull

internal fun JsonObject.float(key: String): Float? =
    (this[key] as? JsonPrimitive)?.floatOrNull

internal fun JsonObject.bool(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.objects(key: String): List<JsonObject> =
    runCatching { this[key]?.jsonArray?.mapNotNull { it as? JsonObject } ?: emptyList() }
        .getOrDefault(emptyList())

internal fun JsonObject.strings(key: String): List<String> =
    runCatching {
        this[key]?.jsonArray
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }.getOrDefault(emptyList())

internal fun JsonObject.obj(key: String): JsonObject? = this[key].asObjectOrNull()

internal fun parseJsonObject(body: String): JsonObject =
    runCatching { kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject }
        .getOrElse { throw IllegalStateException("Invalid JSON response", it) }

internal fun progressFraction(raw: Float?, finished: Boolean = false): Float {
    if (finished) return 1f
    val value = raw ?: 0f
    return if (value > 1f) (value / 100f).coerceIn(0f, 1f) else value.coerceIn(0f, 1f)
}

internal fun String.fileName(): String = substringAfterLast('/').ifBlank { this }

internal suspend fun awaitResolution(
    provider: DebridProvider,
    timeoutMillis: Long,
    pollMillis: Long,
    onProgress: (String) -> Unit,
    poll: suspend () -> DebridResolution?,
    status: () -> String,
): DebridResolution {
    var lastStatus = "starting"
    val result = withTimeoutOrNull(timeoutMillis) {
        while (true) {
            val value = poll()
            if (value != null) return@withTimeoutOrNull value
            lastStatus = status()
            onProgress("$provider: $lastStatus")
            delay(pollMillis)
        }
        @Suppress("UNREACHABLE_CODE") null
    }
    return result ?: throw DebridException(
        provider,
        "Timed out after ${timeoutMillis / 1000}s while waiting for the provider ($lastStatus).",
    )
}

internal fun requireUrl(value: String?, provider: DebridProvider): String =
    value?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        ?: throw DebridException(provider, "Provider returned no direct HTTP link.")

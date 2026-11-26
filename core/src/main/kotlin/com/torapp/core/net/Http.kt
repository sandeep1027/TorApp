package com.torapp.core.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.random.Random

const val USER_AGENT = "TorApp/0.1 (+https://github.com/sandeep1027/TorApp)"

data class HttpResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap(),
) {
    val ok: Boolean get() = status in 200..299
}

class HttpException(
    val status: Int,
    message: String,
    /** True when retrying cannot help (blocked, or a Retry-After past the cap). */
    val fatal: Boolean = false,
) : Exception(message)

/** A minimal HTTP surface the source adapters and debrid clients depend on. */
interface HttpFetcher {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): HttpResponse

    /**
     * POST is deliberately not retried by [RetryingHttpFetcher]: adding a
     * magnet to a debrid provider is not idempotent.
     */
    suspend fun post(
        url: String,
        body: String,
        contentType: String = "application/x-www-form-urlencoded",
        headers: Map<String, String> = emptyMap(),
    ): HttpResponse = throw UnsupportedOperationException("POST is not supported by ${this::class.simpleName}")
}

/**
 * Retries transient failures with exponential backoff and jitter, mirroring
 * torlink's fetchResilient. A Retry-After longer than [capMs] is refused rather
 * than slept through, so an invite-only index cannot hold a search for a day.
 */
class RetryingHttpFetcher(
    private val delegate: HttpFetcher,
    private val retries: Int = 3,
    private val baseMs: Long = 500,
    private val capMs: Long = 20_000,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
) : HttpFetcher {

    override suspend fun get(url: String, headers: Map<String, String>): HttpResponse {
        var last: Throwable? = null
        for (attempt in 0..retries) {
            try {
                val response = delegate.get(url, headers)
                if (response.status !in RETRY_STATUS) return response

                val server = response.headers["server"].orEmpty().lowercase()
                if (response.status == 503 &&
                    (server.contains("ddos-guard") || server.contains("cloudflare"))
                ) {
                    throw HttpException(
                        response.status,
                        "Request to $url blocked by $server (HTTP ${response.status}).",
                        fatal = true,
                    )
                }
                if (attempt >= retries) {
                    throw HttpException(
                        response.status,
                        "Request to $url failed after $retries retries (HTTP ${response.status}).",
                    )
                }
                val retryAfter = parseRetryAfterSeconds(response.headers["retry-after"])
                if (retryAfter != null) {
                    val retryAfterMs = retryAfter * 1000
                    if (retryAfterMs > capMs) {
                        throw HttpException(
                            response.status,
                            "Request to $url was told to retry in ${retryAfter}s (HTTP ${response.status}).",
                            fatal = true,
                        )
                    }
                    sleep(maxOf(backoffDelay(attempt), retryAfterMs))
                } else {
                    sleep(backoffDelay(attempt))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (e.fatal) throw e
                if (e.status != 0 && e.status !in RETRY_STATUS) throw e
                last = e
                if (attempt >= retries) throw e
            } catch (e: Exception) {
                last = e
                if (attempt >= retries) throw e
                sleep(backoffDelay(attempt))
            }
        }
        throw last ?: HttpException(0, "no response from $url")
    }

    override suspend fun post(
        url: String,
        body: String,
        contentType: String,
        headers: Map<String, String>,
    ): HttpResponse = delegate.post(url, body, contentType, headers)

    private fun backoffDelay(attempt: Int): Long {
        val exp = minOf(capMs, baseMs * (1L shl attempt.coerceAtMost(20)))
        return if (exp <= 0) 0 else Random.nextLong(0, exp + 1)
    }

    companion object {
        val RETRY_STATUS = setOf(408, 425, 429, 500, 502, 503, 504)
    }
}

fun parseRetryAfterSeconds(value: String?): Long? {
    val raw = value?.trim() ?: return null
    return raw.toLongOrNull()?.takeIf { it >= 0 }
}

/** RFC 3986 percent-encoding for query keys and values. */
fun percentEncode(input: String): String {
    val out = StringBuilder(input.length)
    for (byte in input.encodeToByteArray()) {
        val c = byte.toInt() and 0xff
        val ch = c.toChar()
        if (ch.isLetterOrDigit() && c < 128 || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
            out.append(ch)
        } else {
            out.append('%')
            out.append(HEX[c ushr 4])
            out.append(HEX[c and 0x0f])
        }
    }
    return out.toString()
}

fun percentDecode(input: String): String {
    val bytes = ArrayList<Byte>(input.length)
    var i = 0
    while (i < input.length) {
        val ch = input[i]
        if (ch == '%' && i + 2 < input.length) {
            val hi = hexValue(input[i + 1])
            val lo = hexValue(input[i + 2])
            if (hi >= 0 && lo >= 0) {
                bytes.add(((hi shl 4) or lo).toByte())
                i += 3
                continue
            }
        }
        if (ch == '+') {
            bytes.add(' '.code.toByte())
        } else {
            for (b in ch.toString().encodeToByteArray()) bytes.add(b)
        }
        i++
    }
    return bytes.toByteArray().decodeToString()
}

fun queryString(params: List<Pair<String, String>>): String =
    params.joinToString("&") { (k, v) -> "${percentEncode(k)}=${percentEncode(v)}" }

private fun hexValue(c: Char): Int = when (c) {
    in '0'..'9' -> c - '0'
    in 'a'..'f' -> c - 'a' + 10
    in 'A'..'F' -> c - 'A' + 10
    else -> -1
}

private const val HEX = "0123456789ABCDEF"

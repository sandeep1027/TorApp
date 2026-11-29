package com.torapp.core.magnet

import com.torapp.core.net.percentDecode
import com.torapp.core.net.percentEncode

val DEFAULT_TRACKERS: List<String> = listOf(
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://open.demonii.com:1337/announce",
    "udp://tracker.openbittorrent.com:6969/announce",
    "udp://tracker.torrent.eu.org:451/announce",
    "udp://exodus.desync.com:6969/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.dler.org:6969/announce",
    // HTTP(S) endpoints keep peer discovery working where UDP is blocked.
    "http://tracker.opentrackr.org:1337/announce",
    "http://tracker.openbittorrent.com:80/announce",
    "http://tracker.dler.org:6969/announce",
)

/**
 * Whether reaching this address would make the torrent library use TLS. Its
 * Android build is not thread safe there and can end the app (libtorrent4j
 * issues 286 and 316), so such addresses are not given to it.
 */
fun needsTls(url: String): Boolean {
    val address = url.trim()
    return address.startsWith("https:", ignoreCase = true) ||
        address.startsWith("wss:", ignoreCase = true)
}

/**
 * [magnet] without the trackers and web seeds that need TLS. Everything else
 * is kept byte for byte; peers are still found through the rest and the DHT.
 */
fun withoutTlsAddresses(magnet: String): String {
    val text = magnet.trim()
    if (!text.startsWith("magnet:?", ignoreCase = true)) return magnet
    val kept = text.substringAfter('?').split('&').filterNot { part ->
        val key = part.substringBefore('=').lowercase().substringBefore('.')
        (key == "tr" || key == "ws" || key == "as" || key == "xs") &&
            needsTls(percentDecode(part.substringAfter('=', "")))
    }
    return text.substringBefore('?') + "?" + kept.joinToString("&")
}

fun buildMagnet(
    infoHash: String,
    name: String,
    extraTrackers: List<String> = emptyList(),
): String {
    val seen = LinkedHashSet<String>()
    val trackers = (extraTrackers + DEFAULT_TRACKERS)
        .map { it.trim() }
        .filter { it.isNotEmpty() && seen.add(it) }
    val tr = trackers.joinToString("") { "&tr=${percentEncode(it)}" }
    return "magnet:?xt=urn:btih:$infoHash&dn=${percentEncode(name)}$tr"
}

data class ParsedMagnet(
    val infoHash: String,
    val name: String,
    val magnet: String,
)

private val MAGNET_RE = Regex("xt=urn:btih:([a-f0-9]{40}|[a-z2-7]{32})", RegexOption.IGNORE_CASE)
private val INFOHASH_RE = Regex("^([a-f0-9]{40}|[a-z2-7]{32})$", RegexOption.IGNORE_CASE)
private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

fun isInfoHash(input: String): Boolean = INFOHASH_RE.matches(input.trim())

fun normalizeInfoHash(raw: String): String =
    if (raw.length == 32) base32ToHex(raw) ?: raw.lowercase() else raw.lowercase()

fun parseMagnet(input: String): ParsedMagnet? {
    val text = input.trim()
    if (!text.startsWith("magnet:?", ignoreCase = true)) return null
    val match = MAGNET_RE.find(text) ?: return null
    val infoHash = normalizeInfoHash(match.groupValues[1])
    val name = queryParams(text).firstOrNull { it.first == "dn" }?.second?.let(::percentDecode)
        ?.takeIf { it.isNotBlank() } ?: infoHash
    return ParsedMagnet(infoHash, name, text)
}

fun parseInput(input: String): ParsedMagnet? {
    val text = input.trim()
    parseMagnet(text)?.let { return it }
    if (!isInfoHash(text)) return null
    val hash = normalizeInfoHash(text)
    return ParsedMagnet(hash, hash, buildMagnet(hash, hash))
}

fun trackersOf(magnet: String): List<String> {
    if (!magnet.trim().startsWith("magnet:?", ignoreCase = true)) return emptyList()
    return queryParams(magnet)
        .filter { it.first == "tr" }
        .map { percentDecode(it.second).trim() }
        .filter { it.isNotEmpty() }
}

/**
 * The same infohash often arrives from several sources. Keep the winner's URI
 * byte for byte and append only the announce URLs it is missing.
 */
fun mergeMagnetTrackers(primary: String, others: List<String>): String {
    val own = trackersOf(primary)
    if (own.isEmpty() && !primary.trim().startsWith("magnet:?", ignoreCase = true)) return primary
    val seen = own.toMutableSet()
    val extra = ArrayList<String>()
    for (other in others) {
        for (url in trackersOf(other)) {
            if (seen.add(url)) extra.add(url)
        }
    }
    if (extra.isEmpty()) return primary
    return primary.trim() + extra.joinToString("") { "&tr=${percentEncode(it)}" }
}

private fun queryParams(uri: String): List<Pair<String, String>> {
    val q = uri.substringAfter('?', "")
    if (q.isEmpty()) return emptyList()
    return q.split('&').mapNotNull { part ->
        if (part.isEmpty()) return@mapNotNull null
        val key = part.substringBefore('=', "")
        if (key.isEmpty()) null else key to part.substringAfter('=', "")
    }
}

private fun base32ToHex(b32: String): String? {
    var bits = 0
    var value = 0
    val out = StringBuilder()
    for (ch in b32.uppercase()) {
        val idx = BASE32.indexOf(ch)
        if (idx == -1) return null
        value = (value shl 5) or idx
        bits += 5
        if (bits >= 8) {
            bits -= 8
            out.append(((value ushr bits) and 0xff).toString(16).padStart(2, '0'))
            value = value and ((1 shl bits) - 1)
        }
    }
    return if (out.length == 40) out.toString() else null
}

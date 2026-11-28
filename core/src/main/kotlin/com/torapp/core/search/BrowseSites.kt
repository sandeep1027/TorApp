package com.torapp.core.search

import com.torapp.core.media.parseReleaseName
import com.torapp.core.net.percentEncode
import java.net.URI

/**
 * A site that is not searched by the app itself. The user browses it, passes any
 * check it has, and hands a magnet link or torrent file back.
 */
enum class BrowseSite(val key: String, val label: String, val host: String) {
    LEET("1337x", "1337x", "1337x.st"),
    EXT("ext", "ext.to", "ext.to"),
    ;

    fun searchUrl(query: String): String {
        val words = percentEncode(query.trim())
        return when (this) {
            LEET -> "https://$host/search/$words/1/"
            EXT -> "https://$host/browse/?q=$words"
        }
    }

    companion object {
        fun fromKey(key: String): BrowseSite? = entries.firstOrNull { it.key == key }
    }
}

private fun uriOf(url: String): URI? = runCatching { URI(url.trim()) }.getOrNull()

/** The host of a web address, or null for anything that is not one. */
fun webHost(url: String): String? {
    val scheme = url.substringBefore(':', "").lowercase()
    if (scheme != "https" && scheme != "http") return null
    // Read by hand: addresses on these sites are not always valid URIs.
    return url.substringAfter("//", "")
        .takeWhile { it != '/' && it != '?' && it != '#' }
        .substringAfterLast('@')
        .substringBefore(':')
        .lowercase()
        .ifEmpty { null }
}

/** Whether [url] is on one of [hosts] or a subdomain of one. */
fun isOnHosts(url: String, hosts: Set<String>): Boolean {
    val host = webHost(url) ?: return false
    return hosts.any { host == it || host.endsWith(".$it") }
}

fun isTorrentFile(url: String, mimeType: String = "", disposition: String = ""): Boolean {
    val path = uriOf(url)?.path ?: url.substringBefore('?')
    return mimeType.equals("application/x-bittorrent", ignoreCase = true) ||
        path.endsWith(".torrent", ignoreCase = true) ||
        disposition.contains(".torrent", ignoreCase = true)
}

/** Whether a release name reads like a film or episode, so that Stream makes sense. */
fun looksLikeVideo(name: String): Boolean {
    val release = parseReleaseName(name)
    return release.resolution != null || release.isSeries || release.hevc
}

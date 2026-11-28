package com.torapp.core.search

import com.torapp.core.media.parseReleaseName
import com.torapp.core.model.TorrentResult
import com.torapp.core.model.isWatchable

// Filmed in a cinema, or an early screener copy.
private val POOR_COPY = Regex(
    "\\b(cam|camrip|hdcam|hqcam|ts|hdts|telesync|tc|hdtc|telecine|scr|screener|dvdscr|workprint)\\b",
    RegexOption.IGNORE_CASE,
)
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

private const val HEALTHY_SEEDERS = 10
private const val LARGE_BYTES = 20L * 1024 * 1024 * 1024

private fun words(text: String) = text.lowercase().split(NOT_WORD).filter { it.isNotEmpty() }

// 1080p suits most screens without the size of 2160p.
private fun resolutionRank(resolution: String?) = when (resolution) {
    "1080p" -> 5
    "720p" -> 4
    "1440p" -> 3
    "2160p" -> 2
    null -> 1
    else -> 0
}

/**
 * The film or episode among [results] that someone searching for [query] most
 * likely wants to watch, or null when none is suitable.
 *
 * A release must contain every word searched for, have someone seeding it and
 * not be a cinema recording. Among those, the title that is exactly what was
 * asked for wins, then a healthy swarm, a sensible size, the resolution and
 * finally the number of seeders.
 */
fun bestMatch(results: List<TorrentResult>, query: String): TorrentResult? {
    val wanted = words(query)
    if (wanted.isEmpty()) return null
    val wantedTitle = parseReleaseName(query).key
    return results
        .filter { result ->
            result.isWatchable &&
                result.seeders > 0 &&
                !POOR_COPY.containsMatchIn(result.name.replace('.', ' ').replace('_', ' ')) &&
                words(result.name).toHashSet().containsAll(wanted)
        }
        .maxWithOrNull(
            compareBy<TorrentResult> { parseReleaseName(it.name).key == wantedTitle }
                .thenBy { it.seeders >= HEALTHY_SEEDERS }
                .thenBy { it.sizeBytes <= LARGE_BYTES }
                .thenBy { resolutionRank(parseReleaseName(it.name).resolution) }
                .thenBy { it.seeders },
        )
}

package com.torapp.core.media

import com.torapp.core.model.TorrentResult

/** Orders episodes across seasons; anime without seasons counts as season 0. */
fun episodeOrder(season: Int?, episode: Int): Int = (season ?: 0) * 10_000 + episode

fun episodeLabel(season: Int?, episode: Int?): String = when {
    season != null && episode != null ->
        "S%02dE%02d".format(java.util.Locale.US, season, episode)
    episode != null -> "Episode $episode"
    season != null -> "Season $season"
    else -> ""
}

/** The marker a watch rule keeps for an episode it has already queued. */
fun episodeMarker(order: Int): String = "episode:$order"

/**
 * From search [results], the best release of each episode of the series that
 * comes after [after] and is not in [taken]. Season packs and other series are
 * ignored. "Best" means the most seeders.
 */
fun pickNewEpisodes(
    results: List<TorrentResult>,
    seriesKey: String,
    after: Int,
    taken: Set<String>,
): List<Pair<Int, TorrentResult>> =
    results.mapNotNull { result ->
        val name = parseReleaseName(result.name)
        val episode = name.episode ?: return@mapNotNull null
        if (name.key != seriesKey) return@mapNotNull null
        val order = episodeOrder(name.season, episode)
        if (order <= after || episodeMarker(order) in taken) return@mapNotNull null
        order to result
    }
        .groupBy({ it.first }, { it.second })
        .map { (order, releases) -> order to releases.maxBy { it.seeders } }
        .sortedBy { it.first }

/** A playable file in the library. */
data class LibraryFile(val itemId: String, val itemName: String, val path: String)

data class Episode(val season: Int, val episode: Int?, val file: LibraryFile)

data class Show(val key: String, val title: String, val episodes: List<Episode>) {
    val seasons: Map<Int, List<Episode>> get() = episodes.groupBy { it.season }
}

/**
 * Split library files into series, with their episodes in order, and the files
 * that are not part of one.
 */
fun groupShows(files: List<LibraryFile>): Pair<List<Show>, List<LibraryFile>> {
    val other = ArrayList<LibraryFile>()
    val titles = LinkedHashMap<String, String>()
    val episodes = HashMap<String, MutableList<Episode>>()
    for (file in files) {
        val own = parseReleaseName(file.path.substringAfterLast('/').substringAfterLast('\\'))
        val item = parseReleaseName(file.itemName)
        if (!own.isSeries && !item.isSeries) {
            other.add(file)
            continue
        }
        // Files such as "S01E02.mkv" or "02 - Pilot.mkv" take the item's title.
        val ownTitleUsable = own.isSeries && own.title.any { it.isLetter() } &&
            !own.title.matches(Regex("(?i)s\\d+\\s*e\\d+.*"))
        val named = if (ownTitleUsable) own else item
        titles.getOrPut(named.key) { named.title }
        episodes.getOrPut(named.key) { ArrayList() }.add(
            Episode(
                season = own.season ?: item.season ?: 1,
                episode = own.episode ?: item.episode,
                file = file,
            ),
        )
    }
    val shows = titles.map { (key, title) ->
        Show(
            key = key,
            title = title,
            episodes = episodes.getValue(key).sortedWith(
                compareBy<Episode> { it.season }
                    .thenBy { it.episode ?: Int.MAX_VALUE }
                    .thenBy { it.file.path },
            ),
        )
    }.sortedBy { it.title.lowercase() }
    return shows to other
}

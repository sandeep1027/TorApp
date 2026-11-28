package com.torapp.core.media

import com.torapp.core.net.HttpFetcher
import com.torapp.core.net.percentEncode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Film or series details from The Movie Database (TMDB). */
@Serializable
data class MediaInfo(
    val title: String,
    val year: String = "",
    val overview: String = "",
    /** Average vote out of 10; 0 when there are no votes. */
    val rating: Double = 0.0,
    val posterUrl: String? = null,
)

private const val API = "https://api.themoviedb.org/3"
private const val IMAGES = "https://image.tmdb.org/t/p/w342"

/**
 * Looks up [name] with the user's own TMDB credential: either the short API key
 * or the long "API Read Access Token". Returns null when nothing matches.
 */
class TmdbClient(private val fetcher: HttpFetcher) {
    /**
     * The episodes of the series called [title] that air on or after [since]
     * (yyyy-mm-dd). Null when TMDB does not know the series.
     */
    suspend fun schedule(title: String, since: String, credential: String): ShowSchedule? {
        val key = credential.trim()
        if (key.isEmpty() || title.isBlank()) return null
        val found = get("/search/tv", "query=${percentEncode(title)}", key)
        val id = pickTmdbShow(found, title) ?: return null
        val details = parseTmdbShow(get("/tv/$id", "", key)) ?: return null
        // Only the season on air has dates worth listing.
        val season = details.nextSeason
            ?: details.lastSeason?.takeIf { details.lastAirDate >= since }
        val episodes = season
            ?.let { parseTmdbSeason(get("/tv/$id/season/$it", "", key)) }
            .orEmpty()
            .filter { it.airDate >= since }
        return ShowSchedule(details.name, details.status, episodes)
    }

    private suspend fun get(path: String, query: String, key: String): String {
        val token = key.length > 60
        val parts = listOf(query, if (token) "" else "api_key=${percentEncode(key)}")
            .filter { it.isNotEmpty() }
        val url = API + path + if (parts.isEmpty()) "" else parts.joinToString("&", "?")
        val headers = buildMap {
            put("Accept", "application/json")
            if (token) put("Authorization", "Bearer $key")
        }
        val response = fetcher.get(url, headers)
        check(response.ok) { "TMDB HTTP ${response.status}" }
        return response.body
    }

    suspend fun find(name: ReleaseName, credential: String): MediaInfo? {
        val key = credential.trim()
        if (key.isEmpty() || name.title.isBlank()) return null
        val series = name.isSeries
        val token = key.length > 60
        val query = buildString {
            append("?query=").append(percentEncode(name.title))
            // For a series the year in a release name is often not the first one.
            if (name.year != null && !series) append("&year=").append(name.year)
            if (!token) append("&api_key=").append(percentEncode(key))
        }
        val headers = buildMap {
            put("Accept", "application/json")
            if (token) put("Authorization", "Bearer $key")
        }
        val path = if (series) "/search/tv" else "/search/movie"
        val response = fetcher.get("$API$path$query", headers)
        check(response.ok) { "TMDB HTTP ${response.status}" }
        return parseTmdbSearch(response.body)
    }
}

/** The first result of a movie or TV search. */
fun parseTmdbSearch(body: String): MediaInfo? {
    val root = Json.parseToJsonElement(body) as? JsonObject ?: return null
    val first = (root["results"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
    fun text(field: String) = (first[field] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val title = text("title").ifBlank { text("name") }
    if (title.isBlank()) return null
    return MediaInfo(
        title = title,
        year = text("release_date").ifBlank { text("first_air_date") }.take(4),
        overview = text("overview"),
        rating = (first["vote_average"] as? JsonPrimitive)?.doubleOrNull ?: 0.0,
        posterUrl = text("poster_path").takeIf { it.startsWith("/") }?.let { IMAGES + it },
    )
}

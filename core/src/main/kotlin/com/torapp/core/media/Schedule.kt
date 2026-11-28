package com.torapp.core.media

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** One episode and the day it airs, as yyyy-mm-dd. */
data class AiringEpisode(
    val season: Int,
    val episode: Int,
    val name: String,
    val airDate: String,
)

/** A series, whether it is still being made, and its coming episodes. */
data class ShowSchedule(
    val name: String,
    /** TMDB's own word, such as "Returning Series" or "Ended". */
    val status: String,
    val episodes: List<AiringEpisode>,
)

data class ShowDetails(
    val name: String,
    val status: String,
    val nextSeason: Int?,
    val lastSeason: Int?,
    val lastAirDate: String,
)

private fun JsonObject.text(field: String) = (this[field] as? JsonPrimitive)?.contentOrNull.orEmpty()

private fun JsonObject.number(field: String) = (this[field] as? JsonPrimitive)?.intOrNull

private fun plain(title: String) = title.lowercase().filter { it.isLetterOrDigit() }

/**
 * The id of the series in a TV search whose name is [title], ignoring
 * punctuation, or else of the first result.
 */
fun pickTmdbShow(body: String, title: String): Int? {
    val root = Json.parseToJsonElement(body) as? JsonObject ?: return null
    val results = (root["results"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
    val wanted = plain(title)
    val match = results.firstOrNull {
        plain(it.text("name")) == wanted || plain(it.text("original_name")) == wanted
    } ?: results.firstOrNull()
    return match?.number("id")
}

fun parseTmdbShow(body: String): ShowDetails? {
    val root = Json.parseToJsonElement(body) as? JsonObject ?: return null
    val name = root.text("name")
    if (name.isBlank()) return null
    val next = root["next_episode_to_air"] as? JsonObject
    val last = root["last_episode_to_air"] as? JsonObject
    return ShowDetails(
        name = name,
        status = root.text("status"),
        nextSeason = next?.number("season_number"),
        lastSeason = last?.number("season_number"),
        lastAirDate = last?.text("air_date").orEmpty(),
    )
}

/** The dated episodes of a season, in order. */
fun parseTmdbSeason(body: String): List<AiringEpisode> {
    val root = Json.parseToJsonElement(body) as? JsonObject ?: return emptyList()
    return (root["episodes"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
        .mapNotNull { item ->
            val date = item.text("air_date")
            val episode = item.number("episode_number")
            val season = item.number("season_number")
            if (date.isBlank() || episode == null || season == null) {
                null
            } else {
                AiringEpisode(season, episode, item.text("name"), date)
            }
        }
        .sortedWith(compareBy({ it.airDate }, { it.episode }))
}

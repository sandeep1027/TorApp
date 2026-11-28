package com.torapp.core.model

/** The eight curated indexes torlink searches. */
enum class SourceId(val key: String) {
    FITGIRL("fitgirl"),
    YTS("yts"),
    EZTV("eztv"),
    NYAA("nyaa"),
    SUBSPLEASE("subsplease"),
    TPB_MOVIES("tpb-movies"),
    TPB_TV("tpb-tv"),
    BITTORRENTED("bittorrented"),
    ;

    companion object {
        fun fromKey(key: String): SourceId? = entries.firstOrNull { it.key == key }
    }
}

enum class SourceGroup(val label: String) {
    GAMES("Games"),
    MOVIES("Movies"),
    TV("TV"),
    ANIME("Anime"),
}

enum class SearchCategory(val group: SourceGroup?) {
    ALL(null),
    GAMES(SourceGroup.GAMES),
    MOVIES(SourceGroup.MOVIES),
    TV(SourceGroup.TV),
    ANIME(SourceGroup.ANIME),
}

data class TorrentResult(
    val infoHash: String,
    val name: String,
    val sizeBytes: Long = 0,
    val seeders: Int = 0,
    val leechers: Int = 0,
    val numFiles: Int? = null,
    val source: SourceId,
    val magnet: String,
    val added: Long? = null,
)

/**
 * Whether the result comes from a film or television index, so that it can be
 * offered for watching straight away.
 */
val TorrentResult.isFilmOrSeries: Boolean
    get() = when (source) {
        SourceId.YTS,
        SourceId.EZTV,
        SourceId.TPB_MOVIES,
        SourceId.TPB_TV,
        SourceId.BITTORRENTED,
        -> true
        SourceId.FITGIRL, SourceId.NYAA, SourceId.SUBSPLEASE -> false
    }

data class SourceOutcome(
    val ok: Boolean,
    val count: Int,
    val error: String?,
    val code: String?,
)

data class SearchDocument(
    val query: String,
    val category: SearchCategory,
    val count: Int,
    val sources: Map<SourceId, SourceOutcome>,
    val results: List<TorrentResult>,
)

data class SearchExecution(
    val document: SearchDocument,
    val exitCode: Int,
)

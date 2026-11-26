package com.torapp.core.source

import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.net.HttpFetcher

/** The curated list, in the same order torlink presents it. */
class SourceRegistry(fetcher: HttpFetcher) {
    val sources: List<Source> = listOf(
        FitGirlSource(fetcher),
        YtsSource(fetcher),
        PirateBaySource.movies(fetcher),
        EztvSource(fetcher),
        PirateBaySource.tv(fetcher),
        NyaaSource(fetcher),
        SubsPleaseSource(fetcher),
        BitTorrentedSource(fetcher),
    )

    private val byId: Map<SourceId, Source> = sources.associateBy { it.id }

    fun get(id: SourceId): Source = byId.getValue(id)

    fun byGroup(group: SourceGroup): List<Source> = sources.filter { group in it.groups }

    fun reportsHealth(id: SourceId): Boolean = byId[id]?.reportsHealth ?: true
}

package com.torapp.core.source

import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.net.HttpFetcher

/** FitGirl repacks: WordPress RSS, no swarm data in the feed. */
class FitGirlSource(private val fetcher: HttpFetcher) : Source {
    override val id = SourceId.FITGIRL
    override val label = "FitGirl"
    override val groups = setOf(SourceGroup.GAMES)
    override val homepage = "https://fitgirl-repacks.site"
    override val reportsHealth = false

    override suspend fun search(query: String) =
        fetchWordpressRss(fetcher, homepage, id, query)
}

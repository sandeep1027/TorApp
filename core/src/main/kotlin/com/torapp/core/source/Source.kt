package com.torapp.core.source

import com.torapp.core.model.SourceGroup
import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult

interface Source {
    val id: SourceId
    val label: String
    val groups: Set<SourceGroup>
    val homepage: String

    /**
     * True when the feed carries real swarm counts. False means seeders: 0 is
     * "unknown", not "dead", and the alive-only filter must not drop those rows.
     */
    val reportsHealth: Boolean

    suspend fun search(query: String): List<TorrentResult>
}

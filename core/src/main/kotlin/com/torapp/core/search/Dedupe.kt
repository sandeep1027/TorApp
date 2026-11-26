package com.torapp.core.search

import com.torapp.core.magnet.mergeMagnetTrackers
import com.torapp.core.model.TorrentResult

/**
 * The same torrent arrives from several sources. Keep one row: the healthiest
 * wins, but the rows it beats are folded in — their announce lists, and any
 * numFiles/added field the winner never reported.
 */
fun dedupeResults(list: List<TorrentResult>): List<TorrentResult> {
    val byHash = LinkedHashMap<String, TorrentResult>()
    for (result in list) {
        val existing = byHash[result.infoHash]
        byHash[result.infoHash] = if (existing == null) result else merge(existing, result)
    }
    return byHash.values.toList()
}

private fun merge(a: TorrentResult, b: TorrentResult): TorrentResult {
    val win = if (b.seeders > a.seeders) b else a
    val lost = if (win === a) b else a
    return win.copy(
        magnet = mergeMagnetTrackers(win.magnet, listOf(lost.magnet)),
        numFiles = win.numFiles ?: lost.numFiles,
        added = win.added ?: lost.added,
    )
}

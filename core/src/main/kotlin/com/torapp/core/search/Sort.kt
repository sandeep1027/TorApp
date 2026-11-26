package com.torapp.core.search

import com.torapp.core.model.TorrentResult

enum class SortField { SIZE, SEEDERS, SOURCE, ADDED }

enum class SortDir { ASC, DESC }

data class SortState(val field: SortField, val dir: SortDir)

/** null means the untouched, healthiest-first order. */
val SORT_CYCLE: List<SortState?> = listOf(
    null,
    SortState(SortField.SIZE, SortDir.ASC),
    SortState(SortField.SIZE, SortDir.DESC),
    SortState(SortField.SEEDERS, SortDir.ASC),
    SortState(SortField.SEEDERS, SortDir.DESC),
    SortState(SortField.SOURCE, SortDir.ASC),
    SortState(SortField.SOURCE, SortDir.DESC),
    SortState(SortField.ADDED, SortDir.ASC),
    SortState(SortField.ADDED, SortDir.DESC),
)

fun nextSort(current: SortState?): SortState? {
    val index = SORT_CYCLE.indexOfFirst {
        if (it == null || current == null) it == current
        else it.field == current.field && it.dir == current.dir
    }
    return SORT_CYCLE[(index + 1).mod(SORT_CYCLE.size)]
}

fun sortLabel(sort: SortState?): String =
    sort?.let { "${it.field.name.lowercase()} ${if (it.dir == SortDir.ASC) "↑" else "↓"}" }
        ?: "default"

/** Healthiest first: seeders descending, then newest. */
fun defaultOrder(list: List<TorrentResult>): List<TorrentResult> =
    list.sortedWith(
        compareByDescending<TorrentResult> { it.seeders }
            .thenByDescending { it.added ?: 0L },
    )

fun sortResults(list: List<TorrentResult>, sort: SortState?): List<TorrentResult> {
    if (sort == null) return list
    val multiplier = if (sort.dir == SortDir.ASC) 1 else -1
    val comparator: Comparator<TorrentResult> = when (sort.field) {
        SortField.SIZE -> compareBy<TorrentResult> { it.sizeBytes * multiplier }
            .thenByDescending { it.seeders }
        SortField.SEEDERS -> compareBy<TorrentResult> { it.seeders * multiplier }
            .thenByDescending { it.added ?: 0L }
        SortField.SOURCE -> compareBy<TorrentResult> { it.source.key }
            .let { base -> if (multiplier == 1) base else base.reversed() }
            .thenByDescending { it.seeders }
        SortField.ADDED -> compareBy<TorrentResult> { (it.added ?: 0L) * multiplier }
            .thenByDescending { it.seeders }
    }
    return list.sortedWith(comparator)
}

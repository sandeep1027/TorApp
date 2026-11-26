package com.torapp.core.search

import com.torapp.core.model.SourceId
import com.torapp.core.model.TorrentResult

fun filterResults(
    list: List<TorrentResult>,
    hideDead: Boolean,
    textFilter: String = "",
    reportsHealth: (SourceId) -> Boolean = { true },
): List<TorrentResult> {
    var filtered = list
    if (hideDead) {
        filtered = filtered.filter { it.seeders > 0 || !reportsHealth(it.source) }
    }

    val text = textFilter.trim().lowercase()
    if (text.isEmpty()) return filtered

    val tokens = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val normalized = tokens.joinToString(" ")
    return filtered.mapNotNull { result ->
        val name = result.name.lowercase()
        if (!tokens.all { name.contains(it) }) return@mapNotNull null
        var score = 10
        if (name.contains(normalized)) {
            score += 50
        } else {
            var lastIndex = -1
            var inOrder = true
            for (token in tokens) {
                val index = name.indexOf(token, lastIndex + 1)
                if (index == -1 || index < lastIndex) {
                    inOrder = false
                    break
                }
                lastIndex = index
            }
            if (inOrder) score += 20
        }
        Scored(result, score)
    }.sortedByDescending { it.score }.map { it.result }
}

private data class Scored(val result: TorrentResult, val score: Int)

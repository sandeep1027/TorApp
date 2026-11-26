package com.torapp.core.search

import com.torapp.core.model.SearchCategory
import com.torapp.core.model.SearchDocument
import com.torapp.core.model.SearchExecution
import com.torapp.core.model.SourceOutcome
import com.torapp.core.model.TorrentResult
import com.torapp.core.net.HttpException
import com.torapp.core.source.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

const val DEFAULT_SEARCH_TIMEOUT_MS = 45_000L

class SearchService(
    private val sources: List<Source>,
    private val cache: SearchCache = SearchCache(),
) {
    private data class Attempt(
        val source: Source,
        val results: List<TorrentResult>,
        val outcome: SourceOutcome,
    )

    suspend fun search(
        query: String,
        category: SearchCategory = SearchCategory.ALL,
        timeoutMs: Long = DEFAULT_SEARCH_TIMEOUT_MS,
    ): SearchExecution = coroutineScope {
        val selected = category.group?.let { group ->
            sources.filter { group in it.groups }
        } ?: sources

        val attempts = selected.map { source ->
            async {
                try {
                    val results = withTimeoutOrNull(timeoutMs) { cache.search(source, query) }
                    if (results == null) {
                        Attempt(
                            source,
                            emptyList(),
                            SourceOutcome(
                                ok = false,
                                count = 0,
                                error = "timed out after ${timeoutMs / 1000}s",
                                code = "timeout",
                            ),
                        )
                    } else {
                        Attempt(
                            source,
                            results,
                            SourceOutcome(
                                ok = true,
                                count = results.size,
                                error = null,
                                code = null,
                            ),
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Attempt(
                        source,
                        emptyList(),
                        SourceOutcome(
                            ok = false,
                            count = 0,
                            error = e.message ?: e.toString(),
                            code = errorCode(e),
                        ),
                    )
                }
            }
        }.awaitAll()

        val outcomes = LinkedHashMap<com.torapp.core.model.SourceId, SourceOutcome>()
        val collected = ArrayList<TorrentResult>()
        for (attempt in attempts) {
            outcomes[attempt.source.id] = attempt.outcome
            collected.addAll(attempt.results)
        }
        val results = defaultOrder(dedupeResults(collected))
        SearchExecution(
            document = SearchDocument(
                query = query,
                category = category,
                count = results.size,
                sources = outcomes,
                results = results,
            ),
            exitCode = if (attempts.any { it.outcome.ok }) 0 else 1,
        )
    }

    private fun errorCode(error: Throwable): String =
        if (error is HttpException && error.status > 0) "HTTP ${error.status}" else "no response"
}

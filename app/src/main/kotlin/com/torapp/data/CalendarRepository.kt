package com.torapp.data

import com.torapp.core.media.ShowSchedule
import com.torapp.core.media.TmdbClient
import com.torapp.core.net.HttpFetcher
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** What was found for one followed series. */
sealed interface ShowLookup {
    val title: String

    data class Found(override val title: String, val schedule: ShowSchedule) : ShowLookup
    data class Unknown(override val title: String) : ShowLookup
    data class Failed(override val title: String) : ShowLookup
}

/** How far back an episode stays listed. */
const val CALENDAR_DAYS_BACK = 7L

private const val FRESH_MILLIS = 6 * 60 * 60 * 1000L

/** Air dates for followed series, looked up on TMDB with the user's key. */
class CalendarRepository(fetcher: HttpFetcher, private val settings: SettingsStore) {
    private val client = TmdbClient(fetcher)
    private val requests = Semaphore(3)

    private class Cached(val at: Long, val lookup: ShowLookup)

    private val cache = ConcurrentHashMap<String, Cached>()

    /** One result per title; [refresh] ignores what was remembered. */
    suspend fun load(titles: List<String>, refresh: Boolean): List<ShowLookup> = coroutineScope {
        val credential = settings.current.tmdbKey
        val today = LocalDate.now()
        val since = today.minusDays(CALENDAR_DAYS_BACK).toString()
        titles.distinct().map { title ->
            async {
                val id = "$today|$title"
                val known = cache[id]
                if (!refresh && known != null &&
                    System.currentTimeMillis() - known.at < FRESH_MILLIS
                ) {
                    return@async known.lookup
                }
                requests.withPermit {
                    withContext(Dispatchers.IO) {
                        try {
                            val schedule = client.schedule(title, since, credential)
                            val lookup = if (schedule == null) {
                                ShowLookup.Unknown(title)
                            } else {
                                ShowLookup.Found(title, schedule)
                            }
                            cache[id] = Cached(System.currentTimeMillis(), lookup)
                            lookup
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // Offline or a bad key: not remembered, so asked again.
                            ShowLookup.Failed(title)
                        }
                    }
                }
            }
        }.awaitAll()
    }
}

package com.torapp.core.transfer

/** Why a torrent that should be downloading is not visibly getting anywhere. */
enum class Stall {
    /** Comparing what is on disk with the torrent. */
    CHECKING,
    /** No peer yet to send the list of files. */
    FINDING_FILE_LIST,
    GETTING_FILE_LIST,
    NO_PEERS,
    /** Connected, but nothing arrives. */
    NO_DATA,
    /** The torrent engine does not have it. */
    NOT_RUNNING,
}

/** [stuck] once it has gone on long enough that the user may want to act. */
data class Health(val stall: Stall, val stuck: Boolean)

/** What the engine says about one download at one moment. */
data class Sample(
    /** The engine's state name, such as "CHECKING_FILES". */
    val state: String,
    val hasFileList: Boolean,
    val downloaded: Long,
    val bytesPerSecond: Long,
    val peers: Int,
)

private const val QUIET_MILLIS = 20_000L

private val CHECKING_STATES = setOf("CHECKING_FILES", "CHECKING_RESUME_DATA")

/** Watches downloads over time, to tell a short pause from being stuck. */
class StallWatch(private val quietMillis: Long = QUIET_MILLIS) {
    private class Seen(var downloaded: Long, var since: Long)

    private val seen = HashMap<String, Seen>()

    /**
     * Judge one download from [sample], null when the engine does not have it.
     * Returns null while there is nothing to explain.
     */
    @Synchronized
    fun observe(id: String, now: Long, sample: Sample?): Health? {
        val known = seen.getOrPut(id) { Seen(sample?.downloaded ?: -1, now) }
        val checking = sample != null && sample.state in CHECKING_STATES
        if (sample != null &&
            (checking || sample.bytesPerSecond > 0 || sample.downloaded != known.downloaded)
        ) {
            known.downloaded = sample.downloaded
            known.since = now
        }
        val quiet = now - known.since >= quietMillis
        return when {
            sample == null -> if (quiet) Health(Stall.NOT_RUNNING, true) else null
            checking -> Health(Stall.CHECKING, false)
            // Worth saying at once: nothing else shows what is being waited for.
            !sample.hasFileList -> Health(
                if (sample.peers == 0) Stall.FINDING_FILE_LIST else Stall.GETTING_FILE_LIST,
                quiet,
            )
            !quiet -> null
            sample.peers == 0 -> Health(Stall.NO_PEERS, true)
            else -> Health(Stall.NO_DATA, true)
        }
    }

    /** Start afresh, as after the user asks for another attempt. */
    @Synchronized
    fun forget(id: String) {
        seen.remove(id)
    }

    /** Drop everything that is no longer downloading. */
    @Synchronized
    fun retain(ids: Set<String>) {
        seen.keys.retainAll(ids)
    }
}

package com.torapp.core.transfer

/** Left free on top of a download, so that the device does not fill up entirely. */
const val SPARE_BYTES = 200L * 1024 * 1024

/**
 * How many bytes are lacking to store [needed] more when [free] are available.
 * Zero when it fits, or when the size is not known.
 */
fun spaceShortfall(needed: Long, free: Long, spare: Long = SPARE_BYTES): Long {
    if (needed <= 0) return 0
    return (needed - (free - spare).coerceAtLeast(0)).coerceAtLeast(0)
}

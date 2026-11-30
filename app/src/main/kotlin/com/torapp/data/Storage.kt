package com.torapp.data

/** What a download needs against what the device can still hold. */
data class SpaceWarning(val neededBytes: Long, val freeBytes: Long)

data class StorageUsage(
    val usedBytes: Long,
    val freeBytes: Long,
)

package com.torapp.data

import android.content.Context
import android.os.Environment
import android.os.StatFs
import java.io.File

/** A place downloads can go: the app's own folder on one storage volume. */
data class StorageVolumeOption(
    val path: String,
    val removable: Boolean,
    val freeBytes: Long,
    val totalBytes: Long,
)

/**
 * The app's download folder on internal storage and on each SD card or USB
 * drive. These need no storage permission.
 */
fun storageVolumes(context: Context): List<StorageVolumeOption> =
    context.getExternalFilesDirs(Environment.DIRECTORY_DOWNLOADS)
        .filterNotNull()
        .filter { Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED }
        .mapNotNull { dir ->
            runCatching {
                dir.mkdirs()
                val stats = StatFs(dir.absolutePath)
                StorageVolumeOption(
                    path = dir.absolutePath,
                    removable = Environment.isExternalStorageRemovable(dir),
                    freeBytes = stats.availableBytes,
                    totalBytes = stats.totalBytes,
                )
            }.getOrNull()
        }

/** Whether files can be created in [dir]; false once an SD card is removed. */
fun isWritableDir(dir: File): Boolean = (dir.isDirectory || dir.mkdirs()) && dir.canWrite()

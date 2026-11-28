package com.torapp.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

private const val WIDTH = 320
private val cache = LruCache<String, ImageBitmap>(60)
// Decoding frames is expensive; two at a time keeps scrolling smooth.
private val decoding = Semaphore(2)

/** A frame from a video file, or a film icon if it has none. */
@Composable
fun VideoThumbnail(file: File?, modifier: Modifier = Modifier) {
    val path = file?.absolutePath
    var image by remember(path) { mutableStateOf(path?.let(cache::get)) }
    LaunchedEffect(path) {
        if (path == null || image != null) return@LaunchedEffect
        image = decoding.withPermit {
            withContext(Dispatchers.IO) { decodeFrame(path) }
        }?.also { cache.put(path, it) }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val frame = image
        if (frame != null) {
            Image(
                bitmap = frame,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Icon(
                Icons.Rounded.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The frame near [millis], for the preview shown while seeking. */
suspend fun frameAt(path: String, millis: Long): ImageBitmap? = decoding.withPermit {
    withContext(Dispatchers.IO) { decodeFrame(path, millis) }
}

/** With no time given, a frame a tenth of the way in. */
private fun decodeFrame(path: String, atMillis: Long? = null): ImageBitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        val millis = retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: 0L
        val frame = retriever.getFrameAtTime(
            // Microseconds. A tenth in skips black openings and title cards.
            atMillis?.times(1_000) ?: (millis * 100),
            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
        ) ?: return null
        val height = (frame.height * WIDTH / frame.width.coerceAtLeast(1)).coerceAtLeast(1)
        Bitmap.createScaledBitmap(frame, WIDTH, height, true).asImageBitmap()
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

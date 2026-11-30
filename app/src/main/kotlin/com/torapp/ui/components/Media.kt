package com.torapp.ui.components

import com.torapp.data.AppDns
import com.torapp.R
import com.torapp.i18n.str
import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.torapp.TorApp
import com.torapp.core.media.MediaInfo
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

// TMDB asks for this exact sentence, so it is not translated.
const val TMDB_NOTICE = "This product uses the TMDB API but is not endorsed or certified by TMDB."

private const val IMAGE_HOST = "https://image.tmdb.org/"
private val posters = LruCache<String, ImageBitmap>(60)
private val client = OkHttpClient.Builder()
    .dns(AppDns)
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

/** Details for a release name, or null while loading or without a TMDB key. */
@Composable
fun rememberMediaInfo(releaseName: String): MediaInfo? {
    val context = LocalContext.current
    val container = remember { (context.applicationContext as TorApp).container }
    val settings by container.settings.settings.collectAsStateWithLifecycle()
    var info by remember(releaseName, settings.tmdbKey) { mutableStateOf<MediaInfo?>(null) }
    LaunchedEffect(releaseName, settings.tmdbKey) {
        info = container.metadata.lookup(releaseName)
    }
    return info
}

/** A TMDB poster, cached on disk. */
@Composable
fun Poster(url: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var image by remember(url) { mutableStateOf(url?.let(posters::get)) }
    LaunchedEffect(url) {
        if (url == null || image != null) return@LaunchedEffect
        image = withContext(Dispatchers.IO) { loadPoster(context, url) }
            ?.also { posters.put(url, it) }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val poster = image
        if (poster != null) {
            Image(
                bitmap = poster,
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

private fun loadPoster(context: Context, url: String): ImageBitmap? = runCatching {
    if (!url.startsWith(IMAGE_HOST)) return null
    val dir = File(context.cacheDir, "posters").apply { mkdirs() }
    val file = File(dir, url.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_"))
    if (!file.isFile || file.length() == 0L) {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            val body = response.body ?: return null
            if (!response.isSuccessful) return null
            val temp = File(dir, "${file.name}.tmp")
            temp.outputStream().use { out -> body.byteStream().copyTo(out) }
            temp.renameTo(file)
        }
    }
    BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
}.getOrNull()

@Composable
fun MediaInfoPanel(info: MediaInfo, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Poster(
                info.posterUrl,
                Modifier
                    .size(width = 84.dp, height = 126.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(info.title, style = MaterialTheme.typography.titleMedium)
                val facts = listOfNotNull(
                    info.year.takeIf { it.isNotBlank() },
                    info.rating.takeIf { it > 0 }?.let { str(R.string.rating_10, "%.1f".format(it)) },
                ).joinToString(" · ")
                Text(
                    facts,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (info.overview.isNotBlank()) {
            Text(info.overview, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            TMDB_NOTICE,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun MediaInfoDialog(info: MediaInfo, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { MediaInfoPanel(info, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(str(R.string.close)) } },
    )
}

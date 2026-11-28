package com.torapp.data

import java.io.File

/**
 * One playable file exposed by the local stream server. [torrentFileIndex] is
 * the index in libtorrent's file list, used to ask the engine how many bytes
 * are actually on disk; -1 means "completed history, no engine handle".
 */
data class StreamEntry(
    val id: String,
    val mediaIndex: Int,
    val torrentFileIndex: Int,
    val file: File,
    val name: String,
    val mime: String,
    val size: Long,
    val available: Long,
    val complete: Boolean,
)

/** One file a player can pick. [key] identifies it to the stream server. */
data class MediaChoice(val key: Int, val path: String, val size: Long) {
    val name: String get() = File(path).name
}

fun mediaMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "mp4", "m4v" -> "video/mp4"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    "avi" -> "video/x-msvideo"
    "mov" -> "video/quicktime"
    "mp3" -> "audio/mpeg"
    "m4a" -> "audio/mp4"
    "flac" -> "audio/flac"
    "ogg", "oga" -> "audio/ogg"
    "opus" -> "audio/opus"
    "wav" -> "audio/wav"
    "aac" -> "audio/aac"
    "mka" -> "audio/x-matroska"
    "ts", "m2ts" -> "video/mp2t"
    "wmv" -> "video/x-ms-wmv"
    "mpeg", "mpg" -> "video/mpeg"
    else -> "application/octet-stream"
}

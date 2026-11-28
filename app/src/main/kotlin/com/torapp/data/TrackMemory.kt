package com.torapp.data

import android.content.Context

/** The audio and subtitle languages last chosen for a series or film. */
data class TrackChoiceMemory(
    val audio: String? = null,
    val subtitle: String? = null,
    val subtitlesOff: Boolean = false,
)

class TrackMemory(context: Context) {
    private val prefs = context.getSharedPreferences("torapp_tracks", Context.MODE_PRIVATE)

    fun get(key: String): TrackChoiceMemory = TrackChoiceMemory(
        audio = prefs.getString("$key|audio", null),
        subtitle = prefs.getString("$key|subtitle", null),
        subtitlesOff = prefs.getBoolean("$key|off", false),
    )

    fun rememberAudio(key: String, language: String) {
        prefs.edit().putString("$key|audio", language).apply()
    }

    /** A null [language] means subtitles were switched off. */
    fun rememberSubtitle(key: String, language: String?) {
        val edit = prefs.edit().putBoolean("$key|off", language == null)
        if (language != null) edit.putString("$key|subtitle", language)
        edit.apply()
    }

    /** The subtitle file fetched earlier for a media file, if still present. */
    fun downloadedSubtitle(mediaId: String, language: String): String? =
        prefs.getString("sub|$language|$mediaId", null)

    fun saveDownloadedSubtitle(mediaId: String, language: String, path: String) {
        prefs.edit().putString("sub|$language|$mediaId", path).apply()
    }
}

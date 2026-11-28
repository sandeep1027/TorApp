package com.torapp.stream

import com.torapp.R
import com.torapp.i18n.str
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** A generic bridge to installed external video players. */
object ExternalPlayer {
    data class PlayerApp(
        val packageName: String,
        val label: String,
    )

    fun installed(context: Context): List<PlayerApp> {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_VIEW).setType("video/*")
        return pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            .mapNotNull { resolveInfo ->
                val packageName = resolveInfo.activityInfo?.packageName
                    ?: return@mapNotNull null
                if (packageName == context.packageName || packageName == "com.brouken.player") {
                    return@mapNotNull null
                }
                PlayerApp(
                    packageName = packageName,
                    label = resolveInfo.loadLabel(pm).toString().ifBlank { packageName },
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    /**
     * Opens [url] in [packageName], or in the Android chooser when the package
     * is blank. Returns false when no player/chooser can be opened.
     */
    fun open(
        context: Context,
        url: String,
        mime: String = "video/*",
        packageName: String = "",
    ): Boolean {
        val base = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), mime)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val intent = if (packageName.isBlank()) {
            Intent.createChooser(base, str(R.string.play_with))
        } else {
            base.apply { setPackage(packageName) }
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}

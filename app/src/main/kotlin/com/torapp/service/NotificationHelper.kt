package com.torapp.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.torapp.MainActivity
import com.torapp.R
import com.torapp.TorApp

object NotificationHelper {
    private const val EVENTS_CHANNEL = "events"
    const val EXTRA_ID = "com.torapp.extra.DOWNLOAD_ID"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(
            EVENTS_CHANNEL,
            "TorApp events",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Completed downloads, watchlist matches and playback"
        }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    fun notifyComplete(context: Context, name: String, id: String) {
        if (!settings(context).completionNotifications) return
        notify(
            context,
            id.hashCode(),
            "Download complete",
            name,
            route = "player/$id",
        )
    }

    fun notifyWatch(context: Context, ruleName: String, count: Int) {
        if (!settings(context).watchlistNotifications) return
        notify(
            context,
            ruleName.hashCode(),
            "Watchlist match",
            "$count new download(s) from $ruleName",
            route = "downloads",
        )
    }

    @SuppressLint("MissingPermission")
    private fun notify(
        context: Context,
        id: Int,
        title: String,
        text: String,
        route: String?,
    ) {
        if (!canPost(context)) return
        ensureChannels(context)
        val notification = NotificationCompat.Builder(context, EVENTS_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent(context, route, id))
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    fun openIntent(context: Context, route: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (!route.isNullOrBlank()) putExtra(MainActivity.EXTRA_ROUTE, route)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun action(
        context: Context,
        action: String,
        downloadId: String? = null,
    ): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java)
            .setAction(action)
            .apply { if (downloadId != null) putExtra(EXTRA_ID, downloadId) }
        val requestCode = (action + (downloadId ?: "")).hashCode()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    private fun settings(context: Context) =
        (context.applicationContext as TorApp).container.settings.current
}

package com.torapp.service

import android.Manifest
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

object NotificationHelper {
    private const val EVENTS_CHANNEL = "events"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(
            EVENTS_CHANNEL,
            "TorApp events",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Completed downloads and watchlist matches"
        }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    fun notifyComplete(context: Context, name: String, id: String) {
        notify(
            context,
            id.hashCode(),
            "Download complete",
            name,
        )
    }

    fun notifyWatch(context: Context, ruleName: String, count: Int) {
        notify(
            context,
            ruleName.hashCode(),
            "Watchlist match",
            "$count new download(s) from $ruleName",
        )
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, EVENTS_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(id, notification)
        }
    }

    fun action(context: Context, action: String, id: Int = action.hashCode()): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, DownloadActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

package com.torapp.player

import com.torapp.i18n.str
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.torapp.service.NotificationHelper
import com.torapp.R

object PlaybackBridge {
    @Volatile private var player: Player? = null
    @Volatile private var onClose: (() -> Unit)? = null
    @Volatile private var playbackRoute: String? = null

    fun attach(player: Player, route: String? = null, close: () -> Unit) {
        this.player = player
        this.playbackRoute = route
        this.onClose = close
    }

    fun detach(player: Player) {
        if (this.player === player) {
            this.player = null
            this.onClose = null
            playbackRoute = null
        }
    }

    fun stop() {
        onClose?.invoke()
        runCatching { player?.pause() }
        onClose = null
    }

    fun isPlaying(): Boolean = player?.isPlaying == true

    fun hasNext(): Boolean = player?.hasNextMediaItem() == true

    fun toggle() {
        val current = player ?: return
        if (current.isPlaying) current.pause() else current.play()
    }

    fun next() {
        val current = player ?: return
        if (current.hasNextMediaItem()) {
            current.seekToNextMediaItem()
            current.play()
        }
    }

    fun route(): String? = playbackRoute
}

class PlaybackService : Service() {
    override fun onCreate() {
        super.onCreate()
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CLOSE -> {
                PlaybackBridge.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                PlaybackBridge.toggle()
                updateNotification()
            }
            ACTION_NEXT -> {
                PlaybackBridge.next()
                updateNotification()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification() = run {
        val open = NotificationHelper.openIntent(this, PlaybackBridge.route(), 0)
        val toggle = PendingIntent.getService(
            this,
            1,
            Intent(this, PlaybackService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val next = PendingIntent.getService(
            this,
            2,
            Intent(this, PlaybackService::class.java).setAction(ACTION_NEXT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val close = PendingIntent.getService(
            this,
            3,
            Intent(this, PlaybackService::class.java).setAction(ACTION_CLOSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(str(R.string.playing_in_background))
            .setContentText(str(R.string.torapp_is_still_playing_audio_video))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                if (PlaybackBridge.isPlaying()) {
                    android.R.drawable.ic_media_pause
                } else {
                    android.R.drawable.ic_media_play
                },
                if (PlaybackBridge.isPlaying()) str(R.string.pause) else str(R.string.play),
                toggle,
            )
        if (PlaybackBridge.hasNext()) {
            builder.addAction(android.R.drawable.ic_media_next, str(R.string.next), next)
        }
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, str(R.string.close), close)
        builder.build()
    }

    @SuppressLint("MissingPermission")
    private fun updateNotification() {
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                str(R.string.background_playback),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = str(R.string.playback_controls_while_torapp_is_in)
                setShowBadge(false)
            },
        )
    }

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 4103
        private const val ACTION_CLOSE = "com.torapp.action.CLOSE_PLAYBACK"
        private const val ACTION_TOGGLE = "com.torapp.action.TOGGLE_PLAYBACK"
        private const val ACTION_NEXT = "com.torapp.action.NEXT_PLAYBACK"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PlaybackService::class.java),
                )
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, PlaybackService::class.java)) }
        }
    }
}

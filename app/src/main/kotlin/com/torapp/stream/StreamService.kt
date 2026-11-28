package com.torapp.stream

import com.torapp.i18n.str
import android.annotation.SuppressLint
import android.app.NotificationChannel
import androidx.core.app.NotificationManagerCompat
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.torapp.MainActivity
import com.torapp.R
import com.torapp.TorApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the process and the loopback HTTP server alive while an external player
 * is consuming a stream. It stops itself after a long idle period (e.g. the
 * player was closed), and its notification offers an explicit Stop action.
 */
class StreamService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var server: StreamServer
    private lateinit var share: LanShare

    override fun onCreate() {
        super.onCreate()
        server = (application as TorApp).container.streamServer
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        share = (application as TorApp).container.lanShare
        scope.launch {
            var idleSince = System.currentTimeMillis()
            var shown: ShareSession? = null
            while (isActive) {
                if (server.activeStreams.value > 0) idleSince = System.currentTimeMillis()
                val sharing = share.session.value
                if (sharing != shown) {
                    shown = sharing
                    idleSince = System.currentTimeMillis()
                    updateNotification()
                }
                val limit = if (sharing != null) SHARE_IDLE_STOP_MS else IDLE_STOP_MS
                if (System.currentTimeMillis() - idleSince > limit) {
                    stopSelf()
                    break
                }
                delay(1_000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Streams use the time-limited dataSync type and must stop when told to. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        // Nothing stays reachable from the network once the service has gone.
        share.stop()
        server.stop()
        scope.cancel()
        super.onDestroy()
    }

    @SuppressLint("MissingPermission")
    private fun updateNotification() {
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun buildNotification(): android.app.Notification {
        val sharing = (application as TorApp).container.lanShare.session.value
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, StreamService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(
                if (sharing != null) str(R.string.sharing_on_your_network) else str(R.string.streaming_to_player),
            )
            .setContentText(sharing?.url ?: str(R.string.torapp_is_serving_a_local_stream))
            .setContentIntent(open)
            .addAction(0, str(R.string.stop), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                str(R.string.streaming),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = str(R.string.local_stream_served_to_a_video)
                setShowBadge(false)
            },
        )
    }

    companion object {
        private const val CHANNEL_ID = "streaming"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_STOP = "com.torapp.action.STOP_STREAM"
        private const val IDLE_STOP_MS = 5 * 60_000L
        private const val SHARE_IDLE_STOP_MS = 30 * 60_000L

        fun start(context: Context) {
            runCatching {
                context.startService(Intent(context, StreamService::class.java))
            }
        }
    }
}

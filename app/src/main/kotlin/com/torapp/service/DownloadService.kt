package com.torapp.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.torapp.MainActivity
import com.torapp.R
import com.torapp.TorApp
import com.torapp.data.DownloadRecord
import com.torapp.data.DownloadStatus
import com.torapp.core.format.formatBytesPerSec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(emptyList()),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        val repository = (application as TorApp).container.repository
        scope.launch {
            repository.downloads.collect { records ->
                val running = records.filter {
                    it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
                }
                if (running.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collect
                }
                notifyProgress(records)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(records: List<DownloadRecord>) = run {
        val active = records.filter { it.status == DownloadStatus.DOWNLOADING }
        val queued = records.count { it.status == DownloadStatus.QUEUED }
        val total = active.sumOf { it.totalBytes }
        val done = active.sumOf { it.downloadedBytes }
        val percent = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else 0
        val speed = active.sumOf { it.speed }
        val text = when {
            active.isEmpty() && queued > 0 -> "$queued queued"
            active.isEmpty() -> "Starting…"
            else -> buildString {
                append(active.size).append(if (active.size == 1) " download" else " downloads")
                formatBytesPerSec(speed).takeIf { it.isNotEmpty() }?.let { append(" · ").append(it) }
            }
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("TorApp")
            .setContentText(text)
            .setContentIntent(open)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Pause all",
                NotificationHelper.action(this, DownloadActionReceiver.ACTION_PAUSE_ALL),
            )
            .addAction(
                android.R.drawable.ic_media_play,
                "Resume all",
                NotificationHelper.action(this, DownloadActionReceiver.ACTION_RESUME_ALL),
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setProgress(100, percent, total <= 0)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun notifyProgress(records: List<DownloadRecord>) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            NotificationManagerCompat.from(this)
                .notify(NOTIFICATION_ID, buildNotification(records))
        }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Torrent download progress"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 4101

        fun start(context: Context) {
            // Called only while an Activity is visible. A normal startService
            // has no five-second startForeground deadline, which the debug
            // build's slow first frame can otherwise miss; onCreate still calls
            // startForeground before doing anything else.
            runCatching {
                context.startService(Intent(context, DownloadService::class.java))
            }
        }

        fun startForeground(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, DownloadService::class.java),
                )
            }
        }
    }
}

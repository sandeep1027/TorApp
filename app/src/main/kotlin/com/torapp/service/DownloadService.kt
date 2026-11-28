package com.torapp.service

import com.torapp.i18n.str
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.torapp.R
import com.torapp.TorApp
import com.torapp.core.format.formatBytesPerSec
import com.torapp.data.DownloadRecord
import com.torapp.data.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val childIds = mutableSetOf<Int>()

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(emptyList()),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            },
        )
        val repository = (application as TorApp).container.repository
        scope.launch {
            repository.downloads.collect { records ->
                val running = records.filter {
                    it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
                }
                if (running.isEmpty()) {
                    cancelChildNotifications()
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

    /** The system requires a prompt stop if it ever imposes a time limit. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        cancelChildNotifications()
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
            active.isEmpty() && queued > 0 -> str(R.string.queued, queued)
            active.isEmpty() -> str(R.string.starting_2)
            else -> buildString {
                append(str(R.string.downloading, active.size))
                formatBytesPerSec(speed).takeIf { it.isNotEmpty() }?.let { append(" · ").append(it) }
            }
        }
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(str(R.string.torapp_downloads))
            .setContentText(text)
            .setContentIntent(NotificationHelper.openIntent(this, "downloads", 0))
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .addAction(
                android.R.drawable.ic_media_pause,
                str(R.string.pause_all),
                NotificationHelper.action(this, DownloadActionReceiver.ACTION_PAUSE_ALL),
            )
            .addAction(
                android.R.drawable.ic_media_play,
                str(R.string.resume_all),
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
        if (!NotificationHelper.canPost(this)) return
        val showChildren = (application as TorApp).container.settings.current.downloadNotifications
        val current = records.filter {
            it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED
        }

        if (showChildren) {
            val desired = current.map { childId(it.id) }.toSet()
            current.forEach(::notifyChild)
            (childIds - desired).forEach {
                NotificationManagerCompat.from(this).cancel(it)
            }
            childIds.clear()
            childIds.addAll(desired)
        } else {
            cancelChildNotifications()
        }

        runCatching {
            NotificationManagerCompat.from(this)
                .notify(NOTIFICATION_ID, buildNotification(records))
        }
    }

    @SuppressLint("MissingPermission")
    private fun notifyChild(record: DownloadRecord) {
        val active = record.status == DownloadStatus.DOWNLOADING
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(record.name)
            .setContentText(
                if (active) {
                    "${record.progress}% · ${formatBytesPerSec(record.speed)}"
                } else {
                    str(R.string.queued_2)
                },
            )
            .setContentIntent(
                NotificationHelper.openIntent(
                    this,
                    "torrent/${record.id}",
                    childId(record.id),
                ),
            )
            .setGroup(GROUP)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
            .setOnlyAlertOnce(true)
            .setOngoing(false)
            .setShowWhen(false)

        if (active) {
            builder.setProgress(100, record.progress, false)
            builder.addAction(
                android.R.drawable.ic_media_pause,
                str(R.string.pause),
                NotificationHelper.action(this, DownloadActionReceiver.ACTION_PAUSE, record.id),
            )
        } else {
            builder.setProgress(0, 0, true)
            builder.addAction(
                android.R.drawable.ic_media_play,
                str(R.string.resume),
                NotificationHelper.action(this, DownloadActionReceiver.ACTION_RESUME, record.id),
            )
        }
        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            str(R.string.cancel),
            NotificationHelper.action(this, DownloadActionReceiver.ACTION_CANCEL, record.id),
        )
        runCatching {
            NotificationManagerCompat.from(this).notify(childId(record.id), builder.build())
        }
    }

    private fun cancelChildNotifications() {
        childIds.forEach {
            runCatching { NotificationManagerCompat.from(this).cancel(it) }
        }
        childIds.clear()
    }

    private fun childId(id: String): Int =
        CHILD_ID_BASE + ((id.hashCode() and 0x7fffffff) % 100_000)

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            str(R.string.downloads),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = str(R.string.torrent_download_progress)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 4101
        private const val GROUP = "torapp_downloads"
        private const val CHILD_ID_BASE = 5000

        fun start(context: Context) {
            runCatching {
                context.startService(Intent(context, DownloadService::class.java))
            }
        }

        fun startForeground(context: Context) {
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(
                    context,
                    Intent(context, DownloadService::class.java),
                )
            }
        }
    }
}

package com.torapp.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.torapp.TorApp
import java.util.concurrent.TimeUnit

private const val KEY_ID = "download_id"

class WatchWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = runCatching {
        (applicationContext as TorApp).container.watchManager.checkDue()
        Result.success()
    }.getOrElse { Result.retry() }
}

class MaintenanceWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = runCatching {
        (applicationContext as TorApp).container.repository.runBackgroundMaintenance()
        Result.success()
    }.getOrElse { Result.retry() }
}

class ScheduleWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = runCatching {
        val id = inputData.getString(KEY_ID) ?: return Result.success()
        (applicationContext as TorApp).container.repository.activateScheduled(id)
        Result.success()
    }.getOrElse { Result.retry() }
}

object BackgroundWork {
    private const val WATCH_WORK = "torapp-watchlist"
    private const val MAINTENANCE_WORK = "torapp-maintenance"

    private val connected = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    fun start(context: Context) {
        val manager = WorkManager.getInstance(context)
        manager.enqueueUniquePeriodicWork(
            WATCH_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WatchWorker>(15, TimeUnit.MINUTES)
                .setConstraints(connected)
                .build(),
        )
        manager.enqueueUniquePeriodicWork(
            MAINTENANCE_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MaintenanceWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    fun schedule(context: Context, id: String, atMillis: Long) {
        val delay = (atMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(connected)
            .setInputData(workDataOf(KEY_ID to id))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "torapp-schedule-$id",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancel(context: Context, id: String) {
        WorkManager.getInstance(context).cancelUniqueWork("torapp-schedule-$id")
    }
}

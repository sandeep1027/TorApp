package com.torapp.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.torapp.TorApp

class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repository = (context.applicationContext as TorApp).container.repository
        val id = intent.getStringExtra(NotificationHelper.EXTRA_ID)
        when (intent.action) {
            ACTION_PAUSE_ALL -> repository.pauseAll()
            ACTION_RESUME_ALL -> repository.resumeAll()
            ACTION_PAUSE -> id?.let(repository::pause)
            ACTION_RESUME -> id?.let(repository::resume)
            ACTION_CANCEL -> id?.let(repository::cancel)
        }
    }

    companion object {
        const val ACTION_PAUSE_ALL = "com.torapp.action.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.torapp.action.RESUME_ALL"
        const val ACTION_PAUSE = "com.torapp.action.PAUSE"
        const val ACTION_RESUME = "com.torapp.action.RESUME"
        const val ACTION_CANCEL = "com.torapp.action.CANCEL"
    }
}

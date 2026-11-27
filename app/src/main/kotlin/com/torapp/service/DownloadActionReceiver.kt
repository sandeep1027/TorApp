package com.torapp.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.torapp.TorApp

class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repository = (context.applicationContext as TorApp).container.repository
        when (intent.action) {
            ACTION_PAUSE_ALL -> repository.pauseAll()
            ACTION_RESUME_ALL -> repository.resumeAll()
        }
    }

    companion object {
        const val ACTION_PAUSE_ALL = "com.torapp.action.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.torapp.action.RESUME_ALL"
    }
}

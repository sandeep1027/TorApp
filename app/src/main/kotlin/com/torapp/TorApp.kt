package com.torapp

import android.app.Application

class TorApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.torapp.i18n.initStrings(this)
        // First, so that a fault while starting up is recorded too.
        com.torapp.data.CrashLog.install(this)
        container = AppContainer(this)
        container.start()
    }
}

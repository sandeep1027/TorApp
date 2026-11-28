package com.torapp

import android.app.Application

class TorApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.torapp.i18n.initStrings(this)
        container = AppContainer(this)
        container.start()
    }
}

package com.distracted.app

import android.app.Application
import com.distracted.app.di.AppContainer
import com.distracted.app.system.WatchdogWorker

class DistractedApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        WatchdogWorker.schedule(this)
    }
}

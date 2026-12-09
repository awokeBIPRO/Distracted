package com.distracted.app

import android.app.Application
import com.distracted.app.di.AppContainer

class DistractedApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

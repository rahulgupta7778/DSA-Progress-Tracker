package com.example

import android.app.Application
import com.example.dsatracker.di.AppContainer
import com.example.dsatracker.di.DefaultAppContainer

class DsaTrackerApplication : Application() {

    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        appContainer = DefaultAppContainer(this)
    }
}

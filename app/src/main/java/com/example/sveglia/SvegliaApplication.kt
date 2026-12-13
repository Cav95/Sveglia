package com.example.sveglia

import android.app.Application
import com.example.sveglia.di.AppContainer

class SvegliaApplication : Application() {
    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        appContainer = AppContainer(this)
    }
}

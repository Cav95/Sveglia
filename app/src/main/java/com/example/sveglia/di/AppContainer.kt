package com.example.sveglia.di

import android.content.Context
import com.example.sveglia.data.local.DataStoreAlarmLocalDataSource
import com.example.sveglia.data.repository.AlarmRepository
import com.example.sveglia.data.repository.AlarmRepositoryImpl
import com.example.sveglia.data.scheduler.AndroidAlarmScheduler

/**
 * Contenitore delle dipendenze dell'applicazione.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val alarmLocalDataSource by lazy {
        DataStoreAlarmLocalDataSource(DataStoreAlarmLocalDataSource.createDataStore(appContext))
    }

    private val alarmScheduler by lazy {
        AndroidAlarmScheduler(appContext)
    }

    val alarmRepository: AlarmRepository by lazy {
        AlarmRepositoryImpl(
            localDataSource = alarmLocalDataSource,
            alarmScheduler = alarmScheduler
        )
    }
}

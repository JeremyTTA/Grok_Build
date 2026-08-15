package com.ttaweb.podcatch

import android.app.Application
import com.ttaweb.podcatch.data.work.RefreshWorker

class PodcatchApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        RefreshWorker.schedule(this, container.settingsRepository.autoRefreshEnabled)
    }
}

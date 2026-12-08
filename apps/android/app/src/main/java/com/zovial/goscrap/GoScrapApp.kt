package com.zovial.goscrap

import android.app.Application
import com.zovial.goscrap.core.di.AppContainer
import com.zovial.goscrap.notifications.GoScrapFirebaseMessagingService

class GoScrapApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        GoScrapFirebaseMessagingService.ensureChannel(this)
    }
}

package com.trackexpenses.app

import android.app.Application
import com.trackexpenses.app.data.sms.CaptureNotifications
import com.trackexpenses.app.di.AppContainer
import kotlinx.coroutines.launch

class TrackExpensesApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CaptureNotifications.ensureChannel(this)
        container.applicationScope.launch {
            container.repository.ensureSeeded()
        }
    }
}

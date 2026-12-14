package com.trackexpenses.app.di

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.trackexpenses.app.data.local.AppDatabase
import com.trackexpenses.app.data.repository.ExpenseRepository
import com.trackexpenses.app.data.sms.SmsInboxReader
import com.trackexpenses.app.data.sms.SmsWatchPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database: AppDatabase = AppDatabase.get(appContext)
    val repository = ExpenseRepository(database)
    val smsWatch = SmsWatchPreferences(appContext)
    val smsReader = SmsInboxReader(appContext.contentResolver)
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer is not available")
}

class AppViewModelFactory<T : ViewModel>(private val create: () -> T) : ViewModelProvider.Factory {
    override fun <VM : ViewModel> create(modelClass: Class<VM>): VM {
        @Suppress("UNCHECKED_CAST")
        return create() as VM
    }
}

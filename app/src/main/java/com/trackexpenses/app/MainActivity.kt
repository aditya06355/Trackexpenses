package com.trackexpenses.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import com.trackexpenses.app.data.sms.CaptureNotifications
import com.trackexpenses.app.di.LocalAppContainer
import com.trackexpenses.app.ui.TrackExpensesNav
import com.trackexpenses.app.ui.theme.TrackExpensesTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val pendingId = intent.getLongExtra(CaptureNotifications.EXTRA_PENDING_ID, -1L)
        setContent {
            CompositionLocalProvider(LocalAppContainer provides (application as TrackExpensesApp).container) {
                TrackExpensesTheme {
                    TrackExpensesNav(initialPendingId = pendingId)
                }
            }
        }
    }
}

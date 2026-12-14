package com.trackexpenses.app.data.sms

import android.content.Context

class SmsWatchPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("capture", Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = prefs.getBoolean(KEY, false)

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY, enabled).apply()
    }

    companion object {
        private const val KEY = "sms_watch"
    }
}

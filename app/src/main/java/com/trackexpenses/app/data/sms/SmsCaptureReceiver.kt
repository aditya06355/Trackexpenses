package com.trackexpenses.app.data.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.trackexpenses.app.TrackExpensesApp
import com.trackexpenses.app.domain.parser.SmsExpenseParser
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * Queues a parsed debit SMS for confirmation. It never inserts an expense.
 */
class SmsCaptureReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = context.applicationContext as? TrackExpensesApp ?: return
        if (!app.container.smsWatch.isEnabled()) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return
        val body = messages.joinToString(separator = "") { it.displayMessageBody ?: it.messageBody.orEmpty() }
        val received = Instant.ofEpochMilli(messages.first().timestampMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val draft = SmsExpenseParser.parse(body, fallbackDate = received) ?: return
        val pendingResult = goAsync()
        app.container.applicationScope.launch {
            try {
                val id = app.container.repository.savePending(draft)
                val saved = app.container.repository.getPending(id) ?: return@launch
                CaptureNotifications.show(context.applicationContext, saved)
            } finally {
                pendingResult.finish()
            }
        }
    }
}

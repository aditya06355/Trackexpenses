package com.trackexpenses.app.data.sms

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.trackexpenses.app.MainActivity
import com.trackexpenses.app.R
import com.trackexpenses.app.domain.model.PendingCapture
import com.trackexpenses.app.domain.money.MoneyFormat

object CaptureNotifications {
    const val CHANNEL_ID = "capture_confirm"
    const val EXTRA_PENDING_ID = "pendingId"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Expense confirmation",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        channel.description = "Asks you to confirm an expense parsed from SMS before it is saved."
        manager.createNotificationChannel(channel)
    }

    fun show(context: Context, pending: PendingCapture) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PENDING_ID, pending.id)
        }
        val requestCode = (pending.id xor (pending.id ushr 32)).toInt()
        val open = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val amount = MoneyFormat.format(pending.amountMinor, pending.currency)
        val detail = pending.merchant?.takeIf { it.isNotBlank() }?.let { "$amount · $it" } ?: amount
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_expense)
            .setContentTitle("Confirm expense")
            .setContentText(detail)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(requestCode, notification)
        } catch (_: SecurityException) {
            // The draft stays in the inbox list until the user confirms or discards it.
        }
    }
}

package com.trackexpenses.app.data.sms

import android.content.ContentResolver
import android.provider.Telephony
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class InboxSms(
    val id: Long,
    val address: String,
    val body: String,
    val receivedAt: LocalDate,
)

class SmsInboxReader(private val resolver: ContentResolver) {
    fun readRecent(limit: Int = 50): List<InboxSms> {
        val cursor = resolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            null,
            null,
            "${Telephony.Sms.DATE} DESC",
        ) ?: return emptyList()
        cursor.use {
            val idIndex = it.getColumnIndexOrThrow(Telephony.Sms._ID)
            val addressIndex = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIndex = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIndex = it.getColumnIndexOrThrow(Telephony.Sms.DATE)
            val messages = ArrayList<InboxSms>()
            while (it.moveToNext() && messages.size < limit) {
                val body = it.getString(bodyIndex) ?: continue
                val received = Instant.ofEpochMilli(it.getLong(dateIndex))
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                messages.add(
                    InboxSms(
                        id = it.getLong(idIndex),
                        address = it.getString(addressIndex).orEmpty(),
                        body = body,
                        receivedAt = received,
                    ),
                )
            }
            return messages
        }
    }
}

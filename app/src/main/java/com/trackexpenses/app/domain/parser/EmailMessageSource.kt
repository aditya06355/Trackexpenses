package com.trackexpenses.app.domain.parser

/**
 * One message ready for [EmailExpenseParser]. A future Gmail or IMAP connector
 * should produce these and leave confirmation to the user. v1 does not open a
 * mailbox or start OAuth.
 */
data class EmailMessage(
    val subject: String?,
    val body: String,
    val from: String? = null,
)

interface EmailMessageSource {
    suspend fun fetchRecent(limit: Int = 20): List<EmailMessage>
}

/** Default until a mailbox connector is added. It never contacts a server. */
object NoMailboxConnected : EmailMessageSource {
    override suspend fun fetchRecent(limit: Int): List<EmailMessage> = emptyList()
}

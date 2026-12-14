package com.trackexpenses.app.domain.parser

import com.trackexpenses.app.domain.model.ExpenseSource
import java.time.LocalDate

/**
 * Pulls a debit amount, merchant, and date out of common bank and UPI SMS text.
 * Returns null for credits, OTPs, and messages that are not expenses.
 * Callers must show the draft for confirmation. This function does not store anything.
 */
object SmsExpenseParser {
    fun parse(body: String, fallbackDate: LocalDate? = null): ParsedExpenseDraft? {
        val raw = body.removePrefix("\uFEFF").trim()
        if (raw.isEmpty()) return null
        val text = ExpenseText.normalize(raw)
        if (ExpenseText.hasOtp(text)) return null
        if (ExpenseText.isCreditOrRefund(text)) return null
        if (!ExpenseText.hasDebitSignal(text)) return null
        val amount = ExpenseText.chooseAmount(text) ?: return null
        return ParsedExpenseDraft(
            amountMinor = amount.minor,
            currency = amount.currency,
            merchant = ExpenseText.extractMerchant(text),
            date = ExpenseText.extractDate(text) ?: fallbackDate,
            source = ExpenseSource.SMS,
            rawText = raw.take(8000),
        )
    }
}

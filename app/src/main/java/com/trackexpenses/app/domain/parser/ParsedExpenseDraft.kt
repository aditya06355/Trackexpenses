package com.trackexpenses.app.domain.parser

import com.trackexpenses.app.domain.model.ExpenseSource
import java.time.LocalDate

/**
 * A parse result only. Saving an expense is a separate, user-confirmed step.
 */
data class ParsedExpenseDraft(
    val amountMinor: Long,
    val currency: String,
    val merchant: String?,
    val date: LocalDate?,
    val source: ExpenseSource,
    val rawText: String,
)

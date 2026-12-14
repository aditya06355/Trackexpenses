package com.trackexpenses.app.domain.model

import java.time.LocalDate

enum class ExpenseSource {
    MANUAL,
    SMS,
    EMAIL,
    RECURRING,
}

enum class RecurrenceFrequency {
    WEEKLY,
    MONTHLY,
}

enum class BudgetPeriodType {
    WEEKLY,
    MONTHLY,
}

data class Category(
    val id: Long,
    val name: String,
)

data class Expense(
    val id: Long = 0,
    val amountMinor: Long,
    val currency: String = "INR",
    val categoryId: Long,
    val date: LocalDate,
    val note: String?,
    val source: ExpenseSource,
    val recurringRuleId: Long? = null,
    val createdAt: Long = 0,
)

data class RecurringRule(
    val id: Long = 0,
    val amountMinor: Long,
    val currency: String = "INR",
    val categoryId: Long,
    val note: String?,
    val frequency: RecurrenceFrequency,
    val startDate: LocalDate,
)

data class BudgetState(
    val period: BudgetPeriodType,
    val overallMinor: Long,
    val categoryMinor: Map<Long, Long>,
)

data class PendingCapture(
    val id: Long,
    val amountMinor: Long,
    val currency: String,
    val merchant: String?,
    val date: LocalDate?,
    val source: ExpenseSource,
    val rawText: String,
    val createdAt: Long,
)

sealed class CategoryDeleteResult {
    data object Deleted : CategoryDeleteResult()
    data class InUse(val reason: String) : CategoryDeleteResult()
    data object NotFound : CategoryDeleteResult()
}

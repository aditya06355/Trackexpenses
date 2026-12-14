package com.trackexpenses.app.domain.budget

import com.trackexpenses.app.domain.model.BudgetPeriodType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class DateRange(
    val start: LocalDate,
    val endInclusive: LocalDate,
) {
    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(endInclusive)
}

data class ExpenseAmount(
    val amountMinor: Long,
    val categoryId: Long,
    val date: LocalDate,
)

/**
 * Weekly budgets use Monday–Sunday weeks. Monthly budgets use the calendar month.
 * Remaining is budget minus spent and is negative when the period is over budget.
 */
object BudgetMath {
    fun periodContaining(type: BudgetPeriodType, date: LocalDate): DateRange {
        return when (type) {
            BudgetPeriodType.WEEKLY -> {
                val start = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                DateRange(start, start.plusDays(6))
            }
            BudgetPeriodType.MONTHLY -> {
                val start = date.withDayOfMonth(1)
                DateRange(start, date.withDayOfMonth(date.lengthOfMonth()))
            }
        }
    }

    fun spentMinor(
        expenses: List<ExpenseAmount>,
        range: DateRange,
        categoryId: Long? = null,
    ): Long {
        return expenses.sumOf { expense ->
            val inRange = range.contains(expense.date)
            val inCategory = categoryId == null || expense.categoryId == categoryId
            if (inRange && inCategory) expense.amountMinor else 0L
        }
    }

    fun remainingMinor(budgetMinor: Long, spentMinor: Long): Long = budgetMinor - spentMinor
}

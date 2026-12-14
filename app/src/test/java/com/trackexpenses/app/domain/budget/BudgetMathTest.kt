package com.trackexpenses.app.domain.budget

import com.trackexpenses.app.domain.model.BudgetPeriodType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BudgetMathTest {
    @Test
    fun decemberCoversTheCalendarMonth() {
        val range = BudgetMath.periodContaining(BudgetPeriodType.MONTHLY, LocalDate.of(2026, 12, 14))
        assertEquals(LocalDate.of(2026, 12, 1), range.start)
        assertEquals(LocalDate.of(2026, 12, 31), range.endInclusive)
    }

    @Test
    fun februaryRespectsLeapDay() {
        val leap = BudgetMath.periodContaining(BudgetPeriodType.MONTHLY, LocalDate.of(2024, 2, 10))
        assertEquals(LocalDate.of(2024, 2, 1), leap.start)
        assertEquals(LocalDate.of(2024, 2, 29), leap.endInclusive)
        val common = BudgetMath.periodContaining(BudgetPeriodType.MONTHLY, LocalDate.of(2026, 2, 10))
        assertEquals(LocalDate.of(2026, 2, 28), common.endInclusive)
    }

    @Test
    fun weekStartsMondayAndIncludesSunday() {
        val monday = BudgetMath.periodContaining(BudgetPeriodType.WEEKLY, LocalDate.of(2026, 12, 14))
        assertEquals(LocalDate.of(2026, 12, 14), monday.start)
        assertEquals(LocalDate.of(2026, 12, 20), monday.endInclusive)

        val wednesday = BudgetMath.periodContaining(BudgetPeriodType.WEEKLY, LocalDate.of(2026, 12, 16))
        assertEquals(monday, wednesday)

        val sunday = BudgetMath.periodContaining(BudgetPeriodType.WEEKLY, LocalDate.of(2026, 12, 13))
        assertEquals(LocalDate.of(2026, 12, 7), sunday.start)
        assertEquals(LocalDate.of(2026, 12, 13), sunday.endInclusive)
    }

    @Test
    fun weekCanCrossAYearBoundary() {
        val range = BudgetMath.periodContaining(BudgetPeriodType.WEEKLY, LocalDate.of(2026, 1, 1))
        assertEquals(LocalDate.of(2025, 12, 29), range.start)
        assertEquals(LocalDate.of(2026, 1, 4), range.endInclusive)
    }

    @Test
    fun spentIncludesBoundariesAndCanFilterByCategory() {
        val food = 1L
        val transport = 2L
        val expenses = listOf(
            ExpenseAmount(1_000, food, LocalDate.of(2026, 12, 14)),
            ExpenseAmount(500, food, LocalDate.of(2026, 12, 13)),
            ExpenseAmount(200, transport, LocalDate.of(2026, 12, 20)),
            ExpenseAmount(999, food, LocalDate.of(2026, 12, 21)),
        )
        val week = BudgetMath.periodContaining(BudgetPeriodType.WEEKLY, LocalDate.of(2026, 12, 14))
        assertEquals(1_200L, BudgetMath.spentMinor(expenses, week))
        assertEquals(1_000L, BudgetMath.spentMinor(expenses, week, food))
        assertEquals(200L, BudgetMath.spentMinor(expenses, week, transport))
        assertEquals(0L, BudgetMath.spentMinor(expenses, week, categoryId = 9))

        val december = BudgetMath.periodContaining(BudgetPeriodType.MONTHLY, LocalDate.of(2026, 12, 14))
        assertEquals(2_699L, BudgetMath.spentMinor(expenses, december))
    }

    @Test
    fun remainingIsNegativeWhenOverBudget() {
        assertEquals(3_800L, BudgetMath.remainingMinor(budgetMinor = 5_000, spentMinor = 1_200))
        assertEquals(-500L, BudgetMath.remainingMinor(budgetMinor = 1_000, spentMinor = 1_500))
        assertEquals(0L, BudgetMath.spentMinor(emptyList(), DateRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))))
    }
}

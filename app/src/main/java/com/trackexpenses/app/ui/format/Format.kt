package com.trackexpenses.app.ui.format

import com.trackexpenses.app.domain.budget.DateRange
import com.trackexpenses.app.domain.model.BudgetPeriodType
import com.trackexpenses.app.domain.model.ExpenseSource
import com.trackexpenses.app.domain.money.MoneyFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val monthFormat = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

fun formatDate(date: LocalDate): String = date.format(dayFormat)

fun sourceLabel(source: ExpenseSource): String = when (source) {
    ExpenseSource.MANUAL -> "Manual"
    ExpenseSource.SMS -> "SMS"
    ExpenseSource.EMAIL -> "Email"
    ExpenseSource.RECURRING -> "Recurring"
}

fun periodTitle(type: BudgetPeriodType): String = when (type) {
    BudgetPeriodType.WEEKLY -> "This week"
    BudgetPeriodType.MONTHLY -> "This month"
}

fun rangeLabel(type: BudgetPeriodType, range: DateRange): String = when (type) {
    BudgetPeriodType.MONTHLY -> range.start.format(monthFormat)
    BudgetPeriodType.WEEKLY -> "${formatDate(range.start)} – ${formatDate(range.endInclusive)}"
}

fun remainingLabel(remainingMinor: Long): String {
    return if (remainingMinor >= 0) {
        "Remaining ${MoneyFormat.format(remainingMinor, "INR")}"
    } else {
        "Over by ${MoneyFormat.format(-remainingMinor, "INR")}"
    }
}

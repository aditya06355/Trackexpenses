package com.trackexpenses.app.domain.recurring

import com.trackexpenses.app.domain.model.RecurrenceFrequency
import java.time.LocalDate
import java.time.YearMonth

/**
 * Weekly rules step 7 days from [start]. Monthly rules keep the start day and
 * clamp to the last day of a shorter month (31 January becomes 28 or 29 February,
 * then returns to the 31st in March).
 */
object RecurringSchedule {
    fun unpaidOccurrences(
        start: LocalDate,
        frequency: RecurrenceFrequency,
        paid: Set<LocalDate>,
        today: LocalDate,
        maxOverdue: Int = 12,
        futureCount: Int = 4,
    ): List<LocalDate> {
        require(maxOverdue >= 0)
        require(futureCount >= 0)
        val overdue = mutableListOf<LocalDate>()
        var date = start
        var guard = 0
        while (!date.isAfter(today) && guard < 10_000) {
            if (date !in paid) overdue.add(date)
            date = step(start, frequency, date)
            guard++
        }
        val keptOverdue = if (overdue.size > maxOverdue) overdue.takeLast(maxOverdue) else overdue.toList()
        val upcoming = mutableListOf<LocalDate>()
        guard = 0
        while (upcoming.size < futureCount && guard < 10_000) {
            if (date !in paid) upcoming.add(date)
            date = step(start, frequency, date)
            guard++
        }
        return keptOverdue + upcoming
    }

    fun step(start: LocalDate, frequency: RecurrenceFrequency, current: LocalDate): LocalDate {
        val next = when (frequency) {
            RecurrenceFrequency.WEEKLY -> current.plusDays(7)
            RecurrenceFrequency.MONTHLY -> {
                val nextMonth = YearMonth.from(current).plusMonths(1)
                nextMonth.atDay(minOf(start.dayOfMonth, nextMonth.lengthOfMonth()))
            }
        }
        check(next.isAfter(current))
        return next
    }
}

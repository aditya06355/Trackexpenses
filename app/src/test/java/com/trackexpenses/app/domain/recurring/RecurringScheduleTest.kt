package com.trackexpenses.app.domain.recurring

import com.trackexpenses.app.domain.model.RecurrenceFrequency
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RecurringScheduleTest {
    @Test
    fun weeklyIncludesTodayAndTheNextOccurrences() {
        val dates = RecurringSchedule.unpaidOccurrences(
            start = LocalDate.of(2026, 1, 5),
            frequency = RecurrenceFrequency.WEEKLY,
            paid = emptySet(),
            today = LocalDate.of(2026, 1, 5),
            futureCount = 3,
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 12),
                LocalDate.of(2026, 1, 19),
                LocalDate.of(2026, 1, 26),
            ),
            dates,
        )
    }

    @Test
    fun weeklySkipsPaidDatesIncludingAFutureOne() {
        val dates = RecurringSchedule.unpaidOccurrences(
            start = LocalDate.of(2026, 1, 5),
            frequency = RecurrenceFrequency.WEEKLY,
            paid = setOf(LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 12)),
            today = LocalDate.of(2026, 1, 5),
            futureCount = 2,
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 19),
                LocalDate.of(2026, 1, 26),
            ),
            dates,
        )
    }

    @Test
    fun weeklyKeepsTheMostRecentOverdueOccurrences() {
        val dates = RecurringSchedule.unpaidOccurrences(
            start = LocalDate.of(2026, 1, 5),
            frequency = RecurrenceFrequency.WEEKLY,
            paid = emptySet(),
            today = LocalDate.of(2026, 2, 2),
            maxOverdue = 2,
            futureCount = 1,
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 26),
                LocalDate.of(2026, 2, 2),
                LocalDate.of(2026, 2, 9),
            ),
            dates,
        )
    }

    @Test
    fun futureStartBeginsAtTheStartDate() {
        val dates = RecurringSchedule.unpaidOccurrences(
            start = LocalDate.of(2026, 3, 1),
            frequency = RecurrenceFrequency.WEEKLY,
            paid = emptySet(),
            today = LocalDate.of(2026, 1, 1),
            futureCount = 2,
        )
        assertEquals(
            listOf(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 8)),
            dates,
        )
    }

    @Test
    fun monthlyClampsShortMonthsThenRestoresTheAnchorDay() {
        assertEquals(
            LocalDate.of(2026, 2, 28),
            RecurringSchedule.step(
                start = LocalDate.of(2026, 1, 31),
                frequency = RecurrenceFrequency.MONTHLY,
                current = LocalDate.of(2026, 1, 31),
            ),
        )
        assertEquals(
            LocalDate.of(2026, 3, 31),
            RecurringSchedule.step(
                start = LocalDate.of(2026, 1, 31),
                frequency = RecurrenceFrequency.MONTHLY,
                current = LocalDate.of(2026, 2, 28),
            ),
        )
        assertEquals(
            LocalDate.of(2024, 2, 29),
            RecurringSchedule.step(
                start = LocalDate.of(2024, 1, 31),
                frequency = RecurrenceFrequency.MONTHLY,
                current = LocalDate.of(2024, 1, 31),
            ),
        )
    }

    @Test
    fun monthlyListIncludesClampedAndRestoredDates() {
        val dates = RecurringSchedule.unpaidOccurrences(
            start = LocalDate.of(2026, 1, 31),
            frequency = RecurrenceFrequency.MONTHLY,
            paid = emptySet(),
            today = LocalDate.of(2026, 2, 28),
            futureCount = 2,
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 31),
                LocalDate.of(2026, 4, 30),
            ),
            dates,
        )
    }

    @Test
    fun monthlySkipsAPaidOccurrence() {
        val dates = RecurringSchedule.unpaidOccurrences(
            start = LocalDate.of(2025, 12, 31),
            frequency = RecurrenceFrequency.MONTHLY,
            paid = setOf(LocalDate.of(2026, 1, 31)),
            today = LocalDate.of(2026, 1, 31),
            futureCount = 1,
        )
        assertEquals(
            listOf(
                LocalDate.of(2025, 12, 31),
                LocalDate.of(2026, 2, 28),
            ),
            dates,
        )
    }

    @Test
    fun weeklyStepsAcrossAMonthBoundary() {
        assertEquals(
            LocalDate.of(2026, 2, 5),
            RecurringSchedule.step(
                start = LocalDate.of(2026, 1, 29),
                frequency = RecurrenceFrequency.WEEKLY,
                current = LocalDate.of(2026, 1, 29),
            ),
        )
    }
}

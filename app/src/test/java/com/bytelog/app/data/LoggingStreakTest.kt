package com.bytelog.app.data

import com.bytelog.app.data.analytics.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class LoggingStreakTest {
    private val today = LocalDate.of(2026, 1, 2)
    private fun day(ago: Long, kcal: Int) = LoggedDay(today.minusDays(ago).toString(), kcal.toDouble())

    @Test fun countsAcrossYearsAndKeepsYesterdayUntilTodayEnds() {
        val logs = (1L..10L).map { day(it, 2100) }
        val streak = LogHistory(logs).streak(today, 2000.0, today)
        assertEquals(10, streak.count)
        assertEquals(7, streak.week.size)
        assertEquals(today to Flame.EMPTY, streak.week.last())
        assertEquals(0, LogHistory(logs).streak(today.plusDays(1), 2000.0, today.plusDays(1)).count)
    }

    @Test fun goalColorsUseInclusiveReportThresholdAndGapsBreakStreaks() {
        val logs = listOf(day(4, 1760), day(2, 1759), day(1, 2240), day(0, 2241))
        val streak = LogHistory(logs).streak(today, 2000.0, today)
        assertEquals(3, streak.count)
        assertEquals(listOf(Flame.GOAL, Flame.EMPTY, Flame.LOGGED, Flame.GOAL, Flame.LOGGED),
            streak.week.takeLast(5).map { it.second })
        assertEquals(0, LogHistory(logs).streak(today.minusDays(3), 2000.0, today).count)
    }

    @Test fun ignoresFutureDaysAndDoesNotAwardUnsetGoals() {
        val streak = LogHistory(listOf(day(-1, 2000), day(0, 0))).streak(today.plusDays(1), 0.0, today)
        assertEquals(1, streak.count)
        assertEquals(today to Flame.LOGGED, streak.week.last())
    }

    @Test fun saturdayIsIncludedOnlyAfterMidnight() {
        val saturday = LocalDate.of(2026, 1, 3)
        assertEquals(saturday.minusDays(7), lastWeekEnd(saturday))
        assertEquals(saturday, lastWeekEnd(saturday.plusDays(1)))
        assertEquals(saturday, lastWeekEnd(saturday.plusDays(2)))
    }

    @Test fun calendarAlignsLeapDayAndSixRowMonths() {
        val leap = calendarWeeks(java.time.YearMonth.of(2024, 2))
        assertEquals(LocalDate.of(2024, 2, 29), leap.last()[4])
        assertEquals(29, leap.flatten().filterNotNull().size)
        val august = calendarWeeks(java.time.YearMonth.of(2026, 8))
        assertEquals(6, august.size)
        assertEquals(LocalDate.of(2026, 8, 1), august.first()[6])
        assertEquals(LocalDate.of(2026, 8, 31), august.last()[1])
    }
}

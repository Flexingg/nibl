package com.bytelog.app.data.analytics

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

data class LoggedDay(
    val entryDate: String,
    val calories: Double,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0
)

enum class Flame { EMPTY, LOGGED, GOAL }
data class LoggingStreak(val count: Int, val week: List<Pair<LocalDate, Flame>>)

fun withinCalorieGoal(calories: Double, target: Double) =
    target > 0 && abs(calories - target) / target <= 0.12

fun LoggedDay?.flame(target: Double): Flame = when {
    this == null -> Flame.EMPTY
    withinCalorieGoal(calories, target) -> Flame.GOAL
    else -> Flame.LOGGED
}

/** Saturday ending the most recent full week, ready on Sunday morning. */
fun lastWeekEnd(today: LocalDate): LocalDate =
    today.with(TemporalAdjusters.previous(DayOfWeek.SATURDAY))

fun calendarWeeks(month: YearMonth): List<List<LocalDate?>> {
    val first = month.atDay(1)
    val offset = first.dayOfWeek.value % 7
    val cells = ((offset + month.lengthOfMonth() + 6) / 7) * 7
    return List(cells) { i ->
        val day = i - offset + 1
        if (day in 1..month.lengthOfMonth()) month.atDay(day) else null
    }.chunked(7)
}

class LogHistory(days: List<LoggedDay>) {
    private val totals = days.associateBy { it.entryDate }
    operator fun get(day: LocalDate): LoggedDay? = totals[day.toString()]

    fun consecutiveDays(end: LocalDate): Int {
        var count = 0
        while (this[end.minusDays(count.toLong())] != null) count++
        return count
    }

    fun streak(end: LocalDate, target: Double, today: LocalDate = LocalDate.now()): LoggingStreak {
        val last = minOf(end, today)
        // An empty day only breaks the streak once it ends.
        val through = if (last == today && this[last] == null) last.minusDays(1) else last
        val week = (6L downTo 0L).map { offset ->
            val day = last.minusDays(offset)
            day to this[day].flame(target)
        }
        return LoggingStreak(consecutiveDays(through), week)
    }
}

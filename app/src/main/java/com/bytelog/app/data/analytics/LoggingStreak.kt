package com.bytelog.app.data.analytics

import java.time.LocalDate
import kotlin.math.abs

data class LoggedDay(val entryDate: String, val calories: Double)
enum class Flame { EMPTY, LOGGED, GOAL }
data class LoggingStreak(val count: Int, val week: List<Pair<LocalDate, Flame>>)

fun withinCalorieGoal(calories: Double, target: Double) =
    target > 0 && abs(calories - target) / target <= 0.12

fun loggingStreak(days: List<LoggedDay>, end: LocalDate, target: Double, today: LocalDate = LocalDate.now()): LoggingStreak {
    val totals = days.associate { it.entryDate to it.calories }
    var cursor = minOf(end, today)
    // Today is still in progress. An empty day only breaks the streak once it ends.
    if (cursor == today && cursor.toString() !in totals) cursor = cursor.minusDays(1)
    var count = 0
    while (cursor.toString() in totals) {
        count++
        cursor = cursor.minusDays(1)
    }
    val week = (6L downTo 0L).map { offset ->
        val day = minOf(end, today).minusDays(offset)
        val calories = totals[day.toString()]
        day to when {
            calories == null -> Flame.EMPTY
            withinCalorieGoal(calories, target) -> Flame.GOAL
            else -> Flame.LOGGED
        }
    }
    return LoggingStreak(count, week)
}

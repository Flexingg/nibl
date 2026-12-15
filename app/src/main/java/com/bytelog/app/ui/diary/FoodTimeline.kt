package com.bytelog.app.ui.diary

import com.bytelog.app.data.local.model.FoodEntry
import java.time.Duration
import java.time.LocalTime

/**
 * The day's food in the order it was eaten, for the diary's Timeline view (the other view lists it by meal).
 *
 * Foods are ordered by the time they were eaten ([FoodEntry.entryTime]). Foods with the same minute (usually logged
 * together) share one moment. Foods with no time (a meal copied from another day, a template, older entries) aren't
 * guessed into place: they wait at the end, in meal order, where a tap on one can set when it was eaten.
 */
object FoodTimeline {
    /** Foods eaten at one minute, and how long after the moment before (null for the day's first). */
    data class Moment(val time: LocalTime, val entries: List<FoodEntry>, val sinceLast: Duration?) {
        val calories: Float get() = entries.sumOf { it.calories.toDouble() }.toFloat()
    }

    data class Day(val moments: List<Moment>, val untimed: List<FoodEntry>) {
        val isEmpty: Boolean get() = moments.isEmpty() && untimed.isEmpty()
    }

    /** A gap at least this long between two moments is shown on the timeline ("3 h 10 min later"). */
    val NOTED_GAP: Duration = Duration.ofHours(1)

    /**
     * Builds the day from its [entries]. [mealOrder] places a meal among the day's meals (Breakfast before Lunch);
     * it orders foods within a moment and the foods with no time.
     */
    fun build(entries: List<FoodEntry>, mealOrder: (FoodEntry) -> Int = { 0 }): Day {
        val byMealThenLogged = compareBy<FoodEntry>({ mealOrder(it) }, { it.createdAt })
        val timed = entries.mapNotNull { e -> eatenAt(e.entryTime)?.let { it to e } }
        val untimed = entries.filter { eatenAt(it.entryTime) == null }.sortedWith(byMealThenLogged)
        var previous: LocalTime? = null
        val moments = timed.groupBy({ it.first }, { it.second }).toSortedMap().map { (time, foods) ->
            Moment(time, foods.sortedWith(byMealThenLogged), previous?.let { Duration.between(it, time) }).also { previous = time }
        }
        return Day(moments, untimed)
    }

    /** The first and last time food was eaten, when the day has foods at two different times or more. */
    fun window(day: Day): Pair<LocalTime, LocalTime>? =
        if (day.moments.size < 2) null else day.moments.first().time to day.moments.last().time

    /** "45 min", "2 h", "3 h 10 min": a gap between foods. */
    fun gapText(gap: Duration): String {
        val minutes = gap.toMinutes().coerceAtLeast(0)
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0L -> "$m min"
            m == 0L -> "$h h"
            else -> "$h h $m min"
        }
    }

    /** The minute an entry was eaten, from its stored time ("HH:mm", "HH:mm:ss" or a timestamp); null with none. */
    private fun eatenAt(raw: String?): LocalTime? =
        com.bytelog.app.ui.components.EatenAtText.parse(raw)?.withSecond(0)?.withNano(0)
}

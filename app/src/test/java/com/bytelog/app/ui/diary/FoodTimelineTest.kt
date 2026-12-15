package com.bytelog.app.ui.diary

import com.bytelog.app.data.local.model.FoodEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalTime

class FoodTimelineTest {
    private fun food(id: String, meal: String, time: String?, created: Long = 0L, kcal: Float = 100f) = FoodEntry(
        id = id, foodName = id, mealTypeId = meal.lowercase(), mealName = meal, quantity = 1f,
        calories = kcal, protein = 0f, carbs = 0f, fat = 0f, entryDate = "2026-12-14", entryTime = time, createdAt = created
    )
    private val mealOrder = listOf("Breakfast", "Lunch", "Dinner", "Snacks")
    private val order: (FoodEntry) -> Int = { e -> mealOrder.indexOf(e.mealName).let { if (it < 0) 99 else it } }

    @Test fun foodsGoInTheOrderTheyWereEaten() {
        val day = FoodTimeline.build(
            listOf(
                food("dinner", "Dinner", "19:05:00", created = 1),
                food("eggs", "Breakfast", "08:15:00", created = 2),
                food("snack", "Snacks", "15:30:00", created = 3),
            ),
            order
        )
        assertEquals(listOf(LocalTime.of(8, 15), LocalTime.of(15, 30), LocalTime.of(19, 5)), day.moments.map { it.time })
        assertEquals(listOf("eggs", "snack", "dinner"), day.moments.flatMap { m -> m.entries.map { it.id } })
        assertTrue(day.untimed.isEmpty())
    }

    @Test fun foodsEatenInTheSameMinuteShareAMoment() {
        val day = FoodTimeline.build(
            listOf(
                food("toast", "Breakfast", "08:15:40", created = 2, kcal = 150f),
                food("coffee", "Snacks", "08:15:00", created = 1, kcal = 5f),
                food("eggs", "Breakfast", "08:15", created = 3, kcal = 210f),
            ),
            order
        )
        assertEquals(1, day.moments.size)
        // Within a moment: meal order first, then the order they were logged
        assertEquals(listOf("toast", "eggs", "coffee"), day.moments[0].entries.map { it.id })
        assertEquals(365f, day.moments[0].calories, 0.01f)
        assertNull(day.moments[0].sinceLast)
    }

    @Test fun eachMomentKnowsTheGapBeforeIt() {
        val day = FoodTimeline.build(listOf(food("a", "Breakfast", "08:00:00"), food("b", "Lunch", "12:40:00"), food("c", "Lunch", "13:10:00")))
        assertEquals(listOf(null, Duration.ofMinutes(280), Duration.ofMinutes(30)), day.moments.map { it.sinceLast })
        assertEquals("4 h 40 min", FoodTimeline.gapText(day.moments[1].sinceLast!!))
        assertEquals("30 min", FoodTimeline.gapText(day.moments[2].sinceLast!!))
        assertEquals("2 h", FoodTimeline.gapText(Duration.ofHours(2)))
        assertTrue(day.moments[1].sinceLast!! >= FoodTimeline.NOTED_GAP)
        assertTrue(day.moments[2].sinceLast!! < FoodTimeline.NOTED_GAP)
    }

    @Test fun foodsWithNoTimeWaitAtTheEndInMealOrder() {
        val day = FoodTimeline.build(
            listOf(
                food("copied dinner", "Dinner", null, created = 1),
                food("lunch", "Lunch", "12:00:00", created = 2),
                food("copied breakfast", "Breakfast", "", created = 3),
                food("bad time", "Snacks", "soon", created = 4),
            ),
            order
        )
        assertEquals(listOf("lunch"), day.moments.flatMap { m -> m.entries.map { it.id } })
        assertEquals(listOf("copied breakfast", "copied dinner", "bad time"), day.untimed.map { it.id })
    }

    @Test fun theEatingWindowNeedsTwoTimes() {
        assertNull(FoodTimeline.window(FoodTimeline.build(listOf(food("a", "Lunch", "12:00:00"), food("b", "Lunch", null)))))
        val day = FoodTimeline.build(listOf(food("a", "Breakfast", "07:45:00"), food("b", "Dinner", "20:10:00")))
        assertEquals(LocalTime.of(7, 45) to LocalTime.of(20, 10), FoodTimeline.window(day))
        assertTrue(FoodTimeline.build(emptyList()).isEmpty)
    }
}

package com.bytelog.app.ui

import com.bytelog.app.ui.screens.mealTimePassed
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** A meal folds away on the diary three hours after its usual hour, on today; always on past days, never on future ones. */
class MealTimePassedTest {
    private val today = LocalDate.of(2026, 12, 2)

    @Test fun breakfastStaysOpenUntilEleven() {
        assertFalse(mealTimePassed("2026-12-02", 8, LocalTime.of(10, 59), today))
        assertTrue(mealTimePassed("2026-12-02", 8, LocalTime.of(11, 0), today))
    }

    @Test fun earlierDaysAreFoldedAndLaterDaysOpen() {
        assertTrue(mealTimePassed("2026-12-01", 18, LocalTime.of(7, 0), today))
        assertFalse(mealTimePassed("2026-12-03", 8, LocalTime.of(23, 0), today))
    }

    @Test fun aMealWithoutAUsualHourNeverFolds() {
        assertFalse(mealTimePassed("2026-11-01", null, LocalTime.of(23, 0), today))
    }
}

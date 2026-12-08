package com.bytelog.app.data.discipline

import com.bytelog.app.data.repository.IngredientAisle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DisciplineModelsTest {

    @Test
    fun kitchenClosed_manualCloseResetsAtMidnight() {
        val today = LocalDate.of(2026, 12, 8)
        val tomorrow = today.plusDays(1)
        val cfg = DisciplineConfig(kitchenClosedManualDate = today.toString())

        assertTrue(cfg.isKitchenClosed(today, LocalTime.of(19, 30), eatenTodayCalories = 400f))
        assertFalse(cfg.isKitchenClosed(tomorrow, LocalTime.of(0, 1), eatenTodayCalories = 0f))
    }

    @Test
    fun kitchenClosed_autoTriggersOnlyAfterCutoffAndAboveMinCalories() {
        val today = LocalDate.of(2026, 12, 8)
        val cfg = DisciplineConfig(
            kitchenAutoCloseEnabled = true,
            kitchenAutoCloseHour = 20,
            kitchenAutoCloseMinute = 0,
            kitchenAutoCloseMinCalories = 1200,
        )

        // Before cutoff: open
        assertFalse(cfg.isKitchenClosed(today, LocalTime.of(19, 59), eatenTodayCalories = 1800f))
        // After cutoff, but user hasn't logged enough of the day yet: open
        assertFalse(cfg.isKitchenClosed(today, LocalTime.of(20, 15), eatenTodayCalories = 800f))
        // After cutoff AND logged >= min calories: closed
        assertTrue(cfg.isKitchenClosed(today, LocalTime.of(20, 0), eatenTodayCalories = 1500f))
        // Manually reopened today: stays open
        val reopened = cfg.copy(kitchenReopenedDate = today.toString())
        assertFalse(reopened.isKitchenClosed(today, LocalTime.of(21, 0), eatenTodayCalories = 1500f))
        // Next day at midnight: resets and stays open
        assertFalse(cfg.isKitchenClosed(today.plusDays(1), LocalTime.of(0, 5), eatenTodayCalories = 0f))
    }

    @Test
    fun preLogOverage_computesTheorizedWeightGainInLbsAndKg() {
        assertNull(PreLogOverage.evaluate(eatenToday = 1200f, addingCalories = 500f, dailyGoal = 2000f))

        val over = PreLogOverage.evaluate(eatenToday = 1800f, addingCalories = 550f, dailyGoal = 2000f)
        assertNotNull(over)
        over!!
        assertEquals(350f, over.overCalories, 0.01f)
        assertEquals(0.10, over.theorizedGainLbs, 0.001)
        assertEquals(350.0 / 7700.0, over.theorizedGainKg, 0.001)
        assertTrue(over.formattedGain("lbs").startsWith("+0.10 lbs"))
        assertTrue(over.formattedGain("kg").startsWith("+0.05 kg"))
    }

    @Test
    fun weeklyCalorieBank_rolls7DayBudget() {
        val today = LocalDate.of(2026, 12, 8)
        val totals = mapOf(
            today.minusDays(6).toString() to 1800f,
            today.minusDays(5).toString() to 1900f,
            today.minusDays(4).toString() to 2000f,
            today.minusDays(3).toString() to 2100f,
            today.minusDays(2).toString() to 1700f,
            today.minusDays(1).toString() to 2000f,
            today.toString() to 1500f,
        )
        val bank = WeeklyCalorieBank.compute(totals, dailyGoal = 2000f, today = today)
        assertEquals(14000f, bank.weeklyGoal, 0.1f)
        assertEquals(13000f, bank.weeklyEaten, 0.1f)
        assertEquals(1000f, bank.bankedCalories, 0.1f)
        assertTrue(bank.summaryLine().contains("1,000"))
    }

    @Test
    fun ingredientAisle_classifiesCommonGroceries() {
        assertEquals(IngredientAisle.PRODUCE, IngredientAisle.classify("Baby Spinach"))
        assertEquals(IngredientAisle.MEAT_SEAFOOD, IngredientAisle.classify("Chicken Breast"))
        assertEquals(IngredientAisle.DAIRY_EGGS, IngredientAisle.classify("Greek Yogurt 0%"))
        assertEquals(IngredientAisle.BAKERY, IngredientAisle.classify("Sourdough Bread"))
        assertEquals(IngredientAisle.FROZEN, IngredientAisle.classify("Frozen Blueberries"))
        assertEquals(IngredientAisle.BEVERAGES, IngredientAisle.classify("Sparkling Water"))
        assertEquals(IngredientAisle.PANTRY, IngredientAisle.classify("Jasmine Rice"))
    }
}

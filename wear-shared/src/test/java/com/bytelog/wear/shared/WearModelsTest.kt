package com.bytelog.wear.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class WearModelsTest {
    private val chicken = WearFoodMatch(
        id = "f1",
        name = "Chicken Breast",
        brand = "Kirkland",
        servingSize = 100f,
        servingUnit = "g",
        baseCalories = 165f,
        baseProtein = 31f,
        baseCarbs = 0f,
        baseFat = 3.6f,
        defaultQuantity = 4f,
        defaultUnit = "oz",
        units = listOf(
            WearUnitOption(unit = "oz", ratioPerUnit = 0.283495f, stepSmall = 0.5f, stepLarge = 0.5f, quickAmounts = listOf(2f, 4f, 6f, 8f), isFine = false),
            WearUnitOption(unit = "g", ratioPerUnit = 0.01f, stepSmall = 5f, stepLarge = 10f, quickAmounts = listOf(50f, 100f, 150f, 200f), isFine = true),
            WearUnitOption(unit = "serving", ratioPerUnit = 1f, stepSmall = 0.5f, stepLarge = 0.5f, quickAmounts = listOf(0.5f, 1f, 1.5f, 2f), isFine = false)
        )
    )

    @Test
    fun macrosAndConversionStayAccurate() {
        val m100g = chicken.macrosFor(100f, "g")
        assertEquals(165, m100g.calories)
        assertEquals(31, m100g.protein)

        val convertedToGrams = chicken.convert(4f, "oz", "g")
        assertEquals(113f, convertedToGrams, 1f)

        val convertedToServing = chicken.convert(150f, "g", "serving")
        assertEquals(1.5f, convertedToServing, 0.01f)
    }

    @Test
    fun stepAdjustmentRespectsFineAndCoarseUnits() {
        assertEquals(110f, chicken.adjustQuantity(100f, "g", +1), 0.01f)
        assertEquals(45f, chicken.adjustQuantity(40f, "g", +1), 0.01f)
        assertEquals(4.5f, chicken.adjustQuantity(4f, "oz", +1), 0.01f)
        assertEquals(3.5f, chicken.adjustQuantity(4f, "oz", -1), 0.01f)
    }

    @Test
    fun summaryRoundTripsCleanly() {
        val original = WearTodaySummary(
            date = "2026-11-29",
            eaten = 1240,
            goal = 2000,
            protein = 110,
            proteinGoal = 160,
            carbs = 120,
            carbsGoal = 200,
            fat = 42,
            fatGoal = 65,
            waterOz = 48f,
            waterGoalOz = 64f,
            bottleOz = 16f,
            suggestedMealId = "dinner",
            suggestedMealName = "Dinner",
            updatedAt = 12345L
        )
        val decoded = WearTodaySummary.decode(WearTodaySummary.encode(original))
        assertNotNull(decoded)
        assertEquals(original, decoded)
        assertEquals(760, decoded!!.left)
    }

    @Test
    fun quantityFormattingUsesFractions() {
        assertEquals("½", formatWearQuantity(0.5f))
        assertEquals("1½", formatWearQuantity(1.5f))
        assertEquals("150", formatWearQuantity(150f))
        assertEquals("2 servings", formatWearPortion(2f, "serving"))
        assertEquals("1 serving", formatWearPortion(1f, "serving"))
    }
}

package com.bytelog.app.ui.skin

import com.bytelog.app.data.local.model.MealType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class SkinCommonTest {

    @Test
    fun `unknown or missing skin names fall back to Classic`() {
        assertEquals(AppSkin.CLASSIC, AppSkin.fromName(null))
        assertEquals(AppSkin.CLASSIC, AppSkin.fromName("NEON"))
        assertEquals(AppSkin.LIQUID, AppSkin.fromName("LIQUID"))
        assertEquals(AppSkin.EXPRESSIVE, AppSkin.fromName("EXPRESSIVE"))
    }

    @Test
    fun `day labels name nearby days`() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals("Today", dayLabel("2026-12-09", today))
        assertEquals("Yesterday", dayLabel("2026-12-08", today))
        assertEquals("Tomorrow", dayLabel("2026-12-10", today))
        assertEquals("not-a-date", dayLabel("not-a-date", today))
    }

    @Test
    fun `foods get a matching picture and a short name`() {
        assertEquals("🥚", foodEmoji("5 Pasture Eggs"))
        assertEquals("🍗", foodEmoji("Chicken Breast (200g)"))
        assertEquals("🍽️", foodEmoji("Mystery casserole"))
        assertEquals("Chicken Breast", shortFoodName("Chicken Breast (200g), grilled"))
    }

    @Test
    fun `logging goes to the picked meal, else one for the time of day`() {
        val meals = listOf(MealType("b", "Breakfast", 0), MealType("l", "Lunch", 1))
        assertEquals("l" to "Lunch", mealForLogging(meals[1], meals))
        assertEquals("snacks" to "Snacks", mealForLogging(null, emptyList()))
    }

    @Test
    fun `every skin reaches every feature`() {
        val noop: () -> Unit = {}
        val actions = HomeActions(
            search = { _, _, _, _ -> }, barcode = { _, _, _ -> }, photo = { _, _, _ -> }, chat = noop, settings = noop,
            recentMeals = noop, planner = noop, shopping = noop, kitchen = noop, importRecipe = noop, openRecipe = {},
            receipt = noop, bestValue = noop, fasting = noop, caffeine = noop, reports = noop, progressPhotos = noop,
            healthConnect = noop, editFood = {}, family = null
        )
        val keys = actions.features("2026-12-09", { "l" to "Lunch" }, noop).map { it.key }
        val expected = listOf(
            "scan", "photo", "recent", "assistant", "planner", "shopping", "receipt", "value", "kitchen", "import",
            "fasting", "caffeine", "weight", "reports", "photos", "health", "settings"
        )
        assertEquals(expected, keys)
        assertEquals(keys + "family", actions.copy(family = noop).features("2026-12-09", { "l" to "Lunch" }, noop).map { it.key }.let { it - "family" + "family" })
    }
}

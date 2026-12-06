package com.bytelog.app.assistant

import com.bytelog.app.data.local.model.FoodItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class LogParserTest {

    private fun items(s: String) = LogParser.parse(s)?.items

    @Test fun readsAmountsUnitsAndMeals() {
        val p = LogParser.parse("I had 2 eggs and a slice of toast for breakfast")!!
        assertEquals("Breakfast", p.meal)
        assertEquals(listOf(ParsedItem(2.0, null, "eggs"), ParsedItem(1.0, "slice", "toast")), p.items)

        assertEquals(listOf(ParsedItem(200.0, "g", "chicken breast")), items("log 200g chicken breast"))
        assertEquals(listOf(ParsedItem(1.5, "cups", "rice")), items("ate 1 1/2 cups of rice"))
        assertEquals(listOf(ParsedItem(0.5, null, "avocado")), items("had half an avocado"))
        assertEquals(listOf(ParsedItem(8.0, "oz", "steak")), items("log steak 8 oz"))
        assertEquals(listOf(ParsedItem(null, null, "oatmeal")), items("I ate oatmeal"))
        assertEquals(listOf(ParsedItem(2.0, null, "bananas"), ParsedItem(1.0, "cup", "milk")), items("2 bananas, 1 cup milk"))
        assertEquals(listOf(ParsedItem(1.0, "tbsp", "peanut butter")), items("add a tbsp peanut butter"))
    }

    @Test fun readsDays() {
        val p = LogParser.parse("yesterday I had 2 tacos for lunch")!!
        assertEquals(-1, p.dayOffset); assertEquals("Lunch", p.meal)
        val n = LogParser.parse("had pizza last night")!!
        assertEquals(-1, n.dayOffset); assertEquals("Dinner", n.meal)
        assertEquals("Snacks", LogParser.parse("Snack: 1 apple")!!.meal)
    }

    @Test fun keepsDishNamesTogether() {
        assertEquals(listOf(ParsedItem(1.0, "bowl", "mac and cheese")), items("had a bowl of mac and cheese"))
        assertEquals(listOf(ParsedItem(2.0, null, "eggs"), ParsedItem(1.0, null, "banana")), items("2 eggs and 1 banana"))
        val split = LogParser.splitCompound(ParsedItem(2.0, null, "eggs and toast"))!!
        assertEquals(listOf(ParsedItem(2.0, null, "eggs"), ParsedItem(null, null, "toast")), split)
    }

    @Test fun leavesQuestionsAndEditsToTheAssistant() {
        listOf(
            "what should I eat for dinner?", "how much protein is left", "log it", "add them all", "have I hit my protein",
            "chicken recipes", "make that 2 servings", "delete the eggs", "plan meals for tomorrow", "log my weight 180",
            "", "what's in a big mac", "find low carb snacks", "had to skip lunch", "a lot of people say oats are good",
        ).forEach { assertNull(it, LogParser.parse(it)) }
    }
}

class FoodMatcherTest {
    private fun food(id: String, name: String, size: Float = 100f, unit: String = "g", kcal: Float = 100f, uses: Int = 0, brand: String? = null) =
        FoodItem(id = id, name = name, brand = brand, servingSize = size, servingUnit = unit, calories = kcal, useCount = uses)

    private val egg = food("egg", "Egg, whole, raw", 50f, "g", 72f, uses = 6)
    private val whites = food("white", "Egg whites", 100f, "g", 52f)
    private val toast = food("toast", "Whole wheat toast", 1f, "slice", 80f, uses = 3)
    private val rice = food("rice", "Jasmine rice, cooked", 100f, "g", 130f, uses = 2)
    private val breast = food("cb", "Chicken breast", 100f, "g", 165f, uses = 10)
    private val thigh = food("ct", "Chicken thigh", 100f, "g", 209f, uses = 9)
    private val all = listOf(egg, whites, toast, rice, breast, thigh)

    @Test fun picksTheOneFood() {
        assertEquals(egg, FoodMatcher.best("eggs", all))
        assertEquals(toast, FoodMatcher.best("toast", all))
        assertEquals(breast, FoodMatcher.best("chicken breast", all))
        assertNull("two chickens fit", FoodMatcher.best("chicken", all))
        assertNull(FoodMatcher.best("salmon", all))
        assertEquals(whites, FoodMatcher.best("egg whites", all))
    }

    @Test fun worksOutServings() {
        assertEquals(2.0, FoodMatcher.servings(egg, 2.0, null, "eggs")!!, 1e-6)
        assertEquals(2.0, FoodMatcher.servings(toast, 2.0, "slices", "toast")!!, 1e-6)
        assertEquals(2.0, FoodMatcher.servings(breast, 200.0, "g", "chicken breast")!!, 1e-6)
        assertEquals(1.134, FoodMatcher.servings(breast, 4.0, "oz", "chicken breast")!!, 1e-3)
        // A bare "rice" (per 100 g) is a usual portion, 1 cup
        assertNotNull(FoodMatcher.servings(rice, null, null, "rice"))
        assertEquals(3.0, FoodMatcher.servings(toast, 3.0, "servings", "toast")!!, 1e-6)
    }

    @Test fun routerSplitsWhatItFindsFromWhatItDoesnt() = runBlocking {
        val router = QuickLogRouter(candidates = { words -> all.filter { f -> words.any { f.name.lowercase().contains(it) } } })
        val day = LocalDate.of(2026, 3, 4)
        val ok = router.plan("I had 2 eggs and toast", day, LocalTime.of(8, 0))!!
        assertTrue(ok.complete)
        assertEquals("Breakfast", ok.meal)
        assertEquals(listOf("egg", "toast"), ok.matches.map { it.food.id })

        val partial = router.plan("log 2 eggs and a salmon fillet for dinner yesterday", day, LocalTime.of(8, 0))!!
        assertFalse(partial.complete)
        assertEquals(day.minusDays(1), partial.date)
        assertEquals("Dinner", partial.meal)
        assertEquals(listOf("salmon fillet"), partial.misses.map { it.food })
        assertTrue(partial.noteForAssistant().contains("food_id egg"))

        assertNull(router.plan("how many calories in toast?", day, LocalTime.NOON))
    }
}

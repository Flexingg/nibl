package com.bytelog.app.ui.logging

import com.bytelog.app.data.local.model.FoodItem
import com.bytelog.app.recipes.HouseholdServing
import com.bytelog.app.recipes.HouseholdServings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PortionsTest {
    private val chicken = FoodItem("c", "Chicken Breast", servingSize = 100f, servingUnit = "g", calories = 165f, protein = 31f, carbs = 0f, fat = 3.6f)
    private val milk = FoodItem("m", "Milk", servingSize = 240f, servingUnit = "ml", calories = 120f, protein = 8f, carbs = 12f, fat = 5f)
    private val bar = FoodItem("b", "Protein Bar", servingSize = 1f, servingUnit = "bar", calories = 200f, protein = 20f, carbs = 22f, fat = 7f)

    @Test fun massFoodsOfferServingGramsAndOunces() {
        val units = Portions.unitOptions(chicken)
        // A whole food described by weight offers its household measure first ("1 breast")
        assertEquals(listOf("breast", "serving", "g", "oz"), units.take(4))
        assertFalse("no volume without a density", "ml" in units)
    }

    @Test fun volumeFoodsOfferCupsAndSpoons() {
        val units = Portions.unitOptions(milk)
        assertTrue(units.containsAll(listOf("serving", "ml", "cup", "tbsp")))
    }

    @Test fun countedFoodsOfferServingAndTheirOwnUnit() {
        assertEquals(listOf("serving", "bar"), Portions.unitOptions(bar))
    }

    @Test fun switchingUnitKeepsTheSameFood() {
        val oz = Portions.convert(chicken, Portion(150f, "g"), "oz")
        assertEquals(5.3f, oz.quantity, 0.06f)
        val back = Portions.convert(chicken, oz, "g")
        assertEquals(150f, back.quantity, 2f)
        assertEquals(1.5f, Portions.convert(chicken, Portion(150f, "g"), "serving").quantity, 0.001f)
        assertEquals(1f, Portions.convert(milk, Portion(1f, "serving"), "cup").quantity, 0f) // 240 ml snaps to 1 cup
        // Same calories either side of the switch
        assertEquals(
            Portions.macros(chicken, Portion(150f, "g")).calories,
            Portions.macros(chicken, Portions.convert(chicken, Portion(150f, "g"), "serving")).calories, 0.5f
        )
    }

    @Test fun stepsAndQuickAmountsSuitTheUnit() {
        assertEquals(5f, Portions.step("g", 30f), 0f)
        assertEquals(10f, Portions.step("g", 150f), 0f)
        assertEquals(0.5f, Portions.step("cup", 1f), 0f)
        assertEquals(listOf(50f, 100f, 150f, 200f), Portions.quickAmounts(chicken, "g"))
        assertTrue(0.5f in Portions.quickAmounts(chicken, "serving"))
    }

    @Test fun amountsReadNaturally() {
        assertEquals(53f, Portions.tidy(52.6f, "g"), 0f)
        assertEquals(1.35f, Portions.tidy(1.3333f, "cup"), 0.001f)
        assertEquals("½", formatQuantity(0.5f))
        assertEquals("1½", formatQuantity(1.5f))
        assertEquals("150", formatQuantity(150f))
        assertEquals("2 servings", Portion(2f, "serving").label)
        assertEquals("1 serving", Portion(1f, "serving").label)
    }

    @Test fun rowsOfferTheFoodsOtherUnits() {
        // Other serving sizes from the food editor: "1 cup = 158 g", "1 tbsp = 10 g" on a per-100 g food
        val rice = FoodItem("r", "Cooked rice", servingSize = 100f, servingUnit = "g", calories = 130f,
            householdServings = HouseholdServings.encode(listOf(HouseholdServing("cup", 1.58f, 1f), HouseholdServing("tbsp", 0.1f, 1f))))
        val tap = Portions.defaultFor(rice)
        assertEquals(Portion(1f, "cup"), tap)
        // The cup is what a tap on the row adds, so the row offers the rest
        val others = Portions.rowPortions(rice, tap)
        assertEquals(listOf(Portion(1f, "tbsp"), Portion(100f, "g")), others)
        assertEquals(13f, Portions.macros(rice, others[0]).calories, 0.01f)
        // Last logged in grams: the cup comes back, the 100 g doesn't repeat the unit
        assertEquals(listOf(Portion(1f, "cup"), Portion(1f, "tbsp")), Portions.rowPortions(rice, Portion(150f, "g")))
    }

    @Test fun rowUnitsMatchPluralsAndTypicalPieces() {
        val cookie = FoodItem("c", "Chocolate chip cookies", servingSize = 28f, servingUnit = "g", calories = 140f,
            householdServings = HouseholdServings.encode(listOf(HouseholdServing("cookie", 0.5f, 2f))))
        // "2 cookies" is the tap; one "cookie" chip would repeat it
        assertEquals(listOf(Portion(28f, "g")), Portions.rowPortions(cookie, Portions.defaultFor(cookie)))
        // A whole food's typical piece counts as a unit of its own
        assertEquals(listOf(Portion(100f, "g")), Portions.rowPortions(chicken, Portions.defaultFor(chicken)))
        assertEquals(listOf(Portion(1f, "breast")), Portions.rowPortions(chicken, Portion(150f, "g")))
    }

    @Test fun rowsWithoutOtherUnitsStayPlain() {
        val powder = FoodItem("p", "Whey protein powder", servingSize = 100f, servingUnit = "g", calories = 400f)
        assertTrue(Portions.rowPortions(powder, Portions.defaultFor(powder)).isEmpty())
        assertTrue(Portions.rowPortions(bar, Portions.defaultFor(bar)).isEmpty())
        // At most three, one per unit
        val many = FoodItem("m", "Mixed nuts", servingSize = 100f, servingUnit = "g", calories = 600f,
            householdServings = HouseholdServings.encode(listOf("handful", "cup", "tbsp", "oz", "piece").map { HouseholdServing(it, 0.1f, 1f) }))
        val shown = Portions.rowPortions(many, Portions.defaultFor(many))
        assertEquals(3, shown.size)
        assertFalse(shown.any { it.unit == "handful" })
    }
}
